package com.scanku.app.ui

import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scanku.app.AppContainer
import com.scanku.app.data.AppSettings
import com.scanku.app.data.DocType
import com.scanku.app.data.DocumentListItem
import com.scanku.app.data.EditParams
import com.scanku.app.data.PageEntity
import com.scanku.app.data.Quad
import com.scanku.app.data.ScanFilter
import com.scanku.app.processing.BitmapUtils
import com.scanku.app.processing.DocumentDetector
import com.scanku.app.processing.IdCardComposer
import com.scanku.app.processing.ImageProcessor
import com.scanku.app.processing.PdfImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** Satu halaman yang sedang dipindai/diedit (belum tentu tersimpan di database). */
data class Draft(
    val id: Long,
    val path: String,
    val params: EditParams,
    /** Bila tidak null: draft ini adalah pengeditan ulang halaman yang sudah tersimpan. */
    val pageId: Long? = null
)

class ScanSession {
    val drafts = mutableStateListOf<Draft>()
    var docType by mutableStateOf(DocType.DOCUMENT)
    var targetDocId by mutableStateOf<Long?>(null)
    var batch by mutableStateOf(false)
    var nextId = 0L
}

sealed interface DocFilter {
    data object All : DocFilter
    data object Favorites : DocFilter
    data class InFolder(val id: Long) : DocFilter
    data class WithTag(val id: Long) : DocFilter
}

sealed interface Incoming {
    data class Images(val uris: List<Uri>) : Incoming
    data class Pdf(val uri: Uri) : Incoming
}

