package com.scanku.app.processing

import android.graphics.Bitmap
import com.scanku.app.data.Quad
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Deteksi tepi dokumen berbasis OpenCV:
 *  1. Beberapa peta tepi/segmentasi (Canny adaptif, Otsu terang, Otsu gelap, kanal saturasi)
 *  2. Kontur → convex hull → aproksimasi poligon 4 titik (kandidat segi empat)
 *  3. Setiap kandidat diberi skor: luas, kesesuaian bentuk, sudut ~90°, dan seberapa banyak
 *     batas kandidat menempel pada tepi nyata di gambar
 *  4. Pemenang dihaluskan: tiap sisi di-fit garis (Huber) dari piksel tepi di sekitarnya,
 *     sudut = perpotongan dua garis bertetangga (presisi sub-piksel)
 * Bila OpenCV gagal dimuat atau tidak ada kandidat yang meyakinkan, jatuh ke [EdgeDetector].
 */
object DocumentDetector {

    private const val WORK_SIDE = 960f

    @Volatile
    private var cvReady: Boolean? = null

    private fun ensureCv(): Boolean {
        cvReady?.let { return it }
        val ok = try {
            OpenCVLoader.initLocal()
        } catch (_: Throwable) {
            false
        }
        cvReady = ok
        return ok
    }

    fun detect(src: Bitmap): Quad? {
        if (ensureCv()) {
            val q = try {
                detectCv(src)
            } catch (_: Throwable) {
                null
            }
            if (q != null) return q
        }
        return EdgeDetector.detect(src)
    }

    private class Cand(val pts: List<Point>, val score: Double)

    private fun detectCv(src: Bitmap): Quad? {
        val scale = min(1f, WORK_SIDE / max(src.width, src.height)).toDouble()
        val rgba = Mat()
        Utils.bitmapToMat(src, rgba)
        val small = Mat()
        if (scale < 1.0) Imgproc.resize(rgba, small, Size(), scale, scale, Imgproc.INTER_AREA)
        else rgba.copyTo(small)
        rgba.release()

        val w = small.cols()
        val h = small.rows()
        val imgArea = w.toDouble() * h

        val gray = Mat()
        Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGBA2GRAY)
        val blur = Mat()
        Imgproc.GaussianBlur(gray, blur, Size(5.0, 5.0), 0.0)

