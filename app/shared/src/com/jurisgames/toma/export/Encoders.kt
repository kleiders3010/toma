package com.jurisgames.toma.export

/**
 * Which H.264 encoder makes the video. The app ships an LGPL ffmpeg (no x264): the graphics card's encoder when
 * there is one (fast), else Windows' own (Media Foundation), else OpenH264. The first that really encodes a few
 * frames on this computer wins; x264 is only tried when the ffmpeg in use has it (development builds).
 */
object Encoders {
    val CANDIDATES = listOf("h264_nvenc", "h264_amf", "h264_qsv", "h264_mf", "libopenh264", "libx264")
    const val FALLBACK = "libopenh264"

    /** the encoder's settings for an average [bitrate] (bits/s): every encoder understands a bitrate */
    fun args(encoder: String, bitrate: Long): List<String> {
        val rate = listOf("-b:v", "$bitrate", "-maxrate", "${bitrate * 3 / 2}", "-bufsize", "${bitrate * 2}")
        return listOf("-c:v", encoder) + when (encoder) {
            "h264_nvenc" -> listOf("-preset", "p5", "-rc", "vbr") + rate
            "h264_amf" -> listOf("-quality", "quality", "-rc", "vbr_peak") + rate
            "h264_qsv" -> listOf("-preset", "slow") + rate
            "h264_mf" -> listOf("-rate_control", "pc_vbr", "-scenario", "archive") + rate
            "libx264" -> listOf("-preset", "medium") + rate
            else -> rate
        }
    }

    /** the first candidate that encodes a short clip here (each try takes well under a second) */
    fun pick(run: Runner, candidates: List<String> = CANDIDATES): String? = candidates.firstOrNull { e ->
        runCatching {
            run.run("ffmpeg", listOf("-hide_banner", "-nostdin", "-v", "error", "-f", "lavfi", "-i", "testsrc2=size=320x240:rate=30:duration=0.3") +
                args(e, 1_000_000) + listOf("-pix_fmt", "yuv420p", "-f", "null", "-")).code == 0
        }.getOrDefault(false)
    }
}
