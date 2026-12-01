package com.jurisgames.toma.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jurisgames.toma.model.Clip
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.model.Sound
import com.jurisgames.toma.model.TextItem

/** What is picked on the timeline. */
sealed interface Pick {
    data class ClipAt(val i: Int) : Pick
    data class TextAt(val i: Int) : Pick
    data class SoundAt(val i: Int) : Pick
}

/**
 * The editor's state: the project, the playhead, what is picked, and undo / redo. Every change goes through
 * [change], so each one can be undone and the project is saved after it.
 */
class Editor(start: Project = Project(), private val saved: (Project) -> Unit = {}) {
    var project by mutableStateOf(start); private set
    var playhead by mutableStateOf(0L)
    var pick by mutableStateOf<Pick?>(null)
    private val undo = ArrayDeque<Project>()
    private val redo = ArrayDeque<Project>()
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set
    /** what each source holds (length for trimming), filled as files are added or a project is opened */
    val media = HashMap<String, Media>()
    /** the keys' hooks: Space plays / pauses (set by the screen); keys are off while a text box has the keyboard */
    var togglePlay: (() -> Unit)? = null
    var typing = false
    /** a video is being made (closing the window asks first, U-M25) */
    var exporting by mutableStateOf(false)
    /** the timeline's zoom, dp per ms */
    var zoom by mutableStateOf(0.08f)
    /** the − / + buttons and Ctrl − / Ctrl + (a pinch goes anywhere between the same ends) */
    fun zoomIn() { zoom = (zoom * 1.5f).coerceAtMost(0.4f) }
    fun zoomOut() { zoom = (zoom / 1.5f).coerceAtLeast(0.01f) }
    /** a source's name as the person knows it (Android: the file's display name, not its content address) */
    var names: (String) -> String = { java.io.File(it).name }

    /**
     * [merge]: a slider being dragged changes the project many times a second; those changes are one undo step
     * (the step before the drag began).
     */
    fun change(merge: Boolean = false, f: (Project) -> Project) {
        val next = f(project)
        if (next == project) return
        if (!merge || undo.isEmpty() || !lastWasMerge) { undo.addLast(project); if (undo.size > 200) undo.removeFirst() }
        lastWasMerge = merge
        redo.clear()
        project = next
        fix()
    }
    private var lastWasMerge = false
    /** a drag ended: the next change is its own undo step */
    fun endDrag() { lastWasMerge = false }

    fun undo() { undo.removeLastOrNull()?.let { redo.addLast(project); project = it; lastWasMerge = false; fix() } }
    fun redo() { redo.removeLastOrNull()?.let { undo.addLast(project); project = it; lastWasMerge = false; fix() } }

    fun load(p: Project) { undo.clear(); redo.clear(); project = p; playhead = 0; pick = null; fix() }

    private fun fix() {
        canUndo = undo.isNotEmpty(); canRedo = redo.isNotEmpty()
        playhead = playhead.coerceIn(0, maxOf(0, project.length() - 1))
        pick = when (val k = pick) {
            is Pick.ClipAt -> k.takeIf { it.i in project.clips.indices }
            is Pick.TextAt -> k.takeIf { it.i in project.texts.indices }
            is Pick.SoundAt -> k.takeIf { it.i in project.sounds.indices }
            null -> null
        }
        saved(project)
    }

    // ---- the editor's actions ----

    fun addMedia(list: List<Media>) {
        if (list.isEmpty()) return
        list.forEach { media[it.path] = it }
        change { p -> p.copy(clips = p.clips + list.map { m ->
            if (m.still) Clip(m.path, 0, STILL_MS, hasAudio = false, still = true) else Clip(m.path, 0, maxOf(m.ms, Project.MIN_CLIP), hasAudio = m.hasAudio)
        }) }
        if (project.clips.size == list.size) fitFrameTo(list.first())
    }

    /** the first thing added sets the frame's shape to the closest of the usual ones */
    private fun fitFrameTo(m: Media) {
        if (m.width <= 0 || m.height <= 0) return
        val r = m.width.toDouble() / m.height
        val best = Project.RATIOS.minByOrNull { (_, wh) -> kotlin.math.abs(kotlin.math.ln(wh.first.toDouble() / wh.second / r)) } ?: return
        change(merge = true) { it.copy(width = best.second.first, height = best.second.second) }
    }

