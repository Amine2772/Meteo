package fr.meteomeru.app.ui.components

import kotlin.math.floor
import kotlin.math.sqrt

/**
 * 100% original OpenGL ES 3.00 weather background shader suite (Xiaomi HyperOS balanced realism).
 *
 * Architecture:
 * - Pre-baked tileable 256x256 RGBA8 noise LUT (`generateSeamlessNoiseLut`) eliminates all
 *   per-pixel ALU hashes and Adreno/Mali precision seam artifacts.
 * - Pass 1 (340/760 aspect-exact FBO): Physical sky dome, organic Milky Way dust band,
 *   3D undulating Aurora Borealis curtains, curved-slab 7..8-step silky volumetric raymarched
 *   clouds (Perlin-Worley R/G/B only, IGN jitter, Beer-Lambert transmittance, Henyey-Greenstein
 *   forward silver-lining, powder effect, 3D intra-cloud lightning), and volumetric valley mist.
 * - Pass 2 (Full-res): Smooth 4-tap tent-filtered composite (or 13-tap modal blur) with
 *   anti-banding dither, crisp full-res Sun photosphere & Moon with maria + exact spherical phase
 *   terminator, pinpoint twinkling stars & shooting stars, 3D perspective rain/hail/snowfall
 *   particles, and fractal 3D lightning ribbons.
 * - Pass 3 (Full-res, precipitation scenes only): Camera-glass refractive convex water droplets,
 *   sliding trails, and delicate splash rings refracting the live Pass 1 scene FBO.
 */
internal object WeatherGlShaders {

    /** Process-level cached 256x256 tileable noise LUT so rotation/resume never recomputes it. */
    internal val sharedNoiseLutBytes: ByteArray by lazy { generateSeamlessNoiseLut(256) }

