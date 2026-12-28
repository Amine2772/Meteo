package fr.meteomeru.app.util

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import fr.meteomeru.app.R
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Immutable bank of decoded 32 kHz PCM-16 field recordings used by [FourLayerWeatherDsp]
 * for hybrid real-sample + procedural synthesis. All buffers are read-only at render time
 * (zero heap allocations in `renderBlock`).
 */
internal class WeatherAudioSampleBank(
    val thunderClips: List<ShortArray> = emptyList(),
    val rainSoftLoop: ShortArray? = null,
    val rainSteadyLoop: ShortArray? = null,
    val windLoop: ShortArray? = null,
    val birdsLoop: ShortArray? = null,
    val cricketsLoop: ShortArray? = null,
    val windLoopRight: ShortArray? = null,
    val hailLoop: ShortArray? = null,
    val birdsLoopRight: ShortArray? = null,
    val cricketsLoopRight: ShortArray? = null
) {
    val isLoaded: Boolean =
        thunderClips.isNotEmpty() ||
            (rainSoftLoop != null && rainSoftLoop.isNotEmpty()) ||
            (rainSteadyLoop != null && rainSteadyLoop.isNotEmpty()) ||
            (windLoop != null && windLoop.isNotEmpty()) ||
            (hailLoop != null && hailLoop.isNotEmpty()) ||
            (birdsLoop != null && birdsLoop.isNotEmpty()) ||
            (cricketsLoop != null && cricketsLoop.isNotEmpty())

    companion object {
        val EMPTY = WeatherAudioSampleBank()
    }
}

/**
 * Off-main-thread decoder converting bundled OGG Vorbis resources (`res/raw/sfx_*.ogg`) into
 * compact 32 kHz [ShortArray] buffers via Android's [MediaExtractor] + [MediaCodec].
 * Falls back gracefully to [WeatherAudioSampleBank.EMPTY] when decoding is unavailable
 * (e.g., JVM / Robolectric unit tests).
 */
internal object WeatherAudioSampleLoader {
    private const val MAX_THUNDER_SEC = 20
    private const val MAX_LOOP_SEC = 18
    private const val LOOP_CROSSFADE_MS = 450
    private const val MAX_EMPTY_POLLS = 500
    private const val PEAK_CAP_TARGET = 30_146f
    private const val MIN_SOURCE_SAMPLE_RATE = 8_000
    private const val MAX_SOURCE_SAMPLE_RATE = 192_000
    private const val MAX_SOURCE_CHANNELS = 8
    private const val MAX_DECODED_INTERLEAVED_SAMPLES = 16_000_000

    /**
     * Converts normalized IEEE-754 PCM float samples (`[-1f..1f]`) to signed PCM-16 with
     * NaN/Infinity clamping so Android 14+/OEM codecs emitting `ENCODING_PCM_FLOAT` never
     * produce full-scale white noise.
     */
    internal fun convertPcmFloatToPcm16(
        srcFloats: FloatArray,
        count: Int,
        dst: ShortArray,
        dstOffset: Int = 0
    ): Int {
        val safeCount = count.coerceIn(0, minOf(srcFloats.size, (dst.size - dstOffset).coerceAtLeast(0)))
        for (i in 0 until safeCount) {
            val f = srcFloats[i]
            val sample = if (f.isFinite()) {
                (f.coerceIn(-1f, 1f) * 32767f)
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            } else {
                0
            }
            dst[dstOffset + i] = sample.toShort()
        }
        return safeCount
    }

    internal fun isSupportedPcmEncoding(encoding: Int): Boolean =
        encoding == AudioFormat.ENCODING_PCM_16BIT || encoding == AudioFormat.ENCODING_PCM_FLOAT

    private class DecodedRawPcm(
        val interleaved: ShortArray,
        val frameCount: Int,
        val channels: Int,
        val sourceSampleRate: Int
    )