    fun addText() {
        val p = project
        val start = playhead.coerceAtMost(maxOf(0, p.length() - 500))
        // in the person's language: this word goes into their video (U-M13, APP-RULES 208)
        change { it.copy(texts = it.texts + TextItem(tr("Text"), start, minOf(3000, maxOf(500, p.length() - start)), size = 0.06)) }
        pick = Pick.TextAt(project.texts.size - 1)
    }

    fun addSounds(list: List<Media>) {
        if (list.isEmpty()) return
        list.forEach { media[it.path] = it }
        val at = playhead
        change { p -> p.copy(sounds = p.sounds + list.map { m ->
            Sound(m.path, at, 0, duration = minOf(m.ms, maxOf(1000, p.length() - at)))
        }) }
        pick = Pick.SoundAt(project.sounds.size - 1)
    }

    fun split() { change { it.splitAt(playhead) } }

    /**
     * Trims clip [i] at the playhead (U-M8): [start] cuts what is before it, else what is after it. The playhead stays
     * on the same picture of the clip.
     */
    fun trimHere(i: Int, start: Boolean) {
        val p = project
        val c = p.clips.getOrNull(i) ?: return
        val inClip = playhead - p.starts()[i]
        if (inClip !in 0 until c.length()) return
        val at = c.sourceIn + (inClip * c.speed).toLong() // where the playhead is in the source file
        setClip(i, false) {
            if (start) it.copy(sourceIn = at.coerceAtMost(it.sourceOut - Project.MIN_CLIP))
            else it.copy(sourceOut = at.coerceAtLeast(it.sourceIn + Project.MIN_CLIP))
        }
        if (start) playhead = project.starts()[i]
        pick = Pick.ClipAt(i)
    }

    fun deletePicked() {
        when (val k = pick) {
            is Pick.ClipAt -> change { it.removeClip(k.i) }
            is Pick.TextAt -> change { it.copy(texts = it.texts.filterIndexed { j, _ -> j != k.i }) }
            is Pick.SoundAt -> change { it.copy(sounds = it.sounds.filterIndexed { j, _ -> j != k.i }) }
            null -> {}
        }
        pick = null
    }

    fun moveClip(i: Int, by: Int) {
        val to = i + by
        if (to !in project.clips.indices) return
        change { it.moveClip(i, to) }
        pick = Pick.ClipAt(to)
    }

    /** a clip dragged to a new place (U-M19): one Undo step; the playhead goes to where it now starts */
    fun moveClipTo(i: Int, to: Int) {
        if (i !in project.clips.indices) return
        if (to != i && to in project.clips.indices) change { it.moveClip(i, to) }
        val at = if (to in project.clips.indices) to else i
        pick = Pick.ClipAt(at)
        playhead = project.starts()[at]
    }

    fun duplicateClip(i: Int) {
        val c = project.clips.getOrNull(i) ?: return
        change { it.copy(clips = it.clips.take(i + 1) + c + it.clips.drop(i + 1)) }
        pick = Pick.ClipAt(i + 1)
    }

    fun setClip(i: Int, merge: Boolean, f: (Clip) -> Clip) = change(merge) { p ->
        val c = p.clips.getOrNull(i) ?: return@change p
        runCatching { f(c) }.getOrNull()?.let { p.replaceClip(i, it) } ?: p
    }
    fun setText(i: Int, merge: Boolean, f: (TextItem) -> TextItem) = change(merge) { p ->
        p.copy(texts = p.texts.mapIndexed { j, t -> if (j == i) f(t) else t })
    }
    fun setSound(i: Int, merge: Boolean, f: (Sound) -> Sound) = change(merge) { p ->
        p.copy(sounds = p.sounds.mapIndexed { j, s -> if (j == i) f(s) else s })
    }

    companion object {
        /** how long a picture shows when added */
        const val STILL_MS = 3000L
        val SPEEDS = listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0, 4.0)
    }
}
