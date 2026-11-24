package com.jurisgames.toma.export

import com.jurisgames.toma.model.Project
import com.jurisgames.toma.model.ProjectFile
import com.jurisgames.toma.model.TextFit
import java.io.File
import java.util.Locale

/**
 * Turns a [Project] into one ffmpeg run (the desktop exporter): every clip is cut, sped up or slowed down, fitted
 * into the frame and joined; text is drawn at its times; extra sounds are mixed under the clips' own sound.
 * The filter graph goes in a file (no quoting on the command line) and each text in its own file (no escaping of
 * what people type). No watermark, ever.
 */
class FfmpegExport(private val fontFile: String, private val measure: (String, Int) -> Int, private val encoder: String = Encoders.FALLBACK) {
    /**
     * What to run: ffmpeg's [args], the text [files] to write first (path to content), the folder ffmpeg runs in
     * ([dir], the work folder) and the [font] to copy there. The graph names the font and the text files by plain
     * names inside [dir], so no user's path (a profile like O'Brien, brackets, commas) ever goes into the filter
     * language (safety audit TM-8, 2026-11-24).
     */
    data class Plan(val args: List<String>, val files: Map<String, String>, val dir: String = "", val font: String? = null)

    fun plan(p: Project, out: String, work: File, quality: Quality = Quality.HIGH): Plan =
        build(p, work, pic = true, snd = true) { v, a -> listOf("-map", "[$v]", "-map", "[$a]") +
            Encoders.args(encoder, quality.bitrate(p)) +
            listOf("-pix_fmt", "yuv420p", "-r", "${p.fps}", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart",
                "-t", sec(p.length()), "-progress", "pipe:1", out) }

    /** the preview's picture: raw RGBA frames of [p]'s size on ffmpeg's output, [p.fps] a second */
    fun pictures(p: Project, work: File): Plan =
        build(p, work, pic = true, snd = false) { v, _ -> listOf("-map", "[$v]", "-f", "rawvideo", "-pix_fmt", "rgba", "-t", sec(p.length()), "pipe:1") }

    /** the preview's sound: 48 kHz stereo 16-bit on ffmpeg's output */
    fun sound(p: Project, work: File): Plan =
        build(p, work, pic = false, snd = true) { _, a -> listOf("-map", "[$a]", "-f", "s16le", "-ar", "48000", "-ac", "2", "-t", sec(p.length()), "pipe:1") }