        // Peta tepi nyata (dipakai untuk skor dan penghalusan).
        val edges = cannyAuto(blur)
        val edgesThick = Mat()
        Imgproc.dilate(edges, edgesThick, Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0)))
        val edgeBuf = ByteArray(w * h)
        edges.get(0, 0, edgeBuf)
        val thickBuf = ByteArray(w * h)
        edgesThick.get(0, 0, thickBuf)

        val masks = ArrayList<Mat>()
        // 1) Canny yang ditutup (close) agar kontur dokumen tertutup.
        val closed = Mat()
        Imgproc.morphologyEx(
            edges, closed, Imgproc.MORPH_CLOSE,
            Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
        )
        masks.add(closed)
        // 2) & 3) Otsu terang / gelap.
        val otsu = Mat()
        Imgproc.threshold(blur, otsu, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
        val otsuInv = Mat()
        Core.bitwise_not(otsu, otsuInv)
        val k = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0))
        for (m in listOf(otsu, otsuInv)) {
            Imgproc.morphologyEx(m, m, Imgproc.MORPH_CLOSE, k)
            Imgproc.morphologyEx(m, m, Imgproc.MORPH_OPEN, k)
            masks.add(m)
        }
        // 4) Kanal saturasi (kertas putih di atas meja berwarna, atau sebaliknya).
        val rgb = Mat()
        Imgproc.cvtColor(small, rgb, Imgproc.COLOR_RGBA2RGB)
        val hsv = Mat()
        Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)
        val chans = ArrayList<Mat>()
        Core.split(hsv, chans)
        val sat = Mat()
        Imgproc.GaussianBlur(chans[1], sat, Size(5.0, 5.0), 0.0)
        val satMask = Mat()
        Imgproc.threshold(sat, satMask, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
        Core.bitwise_not(satMask, satMask)   // dokumen = saturasi rendah
        Imgproc.morphologyEx(satMask, satMask, Imgproc.MORPH_CLOSE, k)
        Imgproc.morphologyEx(satMask, satMask, Imgproc.MORPH_OPEN, k)
        masks.add(satMask)

        val cands = ArrayList<Cand>()
        for (m in masks) collect(m, w, h, imgArea, thickBuf, cands)

        var best: Cand? = null
        for (c in cands) if (best == null || c.score > best.score) best = c

        val result: List<Point>? = best?.takeIf { it.score >= 0.28 }?.let {
            refine(it.pts, edgeBuf, w, h)
        }

        // bersihkan memori native
        listOf(small, gray, blur, edges, edgesThick, closed, otsu, otsuInv, k, rgb, hsv, sat, satMask)
            .forEach { it.release() }
        chans.forEach { it.release() }

        if (result == null) return null
        val v = ArrayList<Float>(8)
        for (p in result) {
            v.add((p.x / w).coerceIn(0.0, 1.0).toFloat())
            v.add((p.y / h).coerceIn(0.0, 1.0).toFloat())
        }
        return Quad(v)
    }

    private fun cannyAuto(blur: Mat): Mat {
        val px = ByteArray(blur.cols() * blur.rows())
        blur.get(0, 0, px)
        val hist = IntArray(256)
        for (b in px) hist[b.toInt() and 255]++
        var acc = 0
        var median = 128
        val half = px.size / 2
        for (i in 0..255) {
            acc += hist[i]
            if (acc >= half) {
                median = i
                break
            }
        }
        val lo = max(20.0, 0.66 * median)
        val hi = min(255.0, max(lo + 30.0, 1.33 * median))
        val e = Mat()
        Imgproc.Canny(blur, e, lo, hi)
        return e
    }

    private fun collect(mask: Mat, w: Int, h: Int, imgArea: Double, thick: ByteArray, out: MutableList<Cand>) {
        val contours = ArrayList<MatOfPoint>()
        val work = mask.clone()
        Imgproc.findContours(work, contours, Mat(), Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
        work.release()

        contours.sortByDescending { Imgproc.contourArea(it) }
        for (c in contours.take(8)) {
            val cArea = Imgproc.contourArea(c)
            if (cArea < imgArea * 0.10) break

            val hullIdx = MatOfInt()
            Imgproc.convexHull(c, hullIdx)
            val cp = c.toArray()
            val hullPts = hullIdx.toArray().map { cp[it] }
            hullIdx.release()
            if (hullPts.size < 4) continue
            val hull2f = MatOfPoint2f(*hullPts.toTypedArray())
            val peri = Imgproc.arcLength(hull2f, true)

            var quad: List<Point>? = null
            for (eps in doubleArrayOf(0.015, 0.02, 0.03, 0.045, 0.06)) {
                val ap = MatOfPoint2f()
                Imgproc.approxPolyDP(hull2f, ap, eps * peri, true)
                if (ap.total() == 4L) {
                    quad = ap.toArray().toList()
                    ap.release()
                    break
                }
                ap.release()
            }
            if (quad == null) {
                // Hull punya banyak titik: pakai persegi panjang terkecil yang membungkusnya.
                val rr = Imgproc.minAreaRect(hull2f)
                val box = Array(4) { Point() }
                rr.points(box)
                quad = box.toList()
            }
            hull2f.release()
            if (quad.size != 4) continue

            val ordered = order(quad)
            val s = score(ordered, cArea, imgArea, w, h, thick)
            if (s > 0) out.add(Cand(ordered, s))
        }
        contours.forEach { it.release() }
    }

    /** Urutan: kiri-atas, kanan-atas, kanan-bawah, kiri-bawah. */
    private fun order(p: List<Point>): List<Point> {
        val tl = p.minBy { it.x + it.y }
        val br = p.maxBy { it.x + it.y }
        val tr = p.maxBy { it.x - it.y }
        val bl = p.minBy { it.x - it.y }
        return listOf(tl, tr, br, bl)
    }

    private fun polyArea(q: List<Point>): Double {
        var a = 0.0
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            a += q[i].x * q[j].y - q[j].x * q[i].y
        }
        return abs(a) / 2.0
    }

    private fun score(q: List<Point>, contourArea: Double, imgArea: Double, w: Int, h: Int, thick: ByteArray): Double {
        if (q.toSet().size < 4) return 0.0
        val area = polyArea(q)
        val ratio = area / imgArea
        if (ratio < 0.10 || ratio > 0.985) return 0.0

        // Sudut mendekati 90° (toleransi lebar karena perspektif).
        var angleScore = 1.0
        for (i in 0 until 4) {
            val a = q[(i + 3) % 4]
            val b = q[i]
            val c = q[(i + 1) % 4]
            val v1x = a.x - b.x
            val v1y = a.y - b.y
            val v2x = c.x - b.x
            val v2y = c.y - b.y
            val d = hypot(v1x, v1y) * hypot(v2x, v2y)
            if (d < 1e-6) return 0.0
            val ang = Math.toDegrees(acos(((v1x * v2x + v1y * v2y) / d).coerceIn(-1.0, 1.0)))
            if (ang < 55 || ang > 125) return 0.0
            angleScore *= 1.0 - min(0.5, abs(ang - 90) / 90.0)
        }
        angleScore = Math.pow(angleScore, 0.25)

        // Sisi berhadapan tidak boleh terlalu berbeda panjangnya.
        val s0 = dist(q[0], q[1]); val s1 = dist(q[1], q[2])
        val s2 = dist(q[2], q[3]); val s3 = dist(q[3], q[0])
        val opp = min(min(s0, s2) / max(s0, s2), min(s1, s3) / max(s1, s3))
        if (opp < 0.4) return 0.0

        val fit = (contourArea / area).coerceIn(0.0, 1.0)   // seberapa penuh bentuk mengisi segi empat

        // Dukungan tepi: porsi titik sepanjang batas yang berada di dekat tepi nyata.
        var hit = 0
        var total = 0
        for (i in 0 until 4) {
            val a = q[i]
            val b = q[(i + 1) % 4]
            val n = max(20, (dist(a, b) / 4).roundToInt())
            for (t in 0..n) {
                val x = (a.x + (b.x - a.x) * t / n).roundToInt().coerceIn(0, w - 1)
                val y = (a.y + (b.y - a.y) * t / n).roundToInt().coerceIn(0, h - 1)
                total++
                if (thick[y * w + x].toInt() != 0) hit++
            }
        }
        val support = hit.toDouble() / total

        // Penalti bila batas menempel di bingkai gambar (biasanya latar, bukan dokumen).
        var onBorder = 0
        for (p in q) if (p.x < 3 || p.y < 3 || p.x > w - 4 || p.y > h - 4) onBorder++
        val borderPenalty = if (onBorder >= 3) 0.6 else 1.0

        return sqrt(ratio) * fit * angleScore * (0.25 + 0.75 * support) * borderPenalty
    }

    private fun dist(a: Point, b: Point) = hypot(a.x - b.x, a.y - b.y)

    /**
     * Penghalusan: untuk tiap sisi, kumpulkan piksel tepi terdekat sepanjang normal sisi
     * (dalam pita sempit), fit garis dengan estimator Huber, lalu hitung ulang sudut sebagai
     * perpotongan garis. Sudut hasil hanya dipakai bila bergeser wajar dari perkiraan awal.
     */
    private fun refine(q: List<Point>, edge: ByteArray, w: Int, h: Int): List<Point> {
        val band = max(6.0, 0.03 * min(w, h))
        val lines = ArrayList<DoubleArray?>(4)   // vx, vy, x0, y0
        for (i in 0 until 4) {
            val a = q[i]
            val b = q[(i + 1) % 4]
            val len = dist(a, b)
            if (len < 20) {
                lines.add(null)
                continue
            }
            val dx = (b.x - a.x) / len
            val dy = (b.y - a.y) / len
            val nx = -dy
            val ny = dx
            val samples = max(30, (len / 5).roundToInt())
            val found = ArrayList<Point>()
            // abaikan 8% ujung sisi agar tidak terpengaruh sudut
            for (s in 0..samples) {
                val t = 0.08 + 0.84 * s / samples
                val cx = a.x + (b.x - a.x) * t
                val cy = a.y + (b.y - a.y) * t
                var bestOff = Double.MAX_VALUE
                var bx = 0.0
                var by = 0.0
                var off = 0.0
                while (off <= band) {
                    for (sign in intArrayOf(1, -1)) {
                        val px = (cx + nx * off * sign).roundToInt()
                        val py = (cy + ny * off * sign).roundToInt()
                        if (px in 0 until w && py in 0 until h && edge[py * w + px].toInt() != 0 && off < bestOff) {
                            bestOff = off
                            bx = px.toDouble()
                            by = py.toDouble()
                        }
                    }
                    if (bestOff < Double.MAX_VALUE) break
                    off += 1.0
                }
                if (bestOff < Double.MAX_VALUE) found.add(Point(bx, by))
            }
            if (found.size < max(8, (samples * 0.35).roundToInt())) {
                lines.add(null)
                continue
            }
            val mat = MatOfPoint2f(*found.toTypedArray())
            val line = Mat()
            Imgproc.fitLine(mat, line, Imgproc.DIST_HUBER, 0.0, 0.01, 0.01)
            val arr = FloatArray(4)
            line.get(0, 0, arr)
            mat.release()
            line.release()
            lines.add(doubleArrayOf(arr[0].toDouble(), arr[1].toDouble(), arr[2].toDouble(), arr[3].toDouble()))
        }

        val diag = hypot(w.toDouble(), h.toDouble())
        val out = ArrayList<Point>(4)
        for (i in 0 until 4) {
            // sudut i = perpotongan sisi (i-1 → i) dan sisi (i → i+1)
            val l1 = lines[(i + 3) % 4]
            val l2 = lines[i]
            var p = q[i]
            if (l1 != null && l2 != null) {
                val cr = l1[0] * l2[1] - l1[1] * l2[0]
                if (abs(cr) > 0.15) {
                    val t = ((l2[2] - l1[2]) * l2[1] - (l2[3] - l1[3]) * l2[0]) / cr
                    val cand = Point(l1[2] + t * l1[0], l1[3] + t * l1[1])
                    if (dist(cand, q[i]) < 0.06 * diag) p = cand
                }
            }
            out.add(Point(p.x.coerceIn(0.0, (w - 1).toDouble()), p.y.coerceIn(0.0, (h - 1).toDouble())))
        }
        return out
    }
}
