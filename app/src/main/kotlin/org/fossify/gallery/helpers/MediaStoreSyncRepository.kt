package org.fossify.gallery.helpers

import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import android.provider.BaseColumns
import android.provider.MediaStore
import android.provider.MediaStore.Files
import android.provider.MediaStore.Images
import org.fossify.commons.extensions.getIntValue
import org.fossify.commons.extensions.getLongValue
import org.fossify.commons.extensions.getParentPath
import org.fossify.commons.extensions.getStringValue
import org.fossify.commons.extensions.isGif
import org.fossify.commons.extensions.isImageFast
import org.fossify.commons.extensions.isRawFast
import org.fossify.commons.extensions.isRPlus
import org.fossify.commons.extensions.isSvg
import org.fossify.commons.extensions.isVideoFast
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.favoritesDB
import org.fossify.gallery.extensions.mediaDB
import org.fossify.gallery.extensions.mediaStoreSyncStateDB
import org.fossify.gallery.extensions.refreshDirectoriesFromCache
import org.fossify.gallery.models.MediaStoreSyncState
import org.fossify.gallery.models.Medium

class MediaStoreSyncRepository(private val context: Context) {
    data class SyncResult(
        val success: Boolean,
        val changedParentPaths: Set<String> = emptySet(),
        val usedFullImport: Boolean = false
    )

    fun syncIncrementally(): SyncResult {
        if (!isRPlus()) {
            return SyncResult(success = false)
        }

        return try {
            val changedParentPaths = linkedSetOf<String>()
            var usedFullImport = false
            MediaStore.getExternalVolumeNames(context).forEach { volumeName ->
                val result = syncVolume(volumeName)
                changedParentPaths.addAll(result.changedParentPaths)
                usedFullImport = usedFullImport || result.usedFullImport
            }

            if (changedParentPaths.isNotEmpty()) {
                context.refreshDirectoriesFromCache(changedParentPaths)
            }

            SyncResult(success = true, changedParentPaths = changedParentPaths, usedFullImport = usedFullImport)
        } catch (e: Exception) {
            SyncResult(success = false)
        }
    }

    private fun syncVolume(volumeName: String): SyncResult {
        val version = MediaStore.getVersion(context, volumeName)
        val generation = MediaStore.getGeneration(context, volumeName)
        val currentState = context.mediaStoreSyncStateDB.getState(volumeName)
        val shouldDoFullImport = currentState == null || currentState.version != version

        val result = if (shouldDoFullImport) {
            importFullVolume(volumeName)
        } else if (generation > currentState.generation) {
            importVolumeDelta(volumeName, currentState.generation)
        } else {
            SyncResult(success = true)
        }

        if (result.success) {
            context.mediaStoreSyncStateDB.insert(
                MediaStoreSyncState(
                    volumeName = volumeName,
                    version = version,
                    generation = generation,
                    lastSyncedAt = System.currentTimeMillis()
                )
            )
        }

        return result.copy(usedFullImport = shouldDoFullImport || result.usedFullImport)
    }

    private fun importFullVolume(volumeName: String): SyncResult {
        val favorites = context.favoritesDB.getValidFavoritePaths().toHashSet()
        val existingMedia = context.mediaDB.getMediaFromVolume(volumeName).associateBy { it.mediaStoreId }.toMutableMap()
        val changedParentPaths = linkedSetOf<String>()
        val importedMedia = arrayListOf<Medium>()

        queryMediaStore(volumeName, null) { medium ->
            importedMedia.add(medium.copy(isFavorite = favorites.contains(medium.path)))
            val existing = existingMedia.remove(medium.mediaStoreId)
            if (existing != null && existing.parentPath != medium.parentPath) {
                changedParentPaths.add(existing.parentPath)
            }
            changedParentPaths.add(medium.parentPath)
        }

        if (importedMedia.isNotEmpty()) {
            context.mediaDB.insertAll(importedMedia)
        }

        val stalePaths = existingMedia.values.map { it.path }
        if (stalePaths.isNotEmpty()) {
            existingMedia.values.mapTo(changedParentPaths) { it.parentPath }
            context.mediaDB.deleteMediumPaths(stalePaths)
        }

        return SyncResult(success = true, changedParentPaths = changedParentPaths, usedFullImport = true)
    }