    /**
     * The graph for [p]: [pic] builds the picture half, [snd] the sound half (the preview runs each on its own;
     * ffmpeg refuses a graph with an output nobody takes, and building only what is used halves its work).
     */
    private fun build(p: Project, work: File, pic: Boolean, snd: Boolean, tail: (String, String) -> List<String>): Plan {
        require(p.clips.isNotEmpty()) { "nothing to export" }
        val args = mutableListOf("-hide_banner", "-y", "-nostdin")
        val files = linkedMapOf<String, String>()
        val g = StringBuilder()
        val w = p.width; val h = p.height
        val bg = "0x%06X".format(p.background)
        // inputs: clips first, then sounds
        // every input: a file on this device, read only through ffmpeg's file protocol (safety audit TM-1)
        fun input(src: String): List<String> {
            require(ProjectFile.localSource(src)) { "not a file on this device: $src" }
            return listOf("-protocol_whitelist", "file", "-i", src)
        }
        p.clips.forEach { c ->
            if (c.still) args += listOf("-loop", "1", "-framerate", "${p.fps}", "-t", sec(c.length())) + input(c.source)
            else args += listOf("-ss", sec(c.sourceIn), "-t", sec(c.sourceOut - c.sourceIn + 100)) + input(c.source) // seek in the file: never decode what is cut off
        }
        if (snd) p.sounds.forEach { s -> args += listOf("-ss", sec(s.sourceIn), "-t", sec(s.duration + 100)) + input(s.source) }
        p.clips.forEachIndexed { i, c ->
            if (pic) {
                val cut = if (c.still) "" else "trim=duration=${sec(c.sourceOut - c.sourceIn)},"
                g.append("[$i:v]${cut}setpts=(PTS-STARTPTS)/${num(c.speed)},")
                    .append("scale=$w:$h:force_original_aspect_ratio=decrease,pad=$w:$h:(ow-iw)/2:(oh-ih)/2:color=$bg,")
                    .append("setsar=1,fps=${p.fps},format=yuv420p[v$i];\n")
            }
            if (!snd) return@forEachIndexed
            if (c.hasAudio && !c.still) {
                g.append("[$i:a]atrim=duration=${sec(c.sourceOut - c.sourceIn)},asetpts=PTS-STARTPTS,")
                    .append(tempo(c.speed)).append("volume=${num(c.volume)},")
            } else {
                g.append("anullsrc=r=48000:cl=stereo,atrim=duration=${sec(c.length())},")
            }
            // every piece the same length as its picture, so the join never drifts
            g.append("aformat=sample_rates=48000:channel_layouts=stereo,apad,atrim=duration=${sec(c.length())}[a$i];\n")
        }
        p.clips.indices.forEach { g.append((if (pic) "[v$it]" else "") + (if (snd) "[a$it]" else "")) }
        g.append("concat=n=${p.clips.size}:v=${if (pic) 1 else 0}:a=${if (snd) 1 else 0}" + (if (pic) "[vc]" else "") + (if (snd) "[ac]" else "") + ";\n")
        var v = "vc"
        if (pic) p.texts.forEachIndexed { k, t ->
            val lay = TextFit.fit(t.text, w, (t.size * h).toInt(), measure)
            val px = lay.px
            val lh = px * TextFit.LINE_SPACING
            val top = t.y * h - lay.height() / 2.0
            val border = if (t.outline) ":borderw=${(px / 12).coerceAtLeast(1)}:bordercolor=black" else ""
            lay.lines.forEachIndexed { j, line ->
                if (line.isEmpty()) return@forEachIndexed
                val f = File(work, "text${k}_$j.txt")
                files[f.path] = line
                val y = (top + j * lh + (lh - px) / 2).toInt()
                val o = "t${k}_$j"
                g.append("[$v]drawtext=fontfile=${esc(FONT)}:textfile=${esc(f.name)}:expansion=none:fontsize=$px:fontcolor=0x%06X".format(t.color))
                    .append(border)
                    .append(":x=(w*${num(t.x)})-text_w/2:y=$y")
                    .append(":enable='between(t,${sec(t.start)},${sec(t.start + t.duration)})'[$o];\n")
                v = o
            }
        }
        var a = "ac"
        if (snd && p.sounds.isNotEmpty()) {
            val n = p.clips.size
            p.sounds.forEachIndexed { k, s ->
                val fade = if (s.fade > 0) ",afade=t=in:d=${sec(s.fade)},afade=t=out:st=${sec((s.duration - s.fade).coerceAtLeast(0))}:d=${sec(s.fade)}" else ""
                g.append("[${n + k}:a]atrim=duration=${sec(s.duration)},asetpts=PTS-STARTPTS,")
                    .append("aformat=sample_rates=48000:channel_layouts=stereo,volume=${num(s.volume)}$fade,")
                    .append("adelay=${s.start}:all=1[s$k];\n")
            }
            g.append("[$a]")
            p.sounds.indices.forEach { g.append("[s$it]") }
            g.append("amix=inputs=${p.sounds.size + 1}:duration=first:normalize=0[am];\n")
            a = "am"
        }
        val graph = File(work, "graph.txt")
        files[graph.path] = g.toString().trimEnd(';', '\n')
        args += listOf("-/filter_complex", graph.path)
        args += tail(v, a)
        return Plan(args, files, work.path, fontFile)
    }

    /** bits per pixel of each frame: HIGH is about 11 Mbit/s for 1080x1920 at 30 fps (what phones record at) */
    enum class Quality(val bitsPerPixel: Double) {
        DRAFT(0.07), HIGH(0.18);
        fun bitrate(p: Project): Long = (p.width.toLong() * p.height * p.fps * bitsPerPixel).toLong()
    }

    companion object {
        fun sec(ms: Long) = String.format(Locale.ROOT, "%.3f", ms / 1000.0)
        fun num(d: Double) = String.format(Locale.ROOT, "%.4f", d).trimEnd('0').trimEnd('.')
        /** atempo takes 0.5..2 per step: chain steps for 0.25..4 */
        fun tempo(speed: Double): String {
            if (speed == 1.0) return ""
            val steps = mutableListOf<Double>()
            var s = speed
            while (s > 2.0) { steps += 2.0; s /= 2.0 }
            while (s < 0.5) { steps += 0.5; s /= 0.5 }
            steps += s
            return steps.joinToString("") { "atempo=${num(it)}," }
        }
        /** the font's name inside the work folder (Plan.font is copied there) */
        const val FONT = "font.ttf"
        /** a name inside the filter graph: forward slashes, colons escaped, quoted (our own plain names only, see Plan) */
        fun esc(path: String) = "'" + path.replace('\\', '/').replace(":", "\\:").replace("'", "") + "'"
    }
}
