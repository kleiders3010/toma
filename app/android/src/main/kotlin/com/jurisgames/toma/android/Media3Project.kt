package com.jurisgames.toma.android

import android.graphics.Bitmap
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.SpeedParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.jurisgames.toma.model.Project
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A [Project] as a Media3 Composition: the clips one after another in the first sequence (cut, speed, fitted into
 * the frame, volume), each sound in a sequence of its own after a gap (mixed under the clips), and the text as one
 * picture over the whole video that changes when the visible texts do ([withText]; the preview draws the same
 * picture over the player instead).
 */
@UnstableApi
object Media3Project {
    fun composition(p: Project, painter: TextPainter, withText: Boolean): Composition {
        val clips = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO))
        p.clips.forEach { c ->
            val fit = Presentation.createForWidthAndHeight(p.width, p.height, Presentation.LAYOUT_SCALE_TO_FIT)
            val item = if (c.still) {
                EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.parse(c.source)).setImageDurationMs(c.length()).build())
                    .setDurationUs(c.length() * 1000).setFrameRate(p.fps)
                    .setEffects(Effects(emptyList(), listOf(fit)))
            } else {
                val media = MediaItem.Builder().setUri(Uri.parse(c.source)).setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder().setStartPositionMs(c.sourceIn).setEndPositionMs(c.sourceOut).build()).build()
                EditedMediaItem.Builder(media)
                    // CompositionPlayer adds up every item's duration and stops the app on one without it (Media3
                    // 1.11.1 EditedMediaItem.getPresentationDurationUs checkState; found 2026-12-01 on the emulator:
                    // any video in the preview crashed Toma). The clipped part ends at sourceOut, so that is enough.
                    .setDurationUs(c.sourceOut * 1000)
                    .setRemoveAudio(!c.hasAudio)
                    .apply { if (c.speed != 1.0) setSpeed(SpeedParameters(constant(c.speed.toFloat()), true)) }
                    .setEffects(Effects(listOf<AudioProcessor>(Gain(c.volume.toFloat(), 0, c.length())), listOf(fit)))
            }
            clips.addItem(item.build())
        }
        // a clip without sound (or a photo) is silence, not a gap in the sound: the sequence says it carries audio (Builder(trackTypes))
        val sequences = mutableListOf(clips.build())
        p.sounds.forEach { s ->
            val seq = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
            if (s.start > 0) seq.addGap(s.start * 1000)
            val media = MediaItem.Builder().setUri(Uri.parse(s.source)).setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder().setStartPositionMs(s.sourceIn).setEndPositionMs(s.sourceIn + s.duration).build()).build()
            // a duration on every item, as for the clips above (else the preview stops the app the moment a sound is added)
            seq.addItem(EditedMediaItem.Builder(media).setRemoveVideo(true).setDurationUs((s.sourceIn + s.duration) * 1000)
                .setEffects(Effects(listOf<AudioProcessor>(Gain(s.volume.toFloat(), s.fade, s.duration)), emptyList())).build())
            sequences += seq.build()
        }
        val b = Composition.Builder(sequences)
        if (withText && p.texts.isNotEmpty()) b.setEffects(Effects(emptyList(), listOf(OverlayEffect(listOf(TextOverlay(p, painter))))))
        return b.build()
    }

    private fun constant(speed: Float) = object : SpeedProvider {
        override fun getSpeed(timeUs: Long) = speed
        override fun getNextSpeedChangeTimeUs(timeUs: Long) = C.TIME_UNSET
    }

    /** the text picture for each moment, drawn again only when the set of visible texts changes */
    class TextOverlay(private val p: Project, private val painter: TextPainter) : BitmapOverlay() {
        private var key: List<Int>? = null
        private var last: Bitmap? = null
        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            val now = painter.visible(p, presentationTimeUs / 1000)
            if (now != key || last == null) { last?.recycle(); last = painter.draw(p, now); key = now }
            return last!!
        }
    }

    /**
     * Volume, with a fade in and out of [fadeMs] over a piece [lengthMs] long (16-bit sound, which is what Media3
     * hands audio processors after decoding).
     */
    class Gain(private val volume: Float, private val fadeMs: Long, private val lengthMs: Long) : BaseAudioProcessor() {
        private var frames = 0L
        override fun onConfigure(f: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            if (f.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(f)
            return if (volume == 1f && fadeMs <= 0) AudioProcessor.AudioFormat.NOT_SET else f
        }
        override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) { frames = 0 }
        override fun onReset() { frames = 0 }
        override fun queueInput(input: ByteBuffer) {
            val f = inputAudioFormat
            val n = input.remaining()
            val out = replaceOutputBuffer(n).order(ByteOrder.nativeOrder())
            val src = input.order(ByteOrder.nativeOrder())
            val ch = f.channelCount
            while (src.remaining() >= 2 * ch) {
                val ms = frames * 1000 / f.sampleRate
                var g = volume
                if (fadeMs > 0) g *= minOf(1f, ms.toFloat() / fadeMs, (lengthMs - ms).toFloat() / fadeMs).coerceAtLeast(0f)
                repeat(ch) { out.putShort((src.short * g).toInt().coerceIn(-32768, 32767).toShort()) }
                frames++
            }
            out.flip()
        }
    }
}
