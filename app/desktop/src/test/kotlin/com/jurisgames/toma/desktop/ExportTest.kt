package com.jurisgames.toma.desktop

import com.jurisgames.toma.export.FfmpegExport
import com.jurisgames.toma.export.Runner
import com.jurisgames.toma.model.Clip
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.model.Sound
import com.jurisgames.toma.model.TextItem
import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Real exports: sources made by ffmpeg, the result read back by ffprobe and compared frame by frame. */
class ExportTest {
    private val run = Runner(System.getProperty("toma.ffmpeg") ?: "")
    private val work: File = Files.createTempDirectory("toma-export").toFile()
    private val font = fontFile() // the app's own (resources/common), as shipped
    private val encoder by lazy { com.jurisgames.toma.export.Encoders.pick(run) ?: error("no H.264 encoder works here") }

    private fun make(name: String, vararg args: String): String {
        val f = File(work, name).path
        val r = run.run("ffmpeg", listOf("-hide_banner", "-y", "-nostdin") + args + f)
        assertEquals(0, r.code, r.out)
        return f
    }
    private val a by lazy { make("a.mp4", "-f", "lavfi", "-i", "testsrc=size=1280x720:rate=30:duration=4", "-f", "lavfi", "-i", "sine=frequency=440:duration=4", "-shortest", "-c:v", "mpeg4", "-q:v", "3", "-pix_fmt", "yuv420p", "-c:a", "aac") }
    private val b by lazy { make("b.mp4", "-f", "lavfi", "-i", "testsrc2=size=640x480:rate=25:duration=3", "-c:v", "mpeg4", "-q:v", "3", "-pix_fmt", "yuv420p") }
    private val music by lazy { make("m.m4a", "-f", "lavfi", "-i", "sine=frequency=880:duration=5", "-c:a", "aac") }

    private fun export(p: Project, name: String): String {
        val out = File(work, name).path
        val plan = FfmpegExport(font, fontMeasure(font), encoder).plan(p, out, File(work, name + ".work"), FfmpegExport.Quality.DRAFT)
        val r = run.export(plan)
        assertEquals(0, r.code, r.out.takeLast(3000))
        return out
    }
    /** one frame's bytes (raw, small) at [ms] */
    private fun frame(file: String, ms: Long): ByteArray {
        val f = File(work, "f${file.hashCode()}_$ms.raw")
        val r = run.run("ffmpeg", listOf("-hide_banner", "-y", "-nostdin", "-ss", FfmpegExport.sec(ms), "-i", file, "-frames:v", "1",
            "-vf", "scale=108:192", "-f", "rawvideo", "-pix_fmt", "gray", f.path))
        assertEquals(0, r.code, r.out)
        return f.readBytes()
    }
    private fun diff(x: ByteArray, y: ByteArray) = x.indices.sumOf { abs((x[it].toInt() and 255) - (y[it].toInt() and 255)) }.toDouble() / x.size

    private fun base() = Project(
        clips = listOf(
            Clip(a, sourceIn = 500, sourceOut = 3500),
            Clip(b, sourceIn = 0, sourceOut = 3000, speed = 2.0, hasAudio = false),
        ),
    )

    @Test fun clipsJoinAtTheirLengthsInTheChosenFrame() {
        val out = export(base(), "base.mp4")
        val p = run.probe(out)
        // pinned: 3 s + 3 s at double speed = 4.5 s
        assertTrue(abs(p.ms - 4500) <= 80, "length ${p.ms} ms")
        assertEquals(1080 to 1920, p.width to p.height) // pinned: the project frame (Project default 9:16)
        assertTrue(p.hasAudio, "the sound track is there (silence under the clip without sound)")
        assertEquals(30.0, p.fps, 0.01) // pinned: the project rate, whatever the sources had (25 here)
    }

    /** Safety audit TM-8 (2026-11-24): a Windows user like O'Brien (the work folder and the font live in the profile). */
    @Test fun textWorksInAFolderWithQuotesAndBrackets() {
        val odd = File(work, "O'Brien [x], y;z %t {a}").apply { mkdirs() }
        val font2 = File(odd, "My 'font'.ttf").also { File(font).copyTo(it, overwrite = true) }.path
        val out = File(odd, "out.mp4").path
        val plan = FfmpegExport(font2, fontMeasure(font2), encoder).plan(base().copy(texts = listOf(TextItem("it's", start = 0, duration = 1000))),
            out, File(odd, "work"), FfmpegExport.Quality.DRAFT)
        val r = run.export(plan)
        assertEquals(0, r.code, r.out.takeLast(3000))
        assertTrue(File(out).length() > 0)
    }

