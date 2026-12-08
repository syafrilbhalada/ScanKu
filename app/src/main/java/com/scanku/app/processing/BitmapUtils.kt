package com.scanku.app.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlin.math.max
import kotlin.math.roundToInt

object BitmapUtils {

    fun decodeFile(path: String, maxSide: Int = 4096): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeFile(path, opts) ?: return null
        return scaleDown(bmp, maxSide)
    }

    /** Memuat gambar dari Uri (galeri / share) dengan koreksi orientasi EXIF. */
    fun decodeUri(context: Context, uri: Uri, maxSide: Int = 4096): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null

        val degrees = runCatching {
            resolver.openInputStream(uri)?.use { s ->
                when (
                    ExifInterface(s).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        }.getOrDefault(0)

        val rotated = if (degrees != 0) rotate(bmp, degrees) else bmp
        return scaleDown(rotated, maxSide)
    }

    fun sampleSize(w: Int, h: Int, maxSide: Int): Int {
        var s = 1
        val m = max(w, h)
        while (m / (s * 2) >= maxSide) s *= 2
        return s
    }

    /** Perkecil bila sisi terpanjang melebihi [maxSide]. Bitmap lama di-recycle bila diganti. */
    fun scaleDown(bmp: Bitmap, maxSide: Int): Bitmap {
        val m = max(bmp.width, bmp.height)
        if (m <= maxSide) return bmp
        val s = maxSide.toFloat() / m
        val out = Bitmap.createScaledBitmap(
            bmp,
            max(1, (bmp.width * s).roundToInt()),
            max(1, (bmp.height * s).roundToInt()),
            true
        )
        if (out !== bmp) bmp.recycle()
        return out
    }

    fun rotate(bmp: Bitmap, degrees: Int, recycle: Boolean = true): Bitmap {
        val d = ((degrees % 360) + 360) % 360
        if (d == 0) return bmp
        val m = Matrix().apply { postRotate(d.toFloat()) }
        val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (recycle && out !== bmp) bmp.recycle()
        return out
    }
}
