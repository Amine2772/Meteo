package fr.meteomeru.app.util

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM 4-layer real-time weather DSP synthesizer with zero heap allocations
 * inside [renderBlock] and strict NaN/Infinity safety:
 * - Inline XorShift32 PRNG + shared 2048-float Sine LUT ([fastSin])
 * - 8-slot Water Droplet / Window-Glass / Hail Resonator Pool (Minnaert bubbles, glass taps, ice transients)
 * - 2-Phase Stereo Thunder (close crack transient + L/R propagation delay + irregular multi-echo rumble)
 * - 4 varied bird motifs + 2 asynchronous detuned stereo crickets (~4120 Hz L / ~4380 Hz R)
 * - 4-tap Early Reflections spatial matrix tuned per Exterior / Window / Sheltered
 * - Anti-click 50 ms fade-out controller
 */
internal class FourLayerWeatherDsp(private val sampleRate: Int = 32_000) {
    private val safeSampleRate = sampleRate.coerceAtLeast(8_000)
    private val invSampleRate = 1.0f / safeSampleRate.toFloat()
    private val srScale = 44_100.0 / safeSampleRate.toDouble()
    private val srScaleF = srScale.toFloat()
    private val shelterResF = (2f * sin(PI_FLOAT * 240f * invSampleRate)).coerceIn(0.01f, 0.25f)

    // Sample-rate-normalized per-sample filter & decay constants (matched to 44.1 kHz reference)
    private val brownDecay = 0.985.pow(srScale).toFloat()
    private val brownIn = 0.024f * sqrt(srScaleF)
    private val rainHpCoeff = 0.88.pow(srScale).toFloat()
    private val dropDecaySleet = 0.955.pow(srScale).toFloat()
    private val dropDecayRain = 0.978.pow(srScale).toFloat()
    private val thunderCrackHpCoeff = 0.76.pow(srScale).toFloat()
    private val thunderLpAlpha = (1.0 - exp(-0.01715 * srScale)).toFloat().coerceIn(0.002f, 0.25f)
    private val thunderSubAlpha = (1.0 - exp(-0.00451 * srScale)).toFloat().coerceIn(0.0005f, 0.10f)
    private val shelterLpAlpha = (1.0 - exp(-0.2485 * srScale)).toFloat().coerceIn(0.05f, 0.70f)
    private val dropGlassFreqMul = 0.99990.pow(srScale).toFloat()
    private val dropHailFreqMul = 0.99978.pow(srScale).toFloat()
    private val dropGlassDecayBase = 0.9945.pow(srScale).toFloat()
    private val dropGlassDecayMin = 0.9925.pow(srScale).toFloat()
    private val dropHailDecayBase = 0.9918.pow(srScale).toFloat()
    private val dropHailDecayMin = 0.9893.pow(srScale).toFloat()
    private val dropBubbleDecayBase = 0.9960.pow(srScale).toFloat()
    private val dropBubbleDecayMin = 0.9946.pow(srScale).toFloat()
    private val dropBubbleFreqMulBase = 1.00018.pow(srScale).toFloat()
    private val dropBubbleFreqMulMax = 1.00030.pow(srScale).toFloat()

    // Inline XorShift32 PRNG (zero allocation, never zero state)
    private var rngState: Int = (System.nanoTime().toInt() xor 0x9E3779B9.toInt()).let {
        if (it == 0) 0x6D2B79F5 else it
    }

    /** Incremented each time a thunder event fires (for AGSL lightning visual sync). */
    @Volatile
    var thunderTriggerCount: Long = 0L
        private set

    // Smoothly interpolated parameters
    private var curBedGain = 0f
    private var curCricketGain = 0f
    private var curWindGain = 0f
    private var curWindCutoffHz = 240f
    private var curGustIntensity = 0.08f
    private var curGustRateHz = 0.10f
    private var curPrecipGain = 0f
    private var curPrecipDensity = 0f
    private var curLowPassHz = 8200f
    private var curShelterResonance = 0f
    private var curWindowGlassImpact = 0f
    private var curEventsGain = 1f
    @Volatile
    private var curMasterGain = 0f

    // Anti-click 50 ms fade-out state
    private val fadeOutStep = 1f / (safeSampleRate * 0.050f)
    @Volatile
    private var fadeOutActive = false
    @Volatile
    private var fadeOutGain = 1f

    // Paul Kellet stereo pink noise state
    private var p0L = 0f; private var p1L = 0f; private var p2L = 0f; private var p3L = 0f
    private var p4L = 0f; private var p5L = 0f; private var p6L = 0f
    private var p0R = 0f; private var p1R = 0f; private var p2R = 0f; private var p3R = 0f
    private var p4R = 0f; private var p5R = 0f; private var p6R = 0f

    // Brown noise integrators for warm low-frequency air bed
    private var brownL = 0f
    private var brownR = 0f

    // Layer 2: Stereo state-variable bandpass filters for wind + dual slow LFOs
    private var windLpL = 0f; private var windBpL = 0f
    private var windLpR = 0f; private var windBpR = 0f
    private var gustPhaseA = nextFloat01() * TWO_PI
    private var gustPhaseB = nextFloat01() * TWO_PI

    // Layer 3: Precipitation filters & sheltered/window resonance
    private var rainHpPrevL = 0f; private var rainHpOutL = 0f
    private var rainHpPrevR = 0f; private var rainHpOutR = 0f
    private var dropEnvL = 0f; private var dropEnvR = 0f
    private var shelterLpL = 0f; private var shelterLpR = 0f
    private var shelterResLpL = 0f; private var shelterResBpL = 0f
    private var shelterResLpR = 0f; private var shelterResBpR = 0f

    // Layer 1b: 2 asynchronous detuned stereo crickets (~4120 Hz L / ~4380 Hz R)
    private var cricketCarrierPhaseL = 0f
    private var cricketPulsePhaseL = 0f
    private var cricketGroupPhaseL = nextFloat01() * TWO_PI
    private var cricketCarrierPhaseR = 0f
    private var cricketPulsePhaseR = 0f
    private var cricketGroupPhaseR = nextFloat01() * TWO_PI

