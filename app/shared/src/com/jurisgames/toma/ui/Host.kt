package com.jurisgames.toma.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import com.jurisgames.toma.model.Project
import java.io.File

/** What a picked file holds. [still]: a picture, not a video. */
data class Media(val path: String, val ms: Long, val width: Int, val height: Int, val hasAudio: Boolean, val still: Boolean)

/** Playback of a project: frames arrive with their time on the video (no picture: the host's own surface shows it); [stop] ends it at once. */
interface Player {
    fun play(p: Project, fromMs: Long, onFrame: (ImageBitmap?, Long) -> Unit, onEnd: () -> Unit)
    fun stop()
}

/** What the editor needs from the platform (desktop: ffmpeg + AWT dialogs; Android: Media3 + the system pickers). */
interface Host {
    /** the app's own folder: projects are saved here */
    val appFiles: File
    fun pickMedia(done: (List<String>) -> Unit)
    fun pickSounds(done: (List<String>) -> Unit)
    fun pickProject(done: (String?) -> Unit)
    /**
     * "Save a copy": the person picks where [text] (a .toma project) is written, so it can be kept or opened on another
     * device. [done]: true saved, false it couldn't be written, null the person cancelled.
     */
    fun saveCopy(suggested: String, text: String, done: (Boolean?) -> Unit)
    /** where to save the finished video (null: the person cancelled) */
    fun pickExport(suggested: String, done: (String?) -> Unit)
    fun probe(path: String): Media?
    /** a source's name as the person knows it (a phone's picks are content addresses: their display name) */
    fun name(path: String): String = File(path).name
    /** a small picture of a source at [ms] (the timeline's thumbnails) */
    fun thumb(path: String, ms: Long, still: Boolean, maxSide: Int): ImageBitmap?
    /** the finished video's frame at [ms], text included, at most [maxSide] pixels */
    fun frame(p: Project, ms: Long, maxSide: Int): ImageBitmap?
    val player: Player
    /** a video surface of the platform's own that shows the preview (Android); null: [frame] / [player] pictures */
    val surfaceView: (@Composable (Modifier) -> Unit)? get() = null
    /** with a [surfaceView]: the text over the video at [ms], drawn by the platform the way its export draws it */
    fun textOver(p: Project, ms: Long, maxSide: Int): ImageBitmap? = null
    /** makes the video; [progress] 0..1; [done] gets null when it worked, else what went wrong */
    fun export(p: Project, out: String, high: Boolean, progress: (Double) -> Unit, done: (String?) -> Unit)
    /** stops the export running now and deletes its half-made file; its [export] done is never called (U-M3) */
    fun cancelExport()
    /** where a finished video is, in the person's words ("in your Gallery, in the Toma album"; a folder) (U-M6) */
    fun whereSaved(out: String): String
    /** shows a finished file (the system's player / folder) */
    fun open(path: String)
    /** the system's share sheet for a finished video (WhatsApp, Instagram...); only where [canShare] */
    val canShare: Boolean get() = false
    fun share(path: String) {}
    /** the finished video selected in its folder (a computer); only where [canShowInFolder] */
    val canShowInFolder: Boolean get() = false
    fun showInFolder(path: String) {}
}

val PICTURES = listOf(".jpg", ".jpeg", ".png", ".webp", ".bmp")
val VIDEOS = listOf(".mp4", ".mov", ".mkv", ".webm", ".avi", ".m4v", ".3gp")
val SOUNDS = listOf(".mp3", ".m4a", ".aac", ".wav", ".ogg", ".flac", ".opus")
fun isPicture(path: String) = PICTURES.any { path.lowercase().endsWith(it) }

/**
 * APP-RULES 285 (Cambia U-C8 sweep): media or sounds a picker returned while nobody was waiting (Android recreated
 * the activity while the picker was open, and the callback lived in the old one). The editor adds them when it is up.
 */
object Incoming {
    val media = androidx.compose.runtime.mutableStateListOf<String>()
    val sounds = androidx.compose.runtime.mutableStateListOf<String>()

    fun take(list: MutableList<String>): List<String> = list.toList().also { list.clear() }
}