    fun loadFromResources(
        context: Context,
        targetSampleRate: Int = 32_000
    ): WeatherAudioSampleBank {
        val safeRate = targetSampleRate.coerceAtLeast(8_000)
        val crossfadeSamples = (safeRate * LOOP_CROSSFADE_MS / 1000).coerceAtLeast(64)
        val thunderMax = safeRate * MAX_THUNDER_SEC
        val loopMax = safeRate * MAX_LOOP_SEC

        return runQuietlyOrDefault(WeatherAudioSampleBank.EMPTY) {
            val thunder = listOfNotNull(
                decodeRawOggToMonoPcm16(context, R.raw.sfx_thunder_1, safeRate, thunderMax),
                decodeRawOggToMonoPcm16(context, R.raw.sfx_thunder_2, safeRate, thunderMax),
                decodeRawOggToMonoPcm16(context, R.raw.sfx_thunder_3, safeRate, thunderMax)
            )
            val rainSoft = decodeRawOggToMonoPcm16(context, R.raw.sfx_rain_soft, safeRate, loopMax)
                ?.let { applySeamlessLoopCrossfade(it, crossfadeSamples) }
            val rainSteady = decodeRawOggToMonoPcm16(context, R.raw.sfx_rain_steady, safeRate, loopMax)
                ?.let { applySeamlessLoopCrossfade(it, crossfadeSamples) }
            val windStereo = decodeRawOggToStereoPcm16(context, R.raw.sfx_wind_bed, safeRate, loopMax)
                ?.let { (left, right) ->
                    applySeamlessLoopCrossfade(left, crossfadeSamples) to
                        right?.let { applySeamlessLoopCrossfade(it, crossfadeSamples) }
                }
            val hail = decodeRawOggToMonoPcm16(context, R.raw.sfx_hail, safeRate, loopMax)
                ?.let { applySeamlessLoopCrossfade(it, crossfadeSamples) }
            val birdsStereo = decodeRawOggToStereoPcm16(context, R.raw.sfx_birds, safeRate, loopMax)
                ?.let { (left, right) ->
                    applySeamlessLoopCrossfade(left, crossfadeSamples) to
                        right?.let { applySeamlessLoopCrossfade(it, crossfadeSamples) }
                }
            val cricketsStereo = decodeRawOggToStereoPcm16(context, R.raw.sfx_crickets, safeRate, loopMax)
                ?.let { (left, right) ->
                    applySeamlessLoopCrossfade(left, crossfadeSamples) to
                        right?.let { applySeamlessLoopCrossfade(it, crossfadeSamples) }
                }

            WeatherAudioSampleBank(
                thunderClips = thunder,
                rainSoftLoop = rainSoft,
                rainSteadyLoop = rainSteady,
                windLoop = windStereo?.first,
                birdsLoop = birdsStereo?.first,
                cricketsLoop = cricketsStereo?.first,
                windLoopRight = windStereo?.second,
                hailLoop = hail,
                birdsLoopRight = birdsStereo?.second,
                cricketsLoopRight = cricketsStereo?.second
            )
        }
    }