    // Layer 3b / 4c: 8-slot Water Droplet / Window-Glass / Hail Resonator Pool
    private val dropEnv = FloatArray(DROP_POOL_SIZE)
    private val dropDecay = FloatArray(DROP_POOL_SIZE)
    private val dropPhase = FloatArray(DROP_POOL_SIZE)
    private val dropPhase2 = FloatArray(DROP_POOL_SIZE)
    private val dropFreq = FloatArray(DROP_POOL_SIZE)
    private val dropFreqMul = FloatArray(DROP_POOL_SIZE)
    private val dropMode = IntArray(DROP_POOL_SIZE) // 0=bubble, 1=glass tap, 2=hail crystal
    private val dropPanL = FloatArray(DROP_POOL_SIZE)
    private val dropPanR = FloatArray(DROP_POOL_SIZE)
    private val dropGain = FloatArray(DROP_POOL_SIZE)
    private var nextDropSlot = 0
    private var sparseDropCountdownSec = 1.5f + nextFloat01() * 2.5f

    // Layer 4a: 2-phase stereo thunder (crack transient + L/R propagation delay + multi-echo rumble)
    private val thunderDelaySize = (sampleRate * 0.65f).toInt().coerceAtLeast(2048)
    private val thunderDelayBuf = FloatArray(thunderDelaySize)
    private var thunderWriteIdx = 0
    private var thunderDelaySamplesL = 0
    private var thunderDelaySamplesR = 0
    private val thunderEchoDelaySamples = IntArray(4)
    private val thunderEchoWeight = FloatArray(4)
    private var thunderCountdownSec = 4f + nextFloat01() * 10f
    private var thunderAgeSec = -1f
    private var thunderDurationSec = 7.2f
    private var thunderCrackDurSec = 0.14f
    private var thunderCrackHpPrev = 0f
    private var thunderCrackHpOut = 0f
    private var thunderPanL = 0.5f
    private var thunderPanR = 0.5f
    private var thunderLp1L = 0f; private var thunderLp2L = 0f
    private var thunderLp1R = 0f; private var thunderLp2R = 0f
    private var thunderSubLp = 0f

    // Layer 4b: 4 varied bird motifs (0=trill, 1=descending glide, 2=double call, 3=soft warble)
    private var birdCountdownSec = 4f + nextFloat01() * 7f
    private var birdAgeSec = -1f
    private var birdDurationSec = 0.45f
    private var birdMotif = 0
    private var birdBaseFreq = 2500f
    private var birdFreqSpan = 500f
    private var birdPhase = 0f
    private var birdPanL = 0.6f
    private var birdPanR = 0.4f

    // 4-tap Early Reflections spatial matrix (pre-allocated circular delay lines)
    private val erBufSize = (sampleRate * 0.055f).toInt().coerceAtLeast(1760)
    private val erBufL = FloatArray(erBufSize)
    private val erBufR = FloatArray(erBufSize)
    private var erWriteIdx = 0
    private val erTapsExt = intArrayOf(
        (sampleRate * 0.017f).toInt().coerceIn(1, erBufSize - 1),
        (sampleRate * 0.029f).toInt().coerceIn(1, erBufSize - 1),
        (sampleRate * 0.037f).toInt().coerceIn(1, erBufSize - 1),
        (sampleRate * 0.046f).toInt().coerceIn(1, erBufSize - 1)
    )
    private val erTapsWin = intArrayOf(
        (sampleRate * 0.007f).toInt().coerceIn(1, erBufSize - 1),
        (sampleRate * 0.013f).toInt().coerceIn(1, erBufSize - 1),
        (sampleRate * 0.021f).toInt().coerceIn(1, erBufSize - 1),
        (sampleRate * 0.031f).toInt().coerceIn(1, erBufSize - 1)
    )
    private val erTapsShl = intArrayOf(
        (sampleRate * 0.005f).toInt().coerceIn(1, erBufSize - 1),
        (sampleRate * 0.011f).toInt().coerceIn(1, erBufSize - 1),
        (sampleRate * 0.018f).toInt().coerceIn(1, erBufSize - 1),
        (sampleRate * 0.027f).toInt().coerceIn(1, erBufSize - 1)
    )

    // Master output low-pass filter
    private var masterLpL = 0f
    private var masterLpR = 0f

    // Cached block-rate smoothing coefficients
    private var cachedBlockFrameCount = -1
    private var cachedWeatherAlpha = 0.02f
    private var cachedMasterAlpha = 0.08f

    fun requestFadeOut() {
        fadeOutActive = true
    }

    fun resetFadeOut() {
        if (fadeOutActive && fadeOutGain <= 0.0008f) {
            curMasterGain = 0f
        } else if (fadeOutActive) {
            curMasterGain = (curMasterGain * fadeOutGain).coerceAtLeast(0f)
        }
        fadeOutActive = false
        fadeOutGain = 1f
    }

    fun isEffectivelySilent(): Boolean =
        curMasterGain <= 0.0008f || (fadeOutActive && fadeOutGain <= 0.0008f)

