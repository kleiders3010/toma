package com.jurisgames.toma.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import java.io.File

/**
 * Photos and videos shared to Toma from the gallery or another app (U-M21). A share's read grant lasts only while
 * Toma is open, so a project that kept the sender's address would point at a file it can no longer read after a
 * restart: each one is copied into the app first (files/shared/<when>-<n>/<its own name>) and the copy is added.
 * Copies that no saved video uses any more are removed when the app starts.
 */
object Shared {
    const val DIR = "shared"

    /** the photos and videos an ACTION_SEND / ACTION_SEND_MULTIPLE intent carries (none for any other intent) */
    fun uris(intent: Intent?): List<Uri> {
        intent ?: return emptyList()
        @Suppress("DEPRECATION")
        return when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(
                if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
            Intent.ACTION_SEND_MULTIPLE ->
                (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)).orEmpty()
            else -> emptyList()
        }
    }

    /** a file name safe to keep: the sender's name for it, else "shared" plus the type's extension */
    fun safeName(shown: String?, mime: String?): String {
        val n = shown?.substringAfterLast('/')?.replace(Regex("[\\\\:*?\"<>|\\u0000-\\u001f]"), "_")?.trim()?.take(120)
        if (!n.isNullOrEmpty() && n != "." && n != "..") return n
        val ext = mime?.let { android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } ?: "bin"
        return "shared.$ext"
    }

    /**
     * Copies [uris] into the app; each copy's file:// address, or null for one that couldn't be read or written
     * (a partial copy is removed). Runs off the main thread: a video can be large.
     */
    fun copyIn(ctx: Context, uris: List<Uri>): List<Pair<Uri, String?>> {
        val stamp = System.currentTimeMillis()
        return uris.mapIndexed { k, u ->
            val dir = File(File(ctx.filesDir, DIR), "$stamp-$k")
            u to runCatching {
                val shown = runCatching {
                    ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                }.getOrNull() ?: u.lastPathSegment
                dir.mkdirs()
                val f = File(dir, safeName(shown, ctx.contentResolver.getType(u)))
                ctx.contentResolver.openInputStream(u)!!.use { inp -> f.outputStream().use { inp.copyTo(it, 256 * 1024) } }
                require(f.length() > 0) { "empty" }
                Uri.fromFile(f).toString()
            }.getOrElse { dir.deleteRecursively(); null }
        }
    }

    /**
     * Removes copies that no saved video uses ([used] = every clip's and sound's source in every project). A copy made
     * in the last hour stays: it may be on its way into the editor.
     */
    fun sweep(ctx: Context, used: Set<String>) {
        val root = File(ctx.filesDir, DIR)
        val hourAgo = System.currentTimeMillis() - 3_600_000
        root.listFiles()?.forEach { d ->
            val inUse = d.listFiles()?.any { Uri.fromFile(it).toString() in used } == true
            if (!inUse && d.lastModified() < hourAgo) d.deleteRecursively()
        }
    }
}
