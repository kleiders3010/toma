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
    /** where to save the finished video (null: the person cancelled) */
    fun pickExport(suggested: String, done: (String?) -> Unit)
    fun probe(path: String): Media?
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
    /** shows a finished file (the system's player / folder) */
    fun open(path: String)
}

val PICTURES = listOf(".jpg", ".jpeg", ".png", ".webp", ".bmp")
val VIDEOS = listOf(".mp4", ".mov", ".mkv", ".webm", ".avi", ".m4v", ".3gp")
val SOUNDS = listOf(".mp3", ".m4a", ".aac", ".wav", ".ogg", ".flac", ".opus")
fun isPicture(path: String) = PICTURES.any { path.lowercase().endsWith(it) }