    fun renderBlock(
        outStereoPcm: ShortArray,
        frameCount: Int,
        target: SoundscapeMixProfile,
        targetMasterGain: Float,
        layerMix: SoundscapeLayerMix = SoundscapeLayerMix.DEFAULT
    ) {
        if (frameCount <= 0 || outStereoPcm.size < frameCount * 2) return

        val mixBed = if (layerMix.bedLevel.isFinite()) layerMix.bedLevel.coerceIn(0f, 1.5f) else 1f
        val mixWind = if (layerMix.windLevel.isFinite()) layerMix.windLevel.coerceIn(0f, 1.5f) else 1f
        val mixPrecip = if (layerMix.precipLevel.isFinite()) layerMix.precipLevel.coerceIn(0f, 1.5f) else 1f
        val mixEvents = if (layerMix.eventsLevel.isFinite()) layerMix.eventsLevel.coerceIn(0f, 1.5f) else 1f
        val localFadeOutActive = fadeOutActive
        var localFadeOutGain = fadeOutGain

        val blockDurationSec = frameCount * invSampleRate
        if (frameCount != cachedBlockFrameCount) {
            cachedBlockFrameCount = frameCount
            cachedWeatherAlpha = (1.0 - exp((-blockDurationSec / 1.6).toDouble())).toFloat().coerceIn(0.005f, 1f)
            cachedMasterAlpha = (1.0 - exp((-blockDurationSec / 0.35).toDouble())).toFloat().coerceIn(0.02f, 1f)
        }
        val weatherAlpha = cachedWeatherAlpha
        val masterAlpha = cachedMasterAlpha

        val startBedGain = curBedGain
        val endBedGain = lerp(curBedGain, sanitizeFinite(target.bedGain) * mixBed, weatherAlpha)
        val startCricketGain = curCricketGain
        val endCricketGain = lerp(curCricketGain, sanitizeFinite(target.cricketGain) * mixBed, weatherAlpha)
        val startWindGain = curWindGain
        val endWindGain = lerp(curWindGain, sanitizeFinite(target.windGain) * mixWind, weatherAlpha)
        val startWindCutoff = curWindCutoffHz
        val endWindCutoff = lerp(curWindCutoffHz, sanitizeFinite(target.windCutoffHz).coerceIn(80f, 1800f), weatherAlpha)
        val startGustIntensity = curGustIntensity
        val endGustIntensity = lerp(curGustIntensity, sanitizeFinite(target.gustIntensity).coerceIn(0f, 1f), weatherAlpha)
        val startGustRate = curGustRateHz
        val endGustRate = lerp(curGustRateHz, sanitizeFinite(target.gustRateHz).coerceIn(0.02f, 0.5f), weatherAlpha)
        val startPrecipGain = curPrecipGain
        val endPrecipGain = lerp(curPrecipGain, sanitizeFinite(target.precipGain) * mixPrecip, weatherAlpha)
        val startPrecipDensity = curPrecipDensity
        val endPrecipDensity = lerp(curPrecipDensity, sanitizeFinite(target.precipDensity).coerceIn(0f, 1f), weatherAlpha)
        val startLowPass = curLowPassHz
        val endLowPass = lerp(curLowPassHz, sanitizeFinite(target.lowPassHz).coerceIn(400f, 14000f), weatherAlpha)
        val startShelterRes = curShelterResonance
        val endShelterRes = lerp(curShelterResonance, sanitizeFinite(target.shelterResonance).coerceIn(0f, 1f), weatherAlpha)
        val startWindowImpact = curWindowGlassImpact
        val endWindowImpact = lerp(curWindowGlassImpact, sanitizeFinite(target.windowGlassImpact).coerceIn(0f, 1f), weatherAlpha)
        val startEventsGain = curEventsGain
        val endEventsGain = lerp(curEventsGain, mixEvents, weatherAlpha)
        val startMasterGain = curMasterGain
        val safeTargetMaster = if (targetMasterGain.isFinite()) targetMasterGain.coerceIn(0f, 1f) else 0f
        val endMasterGain = lerp(curMasterGain, safeTargetMaster, masterAlpha)

        // Update block-level stochastic event timers
        updateStochasticSchedulers(blockDurationSec, target, endEventsGain, endWindowImpact)

        val precipType = target.precipType
        val isSnow = precipType == PrecipitationAudioType.SNOW
        val isSleetHail = precipType == PrecipitationAudioType.SLEET_HAIL
        val isDrizzle = precipType == PrecipitationAudioType.DRIZZLE
        val acousticsMode = target.acousticsMode
        val erTaps = when (acousticsMode) {
            AudioAcousticsMode.EXTERIOR -> erTapsExt
            AudioAcousticsMode.WINDOW -> erTapsWin
            AudioAcousticsMode.SHELTERED -> erTapsShl
        }
        val erWetBase = when (acousticsMode) {
            AudioAcousticsMode.EXTERIOR -> 0.06f
            AudioAcousticsMode.WINDOW -> 0.16f
            AudioAcousticsMode.SHELTERED -> 0.24f
        }
        val invFrames = 1.0f / frameCount.toFloat()
        val stepSec32 = 32f * invSampleRate

        val needBed = startBedGain > 0.0005f || endBedGain > 0.0005f
        val needCricket = startCricketGain > 0.0005f || endCricketGain > 0.0005f
        val needWind = startWindGain > 0.0005f || endWindGain > 0.0005f
        val needPrecip = startPrecipGain > 0.0005f || endPrecipGain > 0.0005f
        val needNoise = needBed || needWind || needPrecip || thunderAgeSec >= 0f

        // Control-rate cached coefficients updated every 32 samples
        var gustEnvL = 1f
        var gustEnvR = 1f
        var windFL = 0.04f
        var windFR = 0.04f
        var lpCoeff = 0.5f
        var cricketEnvL = 0f
        var cricketEnvR = 0f
        var thunderCrackEnv = 0f
        var thunderRumbleEnv = 0f
        var birdSyllableEnv = 0f
        var birdInstFreq = birdBaseFreq

        val dropPoolProbabilityBase = if (needPrecip && !isSnow) {
            val densityScale = (0.00018f + (startPrecipDensity + endPrecipDensity) * 0.5f * 0.0014f) * srScaleF
            if (isSleetHail) densityScale * 1.45f else if (isDrizzle) densityScale * 0.65f else densityScale
        } else {
            0f
        }

        for (i in 0 until frameCount) {
            val isControlTick = (i and 31) == 0
            val t = i * invFrames
            val bedG = startBedGain + (endBedGain - startBedGain) * t
            val cricketG = startCricketGain + (endCricketGain - startCricketGain) * t
            val windG = startWindGain + (endWindGain - startWindGain) * t
            val precipG = startPrecipGain + (endPrecipGain - startPrecipGain) * t
            val precipDens = startPrecipDensity + (endPrecipDensity - startPrecipDensity) * t
            val shelterRes = startShelterRes + (endShelterRes - startShelterRes) * t
            val windowImpact = startWindowImpact + (endWindowImpact - startWindowImpact) * t
            val eventsG = startEventsGain + (endEventsGain - startEventsGain) * t
            val masterG = startMasterGain + (endMasterGain - startMasterGain) * t

            if (localFadeOutActive) {
                localFadeOutGain = (localFadeOutGain - fadeOutStep).coerceAtLeast(0f)
            }

            if (isControlTick) {
                val lpHz = startLowPass + (endLowPass - startLowPass) * t
                val wLp = TWO_PI * lpHz * invSampleRate
                lpCoeff = (wLp / (wLp + 1f)).coerceIn(0.02f, 0.95f)
            }

            val whiteL: Float
            val whiteR: Float
            val pinkL: Float
            val pinkR: Float
            if (needNoise) {
                whiteL = nextWhite()
                whiteR = nextWhite()
                pinkL = nextPinkLeft(whiteL)
                pinkR = nextPinkRight(whiteR)
                if (needBed || (needPrecip && isSnow)) {
                    brownL = (brownL + brownIn * whiteL) * brownDecay
                    brownR = (brownR + brownIn * whiteR) * brownDecay
                }
            } else {
                whiteL = 0f; whiteR = 0f
                pinkL = 0f; pinkR = 0f
            }

            // --- LAYER 1: Atmospheric Bed ---
            var mixL = 0f
            var mixR = 0f
            if (needBed) {
                mixL = (brownL * 0.72f + pinkL * 0.14f) * bedG
                mixR = (brownR * 0.72f + pinkR * 0.14f) * bedG
            }

            // --- LAYER 1b: 2 Asynchronous Detuned Stereo Crickets (~4120 Hz L / ~4380 Hz R) ---
            if (needCricket) {
                if (isControlTick) {
                    cricketPulsePhaseL = wrapTwoPi(cricketPulsePhaseL + TWO_PI * 23.2f * stepSec32)
                    cricketGroupPhaseL = wrapTwoPi(cricketGroupPhaseL + TWO_PI * 0.44f * stepSec32)
                    val groupL = (fastSin(cricketGroupPhaseL) - 0.34f).coerceAtLeast(0f) / 0.66f
                    val pulseL = (fastSin(cricketPulsePhaseL) + 1f) * 0.5f
                    cricketEnvL = groupL * pulseL * pulseL * cricketG * 0.14f

                    cricketPulsePhaseR = wrapTwoPi(cricketPulsePhaseR + TWO_PI * 25.7f * stepSec32)
                    cricketGroupPhaseR = wrapTwoPi(cricketGroupPhaseR + TWO_PI * 0.53f * stepSec32)
                    val groupR = (fastSin(cricketGroupPhaseR) - 0.38f).coerceAtLeast(0f) / 0.62f
                    val pulseR = (fastSin(cricketPulsePhaseR) + 1f) * 0.5f
                    cricketEnvR = groupR * pulseR * pulseR * cricketG * 0.14f
                }
                cricketCarrierPhaseL = wrapTwoPi(cricketCarrierPhaseL + TWO_PI * 4120f * invSampleRate)
                cricketCarrierPhaseR = wrapTwoPi(cricketCarrierPhaseR + TWO_PI * 4380f * invSampleRate)
                val chirpL = fastSin(cricketCarrierPhaseL) * cricketEnvL
                val chirpR = fastSin(cricketCarrierPhaseR) * cricketEnvR
                mixL += chirpL * 0.85f + chirpR * 0.20f
                mixR += chirpR * 0.85f + chirpL * 0.20f
            }

            // --- LAYER 2: Continuous Wind & Organic Gusts ---
            if (needWind) {
                if (isControlTick) {
                    val windHz = startWindCutoff + (endWindCutoff - startWindCutoff) * t
                    val gustInt = startGustIntensity + (endGustIntensity - startGustIntensity) * t
                    val gustRate = startGustRate + (endGustRate - startGustRate) * t
                    gustPhaseA = wrapTwoPi(gustPhaseA + TWO_PI * gustRate * stepSec32)
                    gustPhaseB = wrapTwoPi(gustPhaseB + TWO_PI * (gustRate * 0.61f) * stepSec32)
                    val gustWaveL = 0.5f + 0.32f * fastSin(gustPhaseA) + 0.18f * fastSin(gustPhaseB)
                    val gustWaveR = 0.5f + 0.32f * fastSin(gustPhaseA + 0.85f) + 0.18f * fastSin(gustPhaseB - 0.65f)
                    gustEnvL = (1f - gustInt * 0.55f) + gustWaveL * gustInt
                    gustEnvR = (1f - gustInt * 0.55f) + gustWaveR * gustInt
                    windFL = (2f * fastSin(PI_FLOAT * (windHz * (0.75f + 0.55f * gustWaveL)).coerceIn(80f, 1800f) * invSampleRate))
                        .coerceIn(0.005f, 0.45f)
                    windFR = (2f * fastSin(PI_FLOAT * (windHz * (0.75f + 0.55f * gustWaveR)).coerceIn(80f, 1800f) * invSampleRate))
                        .coerceIn(0.005f, 0.45f)
                }
                val q = 0.55f
                val hpL = pinkL - windLpL - q * windBpL
                windBpL += windFL * hpL
                windLpL += windFL * windBpL

                val hpR = pinkR - windLpR - q * windBpR
                windBpR += windFR * hpR
                windLpR += windFR * windBpR

                mixL += (windBpL * 0.78f + windLpL * 0.25f) * windG * gustEnvL * 0.85f
                mixR += (windBpR * 0.78f + windLpR * 0.25f) * windG * gustEnvR * 0.85f
            }

            // --- LAYER 3: Continuous Precipitation ---
            if (needPrecip) {
                rainHpOutL = rainHpCoeff * (rainHpOutL + whiteL - rainHpPrevL)
                rainHpPrevL = whiteL
                rainHpOutR = rainHpCoeff * (rainHpOutR + whiteR - rainHpPrevR)
                rainHpPrevR = whiteR

                if (!isSnow) {
                    val dropProb = (0.0004f + precipDens * 0.0045f) * srScaleF
                    if (nextFloat01() < dropProb) {
                        dropEnvL = (dropEnvL + 0.35f + nextFloat01() * 0.65f).coerceAtMost(1.2f)
                    }
                    if (nextFloat01() < dropProb) {
                        dropEnvR = (dropEnvR + 0.35f + nextFloat01() * 0.65f).coerceAtMost(1.2f)
                    }
                    val decay = if (isSleetHail) dropDecaySleet else dropDecayRain
                    dropEnvL *= decay
                    dropEnvR *= decay

                    if (dropPoolProbabilityBase > 0f && nextFloat01() < dropPoolProbabilityBase) {
                        val mode = when {
                            isSleetHail -> 2
                            windowImpact > 0.15f && nextFloat01() < (0.35f + windowImpact * 0.55f) -> 1
                            else -> 0
                        }
                        val amp = (0.14f + nextFloat01() * 0.34f) * (0.5f + precipDens * 0.5f) * precipG
                        spawnDroplet(mode = mode, amplitude = amp, windowImpact = windowImpact)
                    }
                } else {
                    dropEnvL = 0f
                    dropEnvR = 0f
                }

                var rainL: Float
                var rainR: Float
                when (precipType) {
                    PrecipitationAudioType.SNOW -> {
                        rainL = pinkL * 0.42f + brownL * 0.25f
                        rainR = pinkR * 0.42f + brownR * 0.25f
                    }
                    PrecipitationAudioType.SLEET_HAIL -> {
                        rainL = pinkL * 0.36f + rainHpOutL * (0.28f + dropEnvL * 0.82f)
                        rainR = pinkR * 0.36f + rainHpOutR * (0.28f + dropEnvR * 0.82f)
                    }
                    PrecipitationAudioType.DRIZZLE -> {
                        rainL = pinkL * 0.38f + rainHpOutL * (0.16f + dropEnvL * 0.36f)
                        rainR = pinkR * 0.38f + rainHpOutR * (0.16f + dropEnvR * 0.36f)
                    }
                    else -> {
                        rainL = pinkL * 0.56f + rainHpOutL * (0.24f + dropEnvL * 0.46f)
                        rainR = pinkR * 0.56f + rainHpOutR * (0.24f + dropEnvR * 0.46f)
                    }
                }

                if (shelterRes > 0.01f) {
                    val resQ = if (windowImpact > 0.2f) 0.58f else 0.68f
                    val dropAddL = if (isSnow) 0f else dropEnvL * (0.35f + windowImpact * 0.25f)
                    val dropAddR = if (isSnow) 0f else dropEnvR * (0.35f + windowImpact * 0.25f)
                    val rHpL = (rainL + dropAddL) - shelterResLpL - resQ * shelterResBpL
                    shelterResBpL += shelterResF * rHpL
                    shelterResLpL += shelterResF * shelterResBpL

                    val rHpR = (rainR + dropAddR) - shelterResLpR - resQ * shelterResBpR
                    shelterResBpR += shelterResF * rHpR
                    shelterResLpR += shelterResF * shelterResBpR

                    rainL = rainL * (1f - shelterRes * 0.30f) + shelterResBpL * shelterRes * 0.55f
                    rainR = rainR * (1f - shelterRes * 0.30f) + shelterResBpR * shelterRes * 0.55f
                }

                mixL += rainL * precipG * 0.62f
                mixR += rainR * precipG * 0.62f
            }

            // --- 8-slot Water Droplet / Window-Glass / Hail Resonator Pool ---
            for (slot in 0 until DROP_POOL_SIZE) {
                val env = dropEnv[slot]
                if (env > 0.0005f) {
                    val freq = dropFreq[slot]
                    val phase = wrapTwoPi(dropPhase[slot] + TWO_PI * freq * invSampleRate)
                    dropPhase[slot] = phase
                    dropFreq[slot] = (freq * dropFreqMul[slot]).coerceIn(320f, 6800f)

                    val sig = when (dropMode[slot]) {
                        1 -> {
                            // Glass tap resonator: fundamental + independent 1.92x overtone phase (no wrap click)
                            val p2 = wrapTwoPi(dropPhase2[slot] + TWO_PI * freq * 1.92f * invSampleRate)
                            dropPhase2[slot] = p2
                            val h2 = fastSin(p2) * 0.38f
                            (fastSin(phase) * 0.72f + h2) * env * dropGain[slot]
                        }
                        2 -> {
                            // Crystalline ice/hail transient: independent 2.71x overtone phase (no wrap click)
                            val p2 = wrapTwoPi(dropPhase2[slot] + TWO_PI * freq * 2.71f * invSampleRate)
                            dropPhase2[slot] = p2
                            val h3 = fastSin(p2) * 0.45f
                            (fastSin(phase) * 0.62f + h3) * env * dropGain[slot]
                        }
                        else -> {
                            // Minnaert upward-chirping water bubble
                            fastSin(phase) * env * dropGain[slot]
                        }
                    }
                    mixL += sig * dropPanL[slot]
                    mixR += sig * dropPanR[slot]
                    dropEnv[slot] = env * dropDecay[slot]
                }
            }

            // --- LAYER 4a: 2-Phase Stereo Thunder (crack + propagation delay + multi-echo rumble) ---
            if (thunderAgeSec >= 0f) {
                if (isControlTick || thunderAgeSec == 0f) {
                    val progress = (thunderAgeSec / thunderDurationSec).coerceIn(0f, 1f)
                    val crackP = (thunderAgeSec / thunderCrackDurSec).coerceIn(0f, 1f)
                    thunderCrackEnv = if (thunderAgeSec < thunderCrackDurSec) {
                        (1f - crackP) * (1f - crackP) * (0.65f + 0.35f * fastSin(crackP * 42f))
                    } else {
                        0f
                    }
                    val attack = (progress / 0.08f).coerceIn(0f, 1f)
                    val decay = exp((-progress * 2.85).toDouble()).toFloat()
                    val rollMod = 0.70f + 0.30f * fastSin(progress * 16.5f)
                    thunderRumbleEnv = attack * decay * rollMod
                }

                // Phase 1: Close high-mid crack transient
                thunderCrackHpOut = thunderCrackHpCoeff * (thunderCrackHpOut + whiteL - thunderCrackHpPrev)
                thunderCrackHpPrev = whiteL
                val crackSrc = thunderCrackHpOut * thunderCrackEnv * 0.85f

                // Phase 2: Irregular multi-echo rumble feed into circular delay buffer
                val thunderFeed = crackSrc + (whiteL * 0.62f + pinkR * 0.38f) * thunderRumbleEnv
                thunderDelayBuf[thunderWriteIdx] = thunderFeed

                var idxL = thunderWriteIdx - thunderDelaySamplesL
                if (idxL < 0) idxL += thunderDelaySize
                var idxR = thunderWriteIdx - thunderDelaySamplesR
                if (idxR < 0) idxR += thunderDelaySize

                var echoSumL = thunderDelayBuf[idxL] * 0.85f
                var echoSumR = thunderDelayBuf[idxR] * 0.85f
                for (e in 0 until 4) {
                    var eIdxL = thunderWriteIdx - thunderDelaySamplesL - thunderEchoDelaySamples[e]
                    while (eIdxL < 0) eIdxL += thunderDelaySize
                    var eIdxR = thunderWriteIdx - thunderDelaySamplesR - (thunderEchoDelaySamples[e] * 1.13f).toInt()
                    while (eIdxR < 0) eIdxR += thunderDelaySize
                    val w = thunderEchoWeight[e]
                    echoSumL += thunderDelayBuf[eIdxL] * w
                    echoSumR += thunderDelayBuf[eIdxR] * w
                }
                thunderWriteIdx++
                if (thunderWriteIdx >= thunderDelaySize) thunderWriteIdx = 0

                // Stereo double low-pass rumble (~75–125 Hz) + filtered sub-bass swell (no fixed 54 Hz hum)
                thunderLp1L += thunderLpAlpha * (echoSumL - thunderLp1L)
                thunderLp2L += thunderLpAlpha * (thunderLp1L - thunderLp2L)
                thunderLp1R += thunderLpAlpha * (echoSumR - thunderLp1R)
                thunderLp2R += thunderLpAlpha * (thunderLp1R - thunderLp2R)
                thunderSubLp += thunderSubAlpha * ((thunderLp2L + thunderLp2R) * 0.5f - thunderSubLp)

                val outThunderL = (crackSrc * 0.42f + thunderLp2L * 3.8f + thunderSubLp * 2.2f) * thunderPanL * eventsG
                val outThunderR = (crackSrc * 0.42f + thunderLp2R * 3.8f + thunderSubLp * 2.2f) * thunderPanR * eventsG
                mixL += outThunderL
                mixR += outThunderR

                thunderAgeSec += invSampleRate
                if (thunderAgeSec >= thunderDurationSec) {
                    thunderAgeSec = -1f
                }
            }

            // --- LAYER 4b: 4 Varied Bird Motifs ---
            if (birdAgeSec >= 0f) {
                if (isControlTick || birdAgeSec == 0f) {
                    val p = (birdAgeSec / birdDurationSec).coerceIn(0f, 1f)
                    when (birdMotif) {
                        0 -> {
                            // Trill: rapid vibrato oscillation
                            birdSyllableEnv = fastSin(p * PI_FLOAT) * (0.62f + 0.38f * fastSin(p * 24f).coerceAtLeast(0f))
                            birdInstFreq = birdBaseFreq + birdFreqSpan * 0.45f * fastSin(p * 32f)
                        }
                        1 -> {
                            // Descending glide: gentle downward swoop
                            birdSyllableEnv = fastSin(p * PI_FLOAT)
                            birdInstFreq = birdBaseFreq + birdFreqSpan * (0.55f - 1.15f * p)
                        }
                        2 -> {
                            // Double call: two crisp syllables separated by a short quiet gap
                            val s1 = if (p < 0.42f) fastSin((p / 0.42f) * PI_FLOAT) else 0f
                            val s2 = if (p > 0.54f) fastSin(((p - 0.54f) / 0.46f) * PI_FLOAT) else 0f
                            birdSyllableEnv = s1 + s2
                            birdInstFreq = if (p < 0.48f) {
                                birdBaseFreq + birdFreqSpan * (p * 1.4f)
                            } else {
                                birdBaseFreq * 1.12f - birdFreqSpan * ((p - 0.54f) * 1.1f)
                            }
                        }
                        else -> {
                            // Soft warble: alternating 2-tone melodic sway
                            birdSyllableEnv = fastSin(p * PI_FLOAT) * (0.70f + 0.30f * fastSin(p * 4f * PI_FLOAT))
                            birdInstFreq = birdBaseFreq + birdFreqSpan * 0.65f * fastSin(p * 3f * PI_FLOAT)
                        }
                    }
                }
                birdPhase = wrapTwoPi(birdPhase + TWO_PI * birdInstFreq * invSampleRate)
                val birdSample = fastSin(birdPhase) * birdSyllableEnv * 0.048f * eventsG
                mixL += birdSample * birdPanL
                mixR += birdSample * birdPanR

                birdAgeSec += invSampleRate
                if (birdAgeSec >= birdDurationSec) {
                    birdAgeSec = -1f
                }
            }

            // --- 4-tap Early Reflections Spatial Matrix (pre-allocated circular delay lines) ---
            erBufL[erWriteIdx] = mixL
            erBufR[erWriteIdx] = mixR
            var t0 = erWriteIdx - erTaps[0]; if (t0 < 0) t0 += erBufSize
            var t1 = erWriteIdx - erTaps[1]; if (t1 < 0) t1 += erBufSize
            var t2 = erWriteIdx - erTaps[2]; if (t2 < 0) t2 += erBufSize
            var t3 = erWriteIdx - erTaps[3]; if (t3 < 0) t3 += erBufSize
            erWriteIdx++
            if (erWriteIdx >= erBufSize) erWriteIdx = 0

            val refL = (erBufL[t0] * 0.38f + erBufR[t1] * 0.28f + erBufL[t2] * 0.20f + erBufR[t3] * 0.14f) * erWetBase
            val refR = (erBufR[t0] * 0.38f + erBufL[t1] * 0.28f + erBufR[t2] * 0.20f + erBufL[t3] * 0.14f) * erWetBase
            mixL += refL
            mixR += refR

            // --- Master Acoustics Low-Pass Filter ---
            masterLpL += lpCoeff * (mixL - masterLpL)
            masterLpR += lpCoeff * (mixR - masterLpR)

            val finalL: Float
            val finalR: Float
            if (shelterRes > 0.01f) {
                shelterLpL += shelterLpAlpha * (masterLpL - shelterLpL)
                shelterLpR += shelterLpAlpha * (masterLpR - shelterLpR)
                finalL = lerp(masterLpL, shelterLpL, shelterRes * 0.45f)
                finalR = lerp(masterLpR, shelterLpR, shelterRes * 0.45f)
            } else {
                finalL = masterLpL
                finalR = masterLpR
            }

            // Strict NaN/Infinity guard across feedback states
            if (!masterLpL.isFinite() || !masterLpR.isFinite()) {
                resetFilterStates()
            }

            val effectiveGain = masterG * localFadeOutGain * 1.35f
            val rawOutL = fastTanh(finalL * effectiveGain)
            val rawOutR = fastTanh(finalR * effectiveGain)
            val outL = if (rawOutL.isFinite()) rawOutL else 0f
            val outR = if (rawOutR.isFinite()) rawOutR else 0f
            val idx = i * 2
            outStereoPcm[idx] = (outL * 32760f).toInt().coerceIn(-32767, 32767).toShort()
            outStereoPcm[idx + 1] = (outR * 32760f).toInt().coerceIn(-32767, 32767).toShort()
        }

        // Persist end-of-block smoothed states
        curBedGain = endBedGain
        curCricketGain = endCricketGain
        curWindGain = endWindGain
        curWindCutoffHz = endWindCutoff
        curGustIntensity = endGustIntensity
        curGustRateHz = endGustRate
        curPrecipGain = endPrecipGain
        curPrecipDensity = endPrecipDensity
        curLowPassHz = endLowPass
        curShelterResonance = endShelterRes
        curWindowGlassImpact = endWindowImpact
        curEventsGain = endEventsGain
        fadeOutGain = localFadeOutGain
        curMasterGain = endMasterGain
    }

