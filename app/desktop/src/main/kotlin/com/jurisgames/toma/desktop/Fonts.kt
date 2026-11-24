package com.jurisgames.toma.desktop

import java.awt.Font
import java.awt.font.FontRenderContext
import java.io.File

/**
 * Text widths from the font file ffmpeg draws with: AWT at a size of N is an em of N pixels, the same as
 * drawtext's fontsize, so the lines break where the export draws them.
 */
fun fontMeasure(fontFile: String): (String, Int) -> Int {
    val base = Font.createFont(Font.TRUETYPE_FONT, File(fontFile))
    val frc = FontRenderContext(null, true, true)
    val sized = HashMap<Int, Font>()
    return { text, px -> sized.getOrPut(px) { base.deriveFont(px.toFloat()) }.getStringBounds(text, frc).width.toInt() }
}
