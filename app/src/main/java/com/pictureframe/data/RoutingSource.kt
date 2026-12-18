package com.pictureframe.data

import com.pictureframe.data.auth.Accounts
import com.pictureframe.data.auth.Provider
import com.pictureframe.data.dropbox.MediaSource
import java.io.File

/** Sends every call to the cloud drive the user signed in to. */
class RoutingSource(
    private val accounts: Accounts,
    private val dropbox: MediaSource,
    private val oneDrive: MediaSource,
) : MediaSource {
    private val current: MediaSource
        get() = if (accounts.provider.value == Provider.ONEDRIVE) oneDrive else dropbox

    override val serviceName get() = current.serviceName
    override val linkTtlMs get() = current.linkTtlMs
    override suspend fun accountName() = current.accountName()
    override suspend fun listFolder(path: String) = current.listFolder(path)
    override suspend fun searchFolders(query: String, under: String) = current.searchFolders(query, under)
    override suspend fun listMedia(path: String, recursive: Boolean) = current.listMedia(path, recursive)
    override suspend fun changes(cursor: String) = current.changes(cursor)
    override suspend fun thumbnail(path: String, large: Boolean) = current.thumbnail(path, large)
    override suspend fun previewThumbnail(path: String) = current.previewThumbnail(path)
    override suspend fun download(path: String) = current.download(path)
    override suspend fun head(path: String, length: Long) = current.head(path, length)
    override suspend fun downloadTo(path: String, target: File) = current.downloadTo(path, target)
    override suspend fun temporaryLink(path: String) = current.temporaryLink(path)
}
