package com.jurisgames.toma.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.jurisgames.toma.export.Runner
import com.jurisgames.toma.model.Clip
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.model.Sound
import com.jurisgames.toma.model.TextItem
import com.jurisgames.toma.ui.AppTheme
import com.jurisgames.toma.ui.Editor
import com.jurisgames.toma.ui.Pick
import com.jurisgames.toma.ui.TomaApp
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

/**
 * The editor drawn off-screen (no window) with a real project and the real desktop host (ffmpeg frames), saved as
 * pictures in build/shots for the review; and playback: frames arrive in order, at the video's pace.
 */
class ScreenTest {
    private val work: File = Files.createTempDirectory("toma-screen").toFile()
    init { System.setProperty("toma.home", File(work, "home").path) }
    private val run = Runner(System.getProperty("toma.ffmpeg") ?: "")
    private fun make(name: String, vararg args: String): String {
        val f = File(work, name).path
        val r = run.run("ffmpeg", listOf("-hide_banner", "-y", "-nostdin") + args + f)
        assertEquals(0, r.code, r.out)
        return f
    }
    private val a by lazy { make("street.mp4", "-f", "lavfi", "-i", "testsrc2=size=1080x1920:rate=30:duration=6", "-f", "lavfi", "-i", "sine=frequency=440:duration=6", "-shortest", "-c:v", "mpeg4", "-q:v", "3", "-pix_fmt", "yuv420p", "-c:a", "aac") }
    private val b by lazy { make("beach.mp4", "-f", "lavfi", "-i", "mandelbrot=size=1280x720:rate=30", "-t", "4", "-c:v", "mpeg4", "-q:v", "3", "-pix_fmt", "yuv420p") }
    private val music by lazy { make("song.m4a", "-f", "lavfi", "-i", "sine=frequency=660:duration=8", "-c:a", "aac") }
    private val shots = File("build/shots").apply { mkdirs() }

    private fun project() = Project(
        clips = listOf(Clip(a, 0, 6000), Clip(b, 0, 4000, speed = 2.0, hasAudio = false)),
        texts = listOf(TextItem("Summer in the city, one long sentence that has to break", 500, 3500, size = 0.05)),
        sounds = listOf(Sound(music, 1000, 0, 6000, 0.6, 500)),
    )

    /** draws the screen until [ready] holds (frames come from ffmpeg on other threads), saves it, returns it */
    private fun shot(name: String, editor: Editor, w: Int = 1280, h: Int = 860, ready: (org.jetbrains.skia.Image) -> Boolean = { true }): org.jetbrains.skia.Image {
        val host = DesktopHost { null }
        val scene = ImageComposeScene(w, h, Density(1f)) { AppTheme { TomaApp(host, editor) } }
        var img = scene.render(0)
        val t0 = System.nanoTime()
        var k = 1L
        while (System.nanoTime() - t0 < 15_000_000_000) {
            Thread.sleep(100)
            img = scene.render(k++ * 100_000_000)
            if (k > 6 && ready(img)) break
        }
        File(shots, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        scene.close()
        return img
    }

    /** how colourful the preview area is (the picture of the video shows; an empty frame is flat) */
    private fun previewColours(img: org.jetbrains.skia.Image, x0: Int = 390, x1: Int = 570, y0: Int = 120, y1: Int = 560): Int {
        val bmp = org.jetbrains.skia.Bitmap.makeFromImage(img)
        val seen = HashSet<Int>()
        for (y in y0 until y1 step 7) for (x in x0 until x1 step 5) seen += bmp.getColor(x, y) and 0xF0F0F0
        return seen.size
    }

    @Test fun theEmptyScreenAsksForVideos() {
        val img = shot("1-start", Editor())
        assertTrue(previewColours(img) < 40, "nothing in the preview yet")
    }

    @Test fun theProjectShowsItsFrameTimelineAndPickedText() {
        val e = Editor(project())
        e.playhead = 1500
        e.pick = Pick.TextAt(0)
        val img = shot("2-text", e) { previewColours(it) > 60 }
        assertTrue(previewColours(img) > 60, "the video's frame is in the preview (${previewColours(img)} colours)")
        val e2 = Editor(project()); e2.playhead = 7000; e2.pick = Pick.ClipAt(1)
        shot("3-clip", e2) { previewColours(it) > 60 }
        val e3 = Editor(project()); e3.playhead = 3000; e3.pick = Pick.SoundAt(0)
        shot("4-music", e3) { previewColours(it) > 60 }
        val e4 = Editor(project()); e4.playhead = 1500; e4.pick = Pick.TextAt(0)
        shot("5-phone", e4, 412, 915) { previewColours(it, 150, 260, 110, 320) > 60 } // the phone layout (one column), at a phone's size in dp
    }

    @Test fun playbackKeepsThePace() {
        val host = DesktopHost { null }
        val times = java.util.Collections.synchronizedList(mutableListOf<Long>())
        val ended = java.util.concurrent.CountDownLatch(1)
        // the app has drawn its window and opened the sound before anyone presses Play: so does the test
        rgbaImage(ByteArray(16), 2, 2); DesktopPlayer.warmUp().join()
        val proj = project() // makes the source files (seconds of encoding): before the clock starts
        val t0 = System.nanoTime()
        val log = java.util.Collections.synchronizedList(mutableListOf<String>())
        host.player.play(proj, 5000, onFrame = { _, ms -> times += ms; log += "${(System.nanoTime() - t0) / 1_000_000} $ms" }, onEnd = { log += "end ${(System.nanoTime() - t0) / 1_000_000}"; ended.countDown() })
        // 1 s of the first clip + 2 s of the fast one = 3 s left
        assertTrue(ended.await(20, java.util.concurrent.TimeUnit.SECONDS), "playback ended")
        val took = (System.nanoTime() - t0) / 1_000_000
        File(shots, "play.txt").writeText((host.player.trace + log).joinToString("\n"))
        assertTrue(times.size > 45, "most frames shown: ${times.size} of 90")
        assertEquals(times.sorted(), times.toList(), "in order")
        assertTrue(times.first() in 5000..5200 && times.last() in 7700..8000, "from the playhead to the end: ${times.first()}..${times.last()}")
        assertTrue(took in 2800..6000, "at the video's pace, not as fast as ffmpeg can go: $took ms for 3 s")
    }
}