    /**
     * Generates a deterministic, seamlessly tileable RGBA8 noise texture of [size] x [size]:
     * - R: Smooth multi-octave periodic value noise (cloud envelope & atmospheric carrier)
     * - G: Inverted periodic Worley cellular distance (fluffy cauliflower cumulus billows)
     * - B: Higher-frequency Worley-Perlin detail octave (sculpted cloud edges & Milky Way knots)
     * - A: Fine periodic grain (micro-erosion & 8-bit anti-banding dither)
     */
    internal fun generateSeamlessNoiseLut(size: Int = 256): ByteArray {
        val dim = size.coerceIn(32, 512)
        val out = ByteArray(dim * dim * 4)

        // Precompute periodic value grids (periods 8, 16, 32, 64)
        val val8 = buildValueGrid(8, seed = 1013)
        val val16 = buildValueGrid(16, seed = 2029)
        val val32 = buildValueGrid(32, seed = 4057)
        val val64 = buildValueGrid(64, seed = 8111)

        // Precompute periodic Worley feature points (periods 8, 16, 32)
        val worley8X = FloatArray(8 * 8)
        val worley8Y = FloatArray(8 * 8)
        fillWorleyGrid(8, 3079, worley8X, worley8Y)

        val worley16X = FloatArray(16 * 16)
        val worley16Y = FloatArray(16 * 16)
        fillWorleyGrid(16, 6151, worley16X, worley16Y)

        val worley32X = FloatArray(32 * 32)
        val worley32Y = FloatArray(32 * 32)
        fillWorleyGrid(32, 9227, worley32X, worley32Y)

        val invDim = 1f / dim.toFloat()
        var offset = 0
        for (y in 0 until dim) {
            val v = y * invDim
            for (x in 0 until dim) {
                val u = x * invDim

                // R: Smooth periodic value noise (low + mid octave)
                val n8 = samplePeriodicValue(val8, 8, u, v)
                val n16 = samplePeriodicValue(val16, 16, u, v)
                val rVal = (n8 * 0.68f + n16 * 0.32f).coerceIn(0f, 1f)

                // G: Inverted Worley billow cellular (cauliflower cumulus lobes)
                val w8 = samplePeriodicWorley(worley8X, worley8Y, 8, u, v)
                val w16 = samplePeriodicWorley(worley16X, worley16Y, 16, u, v)
                val gVal = (w8 * 0.66f + w16 * 0.34f).coerceIn(0f, 1f)

                // B: Higher-frequency detail octave (Worley + value blend for edge erosion)
                val n32 = samplePeriodicValue(val32, 32, u, v)
                val w32 = samplePeriodicWorley(worley32X, worley32Y, 32, u, v)
                val bVal = (w16 * 0.36f + w32 * 0.34f + n32 * 0.30f).coerceIn(0f, 1f)

                // A: Fine high-frequency grain for crisp micro-detail and OLED dither
                val n64 = samplePeriodicValue(val64, 64, u, v)
                val fineHash = hashGridInt(x, y, 7919)
                val aVal = (n64 * 0.58f + fineHash * 0.42f).coerceIn(0f, 1f)

                out[offset++] = (rVal * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                out[offset++] = (gVal * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                out[offset++] = (bVal * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
                out[offset++] = (aVal * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    private fun hashGridInt(x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h and 0x7FFFFFFF).toFloat() / 2147483647.0f)
    }

    private fun buildValueGrid(period: Int, seed: Int): FloatArray {
        val grid = FloatArray(period * period)
        for (gy in 0 until period) {
            val row = gy * period
            for (gx in 0 until period) {
                grid[row + gx] = hashGridInt(gx, gy, seed)
            }
        }
        return grid
    }

    private fun fillWorleyGrid(period: Int, seed: Int, outX: FloatArray, outY: FloatArray) {
        for (gy in 0 until period) {
            val row = gy * period
            for (gx in 0 until period) {
                val idx = row + gx
                // Keep feature points slightly inset from borders for rounder billows
                outX[idx] = 0.14f + 0.72f * hashGridInt(gx, gy, seed)
                outY[idx] = 0.14f + 0.72f * hashGridInt(gx, gy, seed + 193)
            }
        }
    }

    private fun samplePeriodicValue(grid: FloatArray, period: Int, u: Float, v: Float): Float {
        val fx = u * period
        val fy = v * period
        val ix0 = floor(fx).toInt()
        val iy0 = floor(fy).toInt()
        val tx = fx - ix0
        val ty = fy - iy0
        // Quintic smoothstep for C2 continuous derivatives (zero grid creases)
        val sx = tx * tx * tx * (tx * (tx * 6f - 15f) + 10f)
        val sy = ty * ty * ty * (ty * (ty * 6f - 15f) + 10f)

        val x0 = ((ix0 % period) + period) % period
        val y0 = ((iy0 % period) + period) % period
        val x1 = (x0 + 1) % period
        val y1 = (y0 + 1) % period

        val v00 = grid[y0 * period + x0]
        val v10 = grid[y0 * period + x1]
        val v01 = grid[y1 * period + x0]
        val v11 = grid[y1 * period + x1]

        val top = v00 + (v10 - v00) * sx
        val bot = v01 + (v11 - v01) * sx
        return top + (bot - top) * sy
    }

    private fun samplePeriodicWorley(
        ptsX: FloatArray,
        ptsY: FloatArray,
        period: Int,
        u: Float,
        v: Float
    ): Float {
        val fx = u * period
        val fy = v * period
        val cx = floor(fx).toInt()
        val cy = floor(fy).toInt()
        val localX = fx - cx
        val localY = fy - cy

        var minDistSq = 10f
        for (dy in -1..1) {
            val ny = ((cy + dy) % period + period) % period
            val row = ny * period
            for (dx in -1..1) {
                val nx = ((cx + dx) % period + period) % period
                val idx = row + nx
                val px = dx + ptsX[idx] - localX
                val py = dy + ptsY[idx] - localY
                val dSq = px * px + py * py
                if (dSq < minDistSq) {
                    minDistSq = dSq
                }
            }
        }
        val dist = sqrt(minDistSq).coerceIn(0f, 1.15f)
        val inv = (1f - dist / 1.10f).coerceIn(0f, 1f)
        // Smooth billowy dome falloff
        return inv * inv * (3f - 2f * inv)
    }

    // =========================================================================
    // SHARED FULLSCREEN QUAD VERTEX SHADER (Passes 1 & 2)
    // =========================================================================

    internal const val FULLSCREEN_VS: String = """#version 300 es
layout(location = 0) in vec2 aPos;
out vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    // =========================================================================
    // PASS 1: HALF-RES VOLUMETRIC SKY, RAYMARCHED 3D CLOUDS, MIST & MILKY WAY
    // =========================================================================

    internal const val SKY_CLOUD_VS: String = FULLSCREEN_VS

    internal const val SKY_CLOUD_FS: String = """#version 300 es
precision highp float;
precision highp sampler2D;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uNoiseTex;
uniform vec2 uResolution;
uniform vec2 uCloudDrift;
uniform vec2 uCirrusDrift;
uniform vec2 uFogDrift;
uniform float uCloudMorphZ;
uniform float uCloudCover;
uniform float uCloudLow;
uniform float uCloudMid;
uniform float uCloudHigh;
uniform float uCloudDarkness;
uniform float uFogDensity;
uniform float uSunIntensity;
uniform float uIsGoldenHour;
uniform float uIsNight;
uniform float uIsLightTheme;
uniform float uMilkyWay;
uniform float uAuroraIntensity;
uniform float uAuroraPhase;
uniform vec2 uLightPos;
uniform vec2 uFlashPos;
uniform float uFlashIntensity;
uniform vec2 uParallax;
uniform vec3 uSkyTop;
uniform vec3 uSkyMid;
uniform vec3 uSkyBot;
uniform vec3 uCloudLit;
uniform vec3 uCloudShadow;
uniform vec3 uSunColor;

// Smooth 3D volumetric noise via trilinear Z-slicing of the 256x256 tileable LUT
// Fractional slice offsets preserve full UV precision forever with zero seam artifacts.
vec4 sampleNoise3D(vec3 p) {
    float zFloor = floor(p.z);
    float zFrac = p.z - zFloor;
    float sFrac = zFrac * zFrac * (3.0 - 2.0 * zFrac);
    vec2 off0 = fract(vec2(zFloor * 0.3713, zFloor * 0.1937));
    vec2 off1 = fract(vec2((zFloor + 1.0) * 0.3713, (zFloor + 1.0) * 0.1937));
    vec4 t0 = texture(uNoiseTex, p.xy + off0);
    vec4 t1 = texture(uNoiseTex, p.xy + off1);
    return mix(t0, t1, sFrac);
}

// Henyey-Greenstein phase function for realistic forward silver-lining & back scatter
float henyeyGreenstein(float cosTheta, float g) {
    float g2 = g * g;
    float denom = max(1.0 + g2 - 2.0 * g * cosTheta, 0.04);
    return (1.0 - g2) / (4.0 * 3.14159265 * pow(denom, 1.5));
}

// Evaluates silky 3D volumetric cumulus cloud density at world position p inside the curved slab.
// Uses strictly smooth periodic R/G/B Perlin-Worley channels (zero white-noise .a grain).
float evaluateCloudDensity(vec3 p, float heightFrac, vec2 windDrift, float morphZ, float coverage, float lowWeight, float midWeight) {
    // Domain-warped 3D coordinates sized so multiple cumulus towers frame a portrait viewport
    vec3 baseCoord = vec3(p.xz * 0.155 + windDrift, p.y * 0.34 + morphZ);
    vec4 baseTex = sampleNoise3D(baseCoord);

    // Smooth Perlin (R) and inverted Worley billow (G) for silky cumulus domes
    float perlin = smoothstep(0.18, 0.82, baseTex.r);
    float worley = smoothstep(0.14, 0.88, baseTex.g);
    float billow = clamp(mix(perlin, worley, 0.54) + perlin * worley * 0.24, 0.0, 1.0);

    // Soft vertical cumulus profile: gentle flat base, billowing cauliflower crown
    float baseShape = smoothstep(0.0, 0.18, heightFrac);
    float topHeight = mix(0.78, 1.0, clamp(lowWeight * 0.45 + midWeight * 0.55 + billow * 0.22, 0.0, 1.0));
    float topShape = smoothstep(topHeight, topHeight * 0.46, heightFrac);
    float verticalProfile = baseShape * topShape;

    // Coverage remapping BEFORE vertical profile so cores never collapse to 0.0
    float threshold = mix(0.68, 0.18, clamp(coverage, 0.0, 1.0));
    float baseDensity = clamp((billow - threshold) / max(1.0 - threshold, 0.22), 0.0, 1.0);
    baseDensity *= verticalProfile;
    if (baseDensity <= 0.004) {
        return 0.0;
    }

    // Light smooth Worley-Perlin fringe erosion using R/G/B only (integer drift multiplier = 100% seamless)
    vec2 detailUv = p.xz * 0.26 + windDrift * 2.0 + vec2(p.y * 0.18, -p.y * 0.15);
    vec4 detailTex = texture(uNoiseTex, detailUv);
    float detailNoise = detailTex.b * 0.56 + detailTex.g * 0.28 + detailTex.r * 0.16;
    float erosion = (1.0 - detailNoise) * 0.22 * (1.0 - baseDensity) * (1.0 - baseDensity);
    float sculpted = clamp(baseDensity - erosion, 0.0, 1.0);

    return smoothstep(0.04, 0.78, sculpted);
}

// Single-tap shadow-ray density evaluator (1 texture fetch instead of 2-tap Z-slice,
// invoked only when primary density > 0.08).
float evaluateCloudDensityFast(vec3 p, float heightFrac, vec2 windDrift, float morphZ, float coverage, float lowWeight, float midWeight) {
    vec2 sliceOff = fract(vec2(morphZ * 0.3713, morphZ * 0.1937));
    vec2 uv = p.xz * 0.155 + windDrift + sliceOff + vec2(p.y * 0.126, p.y * 0.066);
    vec4 baseTex = texture(uNoiseTex, uv);
    float perlin = smoothstep(0.18, 0.82, baseTex.r);
    float worley = smoothstep(0.14, 0.88, baseTex.g);
    float billow = clamp(mix(perlin, worley, 0.54) + perlin * worley * 0.24, 0.0, 1.0);
    float baseShape = smoothstep(0.0, 0.18, heightFrac);
    float topHeight = mix(0.78, 1.0, clamp(lowWeight * 0.45 + midWeight * 0.55 + billow * 0.22, 0.0, 1.0));
    float topShape = smoothstep(topHeight, topHeight * 0.46, heightFrac);
    float verticalProfile = baseShape * topShape;
    float threshold = mix(0.68, 0.18, clamp(coverage, 0.0, 1.0));
    float baseDensity = clamp((billow - threshold) / max(1.0 - threshold, 0.22), 0.0, 1.0) * verticalProfile;
    return smoothstep(0.04, 0.78, baseDensity);
}

void main() {
    vec2 res = max(uResolution, vec2(1.0, 1.0));
    float aspect = res.x / res.y;
    // Screen coordinates: screenY = 0 at top, 1 at bottom (matches Compose uLightPos)
    float screenY = 1.0 - vUv.y;
    vec2 pAspect = vec2((vUv.x - 0.5) * aspect, screenY);
    vec2 lightAspect = vec2((uLightPos.x - 0.5) * aspect, uLightPos.y) + uParallax * 0.015;

    // 1. Physical HyperOS atmospheric sky dome gradient
    float tMid = smoothstep(0.0, 0.52, screenY);
    float tBot = smoothstep(0.38, 1.0, screenY);
    vec3 sky = mix(uSkyTop, uSkyMid, tMid);
    sky = mix(sky, uSkyBot, tBot);

    // Subtle Rayleigh/Mie horizon aerial scattering glow
    float dHorizon = screenY - 0.90;
    float horizonBand = exp(-(dHorizon * dHorizon) * 22.0);
    vec3 horizonScatter = uIsGoldenHour > 0.5
        ? vec3(1.0, 0.60, 0.28)
        : (uIsNight > 0.5 ? vec3(0.10, 0.21, 0.38) : mix(uSkyBot, vec3(0.88, 0.96, 1.0), 0.42));
    float scatterAmt = uIsNight > 0.5
        ? (uIsLightTheme > 0.5 ? 0.10 : 0.20)
        : (uIsGoldenHour > 0.5 ? (uIsLightTheme > 0.5 ? 0.22 : 0.34) : (uIsLightTheme > 0.5 ? 0.15 : 0.18));
    sky += horizonScatter * horizonBand * scatterAmt * (1.0 - uCloudDarkness * 0.68);

    // 2. Organic Milky Way dust band using tileable uNoiseTex (clear nights)
    if (uMilkyWay > 0.01) {
        vec2 mwShift = uParallax * 0.008;
        vec2 centered = vec2(vUv.x - 0.46 - mwShift.x, screenY - 0.34 - mwShift.y);
        vec2 mw = vec2(
            centered.x * 0.9048 - centered.y * 0.4259,
            centered.x * 0.4259 + centered.y * 0.9048
        );
        float band = exp(-mw.y * mw.y * 44.0) * smoothstep(0.86, 0.12, screenY);
        vec4 mwN1 = texture(uNoiseTex, vec2(mw.x * 0.95 + 0.17, mw.y * 1.55 + 0.41));
        vec4 mwN2 = texture(uNoiseTex, vec2(mw.x * 2.10 + 0.63, mw.y * 2.95 + 0.22));
        vec4 riftN = texture(uNoiseTex, vec2(mw.x * 1.45 - 0.31, mw.y * 3.40 + 0.77));

        float riftCenter = exp(-mw.y * mw.y * 175.0);
        float darkLane = riftCenter * smoothstep(0.36, 0.68, riftN.r * 0.65 + riftN.b * 0.35);
        float cloudSig = smoothstep(0.28, 0.72, mwN1.r * 0.62 + mwN1.b * 0.38) * 0.65
            + smoothstep(0.36, 0.78, mwN2.b * 0.60 + mwN2.g * 0.40) * 0.35;
        vec3 mwCol = mix(vec3(0.26, 0.44, 0.82), vec3(0.82, 0.90, 1.0), cloudSig);
        float mwStrength = band * (0.24 + 0.76 * cloudSig) * (1.0 - darkLane * 0.74) * uMilkyWay;
        sky += mwCol * mwStrength * (uIsLightTheme > 0.5 ? 0.10 : 0.28);

        float dAirglow = screenY - 0.88;
        float airglow = exp(-(dAirglow * dAirglow) * 18.0);
        sky += vec3(0.07, 0.16, 0.29) * airglow * (1.0 - uIsLightTheme) * 0.44;
    }

    // 2B. 3D Undulating Aurora Borealis Curtains (emerald green -> cyan -> violet/magenta)
    // Seamless 2*PI integer-harmonic waves, zero grain, rendered behind clouds so clouds occlude naturally.
    if (uAuroraIntensity > 0.01 && screenY < 0.74) {
        vec2 aurShift = uParallax * 0.018;
        float horizonFade = smoothstep(0.74, 0.24, screenY) * smoothstep(0.0, 0.07, screenY);
        vec3 auroraAccum = vec3(0.0);

        for (int c = 0; c < 2; c++) {
            float cf = float(c);
            float depthZ = mix(1.0, 1.55, cf);
            float ax = (vUv.x - 0.5 - aurShift.x * (1.2 - cf * 0.35)) * aspect * depthZ;
            float ay = screenY - aurShift.y * (0.8 - cf * 0.3);

            // Curved geomagnetic oval arc undulating seamlessly across the upper sky
            float baseLine = mix(0.37, 0.25, cf) + ax * ax * mix(0.11, 0.08, cf);
            float wave1 = sin(ax * 3.2 + uAuroraPhase * 1.0 + cf * 2.1) * 0.055;
            float wave2 = sin(ax * 6.4 - uAuroraPhase * 2.0 + cf * 4.3) * 0.022;
            float ribbonY = baseLine + wave1 + wave2;

            float hAbove = ribbonY - ay;
            float curtainHeight = mix(0.28, 0.22, cf);
            float vNorm = clamp(hAbove / curtainHeight, 0.0, 1.0);
            float lowerEdge = smoothstep(-0.035, 0.028, hAbove);
            float upperFade = pow(max(1.0 - vNorm, 0.0001), 1.65);
            float vEnv = lowerEdge * upperFade;

            if (vEnv > 0.002) {
                float rayPhase = ax * 14.0 + sin(ax * 4.5 + uAuroraPhase * 1.0 + cf * 1.7) * 1.6;
                float rays = 0.56 + 0.28 * sin(rayPhase + uAuroraPhase * 2.0)
                    + 0.16 * sin(rayPhase * 2.0 - uAuroraPhase * 1.0 + cf * 2.4);
                vec2 smoothUv = vec2(ax * 0.24 + cf * 0.37, vNorm * 0.20 + 0.15 + cf * 0.31);
                float veilSmooth = smoothstep(0.18, 0.85, texture(uNoiseTex, smoothUv).r);
                float sheetIntensity = vEnv * rays * (0.58 + 0.42 * veilSmooth);

                vec3 colEmerald = vec3(0.14, 0.96, 0.56);
                vec3 colCyan = vec3(0.12, 0.82, 0.92);
                vec3 colViolet = vec3(0.68, 0.26, 0.88);
                vec3 colLowMid = mix(colEmerald, colCyan, smoothstep(0.12, 0.56, vNorm));
                vec3 curtainCol = mix(colLowMid, colViolet, smoothstep(0.45, 0.94, vNorm));

                auroraAccum += curtainCol * sheetIntensity * mix(0.64, 0.42, cf);
            }
        }

        float aurScale = uAuroraIntensity * horizonFade * (uIsLightTheme > 0.5 ? 0.38 : 0.92);
        sky += auroraAccum * aurScale;
    }

    // 3. Smooth atmospheric solar / lunar Mie sky glow (ZERO geometric stripes!)
    vec2 toLight = pAspect - lightAspect;
    float distLight = length(toLight);
    if (uSunIntensity > 0.01) {
        float innerGlow = exp(-distLight * 5.2);
        float wideMie = exp(-distLight * 1.75);
        float glowScale = uSunIntensity * (uIsNight > 0.5 ? 0.32 : (uIsLightTheme > 0.5 ? 0.46 : 0.68));
        sky += uSunColor * (innerGlow * 0.36 + wideMie * 0.16) * glowScale;
        if (uIsGoldenHour > 0.01) {
            float dWarm = screenY - 0.78;
            float warmHorizon = exp(-(dWarm * dWarm) * 6.5);
            sky += vec3(1.0, 0.50, 0.20) * warmHorizon * uIsGoldenHour * (uIsLightTheme > 0.5 ? 0.20 : 0.32);
        }
    }

    // 4. True 3D Volumetric Raymarched Clouds through curved atmospheric slab
    float maxCloud = max(uCloudCover, max(uCloudLow, max(uCloudMid, uCloudHigh)));
    if (maxCloud > 0.02) {
        vec2 windDrift = uCloudDrift;

        // 3D Camera ray looking out & up into sky dome (Y parallax aligned with screenY sky/sun/Milky Way)
        vec2 rayScreen = vec2((vUv.x - 0.5) * aspect - uParallax.x * 0.055, (vUv.y - 0.16) + uParallax.y * 0.055);
        float elevY = max(rayScreen.y * 0.88 + 0.20, 0.075);
        vec3 rd = normalize(vec3(rayScreen.x * 1.18, elevY, 1.0));

        // 3D Sun / Moon direction vector matched to uLightPos
        vec2 sunScreen = vec2((uLightPos.x - 0.5) * aspect, (1.0 - uLightPos.y) - 0.16);
        vec3 sunDir = normalize(vec3(sunScreen.x * 1.18, max(sunScreen.y * 0.88 + 0.22, 0.16), 1.0));
        float cosTheta = clamp(dot(rd, sunDir), -1.0, 1.0);

        // Dual-lobe Henyey-Greenstein phase for realistic silver lining + soft back-scatter
        float hgFwd = henyeyGreenstein(cosTheta, 0.62);
        float hgBack = henyeyGreenstein(cosTheta, -0.22);
        float phaseVal = mix(hgBack, hgFwd, 0.72) * 2.8;
        float phase = clamp(0.68 + phaseVal * (uIsNight > 0.5 ? 0.32 : 0.85), 0.55, 2.35);

        // High wispy cirrus layer above the cumulus slab (100% seamless mod-1 drift)
        if (uCloudHigh > 0.03 && screenY < 0.72) {
            float tCirrus = 4.2 / max(rd.y, 0.12);
            vec2 cirrusPos = rd.xz * min(tCirrus, 24.0);
            vec2 warp = texture(uNoiseTex, cirrusPos * 0.035 + uCirrusDrift).rg - 0.5;
            vec4 cirrusN = texture(uNoiseTex, cirrusPos * 0.075 + warp * 0.14 + uCirrusDrift);
            float cirrusVal = cirrusN.r * 0.58 + cirrusN.b * 0.42;
            float cThresh = mix(0.72, 0.44, clamp(uCloudHigh, 0.0, 1.0));
            float cirrusMask = smoothstep(cThresh, cThresh + 0.20, cirrusVal)
                * smoothstep(0.72, 0.14, screenY)
                * smoothstep(0.0, 0.14, vUv.y);
            vec3 cirrusCol = mix(uCloudLit, vec3(0.96, 0.98, 1.0), 0.32);
            sky = mix(sky, cirrusCol, cirrusMask * (uIsNight > 0.5 ? 0.22 : 0.38));
        }

        // Curved volumetric cumulus slab raymarch (adaptive 7..8 silky steps)
        float volCover = clamp(max(uCloudCover, uCloudLow * 0.58 + uCloudMid * 0.42), 0.0, 1.0);
        if (volCover > 0.03 && vUv.y > 0.04) {
            const float CLOUD_BASE = 1.40;
            const float CLOUD_TOP = 3.20;
            const float CLOUD_THICKNESS = CLOUD_TOP - CLOUD_BASE;
            int steps = (volCover < 0.45) ? 7 : 8;

            float tNear = CLOUD_BASE / rd.y;
            float tFar = min(CLOUD_TOP / rd.y, tNear + 10.5);
            float tSpan = max(tFar - tNear, 0.25);
            float stepLen = tSpan / float(steps);

            // Interleaved Gradient Noise (IGN) eliminates volumetric banding without white-noise grain
            float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
            float t = tNear + jitter * (0.5 * stepLen);

            // 3D intra-cloud lightning point light coordinates (only computed when flashing)
            vec3 flashPos3D = vec3(0.0);
            if (uFlashIntensity > 0.002) {
                vec2 flashScreen = vec2((uFlashPos.x - 0.5) * aspect, (1.0 - uFlashPos.y) - 0.16);
                vec3 flashRd = normalize(vec3(flashScreen.x * 1.18, max(flashScreen.y * 0.88 + 0.20, 0.16), 1.0));
                flashPos3D = flashRd * (2.25 / flashRd.y);
            }

            vec3 accumLight = vec3(0.0);
            float transmittance = 1.0;
            float sigmaExt = mix(1.38, 2.05, uCloudDarkness);
            float sigmaLight = mix(1.45, 2.30, uCloudDarkness);
            float sunStrength = uIsNight > 0.5 ? 0.68 : mix(1.28, 0.70, uCloudDarkness);

            // Loop-invariant lighting tints hoisted outside the raymarch loop
            vec3 nightLiftedLit = mix(uCloudLit, vec3(0.62, 0.76, 0.96), uIsNight * 0.25);
            vec3 skyTopTint = mix(nightLiftedLit, uSkyTop * 1.15, 0.16);
            vec3 bellyTint = uCloudShadow * mix(0.96, 0.68, uCloudDarkness);
            vec3 directTint = mix(nightLiftedLit, uSunColor, uIsGoldenHour > 0.5 ? 0.62 : 0.34);
            float ambientScale = mix(0.74, 0.56, uCloudDarkness);

            for (int i = 0; i < 8; i++) {
                if (i >= steps || transmittance < 0.035) {
                    break;
                }
                vec3 pos = rd * t;
                // Gentle Earth-atmosphere dome curvature so distant clouds curve gracefully downward
                float curvedY = pos.y - dot(pos.xz, pos.xz) * 0.0085;
                float hFrac = (curvedY - CLOUD_BASE) / CLOUD_THICKNESS;

                if (hFrac > 0.0 && hFrac < 1.0) {
                    float dens = evaluateCloudDensity(pos, hFrac, windDrift, uCloudMorphZ, volCover, uCloudLow, uCloudMid);
                    if (dens > 0.004) {
                        // Single-tap directional sun/moon self-shadowing (only when dens > 0.08)
                        vec3 lightPos3D = pos + sunDir * 0.52;
                        float lightCurvedY = lightPos3D.y - dot(lightPos3D.xz, lightPos3D.xz) * 0.0085;
                        float lightHFrac = clamp((lightCurvedY - CLOUD_BASE) / CLOUD_THICKNESS, 0.0, 1.0);
                        float lightDens = (dens > 0.08)
                            ? evaluateCloudDensityFast(lightPos3D, lightHFrac, windDrift, uCloudMorphZ, volCover, uCloudLow, uCloudMid)
                            : dens;

                        // Beer-Lambert attenuation + silver-lining powder effect
                        float odLight = lightDens * 0.85 + dens * 0.25 * (1.0 - hFrac);
                        float beer = exp(-odLight * sigmaLight);
                        float powder = 1.0 - exp(-dens * stepLen * 2.4);
                        float energy = beer * (0.42 + 0.58 * powder) * phase;

                        // Ambient illumination: sky-lit bright crown vs cool atmospheric shadow belly
                        vec3 ambient = mix(bellyTint, skyTopTint, smoothstep(0.06, 0.88, hFrac));
                        vec3 stepCol = ambient * ambientScale + directTint * energy * sunStrength;

                        // 3D point-light intra-cloud lightning flash glowing inside storm clouds
                        if (uFlashIntensity > 0.002) {
                            vec3 dFlash = pos - flashPos3D;
                            float fDistSq = dot(dFlash, dFlash);
                            float atten = 1.0 / (1.0 + fDistSq * 0.16);
                            float scatterBoost = 0.45 + 1.35 * (1.0 - dens * 0.45);
                            stepCol += vec3(0.76, 0.87, 1.0) * atten * uFlashIntensity * scatterBoost * 2.15;
                        }

                        // Energy-conserving volumetric integration
                        float stepTrans = exp(-dens * stepLen * sigmaExt);
                        float stepAlpha = 1.0 - stepTrans;
                        accumLight += transmittance * stepAlpha * stepCol;
                        transmittance *= stepTrans;
                    }
                }
                t += stepLen;
            }

            // Aerial perspective fade toward the distant horizon so clouds merge smoothly with sky
            float cloudAlpha = (1.0 - transmittance) * smoothstep(0.04, 0.30, vUv.y);
            float horizonMix = smoothstep(0.55, 0.06, vUv.y) * 0.42;
            vec3 finalCloudColor = cloudAlpha > 0.001
                ? mix(accumLight / max(1.0 - transmittance, 0.001), mix(uSkyMid, uSkyBot, 0.55), horizonMix)
                : sky;
            float maxOpacity = uIsLightTheme > 0.5 ? 0.88 : 0.94;
            sky = mix(sky, finalCloudColor, clamp(cloudAlpha * maxOpacity, 0.0, maxOpacity));
        }
    }

    // Distant sheet lightning glow on sky even through thin cloud breaks
    if (uFlashIntensity > 0.002) {
        vec2 flashAspect = vec2((uFlashPos.x - 0.5) * aspect, uFlashPos.y);
        float fDist = length(pAspect - flashAspect);
        sky += vec3(0.68, 0.80, 1.0) * exp(-fDist * 2.2) * uFlashIntensity * 0.30;
    }

    // 5. Volumetric rolling valley mist for MIST_FOG and humid rain/snow horizons (100% seamless mod-1 drift)
    if (uFogDensity > 0.01 && screenY > 0.14) {
        vec2 fogUvA = vec2(pAspect.x * 0.55 + uFogDrift.x, screenY * 1.15 + 0.22);
        vec2 fogUvB = vec2(pAspect.x * 0.92 + uFogDrift.y, screenY * 1.65 + 0.58);
        vec4 fA = texture(uNoiseTex, fogUvA);
        vec4 fB = texture(uNoiseTex, fogUvB);
        float mistField = smoothstep(0.24, 0.78, fA.r * 0.58 + fB.g * 0.24 + fB.b * 0.18);
        float mistVert = smoothstep(0.14, 0.60, screenY) * smoothstep(1.06, 0.62, screenY);
        float mistAlpha = clamp(mistField * mistVert * uFogDensity * 0.78, 0.0, 0.74);
        vec3 mistTint = mix(uSkyBot, uCloudLit, 0.48);
        sky = mix(sky, mistTint, mistAlpha);
    }

    fragColor = vec4(clamp(sky, 0.0, 1.0), 1.0);
}
"""

    // =========================================================================
    // PASS 2A: FULL-RES COMPOSITE + CRISP SUN PHOTOSPHERE & REALISTIC MOON
    // =========================================================================

    internal const val COMPOSITE_VS: String = FULLSCREEN_VS

    internal const val COMPOSITE_FS: String = """#version 300 es
precision highp float;
precision highp sampler2D;

in vec2 vUv;
out vec4 fragColor;

uniform sampler2D uSceneTex;
uniform sampler2D uNoiseTex;
uniform vec2 uResolution;
uniform vec2 uFboTexel;
uniform float uPhaseTwoPi;
uniform float uSunIntensity;
uniform float uIsNight;
uniform float uIsLightTheme;
uniform float uMoonVisibility;
uniform float uMoonPhase;
uniform vec2 uLightPos;
uniform vec2 uParallax;
uniform vec3 uSunColor;
uniform vec3 uHorizonTint;
uniform float uHorizonTintAlpha;
uniform float uBlurAmount;

void main() {
    vec2 res = max(uResolution, vec2(1.0, 1.0));
    float aspect = res.x / res.y;
    vec3 col;
    if (uBlurAmount > 0.01) {
        vec2 texel = vec2(uBlurAmount * 0.018 / max(aspect, 0.5), uBlurAmount * 0.018);
        vec2 inner = texel * 0.48;
        vec2 outerDiag = texel * 0.74;
        // 13-tap 2-ring smooth modal blur kernel (sum = 0.16 + 4*0.09 + 8*0.06 = 1.00)
        col = texture(uSceneTex, vUv).rgb * 0.16;
        col += texture(uSceneTex, clamp(vUv + vec2( inner.x,  inner.y), vec2(0.002), vec2(0.998))).rgb * 0.09;
        col += texture(uSceneTex, clamp(vUv + vec2(-inner.x,  inner.y), vec2(0.002), vec2(0.998))).rgb * 0.09;
        col += texture(uSceneTex, clamp(vUv + vec2( inner.x, -inner.y), vec2(0.002), vec2(0.998))).rgb * 0.09;
        col += texture(uSceneTex, clamp(vUv + vec2(-inner.x, -inner.y), vec2(0.002), vec2(0.998))).rgb * 0.09;
        col += texture(uSceneTex, clamp(vUv + vec2( texel.x,  0.0), vec2(0.002), vec2(0.998))).rgb * 0.06;
        col += texture(uSceneTex, clamp(vUv + vec2(-texel.x,  0.0), vec2(0.002), vec2(0.998))).rgb * 0.06;
        col += texture(uSceneTex, clamp(vUv + vec2( 0.0,  texel.y), vec2(0.002), vec2(0.998))).rgb * 0.06;
        col += texture(uSceneTex, clamp(vUv + vec2( 0.0, -texel.y), vec2(0.002), vec2(0.998))).rgb * 0.06;
        col += texture(uSceneTex, clamp(vUv + vec2( outerDiag.x,  outerDiag.y), vec2(0.002), vec2(0.998))).rgb * 0.06;
        col += texture(uSceneTex, clamp(vUv + vec2(-outerDiag.x,  outerDiag.y), vec2(0.002), vec2(0.998))).rgb * 0.06;
        col += texture(uSceneTex, clamp(vUv + vec2( outerDiag.x, -outerDiag.y), vec2(0.002), vec2(0.998))).rgb * 0.06;
        col += texture(uSceneTex, clamp(vUv + vec2(-outerDiag.x, -outerDiag.y), vec2(0.002), vec2(0.998))).rgb * 0.06;
    } else {
        // Soft 4-tap bilinear tent reconstruction (±0.65 FBO texel) eliminates grain & upscaling banding
        vec2 tent = uFboTexel * 0.65;
        col = (
            texture(uSceneTex, clamp(vUv + vec2( tent.x,  tent.y), vec2(0.001), vec2(0.999))).rgb +
            texture(uSceneTex, clamp(vUv + vec2(-tent.x,  tent.y), vec2(0.001), vec2(0.999))).rgb +
            texture(uSceneTex, clamp(vUv + vec2( tent.x, -tent.y), vec2(0.001), vec2(0.999))).rgb +
            texture(uSceneTex, clamp(vUv + vec2(-tent.x, -tent.y), vec2(0.001), vec2(0.999))).rgb
        ) * 0.25;
    }

    float screenY = 1.0 - vUv.y;
    vec2 pAspect = vec2((vUv.x - 0.5) * aspect, screenY);
    vec2 lightAspect = vec2((uLightPos.x - 0.5) * aspect, uLightPos.y) + uParallax * 0.015;
    vec2 dLight = pAspect - lightAspect;
    float dist = length(dLight);

    // 1. Crisp Full-Res Sun Photosphere + Soft Atmospheric Corona (ZERO geometric stripes!)
    if (uIsNight < 0.5 && uSunIntensity > 0.04) {
        float discR = 0.024;
        float limb = clamp(dist / discR, 0.0, 1.5);
        float discMask = 1.0 - smoothstep(0.86, 1.04, limb);
        // Physical solar limb darkening (bright white core -> warm golden photosphere edge)
        float mu = sqrt(max(1.0 - min(limb * limb, 1.0), 0.0));
        vec3 photosphere = mix(uSunColor, vec3(1.0, 0.996, 0.975), pow(max(mu, 0.0001), 0.45));

        // Smooth radial atmospheric corona (soft multi-scale Gaussian/exponential falloff)
        float tightCorona = exp(-dist * 24.0) * 0.58;
        float midCorona = exp(-dist * 8.5) * 0.28;
        float breath = 1.0 + 0.025 * sin(uPhaseTwoPi);
        float coronaScale = uSunIntensity * (uIsLightTheme > 0.5 ? 0.65 : 0.92) * breath;
        col += uSunColor * (tightCorona + midCorona) * coronaScale;

        float discStrength = clamp(discMask * uSunIntensity * (uIsLightTheme > 0.5 ? 0.90 : 0.98), 0.0, 0.99);
        col = mix(col, photosphere, discStrength);
    }

    // 2. Crisp Full-Res Realistic Moon (basalt maria, earthshine & exact 3D phase terminator)
    if (uIsNight > 0.5 && uMoonVisibility > 0.04) {
        float moonR = 0.0265;
        float haloBreath = 1.0 + 0.025 * sin(uPhaseTwoPi);
        float halo = exp(-dist * 10.5) * 0.24 + exp(-dist * 3.8) * 0.09;
        vec3 haloCol = uIsLightTheme > 0.5 ? vec3(0.96, 0.98, 1.0) : vec3(0.76, 0.85, 0.96);
        col += haloCol * halo * uMoonVisibility * haloBreath;

        vec2 local = dLight / moonR;
        float r2 = dot(local, local);
        if (r2 < 1.08) {
            float r = sqrt(r2);
            float discEdge = 1.0 - smoothstep(0.95, 1.03, r);
            float z = sqrt(max(1.0 - min(r2, 1.0), 0.0));
            vec3 normal = vec3(local.x, -local.y, z);

            // Exact 3D solar lighting direction from astronomical moonPhaseFraction [0..1]
            // 0.0 = New Moon (back-lit), 0.25 = First Quarter (lit right), 0.5 = Full Moon (front-lit), 0.75 = Last Quarter (lit left)
            float phaseAngle = uMoonPhase * 6.2831853;
            vec3 sunVec = normalize(vec3(sin(phaseAngle), 0.08, -cos(phaseAngle)));
            float ndotl = dot(normal, sunVec);
            float litFactor = smoothstep(-0.045, 0.14, ndotl);

            // Sphere-projected lunar basalt maria sampled from tileable noise LUT
            vec2 lunarUv = vec2(local.x * 0.36 + 0.52, local.y * 0.36 + 0.48);
            vec4 mTex1 = texture(uNoiseTex, lunarUv);
            vec4 mTex2 = texture(uNoiseTex, lunarUv * 2.3 + vec2(0.19, 0.41));
            float mariaMask = smoothstep(0.36, 0.72, mTex1.r * 0.65 + mTex2.b * 0.35);
            float microCrater = (mTex2.a - 0.5) * 0.08;

            vec3 highlandCol = vec3(0.95, 0.96, 0.98);
            vec3 mariaCol = vec3(0.60, 0.66, 0.75);
            vec3 albedo = mix(highlandCol, mariaCol, mariaMask * 0.68) + microCrater;

            // Subtle cool earthshine on the dark lunar hemisphere so the Moon feels solid & 3D
            vec3 darkSide = mix(col, vec3(0.14, 0.20, 0.30), 0.28);
            float limbGlow = pow(max(1.0 - z, 0.0001), 2.2) * litFactor * 0.18;
            vec3 moonSurface = mix(darkSide, albedo * (0.94 + 0.12 * z) + vec3(limbGlow), litFactor);

            col = mix(col, moonSurface, discEdge * uMoonVisibility);
        }
    }

    // 3. Soft feathered lower horizon mist/frost accent for precipitation & golden hour
    if (uHorizonTintAlpha > 0.002) {
        float hMask = smoothstep(0.74, 1.0, screenY);
        col = mix(col, uHorizonTint, hMask * uHorizonTintAlpha);
    }

    // 4. Subtle 8-bit OLED anti-banding dither from LUT fine grain
    float dither = (texture(uNoiseTex, gl_FragCoord.xy / 256.0).a - 0.5) * (1.2 / 255.0);
    col = clamp(col + dither, 0.0, 1.0);

    fragColor = vec4(col, 1.0);
}
"""

    // =========================================================================
    // PASS 2B: CRISP FULL-RES TWINKLING STARS & SHOOTING STARS (NIGHT SCENES)
    // =========================================================================

    internal const val STARS_VS: String = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
layout(location = 2) in vec4 aColor;
layout(location = 3) in float aKind;

out vec2 vUv;
out vec4 vColor;
out float vKind;

void main() {
    vUv = aUv;
    vColor = aColor;
    vKind = aKind;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    internal const val STARS_FS: String = """#version 300 es
precision highp float;

in vec2 vUv;
in vec4 vColor;
in float vKind;

out vec4 fragColor;

uniform float uBlurDim;

void main() {
    vec2 p = vUv * 2.0 - 1.0;

    if (vKind > 1.5) {
        // Shooting star streak: tapered luminous head at vUv.x = 1.0, soft tail toward 0.0
        float along = clamp(vUv.x, 0.0, 1.0);
        float across = abs(p.y);
        float width = mix(0.22, 0.72, along);
        float core = exp(-across * across / max(width * width * 0.18, 0.002));
        float tail = pow(max(along, 0.0001), 1.8) * (1.0 - smoothstep(0.92, 1.0, along));
        float head = exp(-dot(vec2((along - 0.94) * 9.0, p.y * 2.4), vec2((along - 0.94) * 9.0, p.y * 2.4)));
        float alpha = clamp((core * tail * 0.85 + head * 0.95) * vColor.a, 0.0, 1.0) * uBlurDim;
        if (alpha < 0.005) discard;
        vec3 col = mix(vColor.rgb, vec3(1.0), clamp(head * 0.85 + core * 0.35, 0.0, 1.0));
        fragColor = vec4(col, alpha);
        return;
    }

    float r2 = dot(p, p);
    if (r2 > 1.0) discard;

    if (vKind > 0.5) {
        // Hero star: razor-sharp pinpoint core + delicate 4-point optical diffraction glint
        float core = exp(-r2 * 18.0);
        float halo = exp(-r2 * 4.5) * 0.30;
        float spikeH = exp(-abs(p.y) * 18.0) * exp(-abs(p.x) * 3.2) * 0.62;
        float spikeV = exp(-abs(p.x) * 18.0) * exp(-abs(p.y) * 3.2) * 0.62;
        float intensity = clamp(core + halo + spikeH + spikeV, 0.0, 1.0);
        float alpha = intensity * vColor.a * uBlurDim;
        if (alpha < 0.005) discard;
        vec3 col = mix(vColor.rgb, vec3(1.0), clamp(core * 0.90, 0.0, 1.0));
        fragColor = vec4(col, alpha);
    } else {
        // Pinpoint field star
        float core = exp(-r2 * 8.5);
        float alpha = core * vColor.a * uBlurDim;
        if (alpha < 0.005) discard;
        fragColor = vec4(vColor.rgb, alpha);
    }
}
"""

    // =========================================================================
    // PASS 2C: TRUE 3D PERSPECTIVE PRECIPITATION (RAIN, HAIL, SWIRLING SNOW)
    // =========================================================================

    internal const val PRECIP_3D_VS: String = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
layout(location = 2) in float aAlpha;
layout(location = 3) in float aDepth;
layout(location = 4) in float aKind;
layout(location = 5) in float aRot;

out vec2 vUv;
out float vAlpha;
out float vDepth;
out float vKind;
out float vRot;

void main() {
    vUv = aUv;
    vAlpha = aAlpha;
    vDepth = aDepth;
    vKind = aKind;
    vRot = aRot;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    internal const val PRECIP_3D_FS: String = """#version 300 es
precision highp float;

in vec2 vUv;
in float vAlpha;
in float vDepth;
in float vKind;
in float vRot;

out vec4 fragColor;

uniform float uIsLightTheme;
uniform float uLightningBoost;
uniform float uBlurDim;

// Analytic crisp 6-armed hexagonal dendritic snowflake crystal
float evalHexSnowflake(vec2 p) {
    float r = length(p);
    if (r > 0.96) return 0.0;

    // 6-fold polar fold symmetry into [0 .. PI/6] (guard atan(0,0) for Adreno/Mali)
    float ang = (r < 1e-4) ? 0.0 : atan(p.y, p.x);
    float sector = 1.04719755; // PI / 3
    float folded = abs(mod(ang + 3.14159265 + sector * 0.5, sector) - sector * 0.5);
    vec2 q = vec2(cos(folded), sin(folded)) * r;

    // Primary crystal arm along +X
    float armDist = abs(q.y);
    float armMask = (1.0 - smoothstep(0.045, 0.095, armDist)) * (1.0 - smoothstep(0.84, 0.92, q.x));

    // Side branch 1 at r = 0.42 angled 60 deg
    vec2 b1 = q - vec2(0.40, 0.0);
    vec2 dir60 = vec2(0.5, 0.8660254);
    float proj1 = clamp(dot(b1, dir60), 0.0, 0.30);
    float d1 = length(b1 - dir60 * proj1);
    float br1 = 1.0 - smoothstep(0.035, 0.078, d1);

    // Side branch 2 at r = 0.68 angled 60 deg
    vec2 b2 = q - vec2(0.66, 0.0);
    float proj2 = clamp(dot(b2, dir60), 0.0, 0.21);
    float d2 = length(b2 - dir60 * proj2);
    float br2 = 1.0 - smoothstep(0.032, 0.072, d2);

    // Central hexagonal facet core
    float hexR = max(q.x * 0.8660254 + q.y * 0.5, q.y);
    float core = 1.0 - smoothstep(0.14, 0.22, hexR);

    return clamp(max(max(armMask, core), max(br1, br2)), 0.0, 1.0);
}

void main() {
    if (vKind < 0.5) {
        // 0: 3D Perspective Rain Streak (vUv.y = 0 tail -> 1 bright leading drop tip)
        float across = abs(vUv.x * 2.0 - 1.0);
        float along = clamp(vUv.y, 0.0, 1.0);
        // Tapered water streak: soft narrow tail, crisp fuller leading head
        float widthProfile = mix(0.42, 0.96, pow(max(along, 0.0001), 0.7));
        float radial = 1.0 - smoothstep(widthProfile * 0.35, widthProfile, across);
        float tailFade = smoothstep(0.0, 0.52, along) * (1.0 - smoothstep(0.92, 1.0, along));
        float headDy = (along - 0.88) * 7.5;
        float headCore = exp(-(headDy * headDy)) * exp(-across * across * 3.8);

        float alpha = clamp((radial * tailFade * 0.78 + headCore * 0.65) * vAlpha, 0.0, 0.96) * uBlurDim;
        if (alpha < 0.006) discard;

        vec3 tailCol = uIsLightTheme > 0.5 ? vec3(0.20, 0.34, 0.50) : vec3(0.62, 0.78, 0.94);
        vec3 tipCol = uIsLightTheme > 0.5 ? vec3(0.86, 0.93, 1.0) : vec3(0.96, 0.99, 1.0);
        vec3 col = mix(tailCol, tipCol, clamp(along * 0.72 + headCore * 0.55 + uLightningBoost * 0.25, 0.0, 1.0));
        fragColor = vec4(col, alpha);
        return;
    }

    if (vKind < 1.5) {
        // 1: Tumbling Gleaming 3D Ice Pellet / Hailstone
        vec2 p = vUv * 2.0 - 1.0;
        float ca = cos(vRot);
        float sa = sin(vRot);
        vec2 rp = vec2(ca * p.x - sa * p.y, sa * p.x + ca * p.y);
        // Slightly faceted diamond-ovoid ice shape
        float facet = length(vec2(rp.x * 1.18, rp.y * 0.88)) + 0.10 * abs(rp.x) + 0.08 * abs(rp.y);
        if (facet > 1.0) discard;
        float edge = 1.0 - smoothstep(0.74, 1.0, facet);
        float spec = exp(-dot(rp - vec2(-0.22, -0.25), rp - vec2(-0.22, -0.25)) * 12.0);
        float glint = max(0.0, sin(vRot * 3.0)) * exp(-abs(rp.x) * 10.0) * exp(-abs(rp.y) * 10.0);

        vec3 iceBase = uIsLightTheme > 0.5 ? vec3(0.32, 0.52, 0.68) : vec3(0.68, 0.88, 1.0);
        vec3 col = mix(iceBase, vec3(1.0), clamp(spec * 0.85 + glint * 0.9 + 0.25, 0.0, 1.0));
        float alpha = clamp(edge * vAlpha, 0.0, 0.98) * uBlurDim;
        if (alpha < 0.008) discard;
        fragColor = vec4(col, alpha);
        return;
    }

    if (vKind < 2.5) {
        // 2: Far 3D Snow Pinpoint Speck
        vec2 p = vUv * 2.0 - 1.0;
        float r2 = dot(p, p);
        if (r2 > 1.0) discard;
        float mask = 1.0 - smoothstep(0.25, 1.0, r2);
        vec3 col = uIsLightTheme > 0.5 ? vec3(0.42, 0.56, 0.72) : vec3(0.92, 0.96, 1.0);
        fragColor = vec4(col, mask * vAlpha * uBlurDim);
        return;
    }

    if (vKind < 3.5) {
        // 3: Mid-Plane Rotating Crisp Hexagonal Snowflake Crystal
        vec2 p = vUv * 2.0 - 1.0;
        float ca = cos(vRot);
        float sa = sin(vRot);
        vec2 rp = vec2(ca * p.x - sa * p.y, sa * p.x + ca * p.y);
        float crystal = evalHexSnowflake(rp);
        if (crystal < 0.01) discard;
        vec3 col = uIsLightTheme > 0.5 ? vec3(0.34, 0.52, 0.70) : vec3(0.96, 0.99, 1.0);
        fragColor = vec4(col, crystal * vAlpha * uBlurDim);
        return;
    }

    if (vKind < 4.5) {
        // 4: Near Out-of-Focus Soft Bokeh Snowflake
        vec2 p = vUv * 2.0 - 1.0;
        float r2 = dot(p, p);
        if (r2 > 1.0) discard;
        float soft = exp(-r2 * 3.4) * (1.0 - r2);
        vec3 col = uIsLightTheme > 0.5 ? vec3(0.54, 0.68, 0.82) : vec3(0.95, 0.98, 1.0);
        fragColor = vec4(col, soft * vAlpha * uBlurDim);
        return;
    }

    // 5: Subtle Ground-Mist Rain Bounce Puff near bottom edge
    vec2 p = vUv * 2.0 - 1.0;
    float r2 = dot(p, p);
    if (r2 > 1.0) discard;
    float puff = (1.0 - r2) * exp(-r2 * 2.6);
    vec3 mistCol = uIsLightTheme > 0.5 ? vec3(0.84, 0.90, 0.96) : vec3(0.74, 0.85, 0.96);
    fragColor = vec4(mistCol, puff * vAlpha * uBlurDim);
}
"""

    // =========================================================================
    // PASS 2D: FRACTAL 3D LIGHTNING RIBBONS (THUNDERSTORM_3D)
    // =========================================================================

    internal const val LIGHTNING_VS: String = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in float aEdge;
layout(location = 2) in float aIntensity;

out float vEdge;
out float vIntensity;

void main() {
    vEdge = aEdge;
    vIntensity = aIntensity;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    internal const val LIGHTNING_FS: String = """#version 300 es
precision highp float;

in float vEdge;
in float vIntensity;

out vec4 fragColor;

void main() {
    float d = abs(vEdge);
    if (d > 1.0) discard;

    // Three-tier electrical discharge profile: razor white core + cyan sheath + violet aura
    float core = exp(-d * d * 28.0);
    float sheath = exp(-d * d * 6.5);
    float aura = pow(max(1.0 - d, 0.0001), 2.2) * 0.52;

    vec3 col = vec3(0.46, 0.56, 1.0) * aura
        + vec3(0.72, 0.89, 1.0) * sheath * 0.72
        + vec3(1.0, 1.0, 1.0) * core;
    float alpha = clamp((aura * 0.65 + sheath * 0.80 + core) * vIntensity, 0.0, 1.0);
    if (alpha < 0.005) discard;
    fragColor = vec4(clamp(col, 0.0, 1.0), alpha);
}
"""

    // =========================================================================
    // PASS 3: CAMERA-GLASS REFRACTIVE WATER DROPLETS & SPLASH RINGS
    // =========================================================================

    internal const val GLASS_DROPS_VS: String = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
layout(location = 2) in float aAlpha;
layout(location = 3) in float aType;
layout(location = 4) in float aStretch;

out vec2 vUv;
out vec2 vScreenUv;
out float vAlpha;
out float vType;
out float vStretch;

void main() {
    vUv = aUv;
    vScreenUv = aPos * 0.5 + 0.5;
    vAlpha = aAlpha;
    vType = aType;
    vStretch = aStretch;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    internal const val GLASS_DROPS_FS: String = """#version 300 es
precision highp float;
precision highp sampler2D;

in vec2 vUv;
in vec2 vScreenUv;
in float vAlpha;
in float vType;
in float vStretch;

out vec4 fragColor;

uniform sampler2D uSceneTex;
uniform float uIsLightTheme;
uniform float uLightningBoost;
uniform float uBlurDim;

void main() {
    // Local quad coords in [-1.25 .. +1.25] so lower contact shadow fits cleanly inside the quad
    vec2 p = (vUv * 2.0 - 1.0) * 1.25;

    // Type 2: Delicate expanding water splash ring
    if (vType > 1.5) {
        float r = length(p);
        float dRing = (r - 0.82) * 12.0;
        float ring = exp(-(dRing * dRing));
        if (ring < 0.015) discard;
        vec2 nDir = r > 0.001 ? (p / r) : vec2(0.0, 1.0);
        vec2 refrUv = clamp(vScreenUv - nDir * 0.012 * ring, vec2(0.002), vec2(0.998));
        vec3 refr = texture(uSceneTex, refrUv).rgb;
        float spec = pow(max(dot(nDir, normalize(vec2(-0.55, 0.83))), 0.0001), 4.0) * 0.55;
        vec3 col = mix(refr * 1.12, vec3(0.92, 0.97, 1.0), 0.34 + spec);
        float alpha = clamp(ring * vAlpha, 0.0, 0.72) * uBlurDim;
        fragColor = vec4(col, alpha);
        return;
    }

    // Type 0 (static micro-bead / trail bead) & Type 1 (gravity-driven teardrop sliding drop)
    // Slightly fuller bottom & tapered top when stretched/sliding
    vec2 shapeP = p;
    if (vType > 0.5 && vStretch > 0.01) {
        // OpenGL vUv.y = 1 is TOP, vUv.y = 0 is BOTTOM; narrow upper tail smoothly
        float topTaper = 1.0 + max(shapeP.y, 0.0) * 0.32 * vStretch;
        shapeP.x *= topTaper;
        shapeP.y /= (1.0 + 0.24 * vStretch);
    }

    float r2 = dot(shapeP, shapeP);
    float r = sqrt(r2);

    // Subtle lower contact shadow cast on the camera glass just below the droplet rim
    vec2 shadowP = shapeP - vec2(0.05, -0.14);
    float sr = length(shadowP);
    float shadowMask = (1.0 - smoothstep(0.86, 1.16, sr)) * smoothstep(0.84, 1.02, r);

    if (r > 1.04 && shadowMask < 0.01) discard;

    float dropMask = 1.0 - smoothstep(0.90, 1.03, r);

    if (dropMask < 0.005) {
        // Pure outer lower contact shadow rim
        vec3 shadowCol = uIsLightTheme > 0.5 ? vec3(0.14, 0.22, 0.32) : vec3(0.02, 0.05, 0.10);
        fragColor = vec4(shadowCol, shadowMask * vAlpha * 0.38 * uBlurDim);
        return;
    }

    // Convex water hemisphere normal
    float z = sqrt(max(1.0 - min(r2, 1.0), 0.0));
    vec3 normal = normalize(vec3(shapeP.x, shapeP.y, z * 0.85 + 0.15));

    // Refract live Pass 1 scene texture through the convex water lens
    float thickness = pow(max(z, 0.0001), 0.65);
    float refractStrength = vType > 0.5 ? 0.044 : 0.032;
    vec2 refrUv = clamp(vScreenUv - normal.xy * refractStrength * (0.55 + thickness * 0.65), vec2(0.002), vec2(0.998));
    vec3 refracted = texture(uSceneTex, refrUv).rgb;

    // Subtle optical magnification & internal lower caustic bounce
    float caustic = pow(max(dot(normal, normalize(vec3(0.24, -0.78, 0.58))), 0.0001), 3.0) * (1.0 - z * 0.4);
    float rimFresnel = pow(max(1.0 - z, 0.0001), 2.4);

    // Crisp top-left specular crescent highlight (OpenGL +Y is UP)
    vec3 lightDir = normalize(vec3(-0.48, 0.72, 0.50));
    vec3 halfVec = normalize(lightDir + vec3(0.0, 0.0, 1.0));
    float specCrescent = pow(max(dot(normal, halfVec), 0.0001), 42.0);
    float secondaryPin = pow(max(dot(normal, normalize(vec3(-0.36, 0.58, 0.73))), 0.0001), 96.0);

    // Subtle lower internal rim darkening for crisp 3D meniscus definition
    float bottomRimDark = smoothstep(0.25, 0.92, -shapeP.y) * rimFresnel * 0.36;

    vec3 dropColor = refracted * (1.06 + caustic * 0.22 - bottomRimDark);
    dropColor += vec3(0.84, 0.93, 1.0) * rimFresnel * (uIsLightTheme > 0.5 ? 0.14 : 0.22);
    dropColor += vec3(1.0, 0.995, 0.99) * (specCrescent * 0.82 + secondaryPin * 0.55 + uLightningBoost * 0.16);

    float finalAlpha = clamp((dropMask * 0.86 + shadowMask * 0.28) * vAlpha, 0.0, 0.94) * uBlurDim;
    fragColor = vec4(clamp(dropColor, 0.0, 1.0), finalAlpha);
}
"""
}
