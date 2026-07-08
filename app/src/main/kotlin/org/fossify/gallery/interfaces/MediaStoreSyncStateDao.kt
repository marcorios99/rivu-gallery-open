package org.fossify.gallery.interfaces

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import org.fossify.gallery.models.MediaStoreSyncState

@Dao
interface MediaStoreSyncStateDao {
    @Query("SELECT * FROM media_store_sync_state WHERE volume_name = :volumeName LIMIT 1")
    fun getState(volumeName: String): MediaStoreSyncState?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(state: MediaStoreSyncState)
}
