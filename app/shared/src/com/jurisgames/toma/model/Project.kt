package com.jurisgames.toma.model

/**
 * A video project: one main row of clips played one after another, text on top at set times, and extra sound
 * (music, a voice-over) under it. Times are milliseconds on the finished video unless a name says "source".
 * Plain data: saved as a file on the device, read by the preview and by both exporters (ffmpeg on desktop,
 * Media3 on Android).
 */
data class Project(
    val width: Int = 1080,
    val height: Int = 1920,
    val fps: Int = 30,
    val clips: List<Clip> = emptyList(),
    val texts: List<TextItem> = emptyList(),
    val sounds: List<Sound> = emptyList(),
    /** colour behind a clip that doesn't fill the frame, as 0xRRGGBB */
    val background: Int = 0x000000,
) {
    /** where each clip starts on the finished video */
    fun starts(): List<Long> {
        var t = 0L
        return clips.map { c -> t.also { t += c.length() } }
    }
    fun length(): Long = clips.sumOf { it.length() }

    /** the clip under a moment of the finished video, and the moment inside its source */
    fun at(ms: Long): Pair<Int, Long>? {
        var t = 0L
        clips.forEachIndexed { i, c ->
            val len = c.length()
            if (ms < t + len) return i to (c.sourceIn + ((ms - t) * c.speed).toLong())
            t += len
        }
        return null
    }

    /** splits the clip under [ms] in two at that moment (nothing happens on a clip's very edge) */
    fun splitAt(ms: Long): Project {
        val (i, src) = at(ms) ?: return this
        val c = clips[i]
        if (src - c.sourceIn < MIN_CLIP || c.sourceOut - src < MIN_CLIP) return this
        val a = c.copy(sourceOut = src)
        val b = c.copy(sourceIn = src)
        return copy(clips = clips.take(i) + a + b + clips.drop(i + 1))
    }

    fun removeClip(i: Int) = copy(clips = clips.filterIndexed { k, _ -> k != i })
    fun moveClip(from: Int, to: Int): Project {
        if (from !in clips.indices || to !in clips.indices || from == to) return this
        val m = clips.toMutableList()
        m.add(to, m.removeAt(from))
        return copy(clips = m)
    }
    fun replaceClip(i: Int, c: Clip) = copy(clips = clips.mapIndexed { k, x -> if (k == i) c else x })

    companion object {
        const val MIN_CLIP = 100L
        /** the frame shapes people pick from (width x height) */
        val RATIOS = listOf("9:16" to (1080 to 1920), "16:9" to (1920 to 1080), "1:1" to (1080 to 1080), "4:5" to (1080 to 1350))
    }
}

/** A piece of a source video (or a still picture shown for a while). */
data class Clip(
    val source: String,
    /** where the piece starts and ends inside the source */
    val sourceIn: Long,
    val sourceOut: Long,
    /** 0.25 .. 4: 2 plays twice as fast (half as long) */
    val speed: Double = 1.0,
    /** 0 .. 2 */
    val volume: Double = 1.0,
    val hasAudio: Boolean = true,
    val still: Boolean = false,
) {
    init {
        require(sourceOut > sourceIn) { "a clip ends after it starts" }
        require(speed in 0.25..4.0) { "speed between 0.25 and 4" }
    }
    /** how long it plays on the finished video */
    fun length(): Long = ((sourceOut - sourceIn) / speed).toLong()
}

/** Words on the video from [start] for [duration] ms. [x] and [y] are the centre, 0..1 of the frame. */
data class TextItem(
    val text: String,
    val start: Long,
    val duration: Long,
    val x: Double = 0.5,
    val y: Double = 0.8,
    /** height of a line, as a part of the frame's height */
    val size: Double = 0.05,
    val color: Int = 0xFFFFFF,
    val outline: Boolean = true,
)

/** Extra sound starting at [start] on the finished video, from [sourceIn] inside its file, for [duration] ms. */
data class Sound(
    val source: String,
    val start: Long,
    val sourceIn: Long = 0,
    val duration: Long,
    val volume: Double = 1.0,
    /** fade in and out, ms */
    val fade: Long = 0,
)