    private fun spawnDroplet(mode: Int, amplitude: Float, windowImpact: Float) {
        val slot = nextDropSlot
        nextDropSlot = (nextDropSlot + 1) and (DROP_POOL_SIZE - 1)
        val pan = 0.12f + nextFloat01() * 0.76f
        dropPanL[slot] = 1f - pan
        dropPanR[slot] = pan
        dropPhase[slot] = 0f
        dropPhase2[slot] = 0f
        dropEnv[slot] = 1f
        dropMode[slot] = mode
        when (mode) {
            1 -> {
                // Crisp window-glass tap resonator
                dropFreq[slot] = 1650f + nextFloat01() * 1750f
                dropFreqMul[slot] = dropGlassFreqMul
                dropDecay[slot] = lerp(dropGlassDecayBase, dropGlassDecayMin, nextFloat01())
                dropGain[slot] = amplitude * (0.14f + windowImpact * 0.14f)
            }
            2 -> {
                // Crystalline sleet / hail transient
                dropFreq[slot] = 2800f + nextFloat01() * 2400f
                dropFreqMul[slot] = dropHailFreqMul
                dropDecay[slot] = lerp(dropHailDecayBase, dropHailDecayMin, nextFloat01())
                dropGain[slot] = amplitude * 0.22f
            }
            else -> {
                // Minnaert upward-chirping bubble
                dropFreq[slot] = 850f + nextFloat01() * 1050f
                dropFreqMul[slot] = lerp(dropBubbleFreqMulBase, dropBubbleFreqMulMax, nextFloat01())
                dropDecay[slot] = lerp(dropBubbleDecayBase, dropBubbleDecayMin, nextFloat01())
                dropGain[slot] = amplitude * 0.16f
            }
        }
    }

