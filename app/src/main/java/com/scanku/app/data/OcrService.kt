package com.scanku.app.data

import com.scanku.app.processing.BitmapUtils
import com.scanku.app.processing.OcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Menjalankan OCR pada halaman dan menyimpan hasilnya di database (untuk pencarian teks penuh). */
class OcrService(
    private val repo: ScanRepository,
    private val settings: SettingsStore
) {
    /** Mengembalikan teks halaman; menjalankan OCR hanya bila belum pernah atau [force]. */
    suspend fun ensurePage(pageId: Long, force: Boolean = false): String = withContext(Dispatchers.Default) {
        val page = repo.getPage(pageId) ?: return@withContext ""
        if (page.ocrDone && !force) return@withContext page.ocrText
        val lang = settings.settings.first().ocrLang
        val bmp = BitmapUtils.decodeFile(page.finalPath, 2400) ?: return@withContext ""
        try {
            val text = OcrEngine.recognize(bmp, lang).text
            repo.setOcr(pageId, text)
            text
        } finally {
            bmp.recycle()
        }
    }

    suspend fun ensureDocument(
        docId: Long,
        force: Boolean = false,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ) {
        val pages = repo.getPages(docId)
        pages.forEachIndexed { i, p ->
            runCatching { ensurePage(p.id, force) }
            onProgress(i + 1, pages.size)
        }
    }
}