    private fun importVolumeDelta(volumeName: String, lastGeneration: Long): SyncResult {
        val favorites = context.favoritesDB.getValidFavoritePaths().toHashSet()
        val changedParentPaths = linkedSetOf<String>()
        val importedMedia = arrayListOf<Medium>()

        queryMediaStore(volumeName, lastGeneration) { medium ->
            val existing = context.mediaDB.getMediaFromStoreId(volumeName, medium.mediaStoreId)
            if (existing != null && existing.parentPath != medium.parentPath) {
                changedParentPaths.add(existing.parentPath)
            }

            importedMedia.add(medium.copy(isFavorite = favorites.contains(medium.path)))
            changedParentPaths.add(medium.parentPath)
        }

        if (importedMedia.isEmpty()) {
            // MediaStore generations do not expose pure deletions reliably, fall back to the legacy rebuild path.
            return SyncResult(success = false)
        }

        context.mediaDB.insertAll(importedMedia)
        changedParentPaths.forEach { parentPath ->
            reconcileFolderAgainstMediaStore(volumeName, parentPath)
        }

        return SyncResult(success = true, changedParentPaths = changedParentPaths)
    }

    private fun queryMediaStore(
        volumeName: String,
        lastGeneration: Long?,
        onMedium: (Medium) -> Unit
    ) {
        val projection = arrayOf(
            BaseColumns._ID,
            Images.Media.DISPLAY_NAME,
            Images.Media.DATA,
            Images.Media.DATE_MODIFIED,
            Images.Media.DATE_TAKEN,
            Images.Media.SIZE,
            MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.GENERATION_ADDED,
            MediaStore.MediaColumns.GENERATION_MODIFIED
        )
        val uri = Files.getContentUri(volumeName)

        val queryArgs = Bundle().apply {
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(BaseColumns._ID))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_ASCENDING)
            if (lastGeneration != null) {
                putString(
                    ContentResolver.QUERY_ARG_SQL_SELECTION,
                    "(${MediaStore.MediaColumns.GENERATION_ADDED} > ? OR ${MediaStore.MediaColumns.GENERATION_MODIFIED} > ?)"
                )
                putStringArray(
                    ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                    arrayOf(lastGeneration.toString(), lastGeneration.toString())
                )
            }
        }

        context.contentResolver.query(uri, projection, queryArgs, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val medium = cursorToMedium(cursor, volumeName) ?: continue
                onMedium(medium)
            }
        }
    }

    private fun cursorToMedium(cursor: android.database.Cursor, volumeName: String): Medium? {
        val path = cursor.getStringValue(Images.Media.DATA) ?: return null
        val filename = cursor.getStringValue(Images.Media.DISPLAY_NAME) ?: return null
        val size = cursor.getLongValue(Images.Media.SIZE)
        if (size <= 0L) {
            return null
        }

        val type = when {
            path.isImageFast() -> TYPE_IMAGES
            path.isVideoFast() -> TYPE_VIDEOS
            path.isGif() -> TYPE_GIFS
            path.isRawFast() -> TYPE_RAWS
            path.isSvg() -> TYPE_SVGS
            else -> return null
        }

        if (!context.config.shouldShowHidden && filename.startsWith('.')) {
            return null
        }

        val lastModified = cursor.getLongValue(Images.Media.DATE_MODIFIED) * 1000
        val dateTaken = cursor.getLongValue(Images.Media.DATE_TAKEN).takeIf { it > 0L } ?: lastModified
        val videoDuration = if (type == TYPE_VIDEOS) {
            cursor.getIntValue(MediaStore.MediaColumns.DURATION) / 1000
        } else {
            0
        }

        return Medium(
            id = null,
            name = filename,
            path = path,
            parentPath = path.getParentPath(),
            modified = lastModified,
            taken = dateTaken,
            size = size,
            type = type,
            videoDuration = videoDuration,
            isFavorite = false,
            deletedTS = 0L,
            mediaStoreVolume = volumeName,
            mediaStoreId = cursor.getLongValue(BaseColumns._ID)
        )
    }

    private fun reconcileFolderAgainstMediaStore(volumeName: String, parentPath: String) {
        if (parentPath.isBlank()) {
            return
        }

        val currentPaths = hashSetOf<String>()
        val projection = arrayOf(Images.Media.DATA)
        val uri = Files.getContentUri(volumeName)
        val selection = "${Images.Media.DATA} LIKE ? AND ${Images.Media.DATA} NOT LIKE ?"
        val selectionArgs = arrayOf("$parentPath/%", "$parentPath/%/%")
        context.contentResolver.query(uri, projection, selection, selectionArgs, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                cursor.getStringValue(Images.Media.DATA)?.let(currentPaths::add)
            }
        }

        val stalePaths = context.mediaDB.getMediaFromPath(parentPath)
            .filter { it.deletedTS == 0L && it.mediaStoreId != 0L && !currentPaths.contains(it.path) }
            .map { it.path }

        if (stalePaths.isNotEmpty()) {
            context.mediaDB.deleteMediumPaths(stalePaths)
        }
    }
}