    @Test fun textShowsOnlyAtItsTimes() {
        val plain = export(base(), "plain.mp4")
        val withText = export(base().copy(texts = listOf(TextItem("Hola: it's \"Toma\" 100%", start = 500, duration = 1500, size = 0.12))), "text.mp4")
        assertTrue(diff(frame(plain, 1000), frame(withText, 1000)) > 1.0, "the words are on the frame at 1 s")
        assertTrue(diff(frame(plain, 3000), frame(withText, 3000)) < 0.5, "and gone at 3 s")
    }

    @Test fun musicIsMixedUnderTheClips() {
        val out = export(base().copy(sounds = listOf(Sound(music, start = 1000, duration = 3000, fade = 300))), "music.mp4")
        val p = run.probe(out)
        assertTrue(abs(p.ms - 4500) <= 80, "the music doesn't make the video longer (${p.ms} ms)")
        // loudness in the second clip (no sound of its own): silent without music, loud with it
        fun level(file: String): Double {
            val r = run.run("ffmpeg", listOf("-hide_banner", "-nostdin", "-ss", "3.2", "-t", "0.5", "-i", file, "-af", "volumedetect", "-f", "null", "-"))
            return Regex("mean_volume: (-?[0-9.]+) dB").find(r.out)?.groupValues?.get(1)?.toDouble() ?: -999.0
        }
        val without = level(export(base(), "nomusic.mp4"))
        val with = level(out)
        assertTrue(with > without + 20, "music heard at 3.2 s: $with dB against $without dB")
    }

    @Test fun splittingKeepsTheLength() {
        val p = base().splitAt(1200)
        assertEquals(3, p.clips.size) // pinned: one split makes one more clip
        assertEquals(base().length(), p.length())
        assertEquals(1700L, p.clips[0].sourceOut) // pinned: 500 + 1200
        val q = base().splitAt(3600) // inside the fast clip: 600 ms in = 1200 ms of its source
        assertEquals(1200L, q.clips[1].sourceOut) // pinned: 600 ms at double speed
        assertNotEquals(base(), q)
        assertEquals(base(), base().splitAt(30)) // too close to an edge: nothing
    }

    @Test fun speedStepsStayInsideWhatFfmpegTakes() {
        assertEquals("atempo=2,atempo=2,", FfmpegExport.tempo(4.0)) // pinned: ffmpeg atempo takes 0.5..2 a step
        assertEquals("atempo=0.5,atempo=0.5,", FfmpegExport.tempo(0.25)) // pinned: same
        assertEquals("", FfmpegExport.tempo(1.0)) // pinned: normal speed adds nothing
    }

    @Test fun theShippedFfmpegHasNoGplParts() {
        val dir = (System.getProperty("toma.ffmpeg") ?: "").replace('\\', '/')
        if (!dir.endsWith("resources/windows")) return // another ffmpeg on purpose (-Pffmpeg)
        val conf = run.run("ffmpeg", listOf("-hide_banner", "-buildconf")).out
        assertTrue("--enable-gpl" !in conf && "--enable-libx264" !in conf && "--enable-nonfree" !in conf, "no GPL or non-free parts in what we ship")
        assertNotEquals("libx264", encoder)
    }

    @Test fun longTextBreaksIntoLinesInsideTheFrame() {
        val grey = make("grey.mp4", "-f", "lavfi", "-i", "color=c=0x808080:size=1080x1920:rate=30:duration=2", "-c:v", "mpeg4", "-q:v", "3", "-pix_fmt", "yuv420p")
        val words = "This sentence is far too long to fit on one line of a phone video, so it has to break"
        val lay = com.jurisgames.toma.model.TextFit.fit(words, 1080, (0.06 * 1920).toInt(), fontMeasure(font))
        assertTrue(lay.lines.size >= 3, "broke into ${lay.lines}")
        val p = Project(clips = listOf(Clip(grey, 0, 2000, hasAudio = false)), texts = listOf(TextItem(words, 0, 2000, size = 0.06)))
        val f = frame(export(p, "long.mp4"), 1000) // 108 x 192 grey levels
        fun column(x: Int) = (0 until 192).maxOf { y -> abs((f[y * 108 + x].toInt() and 255) - 128) }
        // pinned: the outer 4% each side stays the plain grey (lines are at most 90% of the width, centred)
        listOf(0, 1, 2, 3, 104, 105, 106, 107).forEach { x -> assertTrue(column(x) < 12, "column $x is touched by text: ${column(x)}") }
        assertTrue((40..68).any { x -> column(x) > 60 }, "and the text is there in the middle")
    }
}
