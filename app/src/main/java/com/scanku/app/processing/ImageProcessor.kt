package com.scanku.app.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import com.scanku.app.data.EditParams
import com.scanku.app.data.Quad
import com.scanku.app.data.ScanFilter
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Mesin pemrosesan gambar murni Kotlin (tanpa OpenCV): perspektif crop, rotasi, filter, kecerahan/kontras.
 * Aturan kepemilikan: [render] tidak pernah me-recycle `src`; bitmap hasil dimiliki pemanggil.
 */
object ImageProcessor {

    private const val MAX_SIDE = 3200

    fun render(src: Bitmap, params: EditParams): Bitmap {
        var cur = geometry(src, params.quad)
        if (params.rotation % 360 != 0) cur = BitmapUtils.rotate(cur, params.rotation)
        cur = applyFilter(cur, params.filter)
        if (params.brightness != 0f || params.contrast != 1f) {
            cur = adjust(cur, params.brightness, params.contrast)
        }
        return cur
    }

    fun thumbnail(src: Bitmap, maxSide: Int = 320): Bitmap {
        val s = maxSide.toFloat() / max(src.width, src.height)
        if (s >= 1f) return src
        return Bitmap.createScaledBitmap(
            src,
            max(1, (src.width * s).roundToInt()),
            max(1, (src.height * s).roundToInt()),
            true
        )
    }

    /** Gabungkan lapisan anotasi ke atas gambar dasar; hasil adalah bitmap baru. */
    fun compose(base: Bitmap, overlay: Bitmap?): Bitmap {
        val out = base.copy(Bitmap.Config.ARGB_8888, true)
        if (overlay != null) {
            Canvas(out).drawBitmap(
                overlay, null, Rect(0, 0, out.width, out.height),
                Paint(Paint.FILTER_BITMAP_FLAG)
            )
        }
        return out
    }

    // ───────────────────────── Geometri ─────────────────────────

