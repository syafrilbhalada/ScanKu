package com.scanku.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "documents", indices = [Index("folderId")])
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val folderId: Long? = null,
    val type: String = DocType.DOCUMENT.name,
    val isFavorite: Boolean = false,
    val isLocked: Boolean = false,
    val isTrashed: Boolean = false,
    val trashedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("documentId")]
)
data class PageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val orderIndex: Int,
    /** Foto asli (tanpa pengeditan). */
    val originalPath: String,
    /** Hasil crop + filter, tanpa anotasi. */
    val basePath: String,
    /** Gambar akhir (base + anotasi). Sama dengan basePath bila tidak ada anotasi. */
    val finalPath: String,
    val thumbPath: String,
    /** Lapisan anotasi PNG transparan (tanda tangan, teks, coretan, watermark). */
    val overlayPath: String? = null,
    val filter: String = ScanFilter.AUTO.name,
    val rotation: Int = 0,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val cropJson: String? = null,
    val ocrText: String = "",
    val ocrDone: Boolean = false
) {
    fun editParams() = EditParams(
        filter = ScanFilter.from(filter),
        rotation = rotation,
        brightness = brightness,
        contrast = contrast,
        quad = Quad.parse(cropJson) ?: Quad.FULL
    )
}

@Entity(tableName = "tags", indices = [Index(value = ["name"], unique = true)])
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: Int = 0xFF1A73E8.toInt()
)

@Entity(
    tableName = "doc_tags",
    primaryKeys = ["documentId", "tagId"],
    indices = [Index("tagId")]
)
data class DocTagCrossRef(
    val documentId: Long,
    val tagId: Long
)

/** Baris ringkas untuk daftar dokumen di beranda. */
data class DocumentListItem(
    val id: Long,
    val title: String,
    val folderId: Long?,
    val type: String,
    val isFavorite: Boolean,
    val isLocked: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val pageCount: Int,
    val coverThumb: String?
)
