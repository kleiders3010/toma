package com.jurisgames.toma.android

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.model.ProjectFile
import com.jurisgames.toma.ui.Host
import com.jurisgames.toma.ui.Media
import com.jurisgames.toma.ui.Player
import java.io.File

/**
 * The phone's side of the editor: the system pickers (sources stay where they are, read through their content
 * address), Media3's CompositionPlayer for the preview (the same Composition the export makes, text drawn over it
 * by the screen from the same picture) and Transformer for the export into the gallery's Movies/Toma.
 */
@UnstableApi
class AndroidHost(private val ctx: Context, private val launch: Launchers) : Host {
    companion object { const val PENDING_COPY = "pending-copy.toma"; private val PROGRESS = Any() }
    /** the activity's pickers (registered before it starts) */
    interface Launchers {
        fun media(done: (List<Uri>) -> Unit)
        fun sounds(done: (List<Uri>) -> Unit)
        fun project(done: (Uri?) -> Unit)
        fun saveCopy(suggested: String, done: (Uri?) -> Unit)
    }

    override val appFiles: File = ctx.filesDir
    private val main = Handler(Looper.getMainLooper())
    val painter = TextPainter(Typeface.createFromAsset(ctx.assets, "Toma-Text.ttf"))

    private fun keep(u: Uri) = runCatching { ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    /** Picked after Android recreated the activity (APP-RULES 285): kept like any pick, then handed to the editor's inbox. */
    fun arrived(l: List<Uri>, sounds: Boolean) {
        l.forEach(::keep)
        (if (sounds) com.jurisgames.toma.ui.Incoming.sounds else com.jurisgames.toma.ui.Incoming.media).addAll(l.map { it.toString() })
    }

    override fun pickMedia(done: (List<String>) -> Unit) = launch.media { l -> l.forEach(::keep); done(l.map { it.toString() }) }
    override fun pickSounds(done: (List<String>) -> Unit) = launch.sounds { l -> l.forEach(::keep); done(l.map { it.toString() }) }
    override fun pickProject(done: (String?) -> Unit) = launch.project { u ->
        // copied to the cache to be read (at most ProjectFile.MAX_BYTES: never a whole huge file in memory, audit TM-3);
        // the editor reads it inside done(), so the copy is deleted right after (audit TM-4)
        val f = File(ctx.cacheDir, "open.toma")
        done(u?.let { uri -> runCatching {
            ctx.contentResolver.openInputStream(uri)!!.use { inp ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    require(out.size() <= ProjectFile.MAX_BYTES) { "too big for a project" }
                }
                f.writeBytes(out.toByteArray())
            }
            f.path
        }.getOrNull() })
        f.delete()
    }
    override fun saveCopy(suggested: String, text: String, done: (Boolean?) -> Unit) {
        // APP-RULE 226: the copy also waits on disk, in case Android closes the app while the picker is open
        val waiting = File(appFiles, PENDING_COPY)
        runCatching { waiting.writeText(text) }
        launch.saveCopy(suggested) { u ->
            waiting.delete()
            done(u?.let { uri ->
                val ok = runCatching { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
                if (!ok) runCatching { android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, uri) } // S4-3: the text is in hand, so every failure began writing over it
                ok
            })
        }
    }
    /** the video goes to the gallery (Movies/Toma) under the dated name it was given (APP-RULE 220; the gallery adds
     * " (1)" to a second one the same day) */
    override fun pickExport(suggested: String, done: (String?) -> Unit) = done(suggested)

