package com.jurisgames.toma.export

import com.jurisgames.toma.model.ProjectFile
import java.io.File

/** Runs ffmpeg / ffprobe from [dir] (empty: from PATH). */
class Runner(private val dir: String = "") {
    private fun exe(name: String) = if (dir.isEmpty()) name else File(dir, name).path

    data class Result(val code: Int, val out: String)

    fun run(tool: String, args: List<String>): Result {
        val p = ProcessBuilder(listOf(exe(tool)) + args).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        return Result(p.waitFor(), out)
    }

    /** writes the plan's files and puts the font in its folder; the process to start, run in that folder */
    private fun write(plan: FfmpegExport.Plan): ProcessBuilder {
        plan.files.forEach { (path, text) -> File(path).apply { parentFile.mkdirs(); writeText(text) } }
        val pb = ProcessBuilder(listOf(exe("ffmpeg")) + plan.args)
        if (plan.dir.isNotEmpty()) {
            val dir = File(plan.dir).apply { mkdirs() }
            plan.font?.let { f -> val to = File(dir, FfmpegExport.FONT); if (to.length() != File(f).length()) File(f).copyTo(to, overwrite = true) }
            pb.directory(dir)
        }
        return pb
    }

    /** writes the plan's files, runs it; [progress] hears how much of [lengthMs] is done; ffmpeg's output on failure */
    fun export(plan: FfmpegExport.Plan, lengthMs: Long = 0, progress: (Double) -> Unit = {}, started: (Process) -> Unit = {}): Result {
        val p = write(plan).redirectErrorStream(true).start()
        started(p) // so Cancel can stop it
        val tail = ArrayDeque<String>()
        p.inputStream.bufferedReader().forEachLine { l ->
            if (l.startsWith("out_time_us=") && lengthMs > 0) l.substringAfter('=').toLongOrNull()?.let { progress((it / 1000.0 / lengthMs).coerceIn(0.0, 1.0)) }
            else if (!l.contains('=') || l.startsWith("[")) { tail.addLast(l); if (tail.size > 60) tail.removeFirst() }
        }
        return Result(p.waitFor(), tail.joinToString("\n"))
    }

    /** starts a plan whose output is a stream (the preview); what ffmpeg says goes to [log] */
    fun stream(plan: FfmpegExport.Plan, log: File): Process {
        val pb = write(plan)
        // the command next to its log, only when debugging (-Dtoma.debug): it holds every source's path (audit TM-4)
        if (System.getProperty("toma.debug") != null)
            runCatching { File(log.parentFile, log.nameWithoutExtension + "-args.txt").writeText(plan.args.joinToString("\n")) }
        return pb.redirectError(log).start()
    }

    /** one picture of [file] at [ms] (a still picture: its only one), at most [maxSide] pixels, as PNG bytes */
    fun picture(file: String, ms: Long, maxSide: Int, still: Boolean): ByteArray? {
        if (!ProjectFile.localSource(file)) return null // only files on this device (audit TM-1)
        val seek = if (still) emptyList() else listOf("-ss", FfmpegExport.sec(ms))
        val p = ProcessBuilder(listOf(exe("ffmpeg"), "-hide_banner", "-nostdin", "-v", "error") + seek + listOf("-protocol_whitelist", "file", "-i", file, "-frames:v", "1",
            "-vf", "scale=$maxSide:$maxSide:force_original_aspect_ratio=decrease", "-f", "image2pipe", "-c:v", "png", "pipe:1"))
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val bytes = p.inputStream.readBytes()
        return if (p.waitFor() == 0 && bytes.isNotEmpty()) bytes else null
    }

    /** what a source file holds: length in ms, picture size, whether it has sound */
    data class Probe(val ms: Long, val width: Int, val height: Int, val hasAudio: Boolean, val fps: Double)

    fun probe(file: String): Probe {
        require(ProjectFile.localSource(file)) { "not a file on this device" } // audit TM-1
        val r = run("ffprobe", listOf("-v", "error", "-show_entries",
            "format=duration:stream=codec_type,width,height,r_frame_rate", "-of", "default=noprint_wrappers=1",
            "-protocol_whitelist", "file", "-i", file))
        require(r.code == 0) { "can't read $file" }
        val kv = r.out.lines().mapNotNull { l -> l.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }
        val w = kv.firstOrNull { it.first == "width" }?.second?.toIntOrNull() ?: 0
        val h = kv.firstOrNull { it.first == "height" }?.second?.toIntOrNull() ?: 0
        val dur = kv.lastOrNull { it.first == "duration" }?.second?.toDoubleOrNull() ?: 0.0
        val rate = kv.firstOrNull { it.first == "r_frame_rate" }?.second?.split('/')?.let {
            val a = it[0].toDoubleOrNull() ?: 0.0; val b = it.getOrNull(1)?.toDoubleOrNull() ?: 1.0
            if (b == 0.0) 0.0 else a / b
        } ?: 0.0
        return Probe((dur * 1000).toLong(), w, h, kv.any { it == "codec_type" to "audio" }, rate)
    }
}
