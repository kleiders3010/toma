package com.jurisgames.toma.export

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

    /** writes the plan's files, runs it; returns ffmpeg's output on failure */
    fun export(plan: FfmpegExport.Plan): Result {
        plan.files.forEach { (path, text) -> File(path).apply { parentFile.mkdirs(); writeText(text) } }
        return run("ffmpeg", plan.args)
    }

    /** what a source file holds: length in ms, picture size, whether it has sound */
    data class Probe(val ms: Long, val width: Int, val height: Int, val hasAudio: Boolean, val fps: Double)

    fun probe(file: String): Probe {
        val r = run("ffprobe", listOf("-v", "error", "-show_entries",
            "format=duration:stream=codec_type,width,height,r_frame_rate", "-of", "default=noprint_wrappers=1", file))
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