    private fun updateStochasticSchedulers(
        dtSec: Float,
        target: SoundscapeMixProfile,
        eventsGain: Float,
        windowImpact: Float
    ) {
        // 1. 2-Phase Stereo Thunder (strictly during thunderstorms)
        if (target.thunderEnabled && eventsGain > 0.01f) {
            if (thunderAgeSec < 0f) {
                thunderCountdownSec -= dtSec
                if (thunderCountdownSec <= 0f) {
                    thunderAgeSec = 0f
                    thunderDurationSec = 5.2f + nextFloat01() * 4.5f
                    thunderCrackDurSec = 0.08f + nextFloat01() * 0.11f
                    val pan = 0.20f + nextFloat01() * 0.60f
                    thunderPanL = 1f - pan
                    thunderPanR = pan
                    // Speed-of-sound interaural/propagation delay offset L vs R
                    val maxProp = (sampleRate * 0.08f).toInt().coerceAtLeast(1)
                    thunderDelaySamplesL = (maxProp * (pan * 0.85f)).toInt().coerceIn(0, thunderDelaySize / 4)
                    thunderDelaySamplesR = (maxProp * ((1f - pan) * 0.85f)).toInt().coerceIn(0, thunderDelaySize / 4)
                    // Irregular multi-echo rumble delays
                    for (e in 0 until 4) {
                        val sec = 0.09f + e * 0.095f + nextFloat01() * 0.06f
                        thunderEchoDelaySamples[e] = (sampleRate * sec).toInt().coerceIn(1, thunderDelaySize / 2)
                        thunderEchoWeight[e] = (0.48f - e * 0.09f) * (0.65f + nextFloat01() * 0.55f)
                    }
                    val span = (target.thunderMaxIntervalSec - target.thunderMinIntervalSec).coerceAtLeast(1f)
                    thunderCountdownSec = target.thunderMinIntervalSec + nextFloat01() * span
                    thunderTriggerCount++
                }
            }
        } else {
            thunderCountdownSec = 6f + nextFloat01() * 8f
        }

        // 2. 4 Varied Bird Motifs (dry mild low-wind day only)
        if (target.birdsEnabled && eventsGain > 0.01f) {
            if (birdAgeSec < 0f) {
                birdCountdownSec -= dtSec
                if (birdCountdownSec <= 0f) {
                    birdAgeSec = 0f
                    birdMotif = nextRngInt() and 3
                    birdDurationSec = when (birdMotif) {
                        0 -> 0.34f + nextFloat01() * 0.22f
                        1 -> 0.28f + nextFloat01() * 0.20f
                        2 -> 0.44f + nextFloat01() * 0.24f
                        else -> 0.38f + nextFloat01() * 0.28f
                    }
                    birdBaseFreq = 2050f + nextFloat01() * 1450f
                    birdFreqSpan = 300f + nextFloat01() * 580f
                    val pan = 0.2f + nextFloat01() * 0.6f
                    birdPanL = 1f - pan
                    birdPanR = pan
                    birdCountdownSec = 6f + nextFloat01() * 12f
                }
            }
        } else {
            birdCountdownSec = 5f + nextFloat01() * 6f
        }

        // 3. Sparse gentle droplets (drizzle / valley fog) routed into the 8-slot pool
        if (target.sparseDropsEnabled && eventsGain > 0.01f) {
            sparseDropCountdownSec -= dtSec
            if (sparseDropCountdownSec <= 0f) {
                val mode = if (windowImpact > 0.15f) 1 else 0
                val amp = (0.45f + nextFloat01() * 0.55f) * eventsGain
                spawnDroplet(mode = mode, amplitude = amp, windowImpact = windowImpact)
                sparseDropCountdownSec = 0.9f + nextFloat01() * 2.8f
            }
        }
    }

