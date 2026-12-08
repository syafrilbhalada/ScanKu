package com.scanku.app.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

/** Menyimpan tanda tangan (PNG transparan) agar dapat dipakai ulang di dokumen lain. */
class SignatureStore(context: Context) {

    private val dir = File(context.filesDir, "signatures").apply { mkdirs() }

    fun list(): List<File> =
        dir.listFiles { f -> f.extension == "png" }?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    fun save(bmp: Bitmap): File {
        val f = File(dir, "sig_${System.currentTimeMillis()}.png")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    fun delete(file: File) {
        file.delete()
    }

    fun load(file: File): Bitmap? = BitmapFactory.decodeFile(file.absolutePath)

    companion object {
        /** Potong area transparan di sekeliling coretan tanda tangan (dengan sedikit padding). */
        fun trim(src: Bitmap, padding: Int = 8): Bitmap {
            val w = src.width
            val h = src.height
            val row = IntArray(w)
            var minX = w
            var minY = h
            var maxX = -1
            var maxY = -1
            for (y in 0 until h) {
                src.getPixels(row, 0, w, 0, y, w, 1)
                for (x in 0 until w) {
                    if ((row[x] ushr 24) > 0) {
                        minX = min(minX, x)
                        maxX = max(maxX, x)
                        minY = min(minY, y)
                        maxY = max(maxY, y)
                    }
                }
            }
            if (maxX < 0) return src
            val left = max(0, minX - padding)
            val top = max(0, minY - padding)
            val right = min(w - 1, maxX + padding)
            val bottom = min(h - 1, maxY + padding)
            return Bitmap.createBitmap(src, left, top, right - left + 1, bottom - top + 1)
        }
    }
}
