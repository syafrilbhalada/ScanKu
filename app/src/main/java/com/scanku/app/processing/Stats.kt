package com.scanku.app.processing

internal fun luminance(p: Int): Int =
    (((p shr 16) and 255) * 299 + ((p shr 8) and 255) * 587 + (p and 255) * 114) / 1000

/** Ambang Otsu dari histogram 256-bin. */
internal fun otsuThreshold(hist: IntArray, total: Int): Int {
    var sum = 0L
    for (i in 0 until 256) sum += i.toLong() * hist[i]
    var sumB = 0L
    var wB = 0
    var maxVar = -1.0
    var best = 127
    for (i in 0 until 256) {
        wB += hist[i]
        if (wB == 0) continue
        val wF = total - wB
        if (wF == 0) break
        sumB += i.toLong() * hist[i]
        val mB = sumB.toDouble() / wB
        val mF = (sum - sumB).toDouble() / wF
        val v = wB.toDouble() * wF * (mB - mF) * (mB - mF)
        if (v > maxVar) {
            maxVar = v
            best = i
        }
    }
    return best
}
