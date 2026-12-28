package fr.meteomeru.app.util

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin/JVM 4-layer real-time weather DSP synthesizer with zero heap allocations
 * inside [renderBlock] and strict NaN/Infinity safety:
 * - Inline XorShift32 PRNG + shared 2048-float Sine LUT ([fastSin])
 * - 8-slot Water Droplet / Window-Glass / Hail filtered-noise transient pool
 * - 2-Phase Stereo Thunder (real clip with pan-aware head shadowing & headroom, or DSP rumble)
 * - 4 varied bird motifs + 2 asynchronous detuned stereo crickets (~4120 Hz L / ~4380 Hz R)
 * - Native stereo decoding support for wind, birds, and crickets loops
 * - Click-free precipitation crossfade (120 ms), sample-bank blend (300 ms), voice fades (35 ms)
 * - Smoothed, ghost-free 4-tap Early Reflections spatial matrix per Exterior / Window / Sheltered
 * - Anti-click 50 ms master fade-out controller
 */
internal class FourLayerWeatherDsp(sampleRate: Int = 32_000) {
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
    private val thunderLpAlpha = (1.0 - exp(-0.052 * srScale)).toFloat().coerceIn(0.006f, 0.40f)
    private val thunderSubAlpha = (1.0 - exp(-0.0085 * srScale)).toFloat().coerceIn(0.001f, 0.16f)
    private val shelterLpAlpha = (1.0 - exp(-0.2485 * srScale)).toFloat().coerceIn(0.05f, 0.70f)
    private val snowLpAlpha = (1.0 - exp(-0.1508 * srScale)).toFloat().coerceIn(0.02f, 0.50f)
    private val dropGlassDecayBase = 0.9945.pow(srScale).toFloat()
    private val dropGlassDecayMin = 0.9925.pow(srScale).toFloat()
    private val dropHailDecayBase = 0.9918.pow(srScale).toFloat()
    private val dropHailDecayMin = 0.9893.pow(srScale).toFloat()
    private val dropBubbleDecayBase = 0.9960.pow(srScale).toFloat()
    private val dropBubbleDecayMin = 0.9946.pow(srScale).toFloat()

    // Inline XorShift32 PRNG (zero allocation, never zero state)
    private var rngState: Int = (System.nanoTime().toInt() xor 0x9E3779B9.toInt()).let {
        if (it == 0) 0x6D2B79F5 else it
    }

    /** Incremented each time a thunder event fires (for AGSL lightning visual sync). */
    @Volatile
    var thunderTriggerCount: Long = 0L
        private set

    /** Optional decoded field-recording bank swapped safely from IO thread (zero alloc at render time). */
    @Volatile
    var sampleBank: WeatherAudioSampleBank = WeatherAudioSampleBank.EMPTY

    /** True while OGG field recordings are still decoding off-main-thread (suppresses 8-bit synth fallback). */
    @Volatile
    var isSampleBankLoading: Boolean = false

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
    private var curErWet = 0f
    @Volatile
    private var curMasterGain = 0f

    // Anti-click 50 ms master fade-out state
    private val fadeOutStep = 1f / (safeSampleRate * 0.050f)
    @Volatile
    private var fadeOutActive = false
    @Volatile
    private var fadeOutGain = 1f

    // Anti-click 35 ms voice fade-out & 5 ms thunder attack
    private val voiceFadeStep = 1f / (safeSampleRate * 0.035f)
    private val thunderAttackSamples = (safeSampleRate * 0.005f).toInt().coerceAtLeast(16)
    private var thunderVoiceFade = 1f
    private var thunderStopping = false
    private var birdVoiceFade = 1f
    private var birdStopping = false

    // Smooth 120 ms precipitation type crossfade (zero-allocation scratch outputs)
    private var currentPrecipType: PrecipitationAudioType = PrecipitationAudioType.NONE
    private var prevPrecipType: PrecipitationAudioType = PrecipitationAudioType.NONE
    private var precipXfade = 1f
    private val precipXfadeStep = 1f / (safeSampleRate * 0.120f)
    private var scratchPrecipL = 0f
    private var scratchPrecipR = 0f

    // Smooth 300 ms crossfade when real OGG sample bank finishes loading
    private var sampleBankBlend = 0f
    private val sampleBankBlendStep = 1f / (safeSampleRate * 0.300f)
    private var hasRenderedAnyBlock = false

    // Paul Kellet stereo pink noise state
    private var p0L = 0f; private var p1L = 0f; private var p2L = 0f; private var p3L = 0f
    private var p4L = 0f; private var p5L = 0f; private var p6L = 0f
    private var p0R = 0f; private var p1R = 0f; private var p2R = 0f; private var p3R = 0f
    private var p4R = 0f; private var p5R = 0f; private var p6R = 0f

    // Brown noise integrators for warm low-frequency air bed
    private var brownL = 0f
    private var brownR = 0f

    // Layer 2: Stereo state-variable bandpass filters for wind + organic random-walk gusts
    private var windLpL = 0f; private var windBpL = 0f
    private var windLpR = 0f; private var windBpR = 0f
    private var gustTargetL = 0.55f
    private var gustTargetR = 0.55f
    private var gustSmoothL = 0.55f
    private var gustSmoothR = 0.55f
    private var gustWalkCountdownSec = 0f
    private var snowLpL = 0f
    private var snowLpR = 0f
    private var windSampleLpL = 0f
    private var windSampleLpR = 0f

    // Hybrid real-sample loop playheads (primitive indices, zero allocation)
    private var rainSoftIdx = 0
    private var rainSteadyIdx = 0
    private var hailIdx = 0
    private var windLoopIdx = 0
    private var cricketsLoopIdx = 0
    private var thunderClipLpL = 0f
    private var thunderClipLpR = 0f
    private var activeThunderClip: ShortArray? = null
    private var activeThunderSampleIdx = 0
    private var lastThunderClipIndex = -1
    private var activeBirdPhraseStartIdx = 0
    private var activeBirdPhraseOffset = 0
    private var activeBirdPhraseLen = 0
    private val birdFadeSamples = (safeSampleRate * 0.35f).toInt().coerceAtLeast(256)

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

    // Layer 3b / 4c: 8-slot Water Droplet / Window-Glass / Hail Filtered-Noise Pool
    private val dropEnv = FloatArray(DROP_POOL_SIZE)
    private val dropDecay = FloatArray(DROP_POOL_SIZE)
    private val dropMode = IntArray(DROP_POOL_SIZE) // 0=droplet puff, 1=glass tap, 2=hail crystal
    private val dropPanL = FloatArray(DROP_POOL_SIZE)
    private val dropPanR = FloatArray(DROP_POOL_SIZE)
    private val dropGain = FloatArray(DROP_POOL_SIZE)
    private val dropFilterState = FloatArray(DROP_POOL_SIZE)
    private var nextDropSlot = 0
    private var activeDropSlotsMask = 0
    private var sparseDropCountdownSec = 1.5f + nextFloat01() * 2.5f

    // Layer 4a: 2-phase stereo thunder (crack transient + L/R propagation delay + multi-echo rumble)
    private val thunderDelaySize = (safeSampleRate * 0.65f).toInt().coerceAtLeast(2048)
    private val thunderDelayBuf = FloatArray(thunderDelaySize)
    private var thunderWriteIdx = 0
    private var thunderDelaySamplesL = 0
    private var thunderDelaySamplesR = 0
    private val thunderEchoDelaySamples = IntArray(4)
    private val thunderEchoWeight = FloatArray(4)
    private var thunderCountdownSec = 1.0f + nextFloat01() * 1.2f
    private var thunderAgeSec = -1f
    private var thunderDurationSec = 7.2f
    private var thunderCrackDurSec = 0.20f
    private var thunderCrackHpPrev = 0f
    private var thunderCrackHpOut = 0f
    private var thunderPanL = 0.5f
    private var thunderPanR = 0.5f
    private var thunderLp1L = 0f; private var thunderLp2L = 0f
    private var thunderLp1R = 0f; private var thunderLp2R = 0f
    private var thunderSubLp = 0f

