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
    /** where clip [i] lands when it is dropped with its middle at [middleMs] (drag to reorder, U-M19): after every
     *  other clip whose middle is earlier */
    fun dropIndex(i: Int, middleMs: Long): Int {
        if (i !in clips.indices) return i
        val s = starts()
        return clips.indices.count { k -> k != i && s[k] + clips[k].length() / 2 < middleMs }
    }
    fun replaceClip(i: Int, c: Clip) = copy(clips = clips.mapIndexed { k, x -> if (k == i) c else x })

    /**
     * The same video, starting at [ms] of this one (playback from the playhead): earlier clips go, the clip under
     * [ms] starts where the playhead is, text and sounds move earlier by [ms] and lose what was before it.
     */
    fun from(ms: Long): Project {
        if (ms <= 0) return this
        val (i, src) = at(ms) ?: return copy(clips = emptyList(), texts = emptyList(), sounds = emptyList())
        val c = clips[i]
        val first = if (c.sourceOut - src < 1) emptyList() else listOf(c.copy(sourceIn = if (c.still) c.sourceIn else src,
            sourceOut = if (c.still) c.sourceIn + (c.sourceOut - src) else c.sourceOut))
        val t = texts.mapNotNull { x ->
            val end = x.start + x.duration
            if (end <= ms) null else x.copy(start = (x.start - ms).coerceAtLeast(0), duration = end - maxOf(x.start, ms))
        }
        val s = sounds.mapNotNull { x ->
            val end = x.start + x.duration
            if (end <= ms) null else {
                val cut = (ms - x.start).coerceAtLeast(0)
                x.copy(start = (x.start - ms).coerceAtLeast(0), sourceIn = x.sourceIn + cut, duration = x.duration - cut)
            }
        }
        return copy(clips = first + clips.drop(i + 1), texts = t, sounds = s)
    }

    /** the same video in a smaller frame (the preview); text sizes are parts of the frame, so they follow */
    fun scaledTo(maxSide: Int): Project {
        val k = maxSide.toDouble() / maxOf(width, height)
        if (k >= 1) return this
        fun even(v: Double) = (v.toInt() / 2 * 2).coerceAtLeast(2)
        return copy(width = even(width * k), height = even(height * k))
    }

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
