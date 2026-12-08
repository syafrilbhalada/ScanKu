package com.scanku.app.data

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream

/** Mengelola file gambar halaman di penyimpanan internal aplikasi (privat, tanpa cloud). */
class FileStore(private val context: Context) {

    private val root = File(context.filesDir, "docs").apply { mkdirs() }

    fun docDir(docId: Long): File = File(root, docId.toString()).apply { mkdirs() }

    fun newFile(docId: Long, prefix: String, ext: String = "jpg"): File =
        File(docDir(docId), "${prefix}_${System.nanoTime()}.$ext")

    fun saveJpeg(file: File, bmp: Bitmap, quality: Int = 92): File {
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        return file
    }

    fun savePng(file: File, bmp: Bitmap): File {
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    fun deleteDocFiles(docId: Long) {
        File(root, docId.toString()).deleteRecursively()
    }

    fun deleteQuietly(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    /** Menyalin file ke folder dokumen lain; mengembalikan path baru atau null. */
    fun copyInto(docId: Long, path: String?, prefix: String): String? {
        if (path.isNullOrBlank()) return null
        val src = File(path)
        if (!src.exists()) return null
        val dst = newFile(docId, prefix, src.extension.ifEmpty { "jpg" })
        src.copyTo(dst, overwrite = true)
        return dst.absolutePath
    }

    /** Folder cache untuk berkas yang akan dibagikan (PDF, ZIP, JPG, TXT). */
    fun shareDir(): File = File(context.cacheDir, "share").apply { mkdirs() }

    fun clearShareDir() {
        shareDir().listFiles()?.forEach { it.deleteRecursively() }
    }
}