    // Layer 4b: 4 varied bird motifs (0=trill, 1=descending glide, 2=double call, 3=soft warble)
    private var birdCountdownSec = 0.25f + nextFloat01() * 0.45f
    private var birdAgeSec = -1f
    private var birdDurationSec = 0.45f
    private var birdMotif = 0
    private var birdBaseFreq = 2500f
    private var birdFreqSpan = 500f
    private var birdPhase = 0f
    private var birdPanL = 0.6f
    private var birdPanR = 0.4f

    // 4-tap Early Reflections spatial matrix (pre-allocated circular delay lines)
    private val erBufSize = (safeSampleRate * 0.055f).toInt().coerceAtLeast(1760)
    private val erBufL = FloatArray(erBufSize)
    private val erBufR = FloatArray(erBufSize)
    private var erWriteIdx = 0
    private var erBufDirty = false
    private var currentErMode: AudioAcousticsMode = AudioAcousticsMode.EXTERIOR
    private var prevErMode: AudioAcousticsMode = AudioAcousticsMode.EXTERIOR
    private var erXfade = 1f
    private val erXfadeStep = 1f / (safeSampleRate * 0.045f)
    private val erTapsExt = intArrayOf(
        (safeSampleRate * 0.017f).toInt().coerceIn(1, erBufSize - 1),
        (safeSampleRate * 0.029f).toInt().coerceIn(1, erBufSize - 1),
        (safeSampleRate * 0.037f).toInt().coerceIn(1, erBufSize - 1),
        (safeSampleRate * 0.046f).toInt().coerceIn(1, erBufSize - 1)
    )
    private val erTapsWin = intArrayOf(
        (safeSampleRate * 0.007f).toInt().coerceIn(1, erBufSize - 1),
        (safeSampleRate * 0.013f).toInt().coerceIn(1, erBufSize - 1),
        (safeSampleRate * 0.021f).toInt().coerceIn(1, erBufSize - 1),
        (safeSampleRate * 0.031f).toInt().coerceIn(1, erBufSize - 1)
    )
    private val erTapsShl = intArrayOf(
        (safeSampleRate * 0.005f).toInt().coerceIn(1, erBufSize - 1),
        (safeSampleRate * 0.011f).toInt().coerceIn(1, erBufSize - 1),
        (safeSampleRate * 0.018f).toInt().coerceIn(1, erBufSize - 1),
        (safeSampleRate * 0.027f).toInt().coerceIn(1, erBufSize - 1)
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
        fadeOutActive = false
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
        val bank = sampleBank
        val rainSoftBuf = bank.rainSoftLoop
        val rainSteadyBuf = bank.rainSteadyLoop
        val hailBuf = bank.hailLoop
        val windBuf = bank.windLoop
        val windBufR = bank.windLoopRight
        val birdsBuf = bank.birdsLoop
        val birdsBufR = bank.birdsLoopRight
        val cricketsBuf = bank.cricketsLoop
        val cricketsBufR = bank.cricketsLoopRight
        val suppressSynthFallback = isSampleBankLoading
        val localFadeOutActive = fadeOutActive
        var localFadeOutGain = fadeOutGain

        if (!hasRenderedAnyBlock) {
            hasRenderedAnyBlock = true
            sampleBankBlend = if (bank.isLoaded) 1f else 0f
            currentPrecipType = target.precipType
            prevPrecipType = target.precipType
            precipXfade = 1f
            currentErMode = target.acousticsMode
            prevErMode = target.acousticsMode
            erXfade = 1f
        } else {
            if (target.precipType != currentPrecipType) {
                prevPrecipType = currentPrecipType
                currentPrecipType = target.precipType
                precipXfade = if (curPrecipGain > 0.0005f) 0f else 1f
            }
            if (target.acousticsMode != currentErMode) {
                prevErMode = currentErMode
                currentErMode = target.acousticsMode
                erXfade = if (curErWet > 0.0005f) 0f else 1f
            }
        }

        val blockDurationSec = frameCount * invSampleRate
        if (frameCount != cachedBlockFrameCount) {
            cachedBlockFrameCount = frameCount
            cachedWeatherAlpha = (1.0 - exp(-blockDurationSec / 1.6)).toFloat().coerceIn(0.005f, 1f)
            cachedMasterAlpha = (1.0 - exp(-blockDurationSec / 0.35)).toFloat().coerceIn(0.02f, 1f)
        }
        val weatherAlpha = cachedWeatherAlpha
        val masterAlpha = cachedMasterAlpha

        val acousticsMode = currentErMode
        val erTaps = tapsForAcousticsMode(acousticsMode)
        val prevErTaps = tapsForAcousticsMode(prevErMode)
        val erWetBase = when (acousticsMode) {
            AudioAcousticsMode.EXTERIOR -> 0.0f
            AudioAcousticsMode.WINDOW -> 0.045f
            AudioAcousticsMode.SHELTERED -> 0.085f
        }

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
        val startErWet = curErWet
        val endErWet = lerp(curErWet, erWetBase, weatherAlpha)
        val startMasterGain = curMasterGain
        val safeTargetMaster = if (targetMasterGain.isFinite()) targetMasterGain.coerceIn(0f, 1f) else 0f
        val endMasterGain = lerp(curMasterGain, safeTargetMaster, masterAlpha)

        // Update block-level stochastic event timers (use target mixEvents so muting triggers smooth 35 ms fade)
        updateStochasticSchedulers(blockDurationSec, target, mixEvents, endWindowImpact, bank)

        val precipType = currentPrecipType
        val isSnow = precipType == PrecipitationAudioType.SNOW
        val isSleetHail = precipType == PrecipitationAudioType.SLEET_HAIL
        val isDrizzle = precipType == PrecipitationAudioType.DRIZZLE
        val invFrames = 1.0f / frameCount.toFloat()
        val stepSec32 = 32f * invSampleRate

        val needBed = startBedGain > 0.0005f || endBedGain > 0.0005f
        val needCricket = startCricketGain > 0.0005f || endCricketGain > 0.0005f
        val needWind = startWindGain > 0.0005f || endWindGain > 0.0005f
        val needPrecip = startPrecipGain > 0.0005f || endPrecipGain > 0.0005f
        val needNoise = needBed || needWind || needPrecip || thunderAgeSec >= 0f
        val erActive = startErWet > 0.0005f || endErWet > 0.0005f

        if (!erActive && erBufDirty) {
            erBufL.fill(0f)
            erBufR.fill(0f)
            erWriteIdx = 0
            erBufDirty = false
        }

        // Control-rate cached coefficients updated every 32 samples
        var gustEnvL = 1f
        var gustEnvR = 1f
        var windFL = 0.04f
        var windFR = 0.04f
        var windSampleLpAlpha = 0.25f
        var lpCoeff = 0.5f
        var cricketEnvL = 0f
        var cricketEnvR = 0f
        var thunderCrackEnv = 0f
        var thunderRumbleEnv = 0f
        var birdSyllableEnv = 0f
        var birdInstFreq = birdBaseFreq

        // Symmetric pan-aware head-shadowing LP alphas for real thunder clips
        val thunderAlphaL = (0.90f - (thunderPanR - 0.5f).coerceAtLeast(0f) * 0.95f).coerceIn(0.38f, 0.92f)
        val thunderAlphaR = (0.90f - (thunderPanL - 0.5f).coerceAtLeast(0f) * 0.95f).coerceIn(0.38f, 0.92f)

        val hasRealPrecipSample = (rainSoftBuf != null && rainSoftBuf.isNotEmpty()) ||
            (rainSteadyBuf != null && rainSteadyBuf.isNotEmpty()) ||
            (hailBuf != null && hailBuf.isNotEmpty())
        val dropPoolProbabilityBase = if (needPrecip && !isSnow) {
            val densityScale = (0.00018f + (startPrecipDensity + endPrecipDensity) * 0.5f * 0.0014f) * srScaleF
            val sampleReduction = if (hasRealPrecipSample) 0.28f else 1.0f
            val base = if (isSleetHail) densityScale * 1.35f else if (isDrizzle) densityScale * 0.55f else densityScale
            base * sampleReduction
        } else {
            0f
        }

        val bankIsLoaded = bank.isLoaded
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
            val erWet = startErWet + (endErWet - startErWet) * t
            val masterG = startMasterGain + (endMasterGain - startMasterGain) * t

            if (bankIsLoaded && sampleBankBlend < 1f) {
                sampleBankBlend = (sampleBankBlend + sampleBankBlendStep).coerceAtMost(1f)
            }
            if (precipXfade < 1f) {
                precipXfade = (precipXfade + precipXfadeStep).coerceAtMost(1f)
            }

            if (localFadeOutActive) {
                localFadeOutGain = (localFadeOutGain - fadeOutStep).coerceAtLeast(0f)
            } else if (localFadeOutGain < 1f) {
                localFadeOutGain = (localFadeOutGain + fadeOutStep).coerceAtMost(1f)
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
                if (needBed || (needPrecip && (isSnow || prevPrecipType == PrecipitationAudioType.SNOW))) {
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
                mixL = (brownL * 0.55f + pinkL * 0.025f) * bedG
                mixR = (brownR * 0.55f + pinkR * 0.025f) * bedG
            }

            // --- LAYER 1b: Night Crickets (native stereo loop or harmonic DSP fallback) ---
            if (needCricket) {
                if (cricketsBuf != null && cricketsBuf.isNotEmpty()) {
                    val len = cricketsBuf.size
                    val idxL = cricketsLoopIdx % len
                    cricketsLoopIdx = (idxL + 1) % len
                    val cL = cricketsBuf[idxL] * INV_SHORT
                    val cR = if (cricketsBufR != null && cricketsBufR.size == len) {
                        cricketsBufR[idxL] * INV_SHORT
                    } else {
                        cricketsBuf[(idxL + len / 3) % len] * INV_SHORT
                    }
                    mixL += cL * cricketG * 0.65f * sampleBankBlend
                    mixR += cR * cricketG * 0.65f * sampleBankBlend
                } else if (!suppressSynthFallback) {
                    if (isControlTick) {
                        cricketPulsePhaseL = wrapTwoPi(cricketPulsePhaseL + TWO_PI * 23.2f * stepSec32)
                        cricketGroupPhaseL = wrapTwoPi(cricketGroupPhaseL + TWO_PI * 0.44f * stepSec32)
                        val groupL = (fastSin(cricketGroupPhaseL) - 0.34f).coerceAtLeast(0f) / 0.66f
                        val pulseL = (fastSin(cricketPulsePhaseL) + 1f) * 0.5f
                        cricketEnvL = groupL * pulseL * pulseL * cricketG * 0.22f

                        cricketPulsePhaseR = wrapTwoPi(cricketPulsePhaseR + TWO_PI * 25.7f * stepSec32)
                        cricketGroupPhaseR = wrapTwoPi(cricketGroupPhaseR + TWO_PI * 0.53f * stepSec32)
                        val groupR = (fastSin(cricketGroupPhaseR) - 0.38f).coerceAtLeast(0f) / 0.62f
                        val pulseR = (fastSin(cricketPulsePhaseR) + 1f) * 0.5f
                        cricketEnvR = groupR * pulseR * pulseR * cricketG * 0.22f
                    }
                    cricketCarrierPhaseL = wrapTwoPi(cricketCarrierPhaseL + TWO_PI * 4120f * invSampleRate)
                    cricketCarrierPhaseR = wrapTwoPi(cricketCarrierPhaseR + TWO_PI * 4380f * invSampleRate)
                    val chirpL = (fastSin(cricketCarrierPhaseL) * 0.80f + fastSin(cricketCarrierPhaseL * 2f) * 0.20f) * cricketEnvL
                    val chirpR = (fastSin(cricketCarrierPhaseR) * 0.80f + fastSin(cricketCarrierPhaseR * 2f) * 0.20f) * cricketEnvR
                    mixL += chirpL * 0.85f + chirpR * 0.20f
                    mixR += chirpR * 0.85f + chirpL * 0.20f
                }
            }

            // --- LAYER 2: Continuous Wind with Organic Random-Walk Gusts ---
            if (needWind) {
                if (isControlTick) {
                    val windHz = startWindCutoff + (endWindCutoff - startWindCutoff) * t
                    val gustInt = startGustIntensity + (endGustIntensity - startGustIntensity) * t
                    val gustRate = startGustRate + (endGustRate - startGustRate) * t
                    gustWalkCountdownSec -= stepSec32
                    if (gustWalkCountdownSec <= 0f) {
                        gustTargetL = 0.25f + nextFloat01() * 0.75f
                        gustTargetR = (gustTargetL + (nextFloat01() - 0.5f) * 0.35f).coerceIn(0.20f, 1.0f)
                        gustWalkCountdownSec = (0.65f + nextFloat01() * 1.4f) / (0.5f + gustRate * 4f)
                    }
                    val walkAlpha = (stepSec32 / 1.15f).coerceIn(0.001f, 0.08f)
                    gustSmoothL += (gustTargetL - gustSmoothL) * walkAlpha
                    gustSmoothR += (gustTargetR - gustSmoothR) * walkAlpha
                    gustEnvL = (1f - gustInt * 0.52f) + gustSmoothL * gustInt
                    gustEnvR = (1f - gustInt * 0.52f) + gustSmoothR * gustInt
                    windFL = (2f * fastSin(PI_FLOAT * (windHz * (0.78f + 0.45f * gustSmoothL)).coerceIn(80f, 1600f) * invSampleRate))
                        .coerceIn(0.005f, 0.42f)
                    windFR = (2f * fastSin(PI_FLOAT * (windHz * (0.78f + 0.45f * gustSmoothR)).coerceIn(80f, 1600f) * invSampleRate))
                        .coerceIn(0.005f, 0.42f)
                    val sampleCutoffHz = (windHz * 1.35f * (0.75f + 0.45f * ((gustSmoothL + gustSmoothR) * 0.5f))).coerceIn(220f, 3400f)
                    val wWindLp = TWO_PI * sampleCutoffHz * invSampleRate
                    windSampleLpAlpha = (wWindLp / (wWindLp + 1f)).coerceIn(0.03f, 0.72f)
                }
                // High damping (q = 1.15) eliminates whistling/pipe resonance
                val q = 1.15f
                val hpL = pinkL - windLpL - q * windBpL
                windBpL += windFL * hpL
                windLpL += windFL * windBpL

                val hpR = pinkR - windLpR - q * windBpR
                windBpR += windFR * hpR
                windLpR += windFR * windBpR

                val synthWL = (windBpL * 0.58f + windLpL * 0.32f) * windG * gustEnvL * 0.65f
                val synthWR = (windBpR * 0.58f + windLpR * 0.32f) * windG * gustEnvR * 0.65f
                var wL = synthWL
                var wR = synthWR

                // Real stereo CC0 wind recording filtered by wind speed & blended smoothly via sampleBankBlend
                if (windBuf != null && windBuf.isNotEmpty()) {
                    val len = windBuf.size
                    val idxL = windLoopIdx % len
                    val idxR = if (windBufR != null && windBufR.size == len) idxL else (idxL + len / 3) % len
                    windLoopIdx = (idxL + 1) % len
                    val rawSampleL = windBuf[idxL] * INV_SHORT
                    val rawSampleR = (windBufR ?: windBuf)[idxR] * INV_SHORT
                    windSampleLpL += windSampleLpAlpha * (rawSampleL - windSampleLpL)
                    windSampleLpR += windSampleLpAlpha * (rawSampleR - windSampleLpR)
                    val samplePresence = ((windG - 0.03f) / 0.22f).coerceIn(0.20f, 1.0f)
                    val realWL = synthWL * (1f - 0.92f * samplePresence) + windSampleLpL * windG * gustEnvL * (0.92f * samplePresence)
                    val realWR = synthWR * (1f - 0.92f * samplePresence) + windSampleLpR * windG * gustEnvR * (0.92f * samplePresence)
                    wL = lerp(synthWL, realWL, sampleBankBlend)
                    wR = lerp(synthWR, realWR, sampleBankBlend)
                }

                // Soft snow-muffled winter bed (sample-rate normalized)
                if (isSnow) {
                    snowLpL += snowLpAlpha * (wL - snowLpL)
                    snowLpR += snowLpAlpha * (wR - snowLpR)
                    wL = snowLpL
                    wR = snowLpR
                }
                mixL += wL
                mixR += wR
            }

            // --- LAYER 3: Continuous Precipitation with 120 ms crossfade ---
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
                        val amp = (0.20f + nextFloat01() * 0.38f) * (0.5f + precipDens * 0.5f) * precipG
                        spawnDroplet(mode = mode, amplitude = amp, windowImpact = windowImpact)
                    }
                } else {
                    dropEnvL = 0f
                    dropEnvR = 0f
                }

