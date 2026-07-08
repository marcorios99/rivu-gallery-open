package org.fossify.gallery.interfaces

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import org.fossify.gallery.models.Medium

@Dao
interface MediumDao {
    @Query("SELECT * FROM media WHERE deleted_ts = 0 AND parent_path = :path COLLATE NOCASE")
    fun getMediaFromPath(path: String): List<Medium>

    @Query("SELECT * FROM media WHERE deleted_ts = 0 AND parent_path = :path COLLATE NOCASE")
    fun getMediaFromPathFlow(path: String): Flow<List<Medium>>

    @Query("SELECT * FROM media WHERE deleted_ts = 0 AND is_favorite = 1")
    fun getFavorites(): List<Medium>

    @Query("SELECT * FROM media WHERE deleted_ts = 0 AND is_favorite = 1")
    fun getFavoritesFlow(): Flow<List<Medium>>

    @Query("SELECT * FROM media WHERE deleted_ts = 0")
    fun getAllMediaFlow(): Flow<List<Medium>>

    @Query("SELECT * FROM media WHERE deleted_ts = 0 AND type = :type")
    fun getMediaByTypeFlow(type: Int): Flow<List<Medium>>

    @Query("SELECT COUNT(filename) FROM media WHERE deleted_ts = 0 AND is_favorite = 1")
    fun getFavoritesCount(): Long

    @Query("SELECT * FROM media WHERE deleted_ts != 0")
    fun getDeletedMedia(): List<Medium>

    @Query("SELECT * FROM media WHERE deleted_ts != 0")
    fun getDeletedMediaFlow(): Flow<List<Medium>>

    @Query("SELECT COUNT(filename) FROM media WHERE deleted_ts != 0")
    fun getDeletedMediaCount(): Long

    @Query("SELECT * FROM media WHERE deleted_ts < :timestmap AND deleted_ts != 0")
    fun getOldRecycleBinItems(timestmap: Long): List<Medium>

    @Query("SELECT * FROM media WHERE media_store_volume = :volumeName")
    fun getMediaFromVolume(volumeName: String): List<Medium>

    @Query("SELECT * FROM media WHERE media_store_volume = :volumeName AND media_store_id = :mediaStoreId LIMIT 1")
    fun getMediaFromStoreId(volumeName: String, mediaStoreId: Long): Medium?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(medium: Medium)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAll(media: List<Medium>)

    @Delete
    fun deleteMedia(vararg medium: Medium)

    @Query("DELETE FROM media WHERE full_path = :path COLLATE NOCASE")
    fun deleteMediumPath(path: String)

    @Query("DELETE FROM media WHERE full_path IN (:paths)")
    fun deleteMediumPaths(paths: List<String>)

    @Query("UPDATE OR REPLACE media SET filename = :newFilename, full_path = :newFullPath, parent_path = :newParentPath WHERE full_path = :oldPath COLLATE NOCASE")
    fun updateMedium(oldPath: String, newParentPath: String, newFilename: String, newFullPath: String)

    @Query("UPDATE OR REPLACE media SET full_path = :newPath, deleted_ts = :deletedTS WHERE full_path = :oldPath COLLATE NOCASE")
    fun updateDeleted(newPath: String, deletedTS: Long, oldPath: String)

    @Query("UPDATE media SET date_taken = :dateTaken WHERE full_path = :path COLLATE NOCASE")
    fun updateFavoriteDateTaken(path: String, dateTaken: Long)

    @Query("UPDATE media SET is_favorite = :isFavorite WHERE full_path = :path COLLATE NOCASE")
    fun updateFavorite(path: String, isFavorite: Boolean)

    @Query("UPDATE media SET is_favorite = 0")
    fun clearFavorites()

    @Query("DELETE FROM media WHERE deleted_ts != 0")
    fun clearRecycleBin()
}
