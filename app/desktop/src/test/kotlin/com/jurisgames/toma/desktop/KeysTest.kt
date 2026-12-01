package com.jurisgames.toma.desktop

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.ui.Editor
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

/** U-M18 on the desktop: Ctrl + and Ctrl − zoom the timeline like the − / + buttons; not while typing. */
@OptIn(InternalComposeUiApi::class)
class KeysTest {
    private fun down(k: Key, ctrl: Boolean = true) = KeyEvent(k, KeyEventType.KeyDown, isCtrlPressed = ctrl)

    @Test fun ctrlPlusAndMinusZoom() {
        val e = Editor(Project()) { }
        val z0 = e.zoom
        // the keys do exactly what the buttons do
        val b = Editor(Project()) { }
        assertTrue(keys(down(Key.Equals), e)); b.zoomIn(); assertEquals(b.zoom, e.zoom)
        assertTrue(e.zoom > z0)
        assertTrue(keys(down(Key.NumPadAdd), e)); b.zoomIn(); assertEquals(b.zoom, e.zoom)
        assertTrue(keys(down(Key.Minus), e)); assertTrue(keys(down(Key.NumPadSubtract), e))
        assertEquals(z0, e.zoom, 1e-6f)
        repeat(40) { keys(down(Key.Minus), e); b.zoomOut() }
        assertEquals(b.zoom, e.zoom)
        val low = e.zoom
        e.typing = true
        assertTrue(!keys(down(Key.Equals), e), "a text box keeps its keys")
        assertEquals(low, e.zoom)
    }
}
