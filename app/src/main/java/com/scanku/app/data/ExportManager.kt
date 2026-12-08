package com.scanku.app.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.scanku.app.processing.PdfExporter
import com.scanku.app.processing.PdfOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Ekspor & bagikan: PDF, JPG, ZIP, TXT, DOCX. Semua gratis, tanpa watermark. */
class ExportManager(
    private val context: Context,
    private val files: FileStore
) {
    fun safeName(title: String): String =
        title.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "ScanKu" }.take(80)

    suspend fun exportPdf(
        title: String,
        pages: List<PageEntity>,
        settings: AppSettings,
        searchable: Boolean = settings.searchableMinPdf,
        pageNumbers: Boolean = false,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): File {
        val out = File(files.shareDir(), "${safeName(title)}.pdf")
        return PdfExporter.export(
            title = title,
            imagePaths = pages.map { it.finalPath },
            out = out,
            options = PdfOptions(
                pageSize = settings.pageSize,
                marginPt = settings.pdfMargin,
                quality = settings.pdfQuality,
                searchableLang = if (searchable) settings.ocrLang else null,
                pageNumbers = pageNumbers
            ),
            onProgress = onProgress
        )
    }

    suspend fun exportImages(title: String, pages: List<PageEntity>): List<File> =
        withContext(Dispatchers.IO) {
            val name = safeName(title)
            pages.mapIndexed { i, p ->
                File(files.shareDir(), "${name}_${i + 1}.jpg").also { File(p.finalPath).copyTo(it, true) }
            }
        }

    suspend fun exportZip(title: String, pages: List<PageEntity>): File =
        withContext(Dispatchers.IO) {
            val name = safeName(title)
            val out = File(files.shareDir(), "$name.zip")
            ZipOutputStream(FileOutputStream(out)).use { zip ->
                pages.forEachIndexed { i, p ->
                    zip.putNextEntry(ZipEntry("${name}_${i + 1}.jpg"))
                    File(p.finalPath).inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            out
        }

    suspend fun exportText(title: String, text: String): File = withContext(Dispatchers.IO) {
        File(files.shareDir(), "${safeName(title)}.txt").also { it.writeText(text, Charsets.UTF_8) }
    }

    /** Dokumen Word (.docx) berisi teks OCR; tiap halaman dipisah dengan page break. */
    suspend fun exportDocx(title: String, pageTexts: List<String>): File =
        withContext(Dispatchers.IO) {
            val out = File(files.shareDir(), "${safeName(title)}.docx")
            val body = StringBuilder()
            pageTexts.forEachIndexed { i, text ->
                if (i > 0) body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
                text.lines().forEach { line ->
                    body.append("<w:p><w:r><w:t xml:space=\"preserve\">")
                        .append(xmlEscape(line))
                        .append("</w:t></w:r></w:p>")
                }
            }
            ZipOutputStream(FileOutputStream(out)).use { zip ->
                zip.put(
                    "[Content_Types].xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                        "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                        "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                        "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                        "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
                        "</Types>"
                )
                zip.put(
                    "_rels/.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
                        "</Relationships>"
                )
                zip.put(
                    "word/document.xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                        "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
                        "<w:body>$body</w:body></w:document>"
                )
            }
            out
        }

    fun uriFor(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun shareIntent(files: List<File>, mime: String): Intent {
        val uris = ArrayList(files.map { uriFor(it) })
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        intent.type = mime
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(intent, null)
    }

    fun viewIntent(file: File, mime: String): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uriFor(file), mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    /** Menyalin berkas ke lokasi pilihan pengguna (Storage Access Framework). */
    suspend fun copyToUri(file: File, uri: Uri) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { it.copyTo(out) }
        }
    }

    /** Simpan JPG ke Galeri (Android 10+). Mengembalikan false bila tidak didukung/gagal. */
    suspend fun saveImageToGallery(file: File, displayName: String): Boolean =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext false
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "$displayName.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ScanKu")
                }
                val uri = context.contentResolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
                ) ?: return@runCatching false
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { it.copyTo(out) }
                }
                true
            }.getOrDefault(false)
        }

    private fun ZipOutputStream.put(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun xmlEscape(s: String) = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), "")
}
