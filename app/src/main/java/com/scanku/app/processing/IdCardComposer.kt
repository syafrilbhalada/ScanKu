package com.scanku.app.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.min

/** Menyusun sisi depan & belakang kartu identitas pada satu lembar A4 (200 dpi). */
object IdCardComposer {

    private const val PAGE_W = 1654
    private const val PAGE_H = 2339

    fun compose(front: Bitmap, back: Bitmap?): Bitmap {
        val out = Bitmap.createBitmap(PAGE_W, PAGE_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)

        val cards = listOfNotNull(front, back)
        val gap = 160f
        val maxW = 1000f
        val maxTotalH = PAGE_H - 400f

        var heights = cards.map { maxW * it.height / it.width }
        val total = heights.sum() + gap * (cards.size - 1)
        val scale = min(1f, maxTotalH / total)
        heights = heights.map { it * scale }
        val cardW = maxW * scale

        var y = (PAGE_H - (heights.sum() + gap * (cards.size - 1))) / 2f
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.LTGRAY
            strokeWidth = 3f
        }
        val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        cards.forEachIndexed { i, bmp ->
            val x = (PAGE_W - cardW) / 2f
            val r = RectF(x, y, x + cardW, y + heights[i])
            c.drawBitmap(bmp, null, r, bmpPaint)
            c.drawRect(r, border)
            y += heights[i] + gap
        }
        return out
    }
}
