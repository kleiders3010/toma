package com.jurisgames.toma.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.jurisgames.toma.model.Clip
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.ui.AppTheme
import com.jurisgames.toma.ui.Editor
import com.jurisgames.toma.ui.TomaApp
import java.io.File
import java.nio.file.Files
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Guard (2026-11-24: the first store shots had Delete, 4:5, "+ Music or sound" and "Send feedback" cut off at a phone's
 * right edge): on a small phone (360 dp wide) every button of the editor is wholly on the screen, in the language the
 * tests run in (this PC's: Spanish, the longer words).
 */
class PhoneFitTest {
    @get:Rule val rule = createComposeRule()

    @Test fun everyButtonFitsAPhoneScreen() {
        val home = Files.createTempDirectory("toma-fit").toFile()
        System.setProperty("toma.home", File(home, "home").path)
        // a clip, so the clip-only buttons are drawn as they are when editing (the file need not exist for the layout)
        val editor = Editor(Project(clips = listOf(Clip(File(home, "a.mp4").path, 0, 3000))))
        rule.setContent { Box(Modifier.requiredSize(360.dp, 760.dp)) { AppTheme { TomaApp(DesktopHost { null }, editor) } } }
        rule.waitForIdle()
        val width = with(rule.density) { 360.dp.toPx() }
        val buttons = rule.onRoot().fetchSemanticsNode().let { root ->
            fun all(n: androidx.compose.ui.semantics.SemanticsNode): List<androidx.compose.ui.semantics.SemanticsNode> = listOf(n) + n.children.flatMap(::all)
            all(root).filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Button }
        }
        assertTrue(buttons.size >= 8, "the editor's buttons were found (${buttons.size})")
        // positionInRoot + size, not boundsInRoot: that one is clipped by a scrolling row, so a cut-off button looked fine
        val out = buttons.filter { it.positionInRoot.x + it.size.width > width + 0.5f || it.positionInRoot.x < -0.5f }
            .map { (it.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "?") + " at x " + it.positionInRoot.x + " w " + it.size.width }
        assertTrue(out.isEmpty(), "buttons past the screen's edge: $out")
        // 2026-11-24 (Papeles review U-P4, swept to every app): the Papeles Spanish store picture showed "Más grande"
        // as "M / ás / gr / an / de" with nothing past the edge. A text on more lines than it has words had a word broken.
        val broken = rule.onRoot().fetchSemanticsNode().let { root ->
            fun all(n: androidx.compose.ui.semantics.SemanticsNode): List<androidx.compose.ui.semantics.SemanticsNode> = listOf(n) + n.children.flatMap(::all)
            all(root).mapNotNull { n ->
                val get = n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action ?: return@mapNotNull null
                val res = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                if (get(res) != true) return@mapNotNull null
                val r = res.firstOrNull() ?: return@mapNotNull null
                val text = r.layoutInput.text.text
                val words = text.split(Regex("\\s+")).count { it.isNotEmpty() }
                if (words > 0 && r.lineCount > words) "\"$text\" (${r.lineCount} lines, $words words)" else null
            }
        }
        assertTrue(broken.isEmpty(), "words broken across lines: $broken")
    }
}
