package com.scanku.app.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Mengubah halaman PDF (tanpa kata sandi) menjadi gambar agar bisa diedit/OCR seperti hasil scan. */
object PdfImporter {

    /** Mengembalikan jumlah halaman, atau -1 bila PDF tidak dapat dibuka (mis. berkata sandi). */
    suspend fun pageCount(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        runCatching {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return@runCatching -1
            pfd.use { PdfRenderer(it).use { r -> r.pageCount } }
        }.getOrDefault(-1)
    }

    suspend fun render(
        context: Context,
        uri: Uri,
        targetWidth: Int = 1600,
        onPage: suspend (index: Int, bitmap: Bitmap) -> Unit
    ) = withContext(Dispatchers.IO) {
        val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Berkas PDF tidak dapat dibuka")
        pfd.use {
            PdfRenderer(it).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        val h = (targetWidth.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(targetWidth, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        onPage(i, bmp)
                    }
                }
            }
        }
    }
}