    /**
     * Downmixes interleaved PCM-16 samples to mono and linearly resamples from [sourceSampleRate]
     * to [targetSampleRate], capped at [maxOutputSamples]. Applies a 2nd-order Butterworth
     * anti-aliasing low-pass filter before decimation when [sourceSampleRate] > [targetSampleRate].
     */
    internal fun resampleAndDownmixToMonoPcm16(
        interleaved: ShortArray,
        frameCount: Int,
        channels: Int,
        sourceSampleRate: Int,
        targetSampleRate: Int,
        maxOutputSamples: Int
    ): ShortArray {
        val safeChannels = channels.coerceAtLeast(1)
        val safeFrames = frameCount.coerceIn(0, interleaved.size / safeChannels)
        if (safeFrames <= 0 || sourceSampleRate <= 0 || targetSampleRate <= 0 || maxOutputSamples <= 0) {
            return ShortArray(0)
        }

        val monoSrc = FloatArray(safeFrames)
        val invCh = 1f / safeChannels.toFloat()
        for (i in 0 until safeFrames) {
            var sum = 0f
            val base = i * safeChannels
            for (c in 0 until safeChannels) {
                sum += interleaved[base + c].toFloat()
            }
            monoSrc[i] = sum * invCh
        }

        if (sourceSampleRate > targetSampleRate) {
            applyButterworthLowPassInPlace(
                samples = monoSrc,
                sampleRate = sourceSampleRate.toDouble(),
                cutoffHz = (targetSampleRate * 0.45).coerceIn(100.0, sourceSampleRate * 0.48)
            )
        }

        val outCount = if (sourceSampleRate == targetSampleRate) {
            safeFrames.coerceAtMost(maxOutputSamples)
        } else {
            ((safeFrames.toLong() * targetSampleRate.toLong()) / sourceSampleRate.toLong())
                .toInt()
                .coerceIn(1, maxOutputSamples)
        }

        val out = ShortArray(outCount)
        if (sourceSampleRate == targetSampleRate) {
            for (i in 0 until outCount) {
                out[i] = monoSrc[i].roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            return out
        }

        val step = sourceSampleRate.toDouble() / targetSampleRate.toDouble()
        for (i in 0 until outCount) {
            val pos = i * step
            val i0 = pos.toInt().coerceIn(0, safeFrames - 1)
            val i1 = (i0 + 1).coerceIn(0, safeFrames - 1)
            val frac = (pos - i0).toFloat()
            val sample = monoSrc[i0] + (monoSrc[i1] - monoSrc[i0]) * frac
            out[i] = sample.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    /**
     * In-place 2nd-order Butterworth low-pass biquad (Q = 1/sqrt(2)) for anti-aliasing before
     * decimation. Delay states are initialized to `samples[0]` so DC/constant signals show
     * zero startup transient.
     */
    private fun applyButterworthLowPassInPlace(
        samples: FloatArray,
        sampleRate: Double,
        cutoffHz: Double
    ) {
        if (samples.isEmpty() || sampleRate <= 0.0 || cutoffHz <= 0.0) return
        val omega = 2.0 * PI * cutoffHz / sampleRate
        val sinW = sin(omega)
        val cosW = cos(omega)
        val alpha = sinW / (2.0 * (1.0 / sqrt(2.0)))
        val a0 = 1.0 + alpha
        val b0 = ((1.0 - cosW) * 0.5 / a0).toFloat()
        val b1 = ((1.0 - cosW) / a0).toFloat()
        val b2 = b0
        val a1 = (-2.0 * cosW / a0).toFloat()
        val a2 = ((1.0 - alpha) / a0).toFloat()

        var x1 = samples[0]
        var x2 = samples[0]
        var y1 = samples[0]
        var y2 = samples[0]
        for (i in samples.indices) {
            val x0 = samples[i]
            val y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            samples[i] = y0
            x2 = x1
            x1 = x0
            y2 = y1
            y1 = y0
        }
    }

    /**
     * Folds the last [fadeSamples] into the head of the loop using an equal-power
     * (`cos`/`sin`) crossfade window, trimming the tail so wrapping from `out.lastIndex`
     * back to `0` is click-free with constant RMS energy on uncorrelated textures.
     */
    internal fun applySeamlessLoopCrossfade(samples: ShortArray, fadeSamples: Int): ShortArray {
        val maxFade = samples.size / 4
        val fade = fadeSamples.coerceIn(0, maxFade)
        if (fade < 8 || samples.size <= fade * 2) return samples

        val bodyLen = samples.size - fade
        val out = ShortArray(bodyLen)
        System.arraycopy(samples, 0, out, 0, bodyLen)
        val halfPi = PI * 0.5
        for (i in 0 until fade) {
            val angle = (i.toDouble() / fade.toDouble()) * halfPi
            val tailGain = cos(angle).toFloat()
            val headGain = sin(angle).toFloat()
            val head = samples[i].toFloat()
            val tail = samples[bodyLen + i].toFloat()
            val blended = tail * tailGain + head * headGain
            out[i] = blended.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    /**
     * Applies a shared peak cap to both stereo channels so stereo balance is preserved.
     */
    internal fun normalizeStereoPeakSafety(
        left: ShortArray,
        right: ShortArray
    ): Pair<ShortArray, ShortArray>? {
        if (left.isEmpty() || right.isEmpty()) return null
        var peak = 0
        for (s in left) {
            val a = abs(s.toInt())
            if (a > peak) peak = a
        }
        for (s in right) {
            val a = abs(s.toInt())
            if (a > peak) peak = a
        }
        if (peak <= 0) return null
        if (peak > PEAK_CAP_TARGET) {
            val scale = PEAK_CAP_TARGET / peak.toFloat()
            for (i in left.indices) {
                left[i] = (left[i] * scale).roundToInt().toShort()
            }
            for (i in right.indices) {
                right[i] = (right[i] * scale).roundToInt().toShort()
            }
        }
        return left to right
    }

    private fun decodeRawOggToStereoPcm16(
        context: Context,
        rawResId: Int,
        targetSampleRate: Int,
        maxOutputSamples: Int
    ): Pair<ShortArray, ShortArray?>? {
        val decoded = decodeRawOggInterleaved(context, rawResId, targetSampleRate, maxOutputSamples)
            ?: return null
        if (decoded.channels < 2) {
            val mono = resampleAndDownmixToMonoPcm16(
                interleaved = decoded.interleaved,
                frameCount = decoded.frameCount,
                channels = decoded.channels,
                sourceSampleRate = decoded.sourceSampleRate,
                targetSampleRate = targetSampleRate,
                maxOutputSamples = maxOutputSamples
            )
            val safe = normalizePeakSafety(mono) ?: return null
            return safe to null
        }
        val leftSrc = ShortArray(decoded.frameCount)
        val rightSrc = ShortArray(decoded.frameCount)
        for (i in 0 until decoded.frameCount) {
            val base = i * decoded.channels
            leftSrc[i] = decoded.interleaved[base]
            rightSrc[i] = decoded.interleaved[base + 1]
        }
        val leftRes = resampleAndDownmixToMonoPcm16(
            interleaved = leftSrc,
            frameCount = decoded.frameCount,
            channels = 1,
            sourceSampleRate = decoded.sourceSampleRate,
            targetSampleRate = targetSampleRate,
            maxOutputSamples = maxOutputSamples
        )
        val rightRes = resampleAndDownmixToMonoPcm16(
            interleaved = rightSrc,
            frameCount = decoded.frameCount,
            channels = 1,
            sourceSampleRate = decoded.sourceSampleRate,
            targetSampleRate = targetSampleRate,
            maxOutputSamples = maxOutputSamples
        )
        return normalizeStereoPeakSafety(leftRes, rightRes)
    }

    private fun decodeRawOggToMonoPcm16(
        context: Context,
        rawResId: Int,
        targetSampleRate: Int,
        maxOutputSamples: Int
    ): ShortArray? {
        val decoded = decodeRawOggInterleaved(context, rawResId, targetSampleRate, maxOutputSamples)
            ?: return null
        val resampled = resampleAndDownmixToMonoPcm16(
            interleaved = decoded.interleaved,
            frameCount = decoded.frameCount,
            channels = decoded.channels,
            sourceSampleRate = decoded.sourceSampleRate,
            targetSampleRate = targetSampleRate,
            maxOutputSamples = maxOutputSamples
        )
        return normalizePeakSafety(resampled)
    }

    private fun decodeRawOggInterleaved(
        context: Context,
        rawResId: Int,
        targetSampleRate: Int,
        maxOutputSamples: Int
    ): DecodedRawPcm? {
        var afd: android.content.res.AssetFileDescriptor? = null
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        return try {
            afd = context.resources.openRawResourceFd(rawResId) ?: return null
            extractor = MediaExtractor()
            extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)

            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = trackFormat
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) return null

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            if (!format.containsKey(MediaFormat.KEY_SAMPLE_RATE) || !format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                return null
            }
            var sourceSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            if (sourceSampleRate !in MIN_SOURCE_SAMPLE_RATE..MAX_SOURCE_SAMPLE_RATE ||
                channels !in 1..MAX_SOURCE_CHANNELS
            ) {
                return null
            }
            var pcmEncoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }
            if (!isSupportedPcmEncoding(pcmEncoding)) return null

            var maxSourceSamples = ((maxOutputSamples.toLong() * sourceSampleRate.toLong()) / targetSampleRate.toLong())
                .coerceIn(targetSampleRate.toLong(), MAX_DECODED_INTERLEAVED_SAMPLES.toLong())
                .toInt()

            extractor.selectTrack(audioTrackIndex)
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var maxInterleaved = (maxSourceSamples.toLong() * channels.toLong())
                .coerceIn(1L, MAX_DECODED_INTERLEAVED_SAMPLES.toLong())
                .toInt()
            val initialCap = (sourceSampleRate.toLong() * channels.toLong() * 2L)
                .coerceIn(1L, maxInterleaved.toLong())
                .toInt()
            var collected = ShortArray(initialCap)
            var collectedCount = 0
            var floatScratch = FloatArray(0)
            var inputDone = false
            var outputDone = false
            var emptyPolls = 0
            val timeoutUs = 10_000L

            while (!outputDone && collectedCount < maxInterleaved && emptyPolls < MAX_EMPTY_POLLS) {
                var madeProgress = false
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(timeoutUs)
                    if (inIndex >= 0) {
                        val inBuf = codec.getInputBuffer(inIndex)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize <= 0) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val sampleTime = extractor.sampleTime.coerceAtLeast(0L)
                                val hasMore = extractor.advance()
                                val flags = if (hasMore) 0 else MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                codec.queueInputBuffer(inIndex, 0, sampleSize, sampleTime, flags)
                                if (!hasMore) {
                                    inputDone = true
                                }
                            }
                            madeProgress = true
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            val nextRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            if (nextRate !in MIN_SOURCE_SAMPLE_RATE..MAX_SOURCE_SAMPLE_RATE) return null
                            sourceSampleRate = nextRate
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            val nextChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            if (nextChannels !in 1..MAX_SOURCE_CHANNELS) return null
                            channels = nextChannels
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            val nextEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            if (!isSupportedPcmEncoding(nextEncoding)) return null
                            pcmEncoding = nextEncoding
                        }
                        maxSourceSamples = ((maxOutputSamples.toLong() * sourceSampleRate.toLong()) / targetSampleRate.toLong())
                            .coerceIn(targetSampleRate.toLong(), MAX_DECODED_INTERLEAVED_SAMPLES.toLong())
                            .toInt()
                        maxInterleaved = (maxSourceSamples.toLong() * channels.toLong())
                            .coerceIn(1L, MAX_DECODED_INTERLEAVED_SAMPLES.toLong())
                            .toInt()
                        madeProgress = true
                    }
                    outIndex >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIndex)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val ordered = outBuf.order(ByteOrder.LITTLE_ENDIAN)
                            if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                val floatBuf = ordered.asFloatBuffer()
                                val chunkSize = floatBuf.remaining().coerceAtMost(maxInterleaved - collectedCount)
                                if (chunkSize > 0) {
                                    val needed = collectedCount + chunkSize
                                    if (needed > collected.size) {
                                        val newSize = maxOf(needed, (collected.size * 2).coerceAtMost(maxInterleaved))
                                        collected = collected.copyOf(newSize)
                                    }
                                    if (floatScratch.size < chunkSize) {
                                        floatScratch = FloatArray(chunkSize)
                                    }
                                    floatBuf.get(floatScratch, 0, chunkSize)
                                    convertPcmFloatToPcm16(floatScratch, chunkSize, collected, collectedCount)
                                    collectedCount += chunkSize
                                    madeProgress = true
                                }
                            } else {
                                val shortBuf = ordered.asShortBuffer()
                                val chunkSize = shortBuf.remaining().coerceAtMost(maxInterleaved - collectedCount)
                                if (chunkSize > 0) {
                                    val needed = collectedCount + chunkSize
                                    if (needed > collected.size) {
                                        val newSize = maxOf(needed, (collected.size * 2).coerceAtMost(maxInterleaved))
                                        collected = collected.copyOf(newSize)
                                    }
                                    shortBuf.get(collected, collectedCount, chunkSize)
                                    collectedCount += chunkSize
                                    madeProgress = true
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                            madeProgress = true
                        }
                    }
                }
                if (madeProgress) {
                    emptyPolls = 0
                } else {
                    emptyPolls++
                }
            }

            if (collectedCount <= 0) return null
            val frameCount = collectedCount / channels
            if (frameCount <= 0) return null
            DecodedRawPcm(
                interleaved = collected,
                frameCount = frameCount,
                channels = channels,
                sourceSampleRate = sourceSampleRate
            )
        } catch (_: Throwable) {
            null
        } finally {
            runQuietlyOrDefault(Unit) { codec?.stop() }
            runQuietlyOrDefault(Unit) { codec?.release() }
            runQuietlyOrDefault(Unit) { extractor?.release() }
            runQuietlyOrDefault(Unit) { afd?.close() }
        }
    }

    private fun normalizePeakSafety(samples: ShortArray): ShortArray? {
        if (samples.isEmpty()) return null
        var peak = 0
        for (s in samples) {
            val a = abs(s.toInt())
            if (a > peak) peak = a
        }
        if (peak <= 0) return null
        if (peak > PEAK_CAP_TARGET) {
            val scale = PEAK_CAP_TARGET / peak.toFloat()
            for (i in samples.indices) {
                samples[i] = (samples[i] * scale).roundToInt().toShort()
            }
        }
        return samples
    }

    private inline fun <T> runQuietlyOrDefault(default: T, block: () -> T): T = try {
        block()
    } catch (_: Throwable) {
        default
    }
}
