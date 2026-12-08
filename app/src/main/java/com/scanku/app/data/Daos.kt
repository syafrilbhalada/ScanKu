package com.scanku.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

private const val LIST_SELECT = """
    SELECT d.id, d.title, d.folderId, d.type, d.isFavorite, d.isLocked, d.createdAt, d.updatedAt,
      (SELECT COUNT(*) FROM pages p WHERE p.documentId = d.id) AS pageCount,
      (SELECT p.thumbPath FROM pages p WHERE p.documentId = d.id ORDER BY p.orderIndex LIMIT 1) AS coverThumb
    FROM documents d
"""

@Dao
interface DocumentDao {
    @Query("$LIST_SELECT WHERE d.isTrashed = 0 ORDER BY d.updatedAt DESC")
    fun observeAll(): Flow<List<DocumentListItem>>

    @Query("$LIST_SELECT WHERE d.isTrashed = 0 AND d.folderId = :folderId ORDER BY d.updatedAt DESC")
    fun observeInFolder(folderId: Long): Flow<List<DocumentListItem>>

    @Query("$LIST_SELECT WHERE d.isTrashed = 0 AND d.isFavorite = 1 ORDER BY d.updatedAt DESC")
    fun observeFavorites(): Flow<List<DocumentListItem>>

    @Query(
        "$LIST_SELECT WHERE d.isTrashed = 0 AND d.id IN " +
            "(SELECT documentId FROM doc_tags WHERE tagId = :tagId) ORDER BY d.updatedAt DESC"
    )
    fun observeByTag(tagId: Long): Flow<List<DocumentListItem>>

    @Query("$LIST_SELECT WHERE d.isTrashed = 1 ORDER BY d.trashedAt DESC")
    fun observeTrashed(): Flow<List<DocumentListItem>>

    @Query(
        "$LIST_SELECT WHERE d.isTrashed = 0 AND (d.title LIKE '%' || :q || '%' OR EXISTS " +
            "(SELECT 1 FROM pages p WHERE p.documentId = d.id AND p.ocrText LIKE '%' || :q || '%')) " +
            "ORDER BY d.updatedAt DESC"
    )
    fun search(q: String): Flow<List<DocumentListItem>>

    @Query("SELECT * FROM documents WHERE id = :id")
    fun observe(id: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun get(id: Long): DocumentEntity?

    @Query("SELECT id FROM documents WHERE isTrashed = 1 AND trashedAt < :before")
    suspend fun expiredTrashIds(before: Long): List<Long>

    @Query("SELECT id FROM documents WHERE isTrashed = 1")
    suspend fun trashedIds(): List<Long>

    @Insert
    suspend fun insert(doc: DocumentEntity): Long

    @Update
    suspend fun update(doc: DocumentEntity)

    @Query("UPDATE documents SET updatedAt = :t WHERE id = :id")
    suspend fun touch(id: Long, t: Long)

    @Query("UPDATE documents SET title = :title, updatedAt = :t WHERE id = :id")
    suspend fun rename(id: Long, title: String, t: Long)

    @Query("UPDATE documents SET isFavorite = :fav WHERE id = :id")
    suspend fun setFavorite(id: Long, fav: Boolean)

    @Query("UPDATE documents SET isLocked = :locked WHERE id = :id")
    suspend fun setLocked(id: Long, locked: Boolean)

    @Query("UPDATE documents SET folderId = :folderId WHERE id = :id")
    suspend fun moveToFolder(id: Long, folderId: Long?)

    @Query("UPDATE documents SET isTrashed = :trashed, trashedAt = :at WHERE id = :id")
    suspend fun setTrashed(id: Long, trashed: Boolean, at: Long?)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface PageDao {
    @Query("SELECT * FROM pages WHERE documentId = :docId ORDER BY orderIndex")
    fun observeByDoc(docId: Long): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE documentId = :docId ORDER BY orderIndex")
    suspend fun getByDoc(docId: Long): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun get(id: Long): PageEntity?

    @Query("SELECT * FROM pages WHERE id IN (:ids)")
    suspend fun getMany(ids: List<Long>): List<PageEntity>

    @Query("SELECT MAX(orderIndex) FROM pages WHERE documentId = :docId")
    suspend fun maxOrder(docId: Long): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(page: PageEntity): Long

    @Update
    suspend fun update(page: PageEntity)

    @Query("UPDATE pages SET orderIndex = :index WHERE id = :id")
    suspend fun setOrder(id: Long, index: Int)

    @Query("UPDATE pages SET ocrText = :text, ocrDone = 1 WHERE id = :id")
    suspend fun setOcr(id: Long, text: String)

    @Query("DELETE FROM pages WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<FolderEntity>>

    @Insert
    suspend fun insert(folder: FolderEntity): Long

    @Query("UPDATE folders SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("UPDATE documents SET folderId = NULL WHERE folderId = :id")
    suspend fun detachDocuments(id: Long)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tags ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<TagEntity>>

    @Query(
        "SELECT t.* FROM tags t INNER JOIN doc_tags dt ON dt.tagId = t.id " +
            "WHERE dt.documentId = :docId ORDER BY t.name COLLATE NOCASE"
    )
    fun observeForDoc(docId: Long): Flow<List<TagEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tag: TagEntity): Long

    @Query("SELECT * FROM tags WHERE name = :name LIMIT 1")
    suspend fun findByName(name: String): TagEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun assign(ref: DocTagCrossRef)

    @Query("DELETE FROM doc_tags WHERE documentId = :docId AND tagId = :tagId")
    suspend fun unassign(docId: Long, tagId: Long)

    @Query("DELETE FROM tags WHERE id = :id")
    suspend fun delete(id: Long)
}
