package com.scanku.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.scanku.app.processing.BitmapUtils
import com.scanku.app.processing.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScanRepository(
    private val db: AppDatabase,
    private val files: FileStore
) {
    private val docs = db.documentDao()
    private val pages = db.pageDao()
    private val folders = db.folderDao()
    private val tags = db.tagDao()

    // ───────── Observasi ─────────
    fun observeAll(): Flow<List<DocumentListItem>> = docs.observeAll()
    fun observeInFolder(id: Long) = docs.observeInFolder(id)
    fun observeFavorites() = docs.observeFavorites()
    fun observeByTag(id: Long) = docs.observeByTag(id)
    fun observeTrashed() = docs.observeTrashed()
    fun search(q: String) = docs.search(q.trim())
    fun observeDocument(id: Long) = docs.observe(id)
    fun observePages(docId: Long) = pages.observeByDoc(docId)
    fun observeFolders() = folders.observeAll()
    fun observeTags() = tags.observeAll()
    fun observeTagsForDoc(docId: Long) = tags.observeForDoc(docId)

    suspend fun getDocument(id: Long) = docs.get(id)
    suspend fun getPages(docId: Long) = pages.getByDoc(docId)
    suspend fun getPage(id: Long) = pages.get(id)

    // ───────── Dokumen ─────────
    fun defaultTitle(prefix: String): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
        return "${prefix}_$stamp"
    }

    suspend fun createDocument(
        title: String,
        type: DocType = DocType.DOCUMENT,
        folderId: Long? = null
    ): Long = docs.insert(DocumentEntity(title = title, type = type.name, folderId = folderId))

    suspend fun renameDocument(id: Long, title: String) =
        docs.rename(id, title.trim().ifBlank { "Tanpa judul" }, System.currentTimeMillis())

    suspend fun setFavorite(id: Long, fav: Boolean) = docs.setFavorite(id, fav)
    suspend fun setLocked(id: Long, locked: Boolean) = docs.setLocked(id, locked)
    suspend fun moveToFolder(id: Long, folderId: Long?) = docs.moveToFolder(id, folderId)

    suspend fun trash(id: Long) = docs.setTrashed(id, true, System.currentTimeMillis())
    suspend fun restore(id: Long) = docs.setTrashed(id, false, null)

    suspend fun deleteForever(id: Long) = withContext(Dispatchers.IO) {
        docs.delete(id)
        files.deleteDocFiles(id)
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        docs.trashedIds().forEach { deleteForever(it) }
    }

    /** Hapus otomatis dokumen yang sudah >[days] hari di tempat sampah. */
    suspend fun purgeExpiredTrash(days: Int = 30) = withContext(Dispatchers.IO) {
        val before = System.currentTimeMillis() - days * 24L * 3600_000L
        docs.expiredTrashIds(before).forEach { deleteForever(it) }
    }

    suspend fun duplicateDocument(id: Long): Long = withContext(Dispatchers.IO) {
        val src = docs.get(id) ?: return@withContext -1L
        val newId = createDocument("${src.title} (salinan)", DocType.from(src.type), src.folderId)
        copyPages(pages.getByDoc(id).map { it.id }, newId)
        newId
    }

    // ───────── Halaman ─────────
    suspend fun addPage(docId: Long, original: Bitmap, params: EditParams): Long =
        withContext(Dispatchers.IO) {
            val origFile = files.saveJpeg(files.newFile(docId, "orig"), original, 95)
            val base = ImageProcessor.render(original, params)
            val baseFile = files.saveJpeg(files.newFile(docId, "base"), base, 92)
            val thumb = ImageProcessor.thumbnail(base)
            val thumbFile = files.saveJpeg(files.newFile(docId, "thumb"), thumb, 80)
            if (thumb !== base) thumb.recycle()
            base.recycle()

            val order = (pages.maxOrder(docId) ?: -1) + 1
            val id = pages.insert(
                PageEntity(
                    documentId = docId,
                    orderIndex = order,
                    originalPath = origFile.absolutePath,
                    basePath = baseFile.absolutePath,
                    finalPath = baseFile.absolutePath,
                    thumbPath = thumbFile.absolutePath,
                    filter = params.filter.name,
                    rotation = params.rotation,
                    brightness = params.brightness,
                    contrast = params.contrast,
                    cropJson = params.quad.takeUnless { it.isFull() }?.serialize()
                )
            )
            docs.touch(docId, System.currentTimeMillis())
            id
        }

    /**
     * Render ulang halaman dari foto asli dengan parameter baru (non-destruktif).
     * Anotasi dipertahankan hanya bila ukuran hasil tidak berubah.
     */
    suspend fun reprocessPage(pageId: Long, params: EditParams) = withContext(Dispatchers.IO) {
        val page = pages.get(pageId) ?: return@withContext
        val original = BitmapUtils.decodeFile(page.originalPath) ?: return@withContext
        val base = ImageProcessor.render(original, params)
        original.recycle()

        val oldPaths = setOf(page.basePath, page.finalPath, page.thumbPath)
        val newBase = files.saveJpeg(files.newFile(page.documentId, "base"), base, 92)

        var overlayPath = page.overlayPath
        var finalPath = newBase.absolutePath
        if (overlayPath != null) {
            val overlay = BitmapUtils.decodeFile(overlayPath)
            if (overlay != null && overlay.width == base.width && overlay.height == base.height) {
                val composed = ImageProcessor.compose(base, overlay)
                finalPath = files.saveJpeg(files.newFile(page.documentId, "final"), composed, 92).absolutePath
                composed.recycle()
            } else {
                files.deleteQuietly(overlayPath)
                overlayPath = null
            }
            overlay?.recycle()
        }

        val thumb = ImageProcessor.thumbnail(base)
        val thumbFile = files.saveJpeg(files.newFile(page.documentId, "thumb"), thumb, 80)
        if (thumb !== base) thumb.recycle()
        base.recycle()

        oldPaths.forEach { files.deleteQuietly(it) }
        pages.update(
            page.copy(
                basePath = newBase.absolutePath,
                finalPath = finalPath,
                thumbPath = thumbFile.absolutePath,
                overlayPath = overlayPath,
                filter = params.filter.name,
                rotation = params.rotation,
                brightness = params.brightness,
                contrast = params.contrast,
                cropJson = params.quad.takeUnless { it.isFull() }?.serialize(),
                ocrDone = false,
                ocrText = ""
            )
        )
        docs.touch(page.documentId, System.currentTimeMillis())
    }

    /** Simpan lapisan anotasi (PNG transparan seukuran base). `null` menghapus semua anotasi. */
    suspend fun saveOverlay(pageId: Long, overlay: Bitmap?) = withContext(Dispatchers.IO) {
        val page = pages.get(pageId) ?: return@withContext
        val base = BitmapUtils.decodeFile(page.basePath) ?: return@withContext

        val oldFinal = page.finalPath.takeIf { it != page.basePath }
        files.deleteQuietly(oldFinal)
        files.deleteQuietly(page.overlayPath)

        val updated = if (overlay == null) {
            page.copy(overlayPath = null, finalPath = page.basePath)
        } else {
            val ovFile = files.savePng(files.newFile(page.documentId, "overlay", "png"), overlay)
            val composed = ImageProcessor.compose(base, overlay)
            val finalFile = files.saveJpeg(files.newFile(page.documentId, "final"), composed, 92)
            composed.recycle()
            page.copy(overlayPath = ovFile.absolutePath, finalPath = finalFile.absolutePath)
        }

        val thumbSrc = BitmapUtils.decodeFile(updated.finalPath, 800)
        if (thumbSrc != null) {
            val thumb = ImageProcessor.thumbnail(thumbSrc)
            val thumbFile = files.saveJpeg(files.newFile(page.documentId, "thumb"), thumb, 80)
            files.deleteQuietly(updated.thumbPath)
            pages.update(updated.copy(thumbPath = thumbFile.absolutePath, ocrDone = false))
            if (thumb !== thumbSrc) thumb.recycle()
            thumbSrc.recycle()
        } else {
            pages.update(updated)
        }
        base.recycle()
        docs.touch(page.documentId, System.currentTimeMillis())
    }

    suspend fun deletePage(pageId: Long) = withContext(Dispatchers.IO) {
        val page = pages.get(pageId) ?: return@withContext
        setOf(page.originalPath, page.basePath, page.finalPath, page.thumbPath, page.overlayPath)
            .forEach { files.deleteQuietly(it) }
        pages.delete(pageId)
        pages.getByDoc(page.documentId).forEachIndexed { i, p -> pages.setOrder(p.id, i) }
        docs.touch(page.documentId, System.currentTimeMillis())
    }

    suspend fun reorderPages(docId: Long, orderedIds: List<Long>) {
        orderedIds.forEachIndexed { i, id -> pages.setOrder(id, i) }
        docs.touch(docId, System.currentTimeMillis())
    }

    suspend fun setOcr(pageId: Long, text: String) = pages.setOcr(pageId, text)

    /** Menyalin halaman ke dokumen lain (dipakai untuk gabung, pisah, dan duplikat). */
    suspend fun copyPages(pageIds: List<Long>, targetDocId: Long): Int =
        withContext(Dispatchers.IO) {
            var order = (pages.maxOrder(targetDocId) ?: -1) + 1
            val byId = pages.getMany(pageIds).associateBy { it.id }
            var count = 0
            for (id in pageIds) {
                val p = byId[id] ?: continue
                val base = files.copyInto(targetDocId, p.basePath, "base") ?: continue
                val final = if (p.finalPath == p.basePath) base
                else files.copyInto(targetDocId, p.finalPath, "final") ?: base
                pages.insert(
                    p.copy(
                        id = 0,
                        documentId = targetDocId,
                        orderIndex = order++,
                        originalPath = files.copyInto(targetDocId, p.originalPath, "orig") ?: base,
                        basePath = base,
                        finalPath = final,
                        thumbPath = files.copyInto(targetDocId, p.thumbPath, "thumb") ?: base,
                        overlayPath = files.copyInto(targetDocId, p.overlayPath, "overlay")
                    )
                )
                count++
            }
            docs.touch(targetDocId, System.currentTimeMillis())
            count
        }

    /** Gabungkan semua halaman [sourceId] ke akhir [targetId]. Dokumen sumber tidak dihapus. */
    suspend fun mergeInto(targetId: Long, sourceId: Long): Int =
        copyPages(pages.getByDoc(sourceId).map { it.id }, targetId)

    /** Pisahkan halaman terpilih menjadi dokumen baru. */
    suspend fun splitToNewDocument(pageIds: List<Long>, title: String): Long {
        val first = pages.getMany(pageIds).firstOrNull() ?: return -1L
        val src = docs.get(first.documentId)
        val newId = createDocument(title, DocType.from(src?.type), src?.folderId)
        copyPages(pageIds, newId)
        return newId
    }

    // ───────── Folder ─────────
    suspend fun createFolder(name: String): Long = folders.insert(FolderEntity(name = name.trim()))
    suspend fun renameFolder(id: Long, name: String) = folders.rename(id, name.trim())
    suspend fun deleteFolder(id: Long) {
        folders.detachDocuments(id)
        folders.delete(id)
    }

    // ───────── Tag ─────────
    suspend fun createTag(name: String, color: Int): Long {
        val clean = name.trim()
        val existing = tags.findByName(clean)
        if (existing != null) return existing.id
        return tags.insert(TagEntity(name = clean, color = color))
    }

    suspend fun assignTag(docId: Long, tagId: Long) = tags.assign(DocTagCrossRef(docId, tagId))
    suspend fun unassignTag(docId: Long, tagId: Long) = tags.unassign(docId, tagId)
    suspend fun deleteTag(id: Long) = tags.delete(id)

    /** Ukuran piksel gambar akhir tanpa memuat seluruh bitmap. */
    fun imageSize(path: String): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        return o.outWidth to o.outHeight
    }
}
