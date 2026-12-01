package com.jurisgames.toma.android

import android.graphics.Bitmap
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jurisgames.toma.model.Clip
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.model.Sound
import com.jurisgames.toma.model.TextItem
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A real export on the phone (Media3 Transformer): two clips (one twice as fast, one without sound), music and a
 * long text; the file is read back: its length, its frame, its sound, and the text on the frame only at its time.
 */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class ExportOnPhoneTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val test = InstrumentationRegistry.getInstrumentation().context
    private fun asset(name: String): String {
        // not the cache folder: Android empties it when storage runs low (the emulator at 94% lost a.mp4 mid-test, 2026-11-24)
        val f = File(File(ctx.filesDir, "test-src").apply { mkdirs() }, name)
        test.assets.open(name).use { i -> f.outputStream().use { i.copyTo(it) } }
        return Uri.fromFile(f).toString()
    }
    private val painter by lazy { TextPainter(Typeface.createFromAsset(ctx.assets, "Toma-Text.ttf")) }

    private fun export(p: Project, name: String): File {
        val out = File(File(ctx.filesDir, "test-out").apply { mkdirs() }, name).apply { delete() }
        val done = CountDownLatch(1)
        var err: String? = null
        Handler(Looper.getMainLooper()).post {
            Transformer.Builder(ctx).addListener(object : Transformer.Listener {
                override fun onCompleted(c: Composition, r: ExportResult) { done.countDown() }
                override fun onError(c: Composition, r: ExportResult, e: ExportException) { err = e.errorCodeName + " " + e.message; done.countDown() }
            }).build().start(Media3Project.composition(p, painter, withText = true), out.path)
        }
        assertTrue("export finished", done.await(180, TimeUnit.SECONDS))
        assertEquals(null, err)
        return out
    }

    private fun project(a: String, b: String, m: String, text: Boolean) = Project(
        clips = listOf(Clip(a, 500, 3500), Clip(b, 0, 3000, speed = 2.0, hasAudio = false)),
        texts = if (text) listOf(TextItem("A long sentence on the video that has to break into lines", 500, 1500, size = 0.06)) else emptyList(),
        sounds = listOf(Sound(m, 1000, 0, 3000, fade = 300)),
    )

    @Test fun theVideoComesOutAsEdited() {
        val a = asset("a.mp4"); val b = asset("b.mp4"); val m = asset("m.m4a")
        val out = export(project(a, b, m, text = true), "out.mp4")
        val plain = export(project(a, b, m, text = false), "plain.mp4")
        MediaMetadataRetriever().use { r ->
            r.setDataSource(out.path)
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            assertTrue("length $ms ms", abs(ms - 4500) <= 150) // pinned: 3 s + 3 s at double speed
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt()
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt()
            // as shown: Media3 may store a tall video sideways with a rotation tag (encoders prefer wide), players turn it back
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            assertEquals(1080 to 1920, if (rot == 90 || rot == 270) h to w else w to h) // pinned: the project frame (default 9:16)
            assertEquals("yes", r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
        }
        fun frame(f: File, ms: Long): Bitmap = MediaMetadataRetriever().use { r ->
            r.setDataSource(f.path); r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 108, 192)!!
        }
        fun diff(x: Bitmap, y: Bitmap): Double {
            var s = 0L
            for (yy in 0 until minOf(x.height, y.height)) for (xx in 0 until minOf(x.width, y.width)) {
                val p = x.getPixel(xx, yy); val q = y.getPixel(xx, yy)
                s += abs((p shr 16 and 255) - (q shr 16 and 255)) + abs((p shr 8 and 255) - (q shr 8 and 255)) + abs((p and 255) - (q and 255))
            }
            return s.toDouble() / (x.width * x.height)
        }
        assertTrue("the words are on the frame at 1 s", diff(frame(out, 1000), frame(plain, 1000)) > 3.0)
        assertTrue("and gone at 3 s", diff(frame(out, 3000), frame(plain, 3000)) < 3.0)
    }

    @Test fun textLinesStayInsideTheFrame() {
        val p = Project(texts = listOf(TextItem("This sentence is far too long to fit on one line of a phone video", 0, 1000, size = 0.06)))
        val bmp = painter.draw(p, listOf(0), 108, 192)
        for (y in 0 until 192) for (x in listOf(0, 1, 2, 3, 104, 105, 106, 107)) {
            assertEquals("column $x row $y is empty", 0, bmp.getPixel(x, y) ushr 24) // pinned: lines use at most 90% of the width
        }
    }

    /**
     * The editor's preview (CompositionPlayer, AndroidHost.use) takes a project with videos, a photo and a sound and
     * gets ready. Toma 1.0.3 stopped the moment a video was added: Media3 needs every item's duration, only photos
     * had one (found 2026-12-01; only the export was tested on a phone before).
     */
    @Test fun thePreviewPlaysVideosAndPhotos() {
        val a = asset("a.mp4"); val b = asset("b.mp4"); val m = asset("m.m4a")
        val photo = File(File(ctx.filesDir, "test-src").apply { mkdirs() }, "p.jpg")
        photo.outputStream().use { Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFF8800.toInt()) }.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val p = project(a, b, m, text = false).let { it.copy(clips = it.clips + Clip(Uri.fromFile(photo).toString(), 0, 2000, still = true)) }
        val ready = CountDownLatch(1)
        var err: Throwable? = null
        var player: androidx.media3.transformer.CompositionPlayer? = null
        Handler(Looper.getMainLooper()).post {
            try {
                val cp = androidx.media3.transformer.CompositionPlayer.Builder(ctx).build()
                player = cp
                cp.addListener(object : androidx.media3.common.Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) { if (state == androidx.media3.common.Player.STATE_READY) ready.countDown() }
                    override fun onPlayerError(e: androidx.media3.common.PlaybackException) { err = e; ready.countDown() }
                })
                cp.setComposition(Media3Project.composition(p, painter, withText = false))
                cp.prepare()
            } catch (t: Throwable) { err = t; ready.countDown() }
        }
        try {
            assertTrue("the preview got ready", ready.await(60, TimeUnit.SECONDS))
            assertEquals(null, err?.let { it.javaClass.name + " " + it.message + " " + it.stackTrace.take(6).joinToString(" < ") })
        } finally { Handler(Looper.getMainLooper()).post { player?.release() } }
    }
}