    private fun resetFilterStates() {
        masterLpL = 0f; masterLpR = 0f
        windLpL = 0f; windBpL = 0f; windLpR = 0f; windBpR = 0f
        shelterLpL = 0f; shelterLpR = 0f
        shelterResLpL = 0f; shelterResBpL = 0f
        shelterResLpR = 0f; shelterResBpR = 0f
        thunderLp1L = 0f; thunderLp2L = 0f
        thunderLp1R = 0f; thunderLp2R = 0f
        thunderSubLp = 0f
        thunderCrackHpPrev = 0f; thunderCrackHpOut = 0f
        rainHpPrevL = 0f; rainHpOutL = 0f
        rainHpPrevR = 0f; rainHpOutR = 0f
        brownL = 0f; brownR = 0f
        thunderDelayBuf.fill(0f)
        dropEnv.fill(0f)
        dropPhase.fill(0f)
        dropPhase2.fill(0f)
        erBufL.fill(0f)
        erBufR.fill(0f)
    }

    private fun nextPinkLeft(white: Float): Float {
        p0L = 0.99886f * p0L + white * 0.0555179f
        p1L = 0.99332f * p1L + white * 0.0750759f
        p2L = 0.96900f * p2L + white * 0.1538520f
        p3L = 0.86650f * p3L + white * 0.3104856f
        p4L = 0.55000f * p4L + white * 0.5329522f
        p5L = -0.7616f * p5L - white * 0.0168980f
        val pink = (p0L + p1L + p2L + p3L + p4L + p5L + p6L + white * 0.5362f) * 0.11f
        p6L = white * 0.115926f
        return pink
    }

