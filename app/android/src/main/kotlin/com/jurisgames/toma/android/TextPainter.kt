package com.jurisgames.toma.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.jurisgames.toma.model.Project
import com.jurisgames.toma.model.TextFit

/**
 * Draws the project's text for a moment of the video onto a transparent frame-sized picture: the export lays it
 * over the video (Media3 OverlayEffect) and the preview shows the same picture over the player, so both match.
 * Lines break with [TextFit], like the desktop's export, measured with the same font file.
 */
class TextPainter(private val font: Typeface) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; color = Color.BLACK }

    fun measure(text: String, px: Int): Int { fill.textSize = px.toFloat(); return fill.measureText(text).toInt() }

    /** which texts show at [ms] (their indexes): the picture only changes when this does */
    fun visible(p: Project, ms: Long): List<Int> = p.texts.indices.filter { i -> val t = p.texts[i]; ms >= t.start && ms < t.start + t.duration }

    fun draw(p: Project, which: List<Int>, w: Int = p.width, h: Int = p.height): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val k = w.toFloat() / p.width
        for (i in which) {
            val t = p.texts[i]
            val lay = TextFit.fit(t.text, p.width, (t.size * p.height).toInt(), ::measure)
            val px = lay.px
            val lh = px * TextFit.LINE_SPACING
            val top = t.y * p.height - lay.height() / 2.0
            fill.textSize = px * k; stroke.textSize = px * k
            fill.color = Color.rgb((t.color shr 16) and 255, (t.color shr 8) and 255, t.color and 255)
            stroke.strokeWidth = maxOf(1, px / 12) * 2f * k // drawtext's borderw is drawn both sides of the edge
            val ascent = -fill.fontMetrics.ascent
            lay.lines.forEachIndexed { j, line ->
                if (line.isEmpty()) return@forEachIndexed
                val x = (t.x * p.width) * k - fill.measureText(line) / 2
                val y = (top + j * lh + (lh - px) / 2) * k + ascent
                if (t.outline) c.drawText(line, x.toFloat(), y.toFloat(), stroke)
                c.drawText(line, x.toFloat(), y.toFloat(), fill)
            }
        }
        return bmp
    }
}
