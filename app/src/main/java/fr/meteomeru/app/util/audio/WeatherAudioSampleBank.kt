package fr.meteomeru.app.util

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import fr.meteomeru.app.R
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Immutable bank of decoded 32 kHz mono PCM-16 field recordings used by [FourLayerWeatherDsp]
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
    val hailLoop: ShortArray? = null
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
 * compact 32 kHz mono [ShortArray] buffers via Android's [MediaExtractor] + [MediaCodec].
 * Falls back gracefully to [WeatherAudioSampleBank.EMPTY] when decoding is unavailable
 * (e.g., JVM / Robolectric unit tests).
 */
internal object WeatherAudioSampleLoader {
    private const val MAX_THUNDER_SEC = 14
    private const val MAX_LOOP_SEC = 12
    private const val LOOP_CROSSFADE_MS = 450
    private const val MAX_EMPTY_POLLS = 500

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
                        applySeamlessLoopCrossfade(right, crossfadeSamples)
                }
            val hail = decodeRawOggToMonoPcm16(context, R.raw.sfx_hail, safeRate, loopMax)
                ?.let { applySeamlessLoopCrossfade(it, crossfadeSamples) }
            val birds = decodeRawOggToMonoPcm16(context, R.raw.sfx_birds, safeRate, loopMax)
                ?.let { applySeamlessLoopCrossfade(it, crossfadeSamples) }
            val crickets = decodeRawOggToMonoPcm16(context, R.raw.sfx_crickets, safeRate, loopMax)
                ?.let { applySeamlessLoopCrossfade(it, crossfadeSamples) }

            WeatherAudioSampleBank(
                thunderClips = thunder,
                rainSoftLoop = rainSoft,
                rainSteadyLoop = rainSteady,
                windLoop = windStereo?.first,
                birdsLoop = birds,
                cricketsLoop = crickets,
                windLoopRight = windStereo?.second,
                hailLoop = hail
            )
        }
    }

    /**
     * Downmixes interleaved PCM-16 samples to mono and linearly resamples from [sourceSampleRate]
     * to [targetSampleRate], capped at [maxOutputSamples].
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
     * Folds the last [fadeSamples] into the head of the loop using a linear equal-fade window,
     * trimming the tail so wrapping from `out.lastIndex` back to `0` is click-free.
     */
    internal fun applySeamlessLoopCrossfade(samples: ShortArray, fadeSamples: Int): ShortArray {
        val maxFade = samples.size / 4
        val fade = fadeSamples.coerceIn(0, maxFade)
        if (fade < 8 || samples.size <= fade * 2) return samples

        val bodyLen = samples.size - fade
        val out = ShortArray(bodyLen)
        System.arraycopy(samples, 0, out, 0, bodyLen)
        for (i in 0 until fade) {
            val t = i.toFloat() / fade.toFloat()
            val head = samples[i].toFloat()
            val tail = samples[bodyLen + i].toFloat()
            val blended = tail * (1f - t) + head * t
            out[i] = blended.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun decodeRawOggToStereoPcm16(
        context: Context,
        rawResId: Int,
        targetSampleRate: Int,
        maxOutputSamples: Int
    ): Pair<ShortArray, ShortArray>? {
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
            var sourceSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var maxSourceSamples = ((maxOutputSamples.toLong() * sourceSampleRate.toLong()) / targetSampleRate.toLong())
                .toInt()
                .coerceAtLeast(targetSampleRate)

            extractor.selectTrack(audioTrackIndex)
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var maxInterleaved = maxSourceSamples * channels
            var collected = ShortArray((sourceSampleRate * channels * 2).coerceAtMost(maxInterleaved))
            var collectedCount = 0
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
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIndex, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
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
                            sourceSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        maxSourceSamples = ((maxOutputSamples.toLong() * sourceSampleRate.toLong()) / targetSampleRate.toLong())
                            .toInt()
                            .coerceAtLeast(targetSampleRate)
                        maxInterleaved = maxSourceSamples * channels
                        madeProgress = true
                    }
                    outIndex >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIndex)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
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
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                            madeProgress = true
                        }
                    }
                }
                if (madeProgress) emptyPolls = 0 else emptyPolls++
            }

            if (collectedCount <= 0) return null
            val frameCount = collectedCount / channels
            if (channels < 2) {
                val mono = resampleAndDownmixToMonoPcm16(
                    interleaved = collected,
                    frameCount = frameCount,
                    channels = channels,
                    sourceSampleRate = sourceSampleRate,
                    targetSampleRate = targetSampleRate,
                    maxOutputSamples = maxOutputSamples
                )
                val safe = normalizePeakSafety(mono) ?: return null
                return safe to safe
            }
            val leftSrc = ShortArray(frameCount)
            val rightSrc = ShortArray(frameCount)
            for (i in 0 until frameCount) {
                val base = i * channels
                leftSrc[i] = collected[base]
                rightSrc[i] = collected[base + 1]
            }
            val leftRes = resampleAndDownmixToMonoPcm16(leftSrc, frameCount, 1, sourceSampleRate, targetSampleRate, maxOutputSamples)
            val rightRes = resampleAndDownmixToMonoPcm16(rightSrc, frameCount, 1, sourceSampleRate, targetSampleRate, maxOutputSamples)
            val leftSafe = normalizePeakSafety(leftRes) ?: return null
            val rightSafe = normalizePeakSafety(rightRes) ?: return null
            leftSafe to rightSafe
        } catch (_: Throwable) {
            null
        } finally {
            runQuietlyOrDefault(Unit) { codec?.stop() }
            runQuietlyOrDefault(Unit) { codec?.release() }
            runQuietlyOrDefault(Unit) { extractor?.release() }
            runQuietlyOrDefault(Unit) { afd?.close() }
        }
    }

    private fun decodeRawOggToMonoPcm16(
        context: Context,
        rawResId: Int,
        targetSampleRate: Int,
        maxOutputSamples: Int
    ): ShortArray? {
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
            var sourceSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var maxSourceSamples = ((maxOutputSamples.toLong() * sourceSampleRate.toLong()) / targetSampleRate.toLong())
                .toInt()
                .coerceAtLeast(targetSampleRate)

            extractor.selectTrack(audioTrackIndex)
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var maxInterleaved = maxSourceSamples * channels
            var collected = ShortArray((sourceSampleRate * channels * 2).coerceAtMost(maxInterleaved))
            var collectedCount = 0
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
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIndex, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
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
                            sourceSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        maxSourceSamples = ((maxOutputSamples.toLong() * sourceSampleRate.toLong()) / targetSampleRate.toLong())
                            .toInt()
                            .coerceAtLeast(targetSampleRate)
                        maxInterleaved = maxSourceSamples * channels
                        madeProgress = true
                    }
                    outIndex >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIndex)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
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
            val resampled = resampleAndDownmixToMonoPcm16(
                interleaved = collected,
                frameCount = frameCount,
                channels = channels,
                sourceSampleRate = sourceSampleRate,
                targetSampleRate = targetSampleRate,
                maxOutputSamples = maxOutputSamples
            )
            normalizePeakSafety(resampled)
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
        // Gentle cap at 0.92 full-scale to prevent clipping when mixed with DSP layers
        val targetPeak = 30_146f
        if (peak > targetPeak) {
            val scale = targetPeak / peak.toFloat()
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
