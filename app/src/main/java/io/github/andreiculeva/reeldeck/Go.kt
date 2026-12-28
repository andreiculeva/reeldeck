package io.github.andreiculeva.reeldeck

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.text.TextUtils
import android.view.Gravity
import android.widget.LinearLayout

/**
 * The ways from a file to everything that can be done with it. Every list of files in the app offers the same
 * ones, in the same words.
 */
internal object Go {
    const val DELETE = 4711
    private var deleted: (() -> Unit)? = null

    /** Hands files to another screen of the app, together with the right to read them. */
    private fun lend(i: Intent, uris: List<Uri>): Intent {
        val own = uris.filter { it.scheme == "content" }
        if (own.isNotEmpty()) {
            i.clipData = ClipData.newRawUri("", own[0]).apply { for (u in own.drop(1)) addItem(ClipData.Item(u)) }
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return i
    }

    private fun strings(uris: List<Uri>) = ArrayList(uris.map { it.toString() })

    private fun start(a: Activity, i: Intent, uris: List<Uri>) {
        // The sheet over another app is gone in a moment; what it opens belongs to the app's own window
        if (a is OpenActivity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            a.startActivity(lend(i, uris))
        } catch (e: SecurityException) {
            // The file belongs to another app that did not allow passing it on; within this app the bare address will do
            i.clipData = null
            i.flags = i.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION.inv()
            a.startActivity(i)
        }
    }

    @JvmStatic fun video(a: Activity, uris: List<Uri>) = start(a, Intent(a, StudioActivity::class.java).putStringArrayListExtra(StudioActivity.EXTRA_URIS, strings(uris)).putExtra(StudioActivity.EXTRA_KIND, "video"), uris)

    @JvmStatic fun photo(a: Activity, uris: List<Uri>) = start(a, Intent(a, StudioActivity::class.java).putStringArrayListExtra(StudioActivity.EXTRA_URIS, strings(uris)).putExtra(StudioActivity.EXTRA_KIND, "photo"), uris)

    @JvmStatic fun sound(a: Activity, uris: List<Uri>) = start(a, Intent(a, StudioActivity::class.java).putStringArrayListExtra(StudioActivity.EXTRA_URIS, strings(uris)).putExtra(StudioActivity.EXTRA_KIND, "audio"), uris)

    @JvmStatic fun gif(a: Activity, uris: List<Uri>) =
        start(a, Intent(a, StudioActivity::class.java).putStringArrayListExtra(StudioActivity.EXTRA_URIS, strings(uris)).putExtra(StudioActivity.EXTRA_KIND, "video").putExtra(StudioActivity.EXTRA_GIF, true), uris)

    @JvmStatic fun convert(a: Activity, uris: List<Uri>) = start(a, Intent(a, EditorActivity::class.java).putStringArrayListExtra(EditorActivity.EXTRA_URIS, strings(uris)), uris)

    @JvmStatic fun stickers(a: Activity, uris: List<Uri>) = start(a, Intent(a, PackActivity::class.java).putStringArrayListExtra(PackActivity.EXTRA_URIS, strings(uris)), uris)

    /** Opens the Visuals section and has it listen to this track. */
    @JvmStatic fun visuals(a: Activity, uri: Uri) = start(a, Intent(a, MainActivity::class.java).setAction(MainActivity.ACTION_VISUALS).putExtra(MainActivity.EXTRA_URI, uri.toString()), listOf(uri))

    @JvmStatic fun compress(a: Activity, uris: List<Uri>) {
        if (a is OpenActivity) start(a, Intent(a, MainActivity::class.java).setAction(MainActivity.ACTION_COMPRESS).putStringArrayListExtra(MainActivity.EXTRA_URIS, strings(uris)), uris)
        else Compress.open(a, uris)
    }

    @JvmStatic fun library(a: Activity) = a.startActivity(Intent(a, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN).putExtra(MainActivity.EXTRA_TAB, "library"))

    // ---- what can be done with a file ------------------------------------------------------------

    private fun ask(a: Activity, m: List<Media>, then: () -> Unit) {
        if (a is OpenActivity || m.all { Library.there(a, it.uri) }) { then(); return }
        Sheet(a).title(Tr.t("This file isn't there any more")).message(Tr.t("It was moved or deleted outside the app.")).also { it.button(Tr.t("OK"), 0, Btn.PRIMARY, null) }.show()
    }

    @JvmStatic fun offer(s: Sheet, a: Activity, files: List<Media>) = offer(s, a, files) {}

    /** Adds what fits these files to a sheet: editing first, then the other sections. [after] runs once one was picked. */
    fun offer(s: Sheet, a: Activity, files: List<Media>, after: () -> Unit) {
        val v = files.filter { it.video }.map { it.uri }
        val snd = files.filter { it.audio }.map { it.uri }
        val pic = files.filter { it.image }.map { it.uri }
        fun row(icon: Int, name: String, about: String?, run: () -> Unit) { s.item(icon, Tr.t(name), Tr.t(about)) { ask(a, files, run); after() } }
        if (v.isNotEmpty()) {
            row(R.drawable.ic_clapperboard, "Edit video", "Cut, join, add text and music") { video(a, v) }
            row(R.drawable.ic_shrink, if (v.size > 1) "Make them smaller" else "Make it smaller", "Choose the size, keep the picture") { compress(a, v) }
            row(R.drawable.ic_refresh_cw, "Convert or tag", "To MP3, MP4, GIF and more") { convert(a, v) }
            row(R.drawable.ic_sticker, if (v.size > 1) "Make stickers" else "Make a sticker", "For WhatsApp, with sound if you like") { stickers(a, v) }
        } else if (snd.isNotEmpty()) {
            if (snd.size == 1) row(R.drawable.ic_sparkles, "Make a music video", "Visuals that move with the track") { visuals(a, snd[0]) }
            row(R.drawable.ic_audio_lines, "Edit sound", "Trim, fade, mix") { sound(a, snd) }
            row(R.drawable.ic_refresh_cw, "Convert or tag", "To another format, with title and cover") { convert(a, snd) }
        } else if (pic.isNotEmpty()) {
            row(R.drawable.ic_image, "Edit photo", "Layers, cut-outs, text") { photo(a, pic) }
            row(R.drawable.ic_clapperboard, "Use in a video", null) { video(a, pic) }
            row(R.drawable.ic_sticker, if (pic.size > 1) "Make stickers" else "Make a sticker", "For WhatsApp") { stickers(a, pic) }
        }
    }

    /** Everything about one file of the library. [gone] runs after it was deleted. */
    fun sheet(a: Activity, m: Media, art: Bitmap?, gone: () -> Unit) {
        val s = Sheet(a)
        val head = Ui.row(a)
        val t = ThumbView(a)
        t.setArt(art, glyph(m))
        head.addView(t, Ui.margins(Ui.lp(Ui.dp(a, 84f), Ui.dp(a, 48f)), a, 0, 0, 14, 0))
        val col = Ui.column(a)
        col.addView(Ui.text(a, m.title, 16f, Ui.FG, true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        col.addView(Ui.text(a, m.facts() + if (m.video && m.width > 0) ", ${m.width} × ${m.height}" else "", 13.5f, Ui.MUTED, false).apply { setPadding(0, Ui.dp(a, 4f), 0, 0) })
        head.addView(col, LinearLayout.LayoutParams(0, Ui.WRAP, 1f).apply { gravity = Gravity.CENTER_VERTICAL })
        s.header(head)
        s.item(R.drawable.ic_square_play, Tr.t("Open"), null) { ask(a, listOf(m)) { open(a, m) } }
        s.item(R.drawable.ic_share_2, Tr.t("Share"), null) { ask(a, listOf(m)) { share(a, listOf(m)) } }
        s.divider()
        offer(s, a, listOf(m))
        s.divider()
        s.item(R.drawable.ic_trash_2, Tr.t("Delete"), Tr.t("Removes the file from your phone"), Ui.RED, false) { delete(a, listOf(m), gone) }
        s.show()
    }

    fun glyph(m: Media) = if (m.audio) R.drawable.ic_music else if (m.image) R.drawable.ic_image else R.drawable.ic_film

    @JvmStatic fun open(a: Activity, m: Media) = open(a, m.uri, m.mime)

    @JvmStatic fun open(a: Activity, uri: Uri, mime: String) {
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) {
            Snack.show(a, Tr.t("No app on this phone can open this file"))
        }
    }

    @JvmStatic fun share(a: Activity, files: List<Media>) {
        if (files.isEmpty()) return
        val uris = ArrayList(files.map { it.uri })
        val i = if (files.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        val kinds = files.map { it.mime.substringBefore('/') }.distinct()
        i.type = if (files.size == 1) files[0].mime else if (kinds.size == 1) kinds[0] + "/*" else "*/*"
        lend(i, uris)
        runCatching { a.startActivity(Intent.createChooser(i, null)) }.onFailure { Snack.show(a, Tr.t("This can't be shared")) }
    }

    fun delete(a: Activity, files: List<Media>, gone: () -> Unit) {
        val title = if (files.size == 1) Tr.f("Delete %s?", files[0].name) else Tr.n(files.size, "Delete %d file?", "Delete %d files?")
        Sheet.confirm(a, title, Tr.t("This can't be undone."), Tr.t("Delete")) {
            val left = files.filter { !erase(a, it.uri) }
            if (left.isEmpty()) gone() else askAndroid(a, left.map { it.uri }, gone)
        }
    }

    private fun erase(c: Context, uri: Uri) = runCatching {
        if (DocumentsContract.isDocumentUri(c, uri)) DocumentsContract.deleteDocument(c.contentResolver, uri) else c.contentResolver.delete(uri, null, null) > 0
    }.getOrDefault(false)

    /** Files of other apps, or from before the app was installed again: Android asks the person itself. */
    private fun askAndroid(a: Activity, uris: List<Uri>, gone: () -> Unit) {
        val sender = if (uris.any { it.authority != MediaStore.AUTHORITY }) null
        else if (Build.VERSION.SDK_INT >= 30) runCatching { MediaStore.createDeleteRequest(a.contentResolver, uris).intentSender }.getOrNull()
        else runCatching { a.contentResolver.delete(uris[0], null, null) }.exceptionOrNull().let { (it as? RecoverableSecurityException)?.userAction?.actionIntent?.intentSender }
        deleted = gone
        val asked = sender != null && runCatching { @Suppress("DEPRECATION") a.startIntentSenderForResult(sender, DELETE, null, 0, 0, 0) }.isSuccess
        if (!asked) {
            deleted = null
            Snack.show(a, Tr.t("This file can't be deleted from here"))
            gone()
        }
    }

    /** From onActivityResult, whatever the answer was. */
    @JvmStatic fun answered() { deleted?.also { deleted = null }?.invoke() }
}
