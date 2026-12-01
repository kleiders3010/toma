package com.jurisgames.toma.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.unit.dp
import com.jurisgames.toma.model.Clip
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.ui.AppTheme
import com.jurisgames.toma.ui.Editor
import com.jurisgames.toma.ui.ExportErrors
import com.jurisgames.toma.ui.Host
import com.jurisgames.toma.ui.Pick
import com.jurisgames.toma.ui.Projects
import com.jurisgames.toma.ui.TomaApp
import com.jurisgames.toma.ui.tr
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test

/** The UX review's high findings, on the real screen: U-M1/2 (My videos), U-M3 (Cancel), U-M4 (tap seeks), U-M5, U-M6. */
class FlowsTest {
    @get:Rule val rule = createComposeRule()

    /** the real desktop host, except the export: it waits for the test to finish it */
    private class Fake(d: DesktopHost) : Host by d {
        var finish: ((String?) -> Unit)? = null
        var cancelled = 0
        var picks = listOf<String>()
        override fun pickMedia(done: (List<String>) -> Unit) = done(picks)
        override fun pickExport(suggested: String, done: (String?) -> Unit) = done("C:/out/toma-video.mp4")
        override fun export(p: Project, out: String, high: Boolean, progress: (Double) -> Unit, done: (String?) -> Unit) { finish = done }
        override fun cancelExport() { cancelled++ }
    }

    private val home = Files.createTempDirectory("toma-flows").toFile().also { System.setProperty("toma.home", File(it, "home").path) }
    private val two = Project(clips = listOf(Clip(File(home, "a.mp4").path, 0, 3000), Clip(File(home, "b.mp4").path, 0, 3000)))

    private fun start(p: Project = two, wide: Boolean = true): Triple<Fake, Editor, Projects> {
        val host = Fake(DesktopHost { null })
        val store = Projects(File(home, "store"))
        store.write(p)
        val editor = Editor(p, store::write)
        rule.setContent { Box(Modifier.requiredSize(if (wide) 1000.dp else 360.dp, if (wide) 760.dp else 740.dp)) { AppTheme { TomaApp(host, editor, store) } } }
        rule.waitForIdle()
        return Triple(host, editor, store)
    }

