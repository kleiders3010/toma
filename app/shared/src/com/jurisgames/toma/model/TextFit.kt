package com.jurisgames.toma.model

/**
 * Lays words out inside the frame: lines break between words so no line is wider than [MAX_WIDTH] of the frame,
 * and when a single word is still too wide the size goes down until it fits. The preview and both exporters use
 * this, so the words break in the same places everywhere.
 */
object TextFit {
    /** the widest a line may be, as a part of the frame's width */
    const val MAX_WIDTH = 0.9
    const val LINE_SPACING = 1.2
    const val MIN_PX = 8

    data class Layout(val lines: List<String>, val px: Int) {
        /** height of the block of lines */
        fun height() = (px * LINE_SPACING * lines.size).toInt()
    }

    /**
     * [measure] gives a text's width in pixels at a size in pixels (the font's own metrics on each platform).
     * The person's own line breaks are kept.
     */
    fun fit(text: String, frameWidth: Int, px: Int, measure: (String, Int) -> Int): Layout {
        val room = (frameWidth * MAX_WIDTH).toInt()
        val words = text.lines().flatMap { it.split(' ').filter(String::isNotEmpty) }
        var size = px.coerceAtLeast(MIN_PX)
        while (size > MIN_PX && words.any { measure(it, size) > room }) size = (size * 0.9).toInt().coerceAtLeast(MIN_PX)
        val out = mutableListOf<String>()
        for (para in text.lines()) {
            var line = ""
            for (w in para.split(' ').filter(String::isNotEmpty)) {
                val next = if (line.isEmpty()) w else "$line $w"
                if (line.isNotEmpty() && measure(next, size) > room) { out += line; line = w } else line = next
            }
            out += line
        }
        while (out.size > 1 && out.last().isEmpty()) out.removeAt(out.size - 1)
        return Layout(out, size)
    }
}
