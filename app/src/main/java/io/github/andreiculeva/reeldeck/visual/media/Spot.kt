package io.github.andreiculeva.reeldeck.visual.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import android.util.Log

/**
 * Where finished videos go: the folder picked under "Save to", or Download/Reeldeck. A video in the
 * making has to be there from the start, because it is written in place and can be gigabytes long.
 */
internal object Spot {
    const val FOLDER = "Reeldeck"
    private const val UNFINISHED = ".part"

    private fun mine(u: Uri) = u.authority == MediaStore.AUTHORITY

    /** An empty file nobody else sees as a video yet. */
    fun create(c: Context, name: String): Uri {
        val tree = c.getSharedPreferences("studio", Context.MODE_PRIVATE).getString("destUri", "").orEmpty()
        if (tree.isNotEmpty()) runCatching { inFolder(c, Uri.parse(tree), name) }.onFailure { Log.w("Reeldeck", "The chosen folder does not take videos in the making, using the usual one", it) }.getOrNull()?.let { return it }
        return c.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }) ?: error("The phone did not accept a new video")
    }

    private fun inFolder(c: Context, tree: Uri, name: String): Uri {
        val r = c.contentResolver
        val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val u = DocumentsContract.createDocument(r, folder, "application/octet-stream", name + UNFINISHED) ?: error("no document")
        try {
            // It has to be a real file on the phone or a card that can be written at any place, not something in a cloud
            r.openFileDescriptor(u, "rw")!!.use { Os.lseek(it.fileDescriptor, 0, OsConstants.SEEK_SET) }
            val can = r.query(u, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)?.use { if (it.moveToFirst()) it.getInt(0) else 0 } ?: 0
            check(can and DocumentsContract.Document.FLAG_SUPPORTS_RENAME != 0) { "no renaming" }
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(r, u) }
            throw e
        }
        return u
    }

    /** Gives the finished video its name and shows it to everybody. */
    fun publish(c: Context, u: Uri, name: String): Uri {
        if (mine(u)) {
            c.contentResolver.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            return u
        }
        return DocumentsContract.renameDocument(c.contentResolver, u, name) ?: u
    }

    fun delete(c: Context, u: Uri): Boolean = if (mine(u)) c.contentResolver.delete(u, null, null) > 0 else DocumentsContract.deleteDocument(c.contentResolver, u)

    /** The phone may have added a number, if there was a file of this name already. */
    fun name(c: Context, u: Uri): String? = runCatching {
        c.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()
}