/** Jumlah foto yang dibutuhkan mode kartu (disusun dalam satu lembar); 0 = bukan mode kartu. */
fun DocType.cardShots(): Int = when (this) {
    DocType.ID_CARD, DocType.BUSINESS_CARD -> 2
    DocType.PASSPORT -> 1
    else -> 0
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(private val c: AppContainer) : ViewModel() {

    val repo get() = c.repository
    val container get() = c

    /** Status kunci aplikasi (hanya berlaku bila pengaturan Kunci Aplikasi aktif). */
    var unlocked by mutableStateOf(false)

    val settings: StateFlow<AppSettings?> = c.settingsStore.settings
        .map<AppSettings, AppSettings?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    suspend fun currentSettings(): AppSettings = c.settingsStore.settings.first()

    fun updateSettings(block: (AppSettings) -> AppSettings) {
        viewModelScope.launch { c.settingsStore.update(block) }
    }

    val busy = MutableStateFlow<String?>(null)
    val incoming = MutableStateFlow<Incoming?>(null)

    // ───────── Daftar dokumen ─────────
    val query = MutableStateFlow("")
    val filter = MutableStateFlow<DocFilter>(DocFilter.All)

    val docs: StateFlow<List<DocumentListItem>> = combine(query, filter) { q, f -> q to f }
        .flatMapLatest { (q, f) ->
            if (q.isNotBlank()) repo.search(q)
            else when (f) {
                DocFilter.All -> repo.observeAll()
                DocFilter.Favorites -> repo.observeFavorites()
                is DocFilter.InFolder -> repo.observeInFolder(f.id)
                is DocFilter.WithTag -> repo.observeByTag(f.id)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val folders = repo.observeFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tags = repo.observeTags()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val trashed = repo.observeTrashed()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun document(id: Long) = repo.observeDocument(id)
    fun pages(id: Long) = repo.observePages(id)
    fun tagsForDoc(id: Long) = repo.observeTagsForDoc(id)

    // ───────── Operasi dokumen ─────────
    fun rename(id: Long, title: String) {
        viewModelScope.launch { repo.renameDocument(id, title) }
    }

    fun setFavorite(id: Long, fav: Boolean) {
        viewModelScope.launch { repo.setFavorite(id, fav) }
    }

    fun setLocked(id: Long, locked: Boolean) {
        viewModelScope.launch { repo.setLocked(id, locked) }
    }

    fun trash(ids: Collection<Long>) {
        viewModelScope.launch { ids.forEach { repo.trash(it) } }
    }

    fun restore(id: Long) {
        viewModelScope.launch { repo.restore(id) }
    }

    fun deleteForever(id: Long) {
        viewModelScope.launch { repo.deleteForever(id) }
    }

    fun emptyTrash() {
        viewModelScope.launch { repo.emptyTrash() }
    }

    fun duplicate(id: Long) {
        viewModelScope.launch {
            busy.value = "Menggandakan…"
            repo.duplicateDocument(id)
            busy.value = null
        }
    }

    fun moveToFolder(ids: Collection<Long>, folderId: Long?) {
        viewModelScope.launch { ids.forEach { repo.moveToFolder(it, folderId) } }
    }

    fun createFolder(name: String, then: (Long) -> Unit = {}) {
        viewModelScope.launch { then(repo.createFolder(name)) }
    }

    fun renameFolder(id: Long, name: String) {
        viewModelScope.launch { repo.renameFolder(id, name) }
    }

    fun deleteFolder(id: Long) {
        viewModelScope.launch {
            repo.deleteFolder(id)
            if ((filter.value as? DocFilter.InFolder)?.id == id) filter.value = DocFilter.All
        }
    }

    fun createTagAndAssign(docId: Long, name: String) {
        viewModelScope.launch {
            val color = TAG_COLORS[(name.hashCode() and 0x7fffffff) % TAG_COLORS.size]
            val id = repo.createTag(name, color)
            repo.assignTag(docId, id)
        }
    }

    fun setTagAssigned(docId: Long, tagId: Long, assigned: Boolean) {
        viewModelScope.launch {
            if (assigned) repo.assignTag(docId, tagId) else repo.unassignTag(docId, tagId)
        }
    }

    fun deleteTag(tagId: Long) {
        viewModelScope.launch {
            repo.deleteTag(tagId)
            if ((filter.value as? DocFilter.WithTag)?.id == tagId) filter.value = DocFilter.All
        }
    }

    fun deletePage(pageId: Long) {
        viewModelScope.launch { repo.deletePage(pageId) }
    }

    fun deletePages(pageIds: List<Long>) {
        viewModelScope.launch { pageIds.forEach { repo.deletePage(it) } }
    }

    fun reorderPages(docId: Long, orderedIds: List<Long>) {
        viewModelScope.launch { repo.reorderPages(docId, orderedIds) }
    }

    fun splitPages(pageIds: List<Long>, title: String, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            busy.value = "Memisahkan halaman…"
            val id = repo.splitToNewDocument(pageIds, title)
            busy.value = null
            if (id > 0) onDone(id)
        }
    }

    fun mergeDocuments(ids: List<Long>, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            busy.value = "Menggabungkan dokumen…"
            val s = currentSettings()
            val first = repo.getDocument(ids.first())
            val newId = repo.createDocument(
                "Gabungan_" + repo.defaultTitle(s.docPrefix).substringAfter('_'),
                DocType.from(first?.type),
                first?.folderId
            )
            ids.forEach { repo.mergeInto(newId, it) }
            busy.value = null
            if (s.autoOcr) c.appScope.launch { c.ocrService.ensureDocument(newId) }
            onDone(newId)
        }
    }

    fun saveOverlay(pageId: Long, overlay: Bitmap?, onDone: () -> Unit) {
        viewModelScope.launch {
            busy.value = "Menyimpan anotasi…"
            repo.saveOverlay(pageId, overlay)
            overlay?.recycle()
            busy.value = null
            val doc = repo.getPage(pageId)?.documentId
            val s = currentSettings()
            if (doc != null && s.autoOcr) c.appScope.launch { c.ocrService.ensurePage(pageId, force = true) }
            onDone()
        }
    }

    // ───────── Sesi pemindaian ─────────
    private val sessionDir = File(c.context.cacheDir, "session").apply { mkdirs() }

    fun startSession(type: DocType = DocType.DOCUMENT, targetDocId: Long? = null) {
        clearSession()
        session.docType = type
        session.targetDocId = targetDocId
    }

    val session = ScanSession()

    fun clearSession() {
        session.drafts.forEach { if (it.pageId == null) File(it.path).delete() }
        session.drafts.clear()
        session.targetDocId = null
        session.docType = DocType.DOCUMENT
    }

    fun beginEditPage(page: PageEntity) {
        clearSession()
        session.drafts.add(
            Draft(session.nextId++, page.originalPath, page.editParams(), pageId = page.id)
        )
    }

    private fun presetFilter(type: DocType, default: ScanFilter): ScanFilter = when (type) {
        DocType.RECEIPT -> ScanFilter.RECEIPT
        DocType.WHITEBOARD -> ScanFilter.MAGIC
        else -> default
    }

    /** Menambahkan bitmap sebagai halaman draft: simpan ke cache, deteksi tepi otomatis. */
    private suspend fun addBitmapDraft(bmp: Bitmap) {
        val s = currentSettings()
        val file = File(sessionDir, "s_${System.nanoTime()}.jpg")
        withContext(Dispatchers.IO) {
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        }
        val quad = if (s.autoCrop && session.docType != DocType.BOOK) {
            withContext(Dispatchers.Default) { DocumentDetector.detect(bmp) }
        } else null
        val draft = Draft(
            id = session.nextId++,
            path = file.absolutePath,
            params = EditParams(
                filter = presetFilter(session.docType, s.defaultFilter),
                quad = quad ?: Quad.FULL
            )
        )
        withContext(Dispatchers.Main) { session.drafts.add(draft) }
    }

    /** Dipanggil setelah kamera menyimpan foto ke [file]. Foto dinormalisasi (EXIF) lalu ditambahkan. */
    fun addCapturedFile(file: File, onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.Default) {
                val bmp = BitmapUtils.decodeUri(c.context, Uri.fromFile(file), 3600)
                file.delete()
                if (bmp != null) {
                    addBitmapDraft(bmp)
                    bmp.recycle()
                }
            }
            onDone()
        }
    }

    fun addImages(uris: List<Uri>, onDone: () -> Unit) {
        viewModelScope.launch {
            busy.value = "Memuat gambar…"
            withContext(Dispatchers.Default) {
                uris.forEach { uri ->
                    BitmapUtils.decodeUri(c.context, uri, 3600)?.let {
                        addBitmapDraft(it)
                        it.recycle()
                    }
                }
            }
            busy.value = null
            onDone()
        }
    }

    fun updateDraft(index: Int, block: (EditParams) -> EditParams) {
        val d = session.drafts.getOrNull(index) ?: return
        session.drafts[index] = d.copy(params = block(d.params))
    }

    fun removeDraft(index: Int) {
        val d = session.drafts.getOrNull(index) ?: return
        if (d.pageId == null) File(d.path).delete()
        session.drafts.removeAt(index)
    }

    fun applyFilterToAll(filter: ScanFilter) {
        for (i in session.drafts.indices) {
            val d = session.drafts[i]
            session.drafts[i] = d.copy(params = d.params.copy(filter = filter))
        }
    }

    /** Simpan seluruh draft sebagai dokumen baru / halaman tambahan / hasil edit halaman. */
    fun finishSession(onDone: (docId: Long) -> Unit) {
        viewModelScope.launch {
            busy.value = "Menyimpan…"
            val docId = runCatching { withContext(Dispatchers.Default) { saveSession() } }
                .getOrElse { -1L }
            busy.value = null
            clearSession()
            if (docId > 0) onDone(docId)
        }
    }

    private suspend fun saveSession(): Long {
        val s = currentSettings()
        val drafts = session.drafts.toList()
        if (drafts.isEmpty()) return -1L

        val editPageId = drafts.singleOrNull()?.pageId
        if (editPageId != null) {
            repo.reprocessPage(editPageId, drafts[0].params)
            val docId = repo.getPage(editPageId)?.documentId ?: return -1L
            if (s.autoOcr) c.appScope.launch { c.ocrService.ensurePage(editPageId, force = true) }
            return docId
        }

        val type = session.docType
        val docId = session.targetDocId ?: repo.createDocument(repo.defaultTitle(s.docPrefix), type)

        if (type.cardShots() > 0) {
            val rendered = drafts.mapNotNull { d ->
                val src = BitmapUtils.decodeFile(d.path, 3600) ?: return@mapNotNull null
                val r = ImageProcessor.render(src, d.params)
                src.recycle()
                r
            }
            if (rendered.isNotEmpty()) {
                val composed = IdCardComposer.compose(rendered[0], rendered.getOrNull(1))
                repo.addPage(docId, composed, EditParams(filter = ScanFilter.ORIGINAL))
                composed.recycle()
            }
            rendered.forEach { it.recycle() }
        } else {
            drafts.forEach { d ->
                val src = BitmapUtils.decodeFile(d.path, 3600) ?: return@forEach
                repo.addPage(docId, src, d.params)
                src.recycle()
            }
        }
        if (s.autoOcr) c.appScope.launch { c.ocrService.ensureDocument(docId) }
        return docId
    }

    // ───────── Impor ─────────
    fun importPdf(uri: Uri, onDone: (Long) -> Unit) {
        viewModelScope.launch {
            val count = PdfImporter.pageCount(c.context, uri)
            if (count <= 0) {
                busy.value = null
                onDone(-1L)
                return@launch
            }
            busy.value = "Mengimpor PDF…"
            val s = currentSettings()
            val name = queryName(uri)?.removeSuffix(".pdf")?.removeSuffix(".PDF")
                ?: repo.defaultTitle(s.docPrefix)
            val docId = repo.createDocument(name)
            val ok = runCatching {
                PdfImporter.render(c.context, uri) { i, bmp ->
                    busy.value = "Mengimpor PDF… ${i + 1}/$count"
                    repo.addPage(docId, bmp, EditParams(filter = ScanFilter.ORIGINAL))
                    bmp.recycle()
                }
            }.isSuccess
            busy.value = null
            if (!ok) {
                repo.deleteForever(docId)
                onDone(-1L)
                return@launch
            }
            if (s.autoOcr) c.appScope.launch { c.ocrService.ensureDocument(docId) }
            onDone(docId)
        }
    }

    private fun queryName(uri: Uri): String? = runCatching {
        c.context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    // ───────── OCR gambar lepas (tanpa dokumen) ─────────
    var standaloneOcrPath: String? = null

    fun prepareStandaloneOcr(uri: Uri, onReady: () -> Unit) {
        viewModelScope.launch {
            busy.value = "Memuat gambar…"
            val ok = withContext(Dispatchers.IO) {
                val bmp = BitmapUtils.decodeUri(c.context, uri, 3200) ?: return@withContext false
                val f = File(sessionDir, "ocr_${System.nanoTime()}.jpg")
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                bmp.recycle()
                standaloneOcrPath = f.absolutePath
                true
            }
            busy.value = null
            if (ok) onReady()
        }
    }

    companion object {
        val TAG_COLORS = listOf(
            0xFF1A73E8.toInt(), 0xFF0B8043.toInt(), 0xFFE37400.toInt(),
            0xFFD93025.toInt(), 0xFF9334E6.toInt(), 0xFF007B83.toInt()
        )
    }
}
