package com.jurisgames.toma.ui

/**
 * Why an export failed, in plain words with what to do next (UX review U-M5, APP-RULES 137/150). The engine's own
 * text (Media3's error code, the end of ffmpeg's log) is only shown behind "Technical details"; the feedback form
 * gets [Why.key] alone, never the raw text (it can hold the names of the person's files).
 */
object ExportErrors {
    enum class Why(val key: String, val words: String) {
        Missing("missing", "One of the videos, photos or sounds can't be found any more (was it moved or deleted?). Add it again, then export."),
        Unreadable("unreadable", "One of the videos, photos or sounds can't be read on this device (it may be 4K, HDR or an unusual kind of file). Try a smaller copy of it."),
        Space("space", "There isn't enough free space for the video. Free some space, then export again."),
        NotAllowed("not-allowed", "Toma isn't allowed to save there. Choose another folder."),
        Encoder("encoder", "This device couldn't make a video of this size. Close other apps and try again; if it keeps happening, send feedback."),
        Other("other", "Something went wrong while making the video. Try again; if it happens again, tap Send feedback."),
    }

    fun why(raw: String): Why {
        val r = raw.lowercase()
        return when {
            "no space" in r || "enospc" in r || "disk full" in r || "not enough space" in r -> Why.Space
            "no such file" in r || "file_not_found" in r || "filenotfound" in r || "io_file_not_found" in r || "does not exist" in r -> Why.Missing
            "permission denied" in r || "access is denied" in r || "no_permission" in r || "read-only" in r -> Why.NotAllowed
            "decoder" in r || "decoding" in r || "invalid data found" in r || "unsupported" in r || "could not find codec" in r || "parsing_container" in r -> Why.Unreadable
            "encoder" in r || "encoding" in r || "error while opening encoder" in r -> Why.Encoder
            else -> Why.Other
        }
    }
}
