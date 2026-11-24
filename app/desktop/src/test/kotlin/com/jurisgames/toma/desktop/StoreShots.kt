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
import com.jurisgames.toma.ui.spanish
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.skia.EncodedImageFormat

/**
 * Google Play phone screenshots (1080x2400): the shared editor screen in the phone layout, drawn off-screen with the
 * real desktop host. Runs only when asked: `./gradlew :desktop:test --tests '*StoreShots*' -Pstore=1 -Plang=en|es`
 * (the language is read once per run). Pictures go to build/shots/store-<lang>; store/shots-<lang> keeps the ones sent.
 */
class StoreShots {
    private val on = System.getProperty("toma.store") == "1"
    private val work: File = Files.createTempDirectory("toma-store").toFile()
    init { System.setProperty("toma.home", File(work, "home").path) }
    private val run = Runner(System.getProperty("toma.ffmpeg") ?: "")
    private fun make(name: String, vararg args: String): String {
        val f = File(work, name).path
        val r = run.run("ffmpeg", listOf("-hide_banner", "-y", "-nostdin") + args + f)
        assertEquals(0, r.code, r.out)
        return f
    }
    private fun video(name: String, size: String, c0: String, c1: String, c2: String) = make(name,
        "-f", "lavfi", "-i", "gradients=s=$size:r=30:d=8:c0=$c0:c1=$c1:c2=$c2:n=3:speed=0.08",
        "-f", "lavfi", "-i", "anoisesrc=d=8:a=0.02", "-shortest", "-c:v", "mpeg4", "-q:v", "2", "-pix_fmt", "yuv420p", "-c:a", "aac")

    private fun words(en: String, es: String) = if (spanish) es else en

    private fun shot(name: String, editor: Editor) {
        val host = DesktopHost { null }
        // 1080x2400 pixels at a phone's density: 411x914 dp, the one-column layout
        val scene = ImageComposeScene(1080, 2400, Density(2.625f)) { AppTheme { TomaApp(host, editor) } }
        var img = scene.render(0)
        for (k in 1L..60L) { Thread.sleep(100); img = scene.render(k * 100_000_000) } // preview frames come from ffmpeg
        val dir = File("build/shots/store-" + (if (spanish) "es" else "en")).apply { mkdirs() }
        File(dir, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        scene.close()
    }

    @Test fun phoneShots() {
        if (!on) return
        val sunset = video("sunset.mp4", "1080x1920", "0xFF7A45", "0xFFC371", "0x7A3E9D")
        val sea = video("sea.mp4", "1080x1920", "0x1E90FF", "0x00C9A7", "0x0B3D91")
        val wide = video("hills.mp4", "1920x1080", "0x2E8B57", "0xF4D35E", "0x4A90E2")
        val song = make("song.m4a", "-f", "lavfi", "-i", "sine=frequency=523:duration=10", "-c:a", "aac")
        val title = TextItem(words("Our summer trip", "Nuestro viaje de verano"), 0, 6000, y = 0.2, size = 0.07, color = 0xFFE066)
        val caption = TextItem(words("Day one: the beach, at last", "Día uno: la playa, por fin"), 1000, 5000, y = 0.8, size = 0.045)
        val p = Project(
            clips = listOf(Clip(sunset, 0, 6000), Clip(sea, 0, 8000, speed = 2.0), Clip(sunset, 2000, 7000)),
            texts = listOf(title, caption),
            sounds = listOf(Sound(song, 0, 0, 9000, 0.6, 800)),
        )
        Editor(p).apply { playhead = 2000; pick = Pick.TextAt(0) }.let { shot("store-1-text", it) }
        Editor(p).apply { playhead = 7000; pick = Pick.ClipAt(1) }.let { shot("store-2-speed", it) }
        Editor(p).apply { playhead = 3000; pick = Pick.SoundAt(0) }.let { shot("store-3-music", it) }
        val w = Project(width = 1920, height = 1080, clips = listOf(Clip(wide, 0, 8000)),
            texts = listOf(TextItem(words("Weekend in the hills", "Fin de semana en las sierras"), 0, 8000, y = 0.75, size = 0.08)))
        Editor(w).apply { playhead = 2500; pick = Pick.ClipAt(0) }.let { shot("store-4-wide", it) }
    }
}