                val advancedMask = evalPrecipSample(
                    type = precipType,
                    pinkL = pinkL,
                    pinkR = pinkR,
                    rainSoftBuf = rainSoftBuf,
                    rainSteadyBuf = rainSteadyBuf,
                    hailBuf = hailBuf,
                    alreadyAdvancedMask = 0
                )
                var rainL = scratchPrecipL
                var rainR = scratchPrecipR

                if (precipXfade < 1f && prevPrecipType != precipType) {
                    evalPrecipSample(
                        type = prevPrecipType,
                        pinkL = pinkL,
                        pinkR = pinkR,
                        rainSoftBuf = rainSoftBuf,
                        rainSteadyBuf = rainSteadyBuf,
                        hailBuf = hailBuf,
                        alreadyAdvancedMask = advancedMask
                    )
                    rainL = lerp(scratchPrecipL, rainL, precipXfade)
                    rainR = lerp(scratchPrecipR, rainR, precipXfade)
                }

                if (shelterRes > 0.01f) {
                    val resQ = 1.15f
                    val dropAddL = if (isSnow) 0f else dropEnvL * (0.20f + windowImpact * 0.16f)
                    val dropAddR = if (isSnow) 0f else dropEnvR * (0.20f + windowImpact * 0.16f)
                    val rHpL = (rainL + dropAddL) - shelterResLpL - resQ * shelterResBpL
                    shelterResBpL += shelterResF * rHpL
                    shelterResLpL += shelterResF * shelterResBpL

                    val rHpR = (rainR + dropAddR) - shelterResLpR - resQ * shelterResBpR
                    shelterResBpR += shelterResF * rHpR
                    shelterResLpR += shelterResF * shelterResBpR

                    rainL = rainL * (1f - shelterRes * 0.18f) + shelterResBpL * shelterRes * 0.22f
                    rainR = rainR * (1f - shelterRes * 0.18f) + shelterResBpR * shelterRes * 0.22f
                }