    private fun geometry(src: Bitmap, quad: Quad): Bitmap {
        val w = src.width.toFloat()
        val h = src.height.toFloat()
        val pts = FloatArray(8) { i -> quad.v[i] * if (i % 2 == 0) w else h }

        if (quad.isFull() || !isValidQuad(pts, w * h)) return scaledCopy(src)

        var outW = max(dist(pts, 0, 1), dist(pts, 3, 2))
        var outH = max(dist(pts, 0, 3), dist(pts, 1, 2))
        val s = min(1f, MAX_SIDE / max(outW, outH))
        outW = max(1f, outW * s)
        outH = max(1f, outH * s)

        val dst = floatArrayOf(0f, 0f, outW, 0f, outW, outH, 0f, outH)
        val m = Matrix()
        m.setPolyToPoly(pts, 0, dst, 0, 4)

        val out = Bitmap.createBitmap(outW.roundToInt(), outH.roundToInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    private fun scaledCopy(src: Bitmap): Bitmap {
        val s = min(1f, MAX_SIDE.toFloat() / max(src.width, src.height))
        return if (s >= 1f) {
            src.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            Bitmap.createScaledBitmap(
                src,
                max(1, (src.width * s).roundToInt()),
                max(1, (src.height * s).roundToInt()),
                true
            )
        }
    }

    private fun dist(p: FloatArray, a: Int, b: Int): Float =
        hypot(p[2 * a] - p[2 * b], p[2 * a + 1] - p[2 * b + 1])

    /** Quad harus cembung, tidak menyilang, dan cukup besar. */
    private fun isValidQuad(p: FloatArray, imageArea: Float): Boolean {
        var sign = 0
        for (i in 0 until 4) {
            val a = i
            val b = (i + 1) % 4
            val c = (i + 2) % 4
            val cross = (p[2 * b] - p[2 * a]) * (p[2 * c + 1] - p[2 * b + 1]) -
                (p[2 * b + 1] - p[2 * a + 1]) * (p[2 * c] - p[2 * b])
            val sg = if (cross > 0) 1 else if (cross < 0) -1 else 0
            if (sg == 0) return false
            if (sign == 0) sign = sg else if (sign != sg) return false
        }
        var area = 0f
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            area += p[2 * i] * p[2 * j + 1] - p[2 * j] * p[2 * i + 1]
        }
        return abs(area) / 2f > imageArea * 0.01f
    }

    // ───────────────────────── Filter ─────────────────────────

    private fun applyFilter(bmp: Bitmap, f: ScanFilter): Bitmap = when (f) {
        ScanFilter.ORIGINAL -> bmp
        ScanFilter.AUTO -> autoLevels(bmp)
        ScanFilter.MAGIC -> magic(bmp)
        ScanFilter.BW -> blackWhite(bmp)
        ScanFilter.GRAYSCALE -> colorMatrix(autoLevels(bmp), ColorMatrix().apply { setSaturation(0f) })
        ScanFilter.LIGHTEN -> colorMatrix(bmp, scaleTranslate(1.12f, 28f))
        ScanFilter.SHARPEN -> sharpen(autoLevels(bmp))
        ScanFilter.NO_SHADOW -> normalize(bmp)
        ScanFilter.RECEIPT -> receipt(bmp)
        ScanFilter.SEPIA -> colorMatrix(
            bmp,
            ColorMatrix(
                floatArrayOf(
                    0.393f, 0.769f, 0.189f, 0f, 0f,
                    0.349f, 0.686f, 0.168f, 0f, 0f,
                    0.272f, 0.534f, 0.131f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        ScanFilter.INVERT -> colorMatrix(
            bmp,
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }

    private fun scaleTranslate(s: Float, t: Float) = ColorMatrix(
        floatArrayOf(
            s, 0f, 0f, 0f, t,
            0f, s, 0f, 0f, t,
            0f, 0f, s, 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
    )

    private fun adjust(bmp: Bitmap, brightness: Float, contrast: Float): Bitmap {
        val t = 128f * (1f - contrast) + brightness * 255f
        return colorMatrix(bmp, scaleTranslate(contrast, t))
    }

    private fun colorMatrix(src: Bitmap, cm: ColorMatrix): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val p = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
        Canvas(out).drawBitmap(src, 0f, 0f, p)
        src.recycle()
        return out
    }

    /** Regangkan tingkat kecerahan (persentil 1%–99%) agar kertas lebih putih dan teks lebih gelap. */
    private fun autoLevels(src: Bitmap): Bitmap {
        val hist = lumHistogram(src)
        val total = hist.sum()
        var acc = 0
        var lo = 0
        for (i in 0 until 256) {
            acc += hist[i]
            if (acc >= total * 0.01f) { lo = i; break }
        }
        acc = 0
        var hi = 255
        for (i in 0 until 256) {
            acc += hist[i]
            if (acc >= total * 0.99f) { hi = i; break }
        }
        if (hi - lo < 40) return src
        val s = 255f / (hi - lo)
        return colorMatrix(src, scaleTranslate(s, -lo * s))
    }

    private fun magic(src: Bitmap): Bitmap {
        val norm = normalize(src)
        val cm = ColorMatrix().apply { setSaturation(1.3f) }
        cm.postConcat(scaleTranslate(1.15f, -23f))
        return colorMatrix(norm, cm)
    }

    private fun blackWhite(src: Bitmap): Bitmap {
        val norm = normalize(src)
        val hist = lumHistogram(norm)
        val t = otsuThreshold(hist, hist.sum())
        val lo = max(0, t - 35)
        val hi = min(255, t + 20)
        val k = 255f / max(1, hi - lo)
        return mapPixels(norm) { px, count, _, _ ->
            for (i in 0 until count) {
                val v = ((luminance(px[i]) - lo) * k).toInt().coerceIn(0, 255)
                px[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
    }

    private fun receipt(src: Bitmap): Bitmap {
        val norm = normalize(src)
        val hist = lumHistogram(norm)
        val t = otsuThreshold(hist, hist.sum())
        val lo = max(0, t - 90)
        val hi = min(255, t + 30)
        val k = 255f / max(1, hi - lo)
        return mapPixels(norm) { px, count, _, _ ->
            for (i in 0 until count) {
                val v = ((luminance(px[i]) - lo) * k).toInt().coerceIn(0, 255)
                px[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
    }

    private fun sharpen(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        var cur = IntArray(w)
        var next = IntArray(w)
        val res = IntArray(w)
        src.getPixels(cur, 0, w, 0, 0, w, 1)
        var prev = cur.copyOf()
        val amount = 0.6f
        for (y in 0 until h) {
            if (y + 1 < h) src.getPixels(next, 0, w, 0, y + 1, w, 1) else next = cur.copyOf()
            for (x in 0 until w) {
                val xl = max(x - 1, 0)
                val xr = min(x + 1, w - 1)
                val pc = cur[x]
                val pl = cur[xl]
                val pr = cur[xr]
                val pu = prev[x]
                val pd = next[x]
                val r0 = (pc shr 16) and 255
                val g0 = (pc shr 8) and 255
                val b0 = pc and 255
                val rs = 5 * r0 - ((pl shr 16) and 255) - ((pr shr 16) and 255) - ((pu shr 16) and 255) - ((pd shr 16) and 255)
                val gs = 5 * g0 - ((pl shr 8) and 255) - ((pr shr 8) and 255) - ((pu shr 8) and 255) - ((pd shr 8) and 255)
                val bs = 5 * b0 - (pl and 255) - (pr and 255) - (pu and 255) - (pd and 255)
                val r = (r0 + (rs - r0) * amount).roundToInt().coerceIn(0, 255)
                val g = (g0 + (gs - g0) * amount).roundToInt().coerceIn(0, 255)
                val b = (b0 + (bs - b0) * amount).roundToInt().coerceIn(0, 255)
                res[x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            out.setPixels(res, 0, w, 0, y, w, 1)
            val t = prev
            prev = cur
            cur = next
            next = t
        }
        src.recycle()
        return out
    }

    // ─────────── Normalisasi latar (hapus bayangan / pencahayaan tidak merata) ───────────

    private class Background(val w: Int, val h: Int, val r: IntArray, val g: IntArray, val b: IntArray)

    private fun estimateBackground(src: Bitmap): Background {
        val s = min(1f, 240f / max(src.width, src.height))
        val sw = max(8, (src.width * s).roundToInt())
        val sh = max(8, (src.height * s).roundToInt())
        val small = Bitmap.createScaledBitmap(src, sw, sh, true)
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        if (small !== src) small.recycle()

        val r = IntArray(px.size) { (px[it] shr 16) and 255 }
        val g = IntArray(px.size) { (px[it] shr 8) and 255 }
        val b = IntArray(px.size) { px[it] and 255 }
        val rad = max(2, max(sw, sh) / 60)
        for (ch in arrayOf(r, g, b)) {
            maxFilter(ch, sw, sh, rad)
            boxBlur(ch, sw, sh, rad)
        }
        return Background(sw, sh, r, g, b)
    }

    private fun maxFilter(a: IntArray, w: Int, h: Int, r: Int) {
        val tmp = IntArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            var m = 0
            for (k in max(0, x - r)..min(w - 1, x + r)) m = max(m, a[y * w + k])
            tmp[y * w + x] = m
        }
        for (y in 0 until h) for (x in 0 until w) {
            var m = 0
            for (k in max(0, y - r)..min(h - 1, y + r)) m = max(m, tmp[k * w + x])
            a[y * w + x] = m
        }
    }

    private fun boxBlur(a: IntArray, w: Int, h: Int, r: Int) {
        val tmp = IntArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            var sum = 0
            var n = 0
            for (k in max(0, x - r)..min(w - 1, x + r)) { sum += a[y * w + k]; n++ }
            tmp[y * w + x] = sum / n
        }
        for (y in 0 until h) for (x in 0 until w) {
            var sum = 0
            var n = 0
            for (k in max(0, y - r)..min(h - 1, y + r)) { sum += tmp[k * w + x]; n++ }
            a[y * w + x] = sum / n
        }
    }

    /** Bagi tiap piksel dengan estimasi warna latar → kertas menjadi putih merata, bayangan hilang. */
    private fun normalize(src: Bitmap): Bitmap {
        val bg = estimateBackground(src)
        val h = src.height
        val width = src.width
        val x0 = IntArray(width)
        val x1 = IntArray(width)
        val wx = FloatArray(width)
        for (x in 0 until width) {
            val fx = ((x + 0.5f) * bg.w / width - 0.5f).coerceIn(0f, bg.w - 1f)
            x0[x] = fx.toInt()
            x1[x] = min(x0[x] + 1, bg.w - 1)
            wx[x] = fx - x0[x]
        }
        return mapPixels(src) { px, count, y0, ww ->
            val rows = count / ww
            var idx = 0
            for (ry in 0 until rows) {
                val fy = ((y0 + ry + 0.5f) * bg.h / h - 0.5f).coerceIn(0f, bg.h - 1f)
                val ya = fy.toInt()
                val yb = min(ya + 1, bg.h - 1)
                val wy = fy - ya
                val rowA = ya * bg.w
                val rowB = yb * bg.w
                for (x in 0 until ww) {
                    val ia = rowA + x0[x]
                    val ib = rowA + x1[x]
                    val ic = rowB + x0[x]
                    val id = rowB + x1[x]
                    val fx = wx[x]
                    val w00 = (1f - fx) * (1f - wy)
                    val w10 = fx * (1f - wy)
                    val w01 = (1f - fx) * wy
                    val w11 = fx * wy
                    val bgR = bg.r[ia] * w00 + bg.r[ib] * w10 + bg.r[ic] * w01 + bg.r[id] * w11
                    val bgG = bg.g[ia] * w00 + bg.g[ib] * w10 + bg.g[ic] * w01 + bg.g[id] * w11
                    val bgB = bg.b[ia] * w00 + bg.b[ib] * w10 + bg.b[ic] * w01 + bg.b[id] * w11
                    val p = px[idx]
                    val nr = min(255f, ((p shr 16) and 255) * 255f / max(bgR, 40f))
                    val ng = min(255f, ((p shr 8) and 255) * 255f / max(bgG, 40f))
                    val nb = min(255f, (p and 255) * 255f / max(bgB, 40f))
                    px[idx] = (0xFF shl 24) or (nr.toInt() shl 16) or (ng.toInt() shl 8) or nb.toInt()
                    idx++
                }
            }
        }
    }

    // ───────────────────────── Utilitas ─────────────────────────

    private fun lumHistogram(src: Bitmap): IntArray {
        val s = 256f / max(src.width, src.height)
        val small = if (s < 1f) {
            Bitmap.createScaledBitmap(
                src,
                max(1, (src.width * s).roundToInt()),
                max(1, (src.height * s).roundToInt()),
                true
            )
        } else src
        val px = IntArray(small.width * small.height)
        small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
        if (small !== src) small.recycle()
        val hist = IntArray(256)
        for (p in px) hist[luminance(p)]++
        return hist
    }

    /** Proses piksel per potongan baris agar hemat memori; `src` di-recycle, hasil bitmap baru. */
    private inline fun mapPixels(
        src: Bitmap,
        rowsPerChunk: Int = 64,
        transform: (px: IntArray, count: Int, y0: Int, w: Int) -> Unit
    ): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val buf = IntArray(w * rowsPerChunk)
        var y = 0
        while (y < h) {
            val rows = min(rowsPerChunk, h - y)
            src.getPixels(buf, 0, w, 0, y, w, rows)
            transform(buf, w * rows, y, w)
            out.setPixels(buf, 0, w, 0, y, w, rows)
            y += rows
        }
        src.recycle()
        return out
    }
}
