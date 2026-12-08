package com.scanku.app.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface

/**
 * Elemen anotasi. Semua koordinat dan ukuran dinormalisasi terhadap lebar/tinggi gambar
 * sehingga tampilan layar dan hasil resolusi penuh selalu konsisten.
 */
sealed interface Mark {
    /** Coretan bebas / stabilo. [points] = pasangan x,y (0..1); [width] relatif terhadap lebar gambar. */
    data class Stroke(
        val points: List<Float>,
        val color: Int,
        val width: Float,
        val alpha: Int = 255
    ) : Mark

    data class Label(
        val text: String,
        val cx: Float,
        val cy: Float,
        val size: Float,
        val color: Int,
        val rotation: Float = 0f,
        val bold: Boolean = false
    ) : Mark

    /** Tanda tangan / stempel gambar (PNG transparan). */
    data class Stamp(
        val bitmap: Bitmap,
        val cx: Float,
        val cy: Float,
        val width: Float,
        val rotation: Float = 0f
    ) : Mark

    /** Watermark teks berulang diagonal. */
    data class Watermark(
        val text: String,
        val color: Int,
        val alpha: Int,
        val size: Float,
        val angle: Float
    ) : Mark
}

object AnnotationRenderer {

    fun render(w: Int, h: Int, marks: List<Mark>): Bitmap = appendTo(null, w, h, marks)

    /** Gambar [marks] di atas overlay yang sudah ada (bila ada) → bitmap overlay baru. */
    fun appendTo(existing: Bitmap?, w: Int, h: Int, marks: List<Mark>): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (existing != null) {
            c.drawBitmap(existing, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        draw(c, w, h, marks)
        return out
    }

    fun draw(c: Canvas, w: Int, h: Int, marks: List<Mark>) {
        for (m in marks) when (m) {
            is Mark.Stroke -> drawStroke(c, w, h, m)
            is Mark.Label -> drawLabel(c, w, h, m)
            is Mark.Stamp -> drawStamp(c, w, h, m)
            is Mark.Watermark -> drawWatermark(c, w, h, m)
        }
    }

    private fun drawStroke(c: Canvas, w: Int, h: Int, m: Mark.Stroke) {
        if (m.points.size < 2) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = m.color
            alpha = m.alpha
            strokeWidth = m.width * w
        }
        val p = m.points
        if (p.size < 4) {
            paint.style = Paint.Style.FILL
            c.drawCircle(p[0] * w, p[1] * h, m.width * w / 2f, paint)
            return
        }
        val path = Path()
        path.moveTo(p[0] * w, p[1] * h)
        var px = p[0] * w
        var py = p[1] * h
        var i = 2
        while (i < p.size - 1) {
            val x = p[i] * w
            val y = p[i + 1] * h
            path.quadTo(px, py, (px + x) / 2f, (py + y) / 2f)
            px = x
            py = y
            i += 2
        }
        path.lineTo(px, py)
        c.drawPath(path, paint)
    }

    private fun drawLabel(c: Canvas, w: Int, h: Int, m: Mark.Label) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = m.color
            textSize = m.size * w
            textAlign = Paint.Align.CENTER
            typeface = if (m.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val lines = m.text.split("\n")
        val lineH = paint.fontSpacing
        val startY = -(lines.size - 1) * lineH / 2f - (paint.ascent() + paint.descent()) / 2f
        c.save()
        c.translate(m.cx * w, m.cy * h)
        c.rotate(m.rotation)
        lines.forEachIndexed { i, line -> c.drawText(line, 0f, startY + i * lineH, paint) }
        c.restore()
    }

    private fun drawStamp(c: Canvas, w: Int, h: Int, m: Mark.Stamp) {
        val dw = m.width * w
        val dh = m.bitmap.height * dw / m.bitmap.width
        c.save()
        c.translate(m.cx * w, m.cy * h)
        c.rotate(m.rotation)
        c.drawBitmap(
            m.bitmap, null,
            RectF(-dw / 2f, -dh / 2f, dw / 2f, dh / 2f),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        )
        c.restore()
    }

    private fun drawWatermark(c: Canvas, w: Int, h: Int, m: Mark.Watermark) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = m.color
            alpha = m.alpha
            textSize = m.size * w
            typeface = Typeface.DEFAULT_BOLD
        }
        val tw = paint.measureText(m.text).coerceAtLeast(1f)
        val stepX = tw * 1.6f
        val stepY = paint.textSize * 3f
        c.save()
        c.rotate(m.angle, w / 2f, h / 2f)
        var y = -h.toFloat()
        while (y < 2f * h) {
            var x = -w.toFloat()
            while (x < 2f * w) {
                c.drawText(m.text, x, y, paint)
                x += stepX
            }
            y += stepY
        }
        c.restore()
    }
}
