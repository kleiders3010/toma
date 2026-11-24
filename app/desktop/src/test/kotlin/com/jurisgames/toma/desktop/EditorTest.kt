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
        clips = listOf(Clip("a.mp4", 500, 3500), Clip("b.mp4", 0, 3000, speed = 2.0, hasAudio = false), Clip("c.png", 0, 2000, hasAudio = false, still = true)),
        texts = listOf(TextItem("Hola \"tú\"\nsecond line \\ end", 1000, 4000)),
        sounds = listOf(Sound("m.m4a", 2000, 500, 5000, 0.7, 300)),
    )

    @Test fun aProjectFileReadsBackTheSame() {
        assertEquals(p, ProjectFile.read(ProjectFile.write(p)))
        // missing keys take the defaults; unknown ones are skipped
        val q = ProjectFile.read("""{"toma":1,"clips":[{"source":"x.mp4","in":0,"out":1000,"new":[1,{"a":null}]}],"later":true}""")
        assertEquals(Project(clips = listOf(Clip("x.mp4", 0, 1000))), q) // pinned: the save format reads old/new files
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