    @Test fun newKeepsTheOldVideoInMyVideos() {
        val (_, editor, store) = start()
        rule.onNodeWithTag("myVideos").performClick()
        rule.onNodeWithTag("newVideo").performClick()
        rule.waitForIdle()
        assertTrue(editor.project.clips.isEmpty(), "a new, empty video is open")
        assertEquals(2, store.list().size, "files: ${store.dir.listFiles()?.map { it.name + " " + it.length() }}") // pinned: the first video and the new one
        rule.onNodeWithTag("myVideos").performClick()
        rule.waitForIdle()
        val rows = rule.onAllNodesWithTag("project", useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(2, rows.size, rule.onAllNodesWithTag("projectList").fetchSemanticsNodes().joinToString { it.config.toString() }) // pinned: both are listed
        rule.onNode(hasTestTag("project") and hasText("2 " + tr("videos or photos"), substring = true)).performClick() // the first one
        rule.waitForIdle()
        assertEquals(two, editor.project, "the first video opens again, all of it")
        // pinned: the new video had nothing in it, so once left it isn't listed (no pile of empty projects)
        assertEquals(listOf(two), store.list().map { it.project })
    }

    // U-M22: Android's picker has no title, so the empty sound lane says a video's sound counts too; gone once used
    @Test fun theEmptySoundLaneSaysWhatItTakes() {
        val (_, editor, _) = start(wide = false)
        rule.onNodeWithTag("laneHint", useUnmergedTree = true).assertExists()
        rule.onNodeWithText(tr("Music, a sound, or the sound of a video"), useUnmergedTree = true).assertExists()
        editor.change { it.copy(sounds = listOf(com.jurisgames.toma.model.Sound(File(home, "s.mp3").path, 0, duration = 2000))) }
        rule.waitForIdle()
        rule.onNodeWithTag("laneHint", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun aTapOnAClipSeeksToTheFinger() {
        val (_, editor, _) = start()
        // default zoom 0.08 dp per ms: 120 dp in = 1500 ms, halfway into the first clip; the clip row starts 28 dp down
        val px = with(rule.density) { Offset(120.dp.toPx(), 50.dp.toPx()) }
        rule.onNodeWithTag("timeline").performTouchInput { click(px) }
        rule.waitForIdle()
        assertTrue(editor.playhead in 1400..1600, "the playhead went to the finger, not the clip's start: ${editor.playhead}")
        assertEquals(Pick.ClipAt(0), editor.pick)
        val px2 = with(rule.density) { Offset(320.dp.toPx(), 50.dp.toPx()) } // 4000 ms: the second clip
        rule.onNodeWithTag("timeline").performTouchInput { click(px2) }
        rule.waitForIdle()
        assertTrue(editor.playhead in 3900..4100, "${editor.playhead}")
        assertEquals(Pick.ClipAt(1), editor.pick)
    }

    /** U-M18: two fingers spreading on the timeline zoom in, pinching zooms out; one finger still taps to seek */
    @Test fun aPinchZoomsTheTimeline() {
        val (_, editor, _) = start()
        val z0 = editor.zoom
        rule.onNodeWithTag("timelineView").performTouchInput {
            pinch(Offset(centerX - 20f, centerY), Offset(centerX - 200f, centerY), Offset(centerX + 20f, centerY), Offset(centerX + 200f, centerY))
        }
        rule.waitForIdle()
        assertTrue(editor.zoom > z0 * 2, "spread: zoomed in (${editor.zoom} from $z0)")
        val z1 = editor.zoom
        rule.onNodeWithTag("timelineView").performTouchInput {
            pinch(Offset(centerX - 200f, centerY), Offset(centerX - 20f, centerY), Offset(centerX + 200f, centerY), Offset(centerX + 20f, centerY))
        }
        rule.waitForIdle()
        assertTrue(editor.zoom < z1 / 2, "pinch: zoomed out (${editor.zoom} from $z1)")
        assertTrue(editor.zoom in 0.01f..0.4f)
        // after the pinch, one finger still seeks (nothing was left "pinching")
        editor.zoom = 0.08f
        rule.waitForIdle()
        rule.onNodeWithTag("timeline").performTouchInput { click(with(rule.density) { Offset(120.dp.toPx(), 50.dp.toPx()) }) }
        rule.waitForIdle()
        assertTrue(editor.playhead in 1400..1600, "${editor.playhead}")
    }

    /** U-M19: hold a clip and drag it past the next one; a plain tap still only seeks and picks */
    @Test fun aHeldClipIsDraggedToANewPlace() {
        val (_, editor, _) = start()
        val first = editor.project.clips[0].source
        rule.onNodeWithTag("clip0").performTouchInput {
            down(center); advanceEventTime(1000); moveBy(Offset(60f, 0f)); moveBy(Offset(60f, 0f))
            moveBy(Offset(with(rule.density) { 240.dp.toPx() }, 0f)); up()
        }
        rule.waitForIdle()
        assertEquals(first, editor.project.clips[1].source, "the held clip moved after the other one")
        assertEquals(Pick.ClipAt(1), editor.pick)
        assertEquals(editor.project.starts()[1], editor.playhead, "the playhead went to where it starts now")
        editor.undo(); rule.waitForIdle()
        assertEquals(first, editor.project.clips[0].source, "one Undo puts it back")
        // a short drag that doesn't reach the middle of the next clip leaves the order alone
        rule.onNodeWithTag("clip0").performTouchInput { down(center); advanceEventTime(1000); moveBy(Offset(20f, 0f)); up() }
        rule.waitForIdle()
        assertEquals(first, editor.project.clips[0].source)
        assertTrue(rule.onAllNodesWithTag("dropMarker").fetchSemanticsNodes().isEmpty(), "the marker goes when the finger lifts")
        val q = editor.project; val middle = q.starts()[1] + q.clips[1].length() / 2
        assertEquals(1, q.dropIndex(0, middle + 100), "pinned: past the next clip's middle it goes after it")
        assertEquals(0, q.dropIndex(0, middle - 100), "pinned: before its middle it stays")
    }

    /** export: the size step first (U-M16), then the export itself */
    private fun export(size: Int = 1080) {
        rule.onNodeWithTag("export").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("size$size").performClick()
        rule.onNodeWithTag("exportGo").performClick()
        rule.waitForIdle()
    }

    @Test fun onAPhoneTheVideoGetsTheRoom() {
        // APP-RULES 211 / U-M7: the preview's frame area is at least ~40% of a small phone's height with nothing picked
        val (_, editor, _) = start(wide = false)
        val screen = with(rule.density) { 740.dp.toPx() }
        // the area the video is drawn in (it keeps its shape inside it)
        val area = rule.onNodeWithTag("previewArea").fetchSemanticsNode().size.height / screen
        assertTrue(area >= 0.40f, "the preview's area is ${area} of the screen (rule 211: ~40%)") // pinned: rule 211
        editor.pick = Pick.ClipAt(0)
        rule.waitForIdle()
        val picked = rule.onNodeWithTag("previewArea").fetchSemanticsNode().size.height / screen
        assertTrue(picked >= 0.30f, "with the panel open the preview's area is $picked") // pinned: the panel is capped at 24%
    }

    @Test fun aButtonThatNeedsAClipSaysSo() {
        start(Project())
        rule.onNodeWithTag("addText").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(tr("Add a video or photo first.")).assertExists() // U-M15: never a grey button with no reason
    }

    @Test fun aFileThatCantBeReadIsNamed() {
        val (host, editor, _) = start(Project())
        host.picks = listOf(File(home, "broken-clip.mp4").path) // doesn't exist: can't be read
        rule.onNodeWithTag("addMedia").performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("broken-clip.mp4", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(editor.project.clips.isEmpty())
    }

    /** APP-RULES 285: media picked while Android recreated the app arrive through the inbox and go through the same add. */
    @Test fun mediaPickedWhileTheAppWasRecreatedIsAdded() {
        start(Project())
        com.jurisgames.toma.ui.Incoming.media += File(home, "late-clip.mp4").path // doesn't exist: the add names it
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("late-clip.mp4", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(com.jurisgames.toma.ui.Incoming.media.isEmpty(), "the editor emptied the inbox")
    }

    @Test fun timelineItemsHaveNamesForTalkBack() {
        start()
        rule.onNode(hasContentDescription(tr("Clip") + " 1", substring = true)).assertExists()
        rule.onNode(hasContentDescription(tr("Clip") + " 2", substring = true)).assertExists()
    }

    @Test fun anExportCanBeCancelledAndItsLateEndIsIgnored() {
        val (host, _, _) = start()
        export()
        rule.onNodeWithTag("exporting").assertExists()
        rule.onNodeWithTag("cancelExport").performClick()
        rule.waitForIdle()
        assertEquals(1, host.cancelled)
        rule.onNodeWithTag("exporting").assertDoesNotExist()
        host.finish!!.invoke(null) // the engine ends after the Cancel: nothing is shown
        rule.waitForIdle()
        rule.onNodeWithTag("ready").assertDoesNotExist()
    }

    @Test fun aFailedExportSaysWhatHappenedInPlainWords() {
        val (host, _, _) = start()
        export()
        rule.waitForIdle()
        host.finish!!.invoke("[in#0 @ 0x1] C:/v/a.mp4: No such file or directory")
        rule.waitForIdle()
        rule.onNodeWithTag("failed").assertExists()
        rule.onNode(hasText(tr(ExportErrors.Why.Missing.words))).assertExists()
        rule.onNode(hasText("No such file", substring = true)).assertDoesNotExist() // the engine's text only behind Technical details
        rule.onNodeWithText(tr("Technical details")).performClick()
        rule.waitForIdle()
        rule.onNode(hasText("No such file", substring = true)).assertExists()
    }

    @Test fun aFinishedVideoSaysWhereItIs() {
        val (host, _, _) = start()
        export()
        rule.waitForIdle()
        host.finish!!.invoke(null)
        rule.waitForIdle()
        rule.onNodeWithTag("ready").assertExists()
        rule.onNode(hasText(File("C:/out").absolutePath, substring = true)).assertExists()
        rule.onNodeWithText(tr("Show in folder")).assertExists()
    }
}
