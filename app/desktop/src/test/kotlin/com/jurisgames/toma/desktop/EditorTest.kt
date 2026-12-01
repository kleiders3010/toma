package com.jurisgames.toma.desktop

import com.jurisgames.toma.model.Clip
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.model.ProjectFile
import com.jurisgames.toma.model.Sound
import com.jurisgames.toma.model.TextItem
import com.jurisgames.toma.ui.Editor
import com.jurisgames.toma.ui.Media
import com.jurisgames.toma.ui.Pick
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The editor's actions and the project file, without ffmpeg. */
class EditorTest {
    private val p = Project(
        clips = listOf(Clip("C:/v/a.mp4", 500, 3500), Clip("C:/v/b.mp4", 0, 3000, speed = 2.0, hasAudio = false), Clip("C:/v/c.png", 0, 2000, hasAudio = false, still = true)),
        texts = listOf(TextItem("Hola \"tú\"\nsecond line \\ end", 1000, 4000)),
        sounds = listOf(Sound("/v/m.m4a", 2000, 500, 5000, 0.7, 300)),
    )

    @Test fun aProjectFileReadsBackTheSame() {
        assertEquals(p, ProjectFile.read(ProjectFile.write(p)))
        // missing keys take the defaults; unknown ones are skipped
        val q = ProjectFile.read("""{"toma":1,"clips":[{"source":"C:/v/x.mp4","in":0,"out":1000,"new":[1,{"a":null}]}],"later":true}""")
        assertEquals(Project(clips = listOf(Clip("C:/v/x.mp4", 0, 1000))), q) // pinned: the save format reads old/new files
    }

    /** Safety audit TM-1 (2026-11-24): a project someone hands over may only name files on this device. */
    @Test fun aHandedOverProjectNamesOnlyFilesOnThisDevice() {
        for (ok in listOf("C:\\Users\\me\\a.mp4", "D:/v/a.mp4", "/storage/a.mp4", "content://media/external/video/1",
            "file:///data/user/0/com.jurisgames.toma/files/shared/1-0/toma%20share%20a.jpg"))
            assertTrue(ProjectFile.localSource(ok), ok)
        for (bad in listOf("https://example.com/x.mp4", "http://x/y", "\\\\attacker\\share\\a.mp4", "//attacker/share/a.mp4",
            "\\\\?\\C:\\a.mp4", "concat:C:/a.mp4|C:/b.mp4", "subfile,,start,0,end,0,,:C:/a.mp4", "tcp://1.2.3.4:5", "-report",
            "a.mp4", "", "C:/a\n.mp4", "file:C:/a.mp4", "file://attacker/share/a.mp4", "file:////attacker/share/a.mp4",
            "file:///\\\\attacker\\share\\a.mp4"))
            assertFalse(ProjectFile.localSource(bad), bad)
        val r = ProjectFile.readChecked("""{"toma":1,"clips":[{"source":"https://example.com/x.mp4","in":0,"out":1000},
            {"source":"C:/v/a.mp4","in":0,"out":1000}],"sounds":[{"source":"\\\\host\\s\\m.mp3","duration":1000}]}""")
        assertEquals(listOf("C:/v/a.mp4"), r.project.clips.map { it.source }) // pinned: only the local clip is kept
        assertTrue(r.project.sounds.isEmpty())
        assertEquals(2, r.leftOut) // pinned: one clip + one sound left out, and the person is told
    }

