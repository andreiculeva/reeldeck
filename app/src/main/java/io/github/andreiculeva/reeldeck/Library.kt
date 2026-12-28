package io.github.andreiculeva.reeldeck

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import java.util.Locale

/** One file the app has made or downloaded. */
internal class Media(val uri: Uri, val name: String, val mime: String, val bytes: Long, val seconds: Float, val width: Int, val height: Int, val time: Long) {
    val video get() = mime.startsWith("video/")
    val audio get() = mime.startsWith("audio/") || mime == "application/ogg"
    val image get() = mime.startsWith("image/")
    val title get() = name.substringBeforeLast('.').ifEmpty { name }

    /** "MP4, 0:10, 8.4 MB" */
    fun facts(): String {
        val ext = name.substringAfterLast('.', "").uppercase(Locale.ROOT)
        val size = if (bytes > 0) Fmt.size(bytes.toDouble()).replace(' ', '\u00a0') else ""
        return listOf(ext, if (seconds > 0.05f) length(seconds) else "", size).filter { it.isNotEmpty() }.joinToString(", ")
    }

    companion object {
        fun length(seconds: Float): String {
            val s = (seconds + 0.5f).toLong()
            return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
        }

        /** What a file from anywhere is, as far as the phone will say. [hint] is what the app it came from called it. */
        @JvmStatic @JvmOverloads fun of(c: Context, uri: Uri, hint: String? = null): Media {
            var name = uri.lastPathSegment.orEmpty().substringAfterLast('/')
            var bytes = 0L
            runCatching {
                c.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE), null, null, null)?.use {
                    if (it.moveToFirst()) { it.getString(0)?.let { n -> name = n }; bytes = it.getLong(1) }
                }
            }
            val said = runCatching { c.contentResolver.getType(uri) }.getOrNull()
            val vague = { m: String? -> m == null || m == "application/octet-stream" || '*' in m }
            val mime = if (!vague(said)) said!! else Storage.mime(name).let { if (vague(it) && !vague(hint)) hint!! else it }
            return Media(uri, name, mime, bytes, 0f, 0, 0, 0)
        }
    }
}

/** Finds everything in the folder the app saves to. Android shows an app its own files without asking for a permission. */
internal object Library {
    /** Newest first. Not on the main thread, unless [most] is small. */
    @JvmStatic fun list(c: Context, most: Int = 600): List<Media> {
        val all = ArrayList<Media>()
        runCatching { usual(c, all, most) }.onFailure { Log.w("Reeldeck", "Could not list the usual folder", it) }
        val tree = DownloadManager.get(c).destUri
        if (tree.isNotEmpty()) runCatching { folder(c, Uri.parse(tree), all) }.onFailure { Log.w("Reeldeck", "Could not list the chosen folder", it) }
        all.sortByDescending { it.time }
        return all.distinctBy { it.uri }.take(most)
    }

    private fun usual(c: Context, into: MutableList<Media>, most: Int) {
        val m = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val columns = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DURATION,
            MediaStore.MediaColumns.WIDTH, MediaStore.MediaColumns.HEIGHT, MediaStore.MediaColumns.DATE_MODIFIED)
        c.contentResolver.query(m, columns, "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0", arrayOf("Download/${Storage.DEFAULT_SUBDIR}/%"), "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use {
            while (it.moveToNext() && into.size < most) {
                val name = it.getString(1) ?: continue
                val mime = it.getString(2) ?: Storage.mime(name)
                val x = Media(ContentUris.withAppendedId(m, it.getLong(0)), name, mime, it.getLong(3), it.getLong(4) / 1000f, it.getInt(5), it.getInt(6), it.getLong(7) * 1000)
                if (x.video || x.audio || x.image) into.add(x)
            }
        }
    }

    private fun folder(c: Context, tree: Uri, into: MutableList<Media>) {
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        c.contentResolver.query(kids, columns, null, null, null)?.use {
            while (it.moveToNext()) {
                val name = it.getString(1) ?: continue
                val said = it.getString(2).orEmpty()
                val mime = if (said.isEmpty() || said == "application/octet-stream") Storage.mime(name) else said
                val x = Media(DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0)), name, mime, it.getLong(3), 0f, 0, 0, it.getLong(4))
                if (x.video || x.audio || x.image) into.add(x)
            }
        }
    }

    /** Whether the file can still be read; it may have been moved or deleted elsewhere. */
    @JvmStatic fun there(c: Context, uri: Uri) = runCatching { c.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false }.getOrDefault(false)
}
