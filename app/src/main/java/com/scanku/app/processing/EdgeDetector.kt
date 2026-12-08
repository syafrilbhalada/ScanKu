package com.scanku.app.processing

import android.graphics.Bitmap
import com.scanku.app.data.Quad
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Deteksi otomatis tepi dokumen tanpa OpenCV:
 * segmentasi terang/gelap (Otsu) → komponen terhubung terbesar → convex hull → 4 sudut ekstrem.
 * Mengembalikan null bila dokumen tidak terdeteksi dengan yakin.
 */
object EdgeDetector {

    private class Candidate(val score: Float, val pts: List<Float>)

    fun detect(src: Bitmap): Quad? {
        val s = min(1f, 360f / max(src.width, src.height))
        val sw = max(16, (src.width * s).roundToInt())
        val sh = max(16, (src.height * s).roundToInt())
        val small = Bitmap.createScaledBitmap(src, sw, sh, true)
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        if (small !== src) small.recycle()

        val gray = IntArray(px.size) { luminance(px[it]) }
        blur3(gray, sw, sh)
        blur3(gray, sw, sh)

        val hist = IntArray(256)
        for (g in gray) hist[g]++
        val t = otsuThreshold(hist, gray.size)

        var best: Candidate? = null
        for (bright in booleanArrayOf(true, false)) {
            val mask = BooleanArray(gray.size) { if (bright) gray[it] > t else gray[it] <= t }
            val c = analyze(mask, sw, sh) ?: continue
            if (best == null || c.score > best.score) best = c
        }
        return best?.let { Quad(it.pts) }
    }

    private fun analyze(mask: BooleanArray, w: Int, h: Int): Candidate? {
        val n = w * h
        val visited = BooleanArray(n)
        val queue = IntArray(n)
        var bestPixels: IntArray? = null

        for (start in 0 until n) {
            if (!mask[start] || visited[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true
            while (head < tail) {
                val p = queue[head++]
                val x = p % w
                val y = p / w
                if (x > 0 && mask[p - 1] && !visited[p - 1]) { visited[p - 1] = true; queue[tail++] = p - 1 }
                if (x < w - 1 && mask[p + 1] && !visited[p + 1]) { visited[p + 1] = true; queue[tail++] = p + 1 }
                if (y > 0 && mask[p - w] && !visited[p - w]) { visited[p - w] = true; queue[tail++] = p - w }
                if (y < h - 1 && mask[p + w] && !visited[p + w]) { visited[p + w] = true; queue[tail++] = p + w }
            }
            if (tail > (bestPixels?.size ?: 0)) bestPixels = queue.copyOf(tail)
        }
        val comp = bestPixels ?: return null
        if (comp.size < n * 0.08f) return null

        val inComp = BooleanArray(n)
        for (p in comp) inComp[p] = true

        val boundary = ArrayList<IntArray>()
        for (p in comp) {
            val x = p % w
            val y = p / w
            val edge = x == 0 || y == 0 || x == w - 1 || y == h - 1 ||
                !inComp[p - 1] || !inComp[p + 1] || !inComp[p - w] || !inComp[p + w]
            if (edge) boundary.add(intArrayOf(x, y))
        }
        if (boundary.size < 4) return null

        val hull = convexHull(boundary)
        if (hull.size < 4) return null

        val hullArea = polygonArea(hull)
        val hullFrac = hullArea / n
        if (hullFrac < 0.12f || hullFrac > 0.97f) return null
        val solidity = (comp.size / hullArea).coerceIn(0f, 1f)
        if (solidity < 0.55f) return null

        var tl = hull[0]; var tr = hull[0]; var br = hull[0]; var bl = hull[0]
        for (p in hull) {
            if (p[0] + p[1] < tl[0] + tl[1]) tl = p
            if (p[0] + p[1] > br[0] + br[1]) br = p
            if (p[0] - p[1] > tr[0] - tr[1]) tr = p
            if (p[0] - p[1] < bl[0] - bl[1]) bl = p
        }
        val pts = listOf(tl, tr, br, bl).flatMap {
            listOf(((it[0] + 0.5f) / w).coerceIn(0f, 1f), ((it[1] + 0.5f) / h).coerceIn(0f, 1f))
        }
        return Candidate(hullFrac * solidity, pts)
    }

    private fun convexHull(points: List<IntArray>): List<IntArray> {
        val pts = points.sortedWith(compareBy({ it[0] }, { it[1] }))
        fun cross(o: IntArray, a: IntArray, b: IntArray): Long =
            (a[0] - o[0]).toLong() * (b[1] - o[1]) - (a[1] - o[1]).toLong() * (b[0] - o[0])

        val lower = ArrayList<IntArray>()
        for (p in pts) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0) {
                lower.removeAt(lower.size - 1)
            }
            lower.add(p)
        }
        val upper = ArrayList<IntArray>()
        for (p in pts.asReversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0) {
                upper.removeAt(upper.size - 1)
            }
            upper.add(p)
        }
        lower.removeAt(lower.size - 1)
        upper.removeAt(upper.size - 1)
        return lower + upper
    }

    private fun polygonArea(p: List<IntArray>): Float {
        var a = 0L
        for (i in p.indices) {
            val j = (i + 1) % p.size
            a += p[i][0].toLong() * p[j][1] - p[j][0].toLong() * p[i][1]
        }
        return abs(a) / 2f
    }

    private fun blur3(a: IntArray, w: Int, h: Int) {
        val tmp = IntArray(a.size)
        for (y in 0 until h) for (x in 0 until w) {
            var sum = 0
            var cnt = 0
            for (k in max(0, x - 1)..min(w - 1, x + 1)) { sum += a[y * w + k]; cnt++ }
            tmp[y * w + x] = sum / cnt
        }
        for (y in 0 until h) for (x in 0 until w) {
            var sum = 0
            var cnt = 0
            for (k in max(0, y - 1)..min(h - 1, y + 1)) { sum += tmp[k * w + x]; cnt++ }
            a[y * w + x] = sum / cnt
        }
    }
}