                mixL += rainL * precipG * 0.62f
                mixR += rainR * precipG * 0.62f
            }

            // --- 8-slot Organic Filtered-Noise Droplet / Glass / Hail Pool ---
            if (activeDropSlotsMask != 0) {
                for (slot in 0 until DROP_POOL_SIZE) {
                    val bit = 1 shl slot
                    if ((activeDropSlotsMask and bit) == 0) continue
                    val env = dropEnv[slot]
                    if (env > 0.0005f) {
                        val noise = nextWhite()
                        val sig = when (dropMode[slot]) {
                            1 -> {
                                val lp = dropFilterState[slot] + 0.28f * (noise - dropFilterState[slot])
                                dropFilterState[slot] = lp
                                lp * env * dropGain[slot]
                            }
                            2 -> {
                                val hp = noise - dropFilterState[slot]
                                dropFilterState[slot] = noise * 0.72f
                                hp * env * dropGain[slot] * 0.85f
                            }
                            else -> {
                                val lp = dropFilterState[slot] + 0.16f * (noise - dropFilterState[slot])
                                dropFilterState[slot] = lp
                                lp * env * dropGain[slot]
                            }
                        }
                        mixL += sig * dropPanL[slot]
                        mixR += sig * dropPanR[slot]
                        val nextEnv = env * dropDecay[slot]
                        dropEnv[slot] = nextEnv
                        if (nextEnv <= 0.0005f) {
                            activeDropSlotsMask = activeDropSlotsMask and bit.inv()
                        }
                    } else {
                        activeDropSlotsMask = activeDropSlotsMask and bit.inv()
                    }
                }
            }

            // --- LAYER 4a: Real Field-Recorded Thunder Clip OR Phone-Speaker-Audible DSP Thunder ---
            val thunderClip = activeThunderClip
            if (thunderClip != null) {
                if (thunderStopping) {
                    thunderVoiceFade = (thunderVoiceFade - voiceFadeStep).coerceAtLeast(0f)
                } else if (thunderVoiceFade < 1f) {
                    thunderVoiceFade = (thunderVoiceFade + voiceFadeStep).coerceAtMost(1f)
                }
                val clipIdx = activeThunderSampleIdx
                if (clipIdx < thunderClip.size && thunderVoiceFade > 0f) {
                    val sample = thunderClip[clipIdx] * INV_SHORT
                    // Symmetric pan-aware head-shadowing (phase-clean, zero comb filter)
                    thunderClipLpL += thunderAlphaL * (sample - thunderClipLpL)
                    thunderClipLpR += thunderAlphaR * (sample - thunderClipLpR)
                    val attackEnv = if (clipIdx < thunderAttackSamples) {
                        clipIdx.toFloat() / thunderAttackSamples.toFloat()
                    } else 1f
                    val clipTailEnv = if (clipIdx > thunderClip.size - safeSampleRate) {
                        ((thunderClip.size - clipIdx).toFloat() / safeSampleRate.toFloat()).coerceIn(0f, 1f)
                    } else 1f
                    val envMul = attackEnv * clipTailEnv * thunderVoiceFade * 1.18f * eventsG
                    val shapedL = fastTanh(thunderClipLpL * 1.15f) * envMul
                    val shapedR = fastTanh(thunderClipLpR * 1.15f) * envMul
                    mixL += shapedL * thunderPanL
                    mixR += shapedR * thunderPanR
                    activeThunderSampleIdx = clipIdx + 1
                } else {
                    activeThunderClip = null
                    activeThunderSampleIdx = 0
                    thunderStopping = false
                    thunderVoiceFade = 1f
                    thunderClipLpL = 0f
                    thunderClipLpR = 0f
                }
            } else if (thunderAgeSec >= 0f) {
                if (thunderStopping) {
                    thunderVoiceFade = (thunderVoiceFade - voiceFadeStep).coerceAtLeast(0f)
                } else if (thunderVoiceFade < 1f) {
                    thunderVoiceFade = (thunderVoiceFade + voiceFadeStep).coerceAtMost(1f)
                }
                if (isControlTick || thunderAgeSec == 0f) {
                    val progress = (thunderAgeSec / thunderDurationSec).coerceIn(0f, 1f)
                    val crackP = (thunderAgeSec / thunderCrackDurSec).coerceIn(0f, 1f)
                    thunderCrackEnv = if (thunderAgeSec < thunderCrackDurSec) {
                        (1f - crackP) * (1f - crackP) * (0.70f + 0.30f * fastSin(crackP * 48f))
                    } else {
                        0f
                    }
                    val attack = (progress / 0.06f).coerceIn(0f, 1f)
                    val decay = exp(-progress * 2.4).toFloat()
                    val rollMod = 0.72f + 0.28f * fastSin(progress * 17.5f)
                    thunderRumbleEnv = attack * decay * rollMod
                }

                // Phase 1: Crisp dry crack transient audible on small speakers
                thunderCrackHpOut = thunderCrackHpCoeff * (thunderCrackHpOut + whiteL - thunderCrackHpPrev)
                thunderCrackHpPrev = whiteL
                val crackSrc = thunderCrackHpOut * thunderCrackEnv * 1.05f

                // Phase 2: Irregular multi-echo rumble feed into circular delay buffer
                val thunderFeed = crackSrc + (whiteL * 0.58f + pinkR * 0.42f) * thunderRumbleEnv
                thunderDelayBuf[thunderWriteIdx] = thunderFeed

                var idxL = thunderWriteIdx - thunderDelaySamplesL
                if (idxL < 0) idxL += thunderDelaySize
                var idxR = thunderWriteIdx - thunderDelaySamplesR
                if (idxR < 0) idxR += thunderDelaySize

                var echoSumL = thunderDelayBuf[idxL] * 0.88f
                var echoSumR = thunderDelayBuf[idxR] * 0.88f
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

                thunderLp1L += thunderLpAlpha * (echoSumL - thunderLp1L)
                thunderLp2L += thunderLpAlpha * (thunderLp1L - thunderLp2L)
                thunderLp1R += thunderLpAlpha * (echoSumR - thunderLp1R)
                thunderLp2R += thunderLpAlpha * (thunderLp1R - thunderLp2R)
                thunderSubLp += thunderSubAlpha * ((thunderLp2L + thunderLp2R) * 0.5f - thunderSubLp)

                val bodyL = fastTanh(thunderLp2L * 4.2f) * 0.88f
                val bodyR = fastTanh(thunderLp2R * 4.2f) * 0.88f
                val vMul = thunderVoiceFade * eventsG
                mixL += (crackSrc * 0.65f + bodyL + thunderSubLp * 1.7f) * thunderPanL * vMul
                mixR += (crackSrc * 0.65f + bodyR + thunderSubLp * 1.7f) * thunderPanR * vMul

                thunderAgeSec += invSampleRate
                if (thunderAgeSec >= thunderDurationSec || thunderVoiceFade <= 0f) {
                    thunderAgeSec = -1f
                    thunderStopping = false
                    thunderVoiceFade = 1f
                }
            }

            // --- LAYER 4b: Windowed Native Stereo Birdsong Phrases OR Harmonic DSP Fallback ---
            if (activeBirdPhraseLen > 0 && birdsBuf != null && birdsBuf.isNotEmpty()) {
                if (birdStopping) {
                    birdVoiceFade = (birdVoiceFade - voiceFadeStep).coerceAtLeast(0f)
                } else if (birdVoiceFade < 1f) {
                    birdVoiceFade = (birdVoiceFade + voiceFadeStep).coerceAtMost(1f)
                }
                val off = activeBirdPhraseOffset
                val len = activeBirdPhraseLen
                val fade = birdFadeSamples.coerceAtMost(len / 3)
                val env = when {
                    off < fade -> off.toFloat() / fade.toFloat().coerceAtLeast(1f)
                    off > len - fade -> (len - off).toFloat() / fade.toFloat().coerceAtLeast(1f)
                    else -> 1f
                } * birdVoiceFade * 0.56f * eventsG
                val sIdx = (activeBirdPhraseStartIdx + off) % birdsBuf.size
                if (birdsBufR != null && birdsBufR.size == birdsBuf.size) {
                    val bL = birdsBuf[sIdx] * INV_SHORT
                    val bR = birdsBufR[sIdx] * INV_SHORT
                    mixL += bL * env * (0.45f + birdPanL * 0.55f)
                    mixR += bR * env * (0.45f + birdPanR * 0.55f)
                } else {
                    val birdSample = (birdsBuf[sIdx] * INV_SHORT) * env
                    mixL += birdSample * birdPanL
                    mixR += birdSample * birdPanR
                }
                activeBirdPhraseOffset = off + 1
                if (activeBirdPhraseOffset >= len || birdVoiceFade <= 0f) {
                    activeBirdPhraseLen = 0
                    activeBirdPhraseOffset = 0
                    birdStopping = false
                    birdVoiceFade = 1f
                }
            } else if (birdAgeSec >= 0f) {
                if (birdStopping) {
                    birdVoiceFade = (birdVoiceFade - voiceFadeStep).coerceAtLeast(0f)
                } else if (birdVoiceFade < 1f) {
                    birdVoiceFade = (birdVoiceFade + voiceFadeStep).coerceAtMost(1f)
                }
                if (isControlTick || birdAgeSec == 0f) {
                    val p = (birdAgeSec / birdDurationSec).coerceIn(0f, 1f)
                    when (birdMotif) {
                        0 -> {
                            birdSyllableEnv = fastSin(p * PI_FLOAT) * (0.62f + 0.38f * fastSin(p * 24f).coerceAtLeast(0f))
                            birdInstFreq = birdBaseFreq + birdFreqSpan * 0.45f * fastSin(p * 32f)
                        }
                        1 -> {
                            birdSyllableEnv = fastSin(p * PI_FLOAT)
                            birdInstFreq = birdBaseFreq + birdFreqSpan * (0.55f - 1.15f * p)
                        }
                        2 -> {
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
                            birdSyllableEnv = fastSin(p * PI_FLOAT) * (0.70f + 0.30f * fastSin(p * 4f * PI_FLOAT))
                            birdInstFreq = birdBaseFreq + birdFreqSpan * 0.65f * fastSin(p * 3f * PI_FLOAT)
                        }
                    }
                }
                birdPhase = wrapTwoPi(birdPhase + TWO_PI * birdInstFreq * invSampleRate)
                val birdSample = (fastSin(birdPhase) * 0.72f + fastSin(birdPhase * 2f) * 0.28f) *
                    birdSyllableEnv * 0.095f * eventsG * birdVoiceFade
                mixL += birdSample * birdPanL
                mixR += birdSample * birdPanR

                birdAgeSec += invSampleRate
                if (birdAgeSec >= birdDurationSec || birdVoiceFade <= 0f) {
                    birdAgeSec = -1f
                    birdStopping = false
                    birdVoiceFade = 1f
                }
            }

            // --- Smoothed, Ghost-Free 4-tap Early Reflections Spatial Matrix ---
            if (erActive) {
                erBufDirty = true
                erBufL[erWriteIdx] = mixL
                erBufR[erWriteIdx] = mixR
                var t0 = erWriteIdx - erTaps[0]; if (t0 < 0) t0 += erBufSize
                var t1 = erWriteIdx - erTaps[1]; if (t1 < 0) t1 += erBufSize
                var t2 = erWriteIdx - erTaps[2]; if (t2 < 0) t2 += erBufSize
                var t3 = erWriteIdx - erTaps[3]; if (t3 < 0) t3 += erBufSize

                var refL = (erBufL[t0] * 0.38f + erBufR[t1] * 0.28f + erBufL[t2] * 0.20f + erBufR[t3] * 0.14f) * erWet
                var refR = (erBufR[t0] * 0.38f + erBufL[t1] * 0.28f + erBufR[t2] * 0.20f + erBufL[t3] * 0.14f) * erWet

                if (erXfade < 1f && prevErMode != acousticsMode) {
                    var pt0 = erWriteIdx - prevErTaps[0]; if (pt0 < 0) pt0 += erBufSize
                    var pt1 = erWriteIdx - prevErTaps[1]; if (pt1 < 0) pt1 += erBufSize
                    var pt2 = erWriteIdx - prevErTaps[2]; if (pt2 < 0) pt2 += erBufSize
                    var pt3 = erWriteIdx - prevErTaps[3]; if (pt3 < 0) pt3 += erBufSize
                    val prevRefL = (erBufL[pt0] * 0.38f + erBufR[pt1] * 0.28f + erBufL[pt2] * 0.20f + erBufR[pt3] * 0.14f) * erWet
                    val prevRefR = (erBufR[pt0] * 0.38f + erBufL[pt1] * 0.28f + erBufR[pt2] * 0.20f + erBufL[pt3] * 0.14f) * erWet
                    refL = lerp(prevRefL, refL, erXfade)
                    refR = lerp(prevRefR, refR, erXfade)
                    erXfade = (erXfade + erXfadeStep).coerceAtMost(1f)
                }

                erWriteIdx++
                if (erWriteIdx >= erBufSize) erWriteIdx = 0

                mixL += refL
                mixR += refR
            } else if (erXfade < 1f) {
                erXfade = 1f
            }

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

            // Strict NaN/Infinity guard across all feedback states (including shelterLpL/R)
            if (!finalL.isFinite() || !finalR.isFinite() || !masterLpL.isFinite() || !masterLpR.isFinite()) {
                resetFilterStates()
            }

            val effectiveGain = masterG * localFadeOutGain * 1.25f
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
        curErWet = endErWet
        fadeOutGain = localFadeOutGain
        curMasterGain = endMasterGain

        // Flush subnormal (denormal) IIR states once per block to prevent ARM/x86 CPU spikes during silence/fades
        flushDenormalStates()
    }

    private fun tapsForAcousticsMode(mode: AudioAcousticsMode): IntArray = when (mode) {
        AudioAcousticsMode.EXTERIOR -> erTapsExt
        AudioAcousticsMode.WINDOW -> erTapsWin
        AudioAcousticsMode.SHELTERED -> erTapsShl
    }

    /**
     * Evaluates a single precipitation texture into [scratchPrecipL]/[scratchPrecipR] with zero
     * heap allocations, smoothly blending procedural noise into real OGG loops via [sampleBankBlend].
     * Uses a 3-bit [alreadyAdvancedMask] (`rainSoft`, `rainSteady`, `hail`) so crossfading out
     * `prevPrecipType` continues advancing any playhead not shared with `currentPrecipType`
     * (eliminating frozen DC offsets / audible pops during 120 ms crossfades).
     */
    private fun evalPrecipSample(
        type: PrecipitationAudioType,
        pinkL: Float,
        pinkR: Float,
        rainSoftBuf: ShortArray?,
        rainSteadyBuf: ShortArray?,
        hailBuf: ShortArray?,
        alreadyAdvancedMask: Int
    ): Int {
        var mask = alreadyAdvancedMask
        when (type) {
            PrecipitationAudioType.SNOW -> {
                scratchPrecipL = pinkL * 0.36f + brownL * 0.28f
                scratchPrecipR = pinkR * 0.36f + brownR * 0.28f
            }
            PrecipitationAudioType.SLEET_HAIL -> {
                val synthL = pinkL * 0.28f + rainHpOutL * (0.24f + dropEnvL * 0.65f)
                val synthR = pinkR * 0.28f + rainHpOutR * (0.24f + dropEnvR * 0.65f)
                val hailSrc = if (hailBuf != null && hailBuf.isNotEmpty()) hailBuf else rainSteadyBuf
                if (hailSrc != null && hailSrc.isNotEmpty()) {
                    val len = hailSrc.size
                    val alreadyAdv = (mask and PLAYHEAD_HAIL) != 0
                    val idxL = if (alreadyAdv) (hailIdx - 1 + len) % len else hailIdx % len
                    val idxR = (idxL + len / 3) % len
                    if (!alreadyAdv) {
                        hailIdx = (idxL + 1) % len
                        mask = mask or PLAYHEAD_HAIL
                    }
                    val realL = (hailSrc[idxL] * INV_SHORT) * 0.78f + rainHpOutL * dropEnvL * 0.22f
                    val realR = (hailSrc[idxR] * INV_SHORT) * 0.78f + rainHpOutR * dropEnvR * 0.22f
                    scratchPrecipL = lerp(synthL, realL, sampleBankBlend)
                    scratchPrecipR = lerp(synthR, realR, sampleBankBlend)
                } else {
                    scratchPrecipL = synthL
                    scratchPrecipR = synthR
                }
            }
            PrecipitationAudioType.DRIZZLE -> {
                val synthL = pinkL * 0.38f + rainHpOutL * (0.16f + dropEnvL * 0.36f)
                val synthR = pinkR * 0.38f + rainHpOutR * (0.16f + dropEnvR * 0.36f)
                if (rainSoftBuf != null && rainSoftBuf.isNotEmpty()) {
                    val len = rainSoftBuf.size
                    val alreadyAdv = (mask and PLAYHEAD_RAIN_SOFT) != 0
                    val idxL = if (alreadyAdv) (rainSoftIdx - 1 + len) % len else rainSoftIdx % len
                    val idxR = (idxL + len / 3) % len
                    if (!alreadyAdv) {
                        rainSoftIdx = (idxL + 1) % len
                        mask = mask or PLAYHEAD_RAIN_SOFT
                    }
                    val realL = (rainSoftBuf[idxL] * INV_SHORT) * 0.88f + rainHpOutL * dropEnvL * 0.20f
                    val realR = (rainSoftBuf[idxR] * INV_SHORT) * 0.88f + rainHpOutR * dropEnvR * 0.20f
                    scratchPrecipL = lerp(synthL, realL, sampleBankBlend)
                    scratchPrecipR = lerp(synthR, realR, sampleBankBlend)
                } else {
                    scratchPrecipL = synthL
                    scratchPrecipR = synthR
                }
            }
            PrecipitationAudioType.RAIN -> {
                val synthL = pinkL * 0.52f + rainHpOutL * (0.24f + dropEnvL * 0.48f)
                val synthR = pinkR * 0.52f + rainHpOutR * (0.24f + dropEnvR * 0.48f)
                if (rainSoftBuf != null && rainSoftBuf.isNotEmpty() && rainSteadyBuf != null && rainSteadyBuf.isNotEmpty()) {
                    val sLen = rainSoftBuf.size
                    val stLen = rainSteadyBuf.size
                    val softAdv = (mask and PLAYHEAD_RAIN_SOFT) != 0
                    val steadyAdv = (mask and PLAYHEAD_RAIN_STEADY) != 0
                    val sIdxL = if (softAdv) (rainSoftIdx - 1 + sLen) % sLen else rainSoftIdx % sLen
                    val sIdxR = (sIdxL + sLen / 3) % sLen
                    val stIdxL = if (steadyAdv) (rainSteadyIdx - 1 + stLen) % stLen else rainSteadyIdx % stLen
                    val stIdxR = (stIdxL + stLen / 3) % stLen
                    if (!softAdv) {
                        rainSoftIdx = (sIdxL + 1) % sLen
                        mask = mask or PLAYHEAD_RAIN_SOFT
                    }
                    if (!steadyAdv) {
                        rainSteadyIdx = (stIdxL + 1) % stLen
                        mask = mask or PLAYHEAD_RAIN_STEADY
                    }
                    val realL = (rainSoftBuf[sIdxL] * INV_SHORT) * 0.45f + (rainSteadyBuf[stIdxL] * INV_SHORT) * 0.58f + rainHpOutL * dropEnvL * 0.22f
                    val realR = (rainSoftBuf[sIdxR] * INV_SHORT) * 0.45f + (rainSteadyBuf[stIdxR] * INV_SHORT) * 0.58f + rainHpOutR * dropEnvR * 0.22f
                    scratchPrecipL = lerp(synthL, realL, sampleBankBlend)
                    scratchPrecipR = lerp(synthR, realR, sampleBankBlend)
                } else if (rainSteadyBuf != null && rainSteadyBuf.isNotEmpty()) {
                    val len = rainSteadyBuf.size
                    val alreadyAdv = (mask and PLAYHEAD_RAIN_STEADY) != 0
                    val idxL = if (alreadyAdv) (rainSteadyIdx - 1 + len) % len else rainSteadyIdx % len
                    val idxR = (idxL + len / 3) % len
                    if (!alreadyAdv) {
                        rainSteadyIdx = (idxL + 1) % len
                        mask = mask or PLAYHEAD_RAIN_STEADY
                    }
                    val realL = (rainSteadyBuf[idxL] * INV_SHORT) * 0.90f + rainHpOutL * dropEnvL * 0.24f
                    val realR = (rainSteadyBuf[idxR] * INV_SHORT) * 0.90f + rainHpOutR * dropEnvR * 0.24f
                    scratchPrecipL = lerp(synthL, realL, sampleBankBlend)
                    scratchPrecipR = lerp(synthR, realR, sampleBankBlend)
                } else {
                    scratchPrecipL = synthL
                    scratchPrecipR = synthR
                }
            }
            PrecipitationAudioType.HEAVY_RAIN -> {
                val synthL = pinkL * 0.56f + rainHpOutL * (0.24f + dropEnvL * 0.52f)
                val synthR = pinkR * 0.56f + rainHpOutR * (0.24f + dropEnvR * 0.52f)
                if (rainSteadyBuf != null && rainSteadyBuf.isNotEmpty()) {
                    val len = rainSteadyBuf.size
                    val alreadyAdv = (mask and PLAYHEAD_RAIN_STEADY) != 0
                    val idxL = if (alreadyAdv) (rainSteadyIdx - 1 + len) % len else rainSteadyIdx % len
                    val idxR = (idxL + len / 3) % len
                    if (!alreadyAdv) {
                        rainSteadyIdx = (idxL + 1) % len
                        mask = mask or PLAYHEAD_RAIN_STEADY
                    }
                    val realL = (rainSteadyBuf[idxL] * INV_SHORT) * 1.05f + pinkL * 0.14f + rainHpOutL * dropEnvL * 0.30f
                    val realR = (rainSteadyBuf[idxR] * INV_SHORT) * 1.05f + pinkR * 0.14f + rainHpOutR * dropEnvR * 0.30f
                    scratchPrecipL = lerp(synthL, realL, sampleBankBlend)
                    scratchPrecipR = lerp(synthR, realR, sampleBankBlend)
                } else {
                    scratchPrecipL = synthL
                    scratchPrecipR = synthR
                }
            }
            PrecipitationAudioType.NONE -> {
                scratchPrecipL = 0f
                scratchPrecipR = 0f
            }
        }
        return mask
    }

    private fun spawnDroplet(mode: Int, amplitude: Float, windowImpact: Float) {
        val slot = nextDropSlot
        nextDropSlot = (nextDropSlot + 1) and (DROP_POOL_SIZE - 1)
        val pan = 0.12f + nextFloat01() * 0.76f
        dropPanL[slot] = 1f - pan
        dropPanR[slot] = pan
        dropFilterState[slot] = 0f
        dropEnv[slot] = 1f
        activeDropSlotsMask = activeDropSlotsMask or (1 shl slot)
        dropMode[slot] = mode
        when (mode) {
            1 -> {
                // Soft muted window-glass patter transient (4-8 ms)
                dropDecay[slot] = lerp(dropGlassDecayBase, dropGlassDecayMin, nextFloat01())
                dropGain[slot] = amplitude * (0.09f + windowImpact * 0.08f)
            }
            2 -> {
                // Crisp dry ice / hail pellet tick transient (2-5 ms)
                dropDecay[slot] = lerp(dropHailDecayBase, dropHailDecayMin, nextFloat01())
                dropGain[slot] = amplitude * 0.24f
            }
            else -> {
                // Gentle warm filtered water droplet puff
                dropDecay[slot] = lerp(dropBubbleDecayBase, dropBubbleDecayMin, nextFloat01())
                dropGain[slot] = amplitude * 0.10f
            }
        }
    }

    private fun updateStochasticSchedulers(
        dtSec: Float,
        target: SoundscapeMixProfile,
        eventsGain: Float,
        windowImpact: Float,
        bank: WeatherAudioSampleBank
    ) {
        // 1. Real-sample OR 2-Phase Stereo DSP Thunder (immediate 1.0–2.4 s initial strike; 35 ms fade on stop)
        if (target.thunderEnabled && eventsGain > 0.01f) {
            if (activeThunderClip == null && thunderAgeSec < 0f) {
                thunderCountdownSec -= dtSec
                if (thunderCountdownSec <= 0f) {
                    val pan = 0.22f + nextFloat01() * 0.56f
                    thunderPanL = 1f - pan
                    thunderPanR = pan
                    thunderStopping = false
                    thunderVoiceFade = 1f
                    thunderClipLpL = 0f
                    thunderClipLpR = 0f
                    val clips = bank.thunderClips
                    if (clips.isNotEmpty()) {
                        var pick = (nextRngInt() and 0x7FFFFFFF) % clips.size
                        if (clips.size >= 2 && pick == lastThunderClipIndex) {
                            pick = (pick + 1) % clips.size
                        }
                        lastThunderClipIndex = pick
                        activeThunderClip = clips[pick]
                        activeThunderSampleIdx = 0
                    } else {
                        thunderDelayBuf.fill(0f)
                        thunderWriteIdx = 0
                        thunderCrackHpPrev = 0f
                        thunderCrackHpOut = 0f
                        thunderLp1L = 0f
                        thunderLp2L = 0f
                        thunderLp1R = 0f
                        thunderLp2R = 0f
                        thunderSubLp = 0f
                        thunderAgeSec = 0f
                        thunderDurationSec = 4.8f + nextFloat01() * 4.0f
                        thunderCrackDurSec = 0.12f + nextFloat01() * 0.16f
                        val maxProp = (safeSampleRate * 0.08f).toInt().coerceAtLeast(1)
                        thunderDelaySamplesL = (maxProp * (pan * 0.85f)).toInt().coerceIn(0, thunderDelaySize / 4)
                        thunderDelaySamplesR = (maxProp * ((1f - pan) * 0.85f)).toInt().coerceIn(0, thunderDelaySize / 4)
                        for (e in 0 until 4) {
                            val sec = 0.09f + e * 0.095f + nextFloat01() * 0.06f
                            thunderEchoDelaySamples[e] = (safeSampleRate * sec).toInt().coerceIn(1, thunderDelaySize / 2)
                            thunderEchoWeight[e] = (0.48f - e * 0.09f) * (0.65f + nextFloat01() * 0.55f)
                        }
                    }
                    val span = (target.thunderMaxIntervalSec - target.thunderMinIntervalSec).coerceAtLeast(1f)
                    thunderCountdownSec = target.thunderMinIntervalSec + nextFloat01() * span
                    thunderTriggerCount++
                }
            } else if (thunderStopping) {
                thunderStopping = false
            }
        } else {
            if (activeThunderClip != null || thunderAgeSec >= 0f) {
                thunderStopping = true
            }
            thunderCountdownSec = 1.0f + nextFloat01() * 1.4f
        }

        // 2. Windowed Real Birdsong Phrases OR Harmonic DSP Bird Motifs (35 ms fade on stop)
        if (target.birdsEnabled && eventsGain > 0.01f) {
            if (activeBirdPhraseLen == 0 && birdAgeSec < 0f) {
                birdCountdownSec -= dtSec
                if (birdCountdownSec <= 0f) {
                    val pan = 0.2f + nextFloat01() * 0.6f
                    birdPanL = 1f - pan
                    birdPanR = pan
                    birdStopping = false
                    birdVoiceFade = 1f
                    val birdsBuf = bank.birdsLoop
                    if (birdsBuf != null && birdsBuf.size >= safeSampleRate * 2) {
                        val durSec = 5.0f + nextFloat01() * 4.5f
                        activeBirdPhraseLen = (safeSampleRate * durSec).toInt().coerceIn(safeSampleRate, birdsBuf.size)
                        activeBirdPhraseStartIdx = ((nextRngInt() and 0x7FFFFFFF) % birdsBuf.size)
                        activeBirdPhraseOffset = 0
                        birdCountdownSec = 1.2f + nextFloat01() * 2.4f
                    } else if (!isSampleBankLoading) {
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
                        birdCountdownSec = 3.5f + nextFloat01() * 6.5f
                    }
                }
            } else if (birdStopping) {
                birdStopping = false
            }
        } else {
            if (activeBirdPhraseLen > 0 || birdAgeSec >= 0f) {
                birdStopping = true
            }
            birdCountdownSec = 0.25f + nextFloat01() * 0.45f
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

    internal fun resetFilterStates() {
        p0L = 0f; p1L = 0f; p2L = 0f; p3L = 0f; p4L = 0f; p5L = 0f; p6L = 0f
        p0R = 0f; p1R = 0f; p2R = 0f; p3R = 0f; p4R = 0f; p5R = 0f; p6R = 0f
        masterLpL = 0f; masterLpR = 0f
        windLpL = 0f; windBpL = 0f; windLpR = 0f; windBpR = 0f
        gustTargetL = 0.55f; gustTargetR = 0.55f
        gustSmoothL = 0.55f; gustSmoothR = 0.55f
        snowLpL = 0f; snowLpR = 0f
        windSampleLpL = 0f; windSampleLpR = 0f
        thunderClipLpL = 0f; thunderClipLpR = 0f
        dropEnvL = 0f; dropEnvR = 0f
        activeDropSlotsMask = 0
        dropFilterState.fill(0f)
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
        erBufL.fill(0f)
        erBufR.fill(0f)
        erWriteIdx = 0
        erBufDirty = false
    }

    private fun flushDenormal(x: Float): Float = if (abs(x) < DENORMAL_FLOOR) 0f else x

    private fun flushDenormalStates() {
        p0L = flushDenormal(p0L); p1L = flushDenormal(p1L); p2L = flushDenormal(p2L)
        p3L = flushDenormal(p3L); p4L = flushDenormal(p4L); p5L = flushDenormal(p5L); p6L = flushDenormal(p6L)
        p0R = flushDenormal(p0R); p1R = flushDenormal(p1R); p2R = flushDenormal(p2R)
        p3R = flushDenormal(p3R); p4R = flushDenormal(p4R); p5R = flushDenormal(p5R); p6R = flushDenormal(p6R)
        brownL = flushDenormal(brownL); brownR = flushDenormal(brownR)
        windLpL = flushDenormal(windLpL); windBpL = flushDenormal(windBpL)
        windLpR = flushDenormal(windLpR); windBpR = flushDenormal(windBpR)
        snowLpL = flushDenormal(snowLpL); snowLpR = flushDenormal(snowLpR)
        windSampleLpL = flushDenormal(windSampleLpL); windSampleLpR = flushDenormal(windSampleLpR)
        thunderClipLpL = flushDenormal(thunderClipLpL); thunderClipLpR = flushDenormal(thunderClipLpR)
        rainHpPrevL = flushDenormal(rainHpPrevL); rainHpOutL = flushDenormal(rainHpOutL)
        rainHpPrevR = flushDenormal(rainHpPrevR); rainHpOutR = flushDenormal(rainHpOutR)
        dropEnvL = flushDenormal(dropEnvL); dropEnvR = flushDenormal(dropEnvR)
        shelterLpL = flushDenormal(shelterLpL); shelterLpR = flushDenormal(shelterLpR)
        shelterResLpL = flushDenormal(shelterResLpL); shelterResBpL = flushDenormal(shelterResBpL)
        shelterResLpR = flushDenormal(shelterResLpR); shelterResBpR = flushDenormal(shelterResBpR)
        thunderCrackHpPrev = flushDenormal(thunderCrackHpPrev); thunderCrackHpOut = flushDenormal(thunderCrackHpOut)
        thunderLp1L = flushDenormal(thunderLp1L); thunderLp2L = flushDenormal(thunderLp2L)
        thunderLp1R = flushDenormal(thunderLp1R); thunderLp2R = flushDenormal(thunderLp2R)
        thunderSubLp = flushDenormal(thunderSubLp)
        masterLpL = flushDenormal(masterLpL); masterLpR = flushDenormal(masterLpR)
        for (s in 0 until DROP_POOL_SIZE) {
            dropFilterState[s] = flushDenormal(dropFilterState[s])
            dropEnv[s] = flushDenormal(dropEnv[s])
        }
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
        private const val INV_SHORT = 1.0f / 32768.0f
        private const val DROP_POOL_SIZE = 8
        private const val PLAYHEAD_RAIN_SOFT = 1
        private const val PLAYHEAD_RAIN_STEADY = 2
        private const val PLAYHEAD_HAIL = 4
        private const val DENORMAL_FLOOR = 1e-20f
        private const val LUT_SIZE = 2048
        private const val LUT_MASK = LUT_SIZE - 1
        private const val LUT_SCALE = LUT_SIZE / TWO_PI

        private val SIN_LUT: FloatArray = FloatArray(LUT_SIZE) { i ->
            sin(i * TWO_PI / LUT_SIZE)
        }
    }
}
