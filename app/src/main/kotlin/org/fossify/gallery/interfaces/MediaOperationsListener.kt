package org.fossify.gallery.interfaces

import org.fossify.commons.models.FileDirItem
import org.fossify.gallery.models.ThumbnailItem

interface MediaOperationsListener {
    fun refreshItems()

    fun tryDeleteFiles(fileDirItems: ArrayList<FileDirItem>, skipRecycleBin: Boolean)

    fun localFileOperationStarted(type: String, oldPaths: List<String>, newPaths: List<String> = emptyList()) {}

    fun localFileOperationFailed(type: String) {}

    fun localCopyMoveFinished(oldPaths: List<String>, newPaths: List<String>, isCopyOperation: Boolean) {}

    fun selectedPaths(paths: ArrayList<String>)

    fun updateMediaGridDecoration(media: ArrayList<ThumbnailItem>)
}
