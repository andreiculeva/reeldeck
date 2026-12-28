package io.github.andreiculeva.reeldeck

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle

/**
 * The one way in for files shared from, or opened in, other apps. It floats over the other app and asks
 * what to do; links go straight to the downloads.
 */
class OpenActivity : Screen() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        overridePendingTransition(0, 0)
        val uris = incoming(intent)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        if (uris.isEmpty() && text != null) {
            startActivity(Intent(intent).setClass(this, MainActivity::class.java).setAction(Intent.ACTION_SEND).setFlags(0))
            finish()
            return
        }
        val sheet = Sheet(this)
        sheet.onCancel { leave() }
        Thread {
            // Asking the other app what these files are can take a moment
            val files = uris.map { Media.of(applicationContext, it, intent.type) }
            runOnUiThread { if (!isFinishing && !isDestroyed) offer(sheet, files) }
        }.start()
    }

    private fun offer(s: Sheet, files: List<Media>) {
        val known = files.filter { it.video || it.audio || it.image }
        if (known.isEmpty()) {
            s.title(Tr.t("Reeldeck can't open this")).message(Tr.t("It works with videos, songs, pictures and links."))
            s.button(Tr.t("OK"), 0, Btn.PRIMARY) { leave() }
            s.show()
            return
        }
        s.title(if (known.size == 1) known[0].title else Tr.n(known.size, "%d file", "%d files"))
        Go.offer(s, this, known) { leave() }
        s.show()
    }

    private fun leave() {
        finish()
        overridePendingTransition(0, 0)
    }

    private fun incoming(i: Intent) = streams(i).ifEmpty {
        // Some apps only put the files here
        val c = if (i.action == Intent.ACTION_VIEW) null else i.clipData
        List(c?.itemCount ?: 0) { c!!.getItemAt(it).uri }.filterNotNull()
    }

    @Suppress("DEPRECATION")
    private fun streams(i: Intent): List<Uri> = when (i.action) {
        Intent.ACTION_VIEW -> listOfNotNull(i.data)
        Intent.ACTION_SEND -> listOfNotNull(if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM))
        Intent.ACTION_SEND_MULTIPLE -> (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()
        else -> emptyList()
    }
}