    private val shownNames = java.util.concurrent.ConcurrentHashMap<String, String>()
    override fun name(path: String): String = shownNames.getOrPut(path) {
        runCatching {
            ctx.contentResolver.query(Uri.parse(path), arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: (Uri.parse(path).lastPathSegment ?: path)
    }

    override fun probe(path: String): Media? = runCatching {
        // a copy of a shared file (file://, U-M21) has no type from the resolver: its name's extension says it
        val type = ctx.contentResolver.getType(Uri.parse(path))
            ?: Uri.parse(path).lastPathSegment?.substringAfterLast('.', "")?.lowercase()?.let { android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) } ?: ""
        if (type.startsWith("image/")) {
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(Uri.parse(path))!!.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
            return Media(path, 0, o.outWidth, o.outHeight, false, true)
        }
        MediaMetadataRetriever().use { r ->
            r.setDataSource(ctx, Uri.parse(path))
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
            val audio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            Media(path, ms, w, h, audio, false)
        }
    }.getOrNull()?.takeIf { it.still || it.ms > 0 }

    override fun thumb(path: String, ms: Long, still: Boolean, maxSide: Int): ImageBitmap? = runCatching {
        if (still) {
            val o = android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }
            ctx.contentResolver.openInputStream(Uri.parse(path))!!.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }!!.asImageBitmap()
        } else MediaMetadataRetriever().use { r ->
            r.setDataSource(ctx, Uri.parse(path))
            val b = if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxSide, maxSide)
            else r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            b!!.asImageBitmap()
        }
    }.getOrNull()

    // ---- the preview: one CompositionPlayer on a SurfaceView ----
    private var cp: CompositionPlayer? = null
    private var shownProject: Project? = null
    private var surface: SurfaceHolder? = null

    private fun player(): CompositionPlayer = cp ?: CompositionPlayer.Builder(ctx).build().also { p ->
        cp = p
        surface?.let { p.setVideoSurface(it.surface, Size(it.surfaceFrame.width(), it.surfaceFrame.height())) }
    }

    /** the player shows [p] (set again only when it changed) */
    private fun use(p: Project) {
        if (p == shownProject) return
        shownProject = p
        player().setComposition(Media3Project.composition(p, painter, withText = false))
        player().prepare()
    }

    override val surfaceView: (@Composable (Modifier) -> Unit) = { m ->
        AndroidView(factory = { c -> SurfaceView(c).apply {
            holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(h: SurfaceHolder) {}
                override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) { surface = h; cp?.setVideoSurface(h.surface, Size(w, hh)) }
                override fun surfaceDestroyed(h: SurfaceHolder) { surface = null; cp?.clearVideoSurface() }
            })
        } }, modifier = m)
    }

    override fun textOver(p: Project, ms: Long, maxSide: Int): ImageBitmap? {
        val which = painter.visible(p, ms)
        if (which.isEmpty()) return null
        val k = maxSide.toFloat() / maxOf(p.width, p.height)
        return painter.draw(p, which, (p.width * k).toInt().coerceAtLeast(2), (p.height * k).toInt().coerceAtLeast(2)).asImageBitmap()
    }

    /** paused: the player shows the frame at [ms]; the picture itself is on the surface */
    override fun frame(p: Project, ms: Long, maxSide: Int): ImageBitmap? {
        if (p.clips.isEmpty()) return null
        main.post { use(p); player().seekTo(ms) }
        return null
    }

    override val player = object : Player {
        private val tick = object : Runnable {
            override fun run() {
                val c = cp ?: return
                onFrame?.invoke(null, c.currentPosition)
                if (c.isPlaying || c.playWhenReady && c.playbackState != androidx.media3.common.Player.STATE_ENDED) main.postDelayed(this, 33)
                else { onEnd?.invoke(); onFrame = null; onEnd = null }
            }
        }
        private var onFrame: ((ImageBitmap?, Long) -> Unit)? = null
        private var onEnd: (() -> Unit)? = null
        override fun play(p: Project, fromMs: Long, onFrame: (ImageBitmap?, Long) -> Unit, onEnd: () -> Unit) = main.post {
            this.onFrame = onFrame; this.onEnd = onEnd
            use(p)
            player().seekTo(fromMs)
            player().play()
            main.removeCallbacks(tick); main.postDelayed(tick, 33)
        }.let { }
        override fun stop() = main.post { cp?.pause(); main.removeCallbacks(tick); onFrame = null; onEnd = null }.let { }
    }

    // ---- the export ----
    private var running: Transformer? = null
    /** the screen stays on while a video is made: a phone that locks itself can stop the export (U-M3) */
    private fun awake(on: Boolean) = (ctx as? android.app.Activity)?.window?.let { w ->
        if (on) w.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    private fun exportFile() = File(ctx.filesDir, "export.mp4")

    override fun export(p: Project, out: String, high: Boolean, progress: (Double) -> Unit, done: (String?) -> Unit) = main.post {
        // in the app's own files, not the cache: Android empties caches when storage runs low, even during an export
        val tmp = exportFile().apply { delete() }
        awake(true)
        val t = Transformer.Builder(ctx)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(c: Composition, r: ExportResult) { finished(); done(save(tmp, out)) }
                override fun onError(c: Composition, r: ExportResult, e: ExportException) {
                    finished(); tmp.delete(); done(e.errorCodeName + ": " + (e.message ?: ""))
                }
            }).build()
        running = t
        t.start(Media3Project.composition(p, painter, withText = true), tmp.path)
        val holder = ProgressHolder()
        fun poll() {
            if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress(holder.progress / 100.0)
            main.postAtTime({ poll() }, PROGRESS, android.os.SystemClock.uptimeMillis() + 300)
        }
        poll()
    }.let { }

    private fun finished() { main.removeCallbacksAndMessages(PROGRESS); running = null; awake(false) }

    /** Transformer.cancel calls no listener: the half-made file is deleted here */
    override fun cancelExport() = main.post { running?.cancel(); finished(); exportFile().delete() }.let { }

    override fun whereSaved(out: String): String = com.jurisgames.toma.ui.tr("In your Gallery, in the Toma album (Movies/Toma).")

    override val canShare = true
    override fun share(path: String) {
        val u = lastSaved ?: return
        val send = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { ctx.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** the finished file into the gallery (Movies/Toma); null when it worked, else what went wrong */
    private fun save(tmp: File, name: String): String? = runCatching {
        val v = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) { put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Toma"); put(MediaStore.Video.Media.IS_PENDING, 1) }
        }
        val col = if (Build.VERSION.SDK_INT >= 29) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val uri = ctx.contentResolver.insert(col, v)!!
        ctx.contentResolver.openOutputStream(uri)!!.use { o -> tmp.inputStream().use { it.copyTo(o) } }
        if (Build.VERSION.SDK_INT >= 29) ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        lastSaved = uri
        tmp.delete()
        null
    }.getOrElse { it.message ?: it.toString() }

    private var lastSaved: Uri? = null
    override fun open(path: String) {
        val u = lastSaved ?: return
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun release() { cp?.release(); cp = null }

}