    /** Safety audit TM-3: every value inside the editor's own ranges, counts and nesting capped. */
    @Test fun aHandedOverProjectStaysInsideTheEditorsRanges() {
        val texts = (1..600).joinToString(",") { """{"text":"${"w".repeat(2100)}","size":9,"x":-5,"y":7,"color":-1,"start":-9,"duration":-1}""" }
        val q = ProjectFile.read("""{"toma":1,"width":99999,"height":3,"fps":1000,"background":-1,
            "clips":[{"source":"C:/v/a.mp4","in":-50,"out":1e300,"speed":99,"volume":1e9}],
            "sounds":[{"source":"C:/v/m.mp3","duration":5000,"volume":-3,"fade":999999,"start":-1}],"texts":[$texts]}""")
        assertEquals(1080 to 1920, q.width to q.height) // pinned: not one of the editor's frames -> the default
        assertEquals(60, q.fps) // pinned: fps 24..60
        assertEquals(0xFFFFFF, q.background) // pinned: a colour is 0xRRGGBB
        val c = q.clips.single()
        assertEquals(0L, c.sourceIn); assertEquals(4.0, c.speed); assertEquals(2.0, c.volume) // pinned: the editor ranges (speed 0.25..4, volume 0..2)
        assertTrue(c.sourceOut <= 86_400_000L, "a clip is at most a day long")
        val s = q.sounds.single()
        assertEquals(0.0, s.volume); assertEquals(5000L, s.fade); assertEquals(0L, s.start) // pinned: volume 0..2, fade at most 5 s (the slider)
        assertEquals(ProjectFile.MAX_TEXTS, q.texts.size)
        val t = q.texts.first()
        assertEquals(ProjectFile.MAX_TEXT, t.text.length)
        assertEquals(0.2, t.size); assertEquals(0.0, t.x); assertEquals(1.0, t.y); assertEquals(0xFFFFFF, t.color) // pinned: size 0.02..0.2, place 0..1
        assertTrue(t.start >= 0 && t.duration >= 100)
        // a file nested far deeper than ours is refused, not a stack overflow
        assertTrue(runCatching { ProjectFile.read("""{"toma":1,"x":""" + "[".repeat(5000) + "]".repeat(5000) + "}") }.isFailure)
        assertTrue(runCatching { ProjectFile.read("{\"toma\":1,\"x\":\"" + "a".repeat(ProjectFile.MAX_BYTES.toInt()) + "\"}") }.isFailure)
    }

    @Test fun playingFromTheMiddleKeepsWhatIsLeft() {
        val q = p.from(4000) // 1 s into the fast clip (2 s of its source)
        assertEquals(p.length() - 4000, q.length()) // pinned: what is left after the playhead
        assertEquals(2000L, q.clips[0].sourceIn) // pinned: 1 s at double speed
        assertEquals(TextItem("Hola \"tú\"\nsecond line \\ end", 0, 1000), q.texts.single()) // pinned: 4000 + 1000 - 4000
        val s = q.sounds.single()
        assertEquals(0L, s.start) // pinned: it began before the playhead
        assertEquals(2500L, s.sourceIn) // pinned: 500 + the 2 s already played
        assertEquals(3000L, s.duration) // pinned: 5000 - 2000
        assertEquals(p, p.from(0))
        assertTrue(p.from(p.length()).clips.isEmpty())
        assertEquals(p.clips[2].length() - 500, p.from(p.length() - (p.clips[2].length() - 500)).length()) // pinned: a photo keeps its remaining time
    }

    @Test fun thePreviewFrameKeepsTheShape() {
        val q = Project().scaledTo(720)
        assertEquals(404 to 720, q.width to q.height) // pinned: 1080x1920 at 720 tall, even sizes for the encoder
    }

    @Test fun everyChangeCanBeUndoneAndADragIsOneStep() {
        val saves = mutableListOf<Project>()
        val e = Editor(p) { saves += it }
        e.setClip(0, merge = true) { it.copy(speed = 1.5) }
        e.setClip(0, merge = true) { it.copy(speed = 2.0) }
        e.endDrag()
        e.playhead = 1000
        e.split()
        assertEquals(4, e.project.clips.size) // pinned: the split made one more
        e.undo()
        assertEquals(2.0, e.project.clips[0].speed)
        e.undo()
        assertEquals(p, e.project, "the whole drag was one step")
        assertFalse(e.canUndo)
        e.redo(); e.redo()
        assertEquals(4, e.project.clips.size) // pinned: both steps back
        assertEquals(e.project, saves.last(), "saved after every change")
    }

    @Test fun addingThingsPicksSensibleDefaults() {
        val e = Editor()
        e.addMedia(listOf(Media("wide.mp4", 5000, 1920, 1080, true, false), Media("pic.jpg", 0, 800, 800, false, true)))
        assertEquals(1920 to 1080, e.project.width to e.project.height) // pinned: the first clip's shape (16:9)
        assertEquals(5000L + Editor.STILL_MS, e.project.length())
        assertTrue(e.project.clips[1].still)
        e.playhead = 6000
        e.addText()
        assertEquals(Pick.TextAt(0), e.pick)
        assertEquals(6000L, e.project.texts[0].start) // pinned: at the playhead
        assertEquals(2000L, e.project.texts[0].duration) // pinned: up to the end of the video
        e.deletePicked()
        assertTrue(e.project.texts.isEmpty())
    }
}
