package com.jurisgames.toma.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.jurisgames.toma.export.FfmpegExport
import com.jurisgames.toma.export.Runner
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.ui.PREVIEW
import com.jurisgames.toma.ui.Player
import java.io.DataInputStream
import java.io.File
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/** RGBA bytes of one frame as a Compose picture */
fun rgbaImage(bytes: ByteArray, w: Int, h: Int): ImageBitmap =
    Image.makeRaster(ImageInfo(w, h, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL), bytes, w * 4).toComposeImageBitmap()

/**
 * Playback from the playhead, made by the same ffmpeg graph as the export (so what plays is what exports), in a
 * small frame: one ffmpeg sends the pictures, another the sound. The sound card's clock leads; pictures that
 * fall behind are skipped, never slowed down.
 */
class DesktopPlayer(private val run: Runner, private val export: () -> FfmpegExport, private val work: File) : Player {
    /** stage times of the last start (ms after play was called): why a start is slow, without a debugger */
    val trace = java.util.Collections.synchronizedList(mutableListOf<String>())
    private var t0 = 0L
    private fun mark(what: String) { trace += "$what ${(System.nanoTime() - t0) / 1_000_000}" }
    @Volatile private var session = 0
    private val procs = mutableListOf<Process>()

    override fun play(p: Project, fromMs: Long, onFrame: (ImageBitmap?, Long) -> Unit, onEnd: () -> Unit) {
        stop()
        val me = ++session
        val q = p.from(fromMs).scaledTo(PREVIEW)
        if (q.clips.isEmpty()) { onEnd(); return }
        trace.clear(); t0 = System.nanoTime()
        val ex = export()
        val vDir = File(work, "play-v").apply { mkdirs() }
        val aDir = File(work, "play-a").apply { mkdirs() }
        val video = run.stream(ex.pictures(q, vDir), File(vDir, "log.txt"))
        val sound = run.stream(ex.sound(q, aDir), File(aDir, "log.txt"))
        mark("started")
        synchronized(procs) { procs += video; procs += sound }
        // the wall clock's zero (nanoTime): used before the sound starts and after it ends, continuing from its last position
        val clockZero = java.util.concurrent.atomic.AtomicLong(System.nanoTime())
        val line = java.util.concurrent.atomic.AtomicReference<SourceDataLine?>(null)
        // the sound and the clock start with the first picture: on a busy computer the first picture can take a second,
        // and a clock already running would drop the first frames as late, so playback skipped its start (2026-11-24)
        val firstPicture = java.util.concurrent.CountDownLatch(1)
        Thread({
            runCatching {
                firstPicture.await(5, java.util.concurrent.TimeUnit.SECONDS)
                if (session != me) return@runCatching
                val fmt = AudioFormat(48000f, 16, 2, true, false)
                val l = AudioSystem.getSourceDataLine(fmt).apply { open(fmt, 48000 * 4 / 5); start() }
                line.set(l); mark("sound open")
                val buf = ByteArray(48000 * 4 / 20)
                val inp = sound.inputStream
                while (session == me) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    l.write(buf, 0, n)
                }
                if (session == me) l.drain()
                // the sound has ended (it can end a moment before the pictures): time goes on from where it stopped
                clockZero.set(System.nanoTime() - l.microsecondPosition * 1000); line.set(null)
                l.stop(); l.close()
            }
        }, "toma-sound").apply { isDaemon = true }.start()
        Thread({
            runCatching {
                val size = q.width * q.height * 4
                val inp = DataInputStream(video.inputStream.buffered(size * 2))
                var n = 0L
                while (session == me) {
                    val frame = ByteArray(size)
                    try { inp.readFully(frame) } catch (_: java.io.EOFException) { break }
                    if (n == 0L) { mark("first picture"); clockZero.set(System.nanoTime()); firstPicture.countDown() }
                    val due = n * 1000 / q.fps
                    // the sound's clock when there is one, the wall clock otherwise
                    fun now(): Long = line.get()?.let { l -> l.microsecondPosition / 1000 } ?: ((System.nanoTime() - clockZero.get()) / 1_000_000)
                    var t = now()
                    while (session == me && t < due) { Thread.sleep((due - t).coerceIn(1, 20)); t = now() }
                    if (n < 4 || n % 30 == 0L) mark("frame $n due $due clock $t line ${line.get() != null}")
                    if (t - due < 1000 / q.fps * 2) onFrame(rgbaImage(frame, q.width, q.height), fromMs + due)
                    n++
                }
            }
            firstPicture.countDown() // no picture at all: the sound thread must not wait for one
            if (session == me) { stopProcs(); onEnd() }
        }, "toma-pictures").apply { isDaemon = true }.start()
    }

    private fun stopProcs() = synchronized(procs) { procs.forEach { it.destroy() }; procs.clear() }

    override fun stop() { session++; stopProcs() }

    companion object {
        /** Java Sound takes seconds to start the first time: done when the app opens, not when Play is pressed */
        fun warmUp(): Thread = Thread({ runCatching { AudioSystem.getSourceDataLine(AudioFormat(48000f, 16, 2, true, false)) } }, "toma-sound-warm")
            .apply { isDaemon = true; start() }
    }
}
