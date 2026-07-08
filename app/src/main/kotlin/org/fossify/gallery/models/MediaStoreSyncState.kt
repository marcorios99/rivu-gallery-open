package org.fossify.gallery.models

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "media_store_sync_state",
    indices = [Index(value = ["volume_name"], unique = true)]
)
data class MediaStoreSyncState(
    @PrimaryKey(autoGenerate = true) var id: Long? = null,
    @ColumnInfo(name = "volume_name") var volumeName: String,
    @ColumnInfo(name = "version") var version: String,
    @ColumnInfo(name = "generation") var generation: Long,
    @ColumnInfo(name = "last_synced_at") var lastSyncedAt: Long
)