    private fun nextPinkRight(white: Float): Float {
        p0R = 0.99886f * p0R + white * 0.0555179f
        p1R = 0.99332f * p1R + white * 0.0750759f
        p2R = 0.96900f * p2R + white * 0.1538520f
        p3R = 0.86650f * p3R + white * 0.3104856f
        p4R = 0.55000f * p4R + white * 0.5329522f
        p5R = -0.7616f * p5R - white * 0.0168980f
        val pink = (p0R + p1R + p2R + p3R + p4R + p5R + p6R + white * 0.5362f) * 0.11f
        p6R = white * 0.115926f
        return pink
    }

    private fun nextRngInt(): Int {
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        return x
    }

    private fun nextFloat01(): Float = (nextRngInt() ushr 8) * INV_24_BIT

    private fun nextWhite(): Float = nextFloat01() * 2f - 1f

    private fun fastSin(radians: Float): Float {
        if (!radians.isFinite()) return 0f
        val wrapped = wrapTwoPi(radians)
        val scaled = wrapped * LUT_SCALE
        val idx0 = scaled.toInt()
        val frac = scaled - idx0
        val i0 = idx0 and LUT_MASK
        val i1 = (i0 + 1) and LUT_MASK
        val s0 = SIN_LUT[i0]
        return s0 + (SIN_LUT[i1] - s0) * frac
    }

    private fun fastTanh(x: Float): Float {
        val c = x.coerceIn(-3f, 3f)
        val x2 = c * c
        return c * (27f + x2) / (27f + 9f * x2)
    }

    private fun wrapTwoPi(angle: Float): Float {
        var a = angle % TWO_PI
        if (a < 0f) a += TWO_PI
        return a
    }

    private fun sanitizeFinite(value: Float): Float = if (value.isFinite()) value else 0f

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private companion object {
        private const val PI_FLOAT = PI.toFloat()
        private const val TWO_PI = (2.0 * PI).toFloat()
        private const val INV_24_BIT = 1.0f / 16777216.0f
        private const val DROP_POOL_SIZE = 8
        private const val LUT_SIZE = 2048
        private const val LUT_MASK = LUT_SIZE - 1
        private const val LUT_SCALE = LUT_SIZE / TWO_PI

        private val SIN_LUT: FloatArray = FloatArray(LUT_SIZE) { i ->
            sin(i * TWO_PI / LUT_SIZE).toFloat()
        }
    }
}
