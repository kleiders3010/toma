package com.jurisgames.toma.desktop

import com.jurisgames.toma.model.Clip
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.ui.Editor
import com.jurisgames.toma.ui.Pick
import com.jurisgames.toma.ui.tr
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WordsTest {
    /** every word on screen has its Spanish (the 1.0.2 UX review added ~70): a tr("...") without one fails here */
    @Test fun everyWordHasItsSpanish() {
        val words = File("../shared/src/com/jurisgames/toma/ui/Words.kt").readText()
        val src = (File("../shared/src").walk() + File("src/main").walk()).filter { it.extension == "kt" && it.name != "Words.kt" }
        val used = src.flatMap { f -> Regex("""\btr\("((?:[^"\\]|\\.)*)"\)""").findAll(f.readText()).map { it.groupValues[1] } }.toSet()
        assertTrue(used.size > 60, "the words were found (${used.size})")
        // an entry can wrap after its "to"
        val missing = used.filter { w -> !Regex(Regex.escape("\"$w\" to") + "\\s").containsMatchIn(words) }
        assertTrue(missing.isEmpty(), "no Spanish for: $missing")
    }

    /** U-M13 (APP-RULES 208): the word Toma puts into the person's video is in their language */
    @Test fun aNewTextIsInThePersonsLanguage() {
        val e = Editor(Project(clips = listOf(Clip("C:/v/a.mp4", 0, 3000))))
        e.addText()
        assertEquals(tr("Text"), e.project.texts.single().text) // pinned: the default text is the translated word
    }

    /** U-M8: trimming at the playhead, in the clip's own time (speed counted) */
    @Test fun trimToThePlayhead() {
        val e = Editor(Project(clips = listOf(Clip("C:/v/a.mp4", 1000, 7000, speed = 2.0), Clip("C:/v/b.mp4", 0, 3000))))
        // clip 1 plays 6 s of source at 2x = 3000 ms on the video; 1500 ms in = 3000 ms into its source part
        e.playhead = 1500
        e.trimHere(0, start = true)
        assertEquals(4000, e.project.clips[0].sourceIn) // pinned: 1000 + 1500 * 2
        assertEquals(0, e.playhead, "the playhead stays on the same picture: now the clip's start")
        e.playhead = 1000 // 2000 ms of source after the new start
        e.trimHere(0, start = false)
        assertEquals(6000, e.project.clips[0].sourceOut) // pinned: 4000 + 1000 * 2
        assertEquals(Pick.ClipAt(0), e.pick)
        e.undo(); e.undo()
        assertEquals(1000, e.project.clips[0].sourceIn, "each trim is one undo step") // pinned: the clip as it was made above
    }
}
