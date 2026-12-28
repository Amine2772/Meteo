package fr.meteomeru.app.ui.components

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real-time GPU 3D perspective sky-dome & cloud shader (Android 13+ / API 33+ AGSL / SkSL).
 * Renders vivid physical sky gradients with horizon atmospheric scattering and 8-bit anti-banding
 * dither, 3D perspective-projected 4-octave billowy/ridged fBm cloud decks with bright sunlit tops,
 * silver-lining rims, cool dark undersides, wispy cirrus filaments, overhanging storm bases with
 * virga curtains and sharp intra-cloud lightning ridge illumination, crisp solar disc + crepuscular
 * god-ray shafts, volumetric rolling mist, and a high-definition Milky Way with dust rift lanes.
 *
 * Strictly zero heap allocations per frame. Falls back gracefully to sculpted Canvas sprites
 * on API 24–32 or software/Robolectric canvases.
 */
internal object AtmosphereAgslShader {

    internal const val ATMOSPHERE_AGSL_SOURCE: String = """
uniform float2 uResolution;
uniform float2 uCloudDrift;
uniform float uFogDrift;
uniform float uVirgaDrift;
uniform float uDitherPhase;
uniform float uWindSpeed;
uniform float uWindDir;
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
uniform float2 uLightPos;
uniform float2 uFlashPos;
uniform float uFlashIntensity;
uniform float2 uParallax;
uniform float4 uSkyTop;
uniform float4 uSkyMid;
uniform float4 uSkyBot;
uniform float4 uCloudLit;
uniform float4 uCloudShadow;
uniform float4 uSunColor;

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm2(float2 p) {
    float value = 0.60 * noise(p);
    float2x2 rot = float2x2(0.80, 0.60, -0.60, 0.80);
    value += 0.40 * noise(rot * p * 2.05 + float2(11.7, 7.3));
    return value;
}

float fbm4(float2 p) {
    float value = 0.0;
    float amp = 0.52;
    float2x2 rot = float2x2(0.80, 0.60, -0.60, 0.80);
    for (int i = 0; i < 4; i++) {
        value += amp * noise(p);
        p = rot * p * 2.07 + float2(13.1, 7.7);
        amp *= 0.49;
    }
    return value;
}

float billowCloud(float2 p) {
    float base = fbm4(p);
    float ridge1 = 1.0 - abs(noise(p * 1.8) * 2.0 - 1.0);
    float ridge2 = 1.0 - abs(noise(p * 3.6 + float2(5.2, 3.1)) * 2.0 - 1.0);
    return clamp(base * 0.66 + ridge1 * 0.24 + ridge2 * 0.10, 0.0, 1.0);
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0, 1.0));
    float2 uv = fragCoord / res;
    float aspect = res.x / res.y;
    float2 pAspect = float2((uv.x - 0.5) * aspect, uv.y);
    float2 lightAspect = float2((uLightPos.x - 0.5) * aspect, uLightPos.y) + uParallax * 0.014;

    // 1. Vivid physical sky dome gradient (zenith -> mid -> horizon) + clean horizon scattering band
    float hTop = smoothstep(0.0, 0.54, uv.y);
    float hBot = smoothstep(0.40, 1.0, uv.y);
    float3 sky = mix(uSkyTop.rgb, uSkyMid.rgb, hTop);
    sky = mix(sky, uSkyBot.rgb, hBot);

    float dHorizon = uv.y - 0.90;
    float horizonBand = exp(-(dHorizon * dHorizon) * 26.0);
    float3 horizonScatter = uIsGoldenHour > 0.5
        ? float3(1.0, 0.62, 0.30)
        : (uIsNight > 0.5 ? float3(0.14, 0.26, 0.44) : mix(uSkyBot.rgb, float3(0.90, 0.96, 1.0), 0.45));
    float scatterStrength = uIsNight > 0.5
        ? (uIsLightTheme > 0.5 ? 0.12 : 0.22)
        : (uIsGoldenHour > 0.5 ? (uIsLightTheme > 0.5 ? 0.24 : 0.34) : (uIsLightTheme > 0.5 ? 0.18 : 0.20));
    sky += horizonScatter * horizonBand * scatterStrength * (1.0 - uCloudDarkness * 0.65);

    // 2. High-definition Milky Way band with fine multi-octave dust rift lanes (clear nights)
    if (uMilkyWay > 0.01) {
        float2 mwShift = uParallax * 0.008;
        float2 mwCoord = float2(
            (uv.x - 0.46 - mwShift.x) * 0.9048 - (uv.y - 0.34 - mwShift.y) * 0.4259,
            (uv.x - 0.46 - mwShift.x) * 0.4259 + (uv.y - 0.34 - mwShift.y) * 0.9048
        );
        float band = exp(-mwCoord.y * mwCoord.y * 46.0) * smoothstep(0.86, 0.12, uv.y);
        float starCloud = fbm4(float2(mwCoord.x * 7.5 + 1.3, mwCoord.y * 12.5 + 4.1));
        float fineKnots = fbm4(float2(mwCoord.x * 16.0 + 6.7, mwCoord.y * 22.0 + 2.4));
        float dustRiftNoise = fbm4(float2(mwCoord.x * 11.5 - 3.2, mwCoord.y * 26.0 + 8.1));
        float riftCenter = exp(-mwCoord.y * mwCoord.y * 190.0);
        float darkLane = riftCenter * smoothstep(0.36, 0.66, dustRiftNoise);

        float cloudSignal = smoothstep(0.30, 0.72, starCloud) * 0.68 + smoothstep(0.42, 0.78, fineKnots) * 0.32;
        float3 mwColor = mix(float3(0.30, 0.46, 0.84), float3(0.82, 0.90, 1.0), cloudSignal);
        float mwStrength = band * (0.24 + 0.76 * cloudSignal) * (1.0 - darkLane * 0.72) * uMilkyWay;
        sky += mwColor * mwStrength * (uIsLightTheme > 0.5 ? 0.11 : 0.26);

        float dAirglow = uv.y - 0.88;
        float airglow = exp(-(dAirglow * dAirglow) * 20.0);
        sky += float3(0.08, 0.17, 0.30) * airglow * (1.0 - uIsLightTheme) * 0.48;
    }

    // 3. Crisp solar disc & smooth Mie corona (ZERO geometric sunbeam stripes!)
    float2 toLight = pAspect - lightAspect;
    float distLight = length(toLight);
    if (uSunIntensity > 0.01) {
        float solarDisc = smoothstep(0.040, 0.020, distLight);
        float tightCorona = exp(-distLight * 13.0);
        float innerMie = exp(-distLight * 5.0);
        float outerMie = exp(-distLight * 1.9);

        float glowScale = uSunIntensity * (uIsLightTheme > 0.5 ? 0.54 : 0.84);
        sky += uSunColor.rgb * (tightCorona * 0.46 + innerMie * 0.26 + outerMie * 0.14) * glowScale;
        float discStrength = clamp(solarDisc * uSunIntensity * (uIsLightTheme > 0.5 ? 0.86 : 0.96), 0.0, 0.98);
        sky = mix(sky, float3(1.0, 0.995, 0.97), discStrength);

        if (uIsGoldenHour > 0.01) {
            float dWarm = uv.y - 0.80;
            float horizonWarm = exp(-(dWarm * dWarm) * 7.2);
            sky += float3(1.0, 0.52, 0.22) * horizonWarm * uIsGoldenHour * (uIsLightTheme > 0.5 ? 0.22 : 0.34);
        }
    }

    // 4. 3D perspective sky-dome clouds (High wispy cirrus / Mid sculpted cumulus / Low overhanging deck)
    float maxLayer = max(uCloudCover, max(uCloudLow, max(uCloudMid, uCloudHigh)));
    if (maxLayer > 0.02) {
        float dirRad = uWindDir * 0.0174532925;
        float2 drift = uCloudDrift;

        // 3D perspective sky-dome projection (overhead zenith clouds large & sculpted, horizon clouds receding)
        float skyElev = clamp(1.0 - uv.y, 0.0, 0.96);
        float persp = 1.0 / (0.24 + skyElev * 1.45);
        float2 skyPlane = float2((uv.x - 0.5) * aspect, 1.0) * persp;
        float horizonAntiAlias = smoothstep(0.95, 0.68, uv.y);

        // Layer A: High stretched wispy cirrus filaments
        if (uCloudHigh > 0.02 && uv.y < 0.72) {
            float2 pHigh = float2(skyPlane.x * 2.8, skyPlane.y * 8.6) + drift * 0.52 - uParallax * 0.032;
            float warp = fbm2(pHigh * 0.55 + float2(2.3, 1.1));
            float nHigh = fbm4(pHigh + float2(warp * 1.15, warp * 0.24));
            float highThresh = mix(0.68, 0.42, clamp(uCloudHigh, 0.0, 1.0));
            float highMask = smoothstep(highThresh, highThresh + 0.16, nHigh)
                * smoothstep(0.72, 0.12, uv.y)
                * horizonAntiAlias;
            float3 highTint = mix(uCloudLit.rgb, float3(0.96, 0.98, 1.0), 0.36);
            sky = mix(sky, highTint, highMask * (uIsNight > 0.5 ? 0.24 : 0.42));
        }

        // Layer B: Mid crisp sculpted 4-octave billowy/ridged cumulus deck
        float midDensity = 0.0;
        float midRidge = 0.0;
        if (uCloudMid > 0.02 && uv.y > 0.01 && uv.y < 0.88) {
            float2 pMid = float2(skyPlane.x * 4.8, skyPlane.y * 3.4) + drift * 1.05 - uParallax * 0.064;
            float nMid = billowCloud(pMid);
            midRidge = 1.0 - abs(noise(pMid * 1.8) * 2.0 - 1.0);
            float midThresh = mix(0.75, 0.30, clamp(uCloudMid, 0.0, 1.0));
            midDensity = smoothstep(midThresh, midThresh + 0.14, nMid);
            float vertFade = smoothstep(0.01, 0.12, uv.y) * smoothstep(0.88, 0.38, uv.y) * horizonAntiAlias;
            midDensity *= vertFade;

            if (midDensity > 0.001) {
                float2 toSunMid = lightAspect - pAspect;
                float2 dirToLight = toSunMid / max(length(toSunMid), 0.0001);
                float nLitSample = billowCloud(pMid + dirToLight * 0.22 + float2(0.0, -0.08));
                float sunCrest = clamp(0.56 + (nMid - nLitSample) * 3.2 + (1.0 - uv.y) * 0.16, 0.0, 1.0);
                float coolUnderside = smoothstep(0.32, 0.84, uv.y) * 0.24;
                float litAmount = clamp(sunCrest - coolUnderside, 0.0, 1.0);

                float rimEdge = smoothstep(0.04, 0.36, midDensity) * (1.0 - smoothstep(0.48, 0.96, midDensity) * 0.65);
                float silverLining = exp(-distLight * 3.6) * rimEdge;

                float3 midCol = mix(uCloudShadow.rgb, uCloudLit.rgb, smoothstep(0.10, 0.92, litAmount));
                midCol += float3(0.06, 0.07, 0.08) * smoothstep(0.68, 0.96, litAmount) * (1.0 - uCloudDarkness);
                midCol = mix(midCol, uSunColor.rgb, clamp(silverLining * (uIsNight > 0.5 ? 0.28 : 0.62), 0.0, 0.72));
                midCol *= mix(1.0, 0.64, uCloudDarkness);

                if (uFlashIntensity > 0.002) {
                    float2 flashAspect = float2((uFlashPos.x - 0.5) * aspect, uFlashPos.y);
                    float fDist = length(pAspect - flashAspect);
                    float ridgeGlow = pow(max(midRidge, 0.0001), 1.7) * rimEdge + midDensity * 0.45;
                    float cloudGlow = exp(-fDist * fDist * 4.2) * uFlashIntensity * (0.40 + ridgeGlow * 1.45);
                    midCol += float3(0.76, 0.86, 1.0) * cloudGlow * 1.35;
                    sky += float3(0.66, 0.78, 1.0) * exp(-fDist * 2.0) * uFlashIntensity * 0.26;
                }

                sky = mix(sky, midCol, midDensity * (uIsLightTheme > 0.5 ? 0.74 : 0.86));
            }
        }
        if (midDensity <= 0.001 && uFlashIntensity > 0.002) {
            float2 flashAspect = float2((uFlashPos.x - 0.5) * aspect, uFlashPos.y);
            float fDist = length(pAspect - flashAspect);
            sky += float3(0.70, 0.82, 1.0) * exp(-fDist * 2.1) * uFlashIntensity * 0.34;
        }

        // Layer C: Low overhanging cumulus / stratus deck (dramatic dark base in rain/storms)
        if (uCloudLow > 0.02 && uv.y > 0.16 && uv.y < 0.95) {
            float2 pLow = float2(skyPlane.x * 3.7, skyPlane.y * 2.8) + drift * 1.65 - uParallax * 0.098;
            float nLow = billowCloud(pLow + float2(7.4, 2.9));
            float lowRidge = 1.0 - abs(noise(pLow * 1.8 + float2(3.1, 1.7)) * 2.0 - 1.0);
            float lowThresh = mix(0.74, 0.28, clamp(uCloudLow, 0.0, 1.0));
            float lowDensity = smoothstep(lowThresh, lowThresh + 0.14, nLow);
            float lowVert = smoothstep(0.16, 0.38, uv.y) * smoothstep(0.95, 0.54, uv.y) * horizonAntiAlias;
            lowDensity *= lowVert;

            if (lowDensity > 0.001) {
                float2 toSunLow = lightAspect - pAspect;
                float2 dirToLight = toSunLow / max(length(toSunLow), 0.0001);
                float nLowLit = fbm4(pLow + dirToLight * 0.20 + float2(7.4, 2.9));
                float lowLit = clamp(0.46 + (nLow - nLowLit) * 2.6 + (1.0 - uv.y) * 0.22, 0.0, 1.0);
                float stormBase = smoothstep(0.25, 0.55, uCloudDarkness);
                float3 lowBase = uCloudShadow.rgb * mix(0.84, 0.56, stormBase);
                float3 lowCol = mix(lowBase, uCloudLit.rgb * mix(0.94, 0.72, stormBase), lowLit * 0.78);
                lowCol *= mix(1.0, 0.62, uCloudDarkness);

                if (uFlashIntensity > 0.002) {
                    float2 flashAspect = float2((uFlashPos.x - 0.5) * aspect, uFlashPos.y);
                    float fDist = length(pAspect - flashAspect);
                    float lowRim = smoothstep(0.05, 0.40, lowDensity) * pow(max(lowRidge, 0.0001), 1.6);
                    lowCol += float3(0.78, 0.86, 1.0) * exp(-fDist * fDist * 3.6) * uFlashIntensity * (lowDensity * 0.70 + lowRim * 1.35);
                }

                sky = mix(sky, lowCol, lowDensity * (uIsLightTheme > 0.5 ? 0.68 : 0.82));
            }
        }

        // Subtle vertical virga / distant rain-curtain streaks under rain & storm cloud bases
        if (uCloudDarkness > 0.25 && uv.y > 0.24) {
            float slantV = -sin(dirRad) * clamp(uWindSpeed / 38.0, 0.06, 0.42);
            float2 virgaUv = float2((uv.x + uv.y * slantV) * 28.0, uv.y * 3.0 - uVirgaDrift);
            float virgaNoise = fbm2(virgaUv);
            float virgaMask = smoothstep(0.44, 0.78, virgaNoise)
                * smoothstep(0.24, 0.54, uv.y)
                * smoothstep(0.98, 0.64, uv.y)
                * smoothstep(0.25, 0.48, uCloudDarkness);
            float3 virgaCol = mix(uSkyMid.rgb, uCloudLit.rgb, 0.24);
            sky = mix(sky, virgaCol, virgaMask * (uIsLightTheme > 0.5 ? 0.16 : 0.24));
        }
    } else if (uFlashIntensity > 0.002) {
        float2 flashAspect = float2((uFlashPos.x - 0.5) * aspect, uFlashPos.y);
        float fDist = length(pAspect - flashAspect);
        sky += float3(0.72, 0.82, 1.0) * exp(-fDist * 2.1) * uFlashIntensity * 0.36;
    }

    // 5. Stratified perspective rolling fog / valley mist banks
    if (uFogDensity > 0.01 && uv.y > 0.14) {
        float fogDrift = uFogDrift;
        float fA = fbm4(float2(pAspect.x * 2.4 + fogDrift, uv.y * 5.2 + 2.2));
        float fB = fbm2(float2(pAspect.x * 3.8 - fogDrift * 0.68, uv.y * 7.8 + 7.1));
        float fogField = smoothstep(0.24, 0.78, fA * 0.64 + fB * 0.36);
        float fogVert = smoothstep(0.14, 0.62, uv.y) * smoothstep(1.06, 0.64, uv.y);
        float fogAlpha = clamp(fogField * fogVert * uFogDensity * 0.80, 0.0, 0.72);
        float3 fogTint = mix(uSkyBot.rgb, uCloudLit.rgb, 0.48);
        sky = mix(sky, fogTint, fogAlpha);
    }

    // 6. Subtle 8-bit anti-banding dither (eliminates gradient stripes on OLED)
    float dither = (hash21(fragCoord + uDitherPhase * 19.0) - 0.5) * (1.0 / 255.0);
    sky = clamp(sky + dither, 0.0, 1.0);

    return half4(half3(sky), 1.0);
}
"""

    internal data class SceneShaderParams(
        val skyTop: Color,
        val skyMid: Color,
        val skyBot: Color,
        val cloudLit: Color,
        val cloudShadow: Color,
        val sunColor: Color,
        val cloudCover: Float,
        val cloudLow: Float = cloudCover,
        val cloudMid: Float = cloudCover,
        val cloudHigh: Float = (cloudCover * 0.75f).coerceIn(0f, 1f),
        val cloudDarkness: Float,
        val fogDensity: Float,
        val sunIntensity: Float,
        val isGoldenHour: Float,
        val isNight: Float,
        val isLightTheme: Float,
        val milkyWay: Float
    )

    internal fun computeSceneShaderParams(
        scene: WeatherAtmosphereScene,
        isDay: Boolean,
        isLightTheme: Boolean,
        isDenseFog: Boolean = false,
        isFreezingFog: Boolean = false,
        isDenseOvercastNight: Boolean = false,
        rainIntensityTier: Int = 1,
        cloudCoverLow: Int? = null,
        cloudCoverMid: Int? = null,
        cloudCoverHigh: Int? = null
    ): SceneShaderParams {
        val base = computeBaseSceneShaderParams(
            scene = scene,
            isDay = isDay,
            isLightTheme = isLightTheme,
            isDenseFog = isDenseFog,
            isFreezingFog = isFreezingFog,
            isDenseOvercastNight = isDenseOvercastNight,
            rainIntensityTier = rainIntensityTier
        )
        if (scene == WeatherAtmosphereScene.SUNNY_DAY) {
            return base
        }
        if (cloudCoverLow == null && cloudCoverMid == null && cloudCoverHigh == null) {
            return base
        }
        val basePct = (base.cloudCover * 100f).toInt().coerceIn(0, 100)
        val cLow = (cloudCoverLow ?: basePct).coerceIn(0, 100) / 100f
        val cMid = (cloudCoverMid ?: basePct).coerceIn(0, 100) / 100f
        val cHigh = (cloudCoverHigh ?: (basePct * 0.75f).toInt()).coerceIn(0, 100) / 100f
        val effectiveCover = (cLow * 0.48f + cMid * 0.34f + cHigh * 0.18f).coerceIn(0f, 1f)
        val sunScale = (1f - effectiveCover * 0.65f).coerceIn(0.2f, 1f)
        return base.copy(
            cloudCover = effectiveCover,
            cloudLow = cLow,
            cloudMid = cMid,
            cloudHigh = cHigh,
            sunIntensity = (base.sunIntensity * sunScale).coerceIn(0f, 1f),
            milkyWay = if (base.milkyWay > 0f) (base.milkyWay * (1f - effectiveCover * 0.85f)).coerceIn(0f, 1f) else 0f
        )
    }

    private fun computeBaseSceneShaderParams(
        scene: WeatherAtmosphereScene,
        isDay: Boolean,
        isLightTheme: Boolean,
        isDenseFog: Boolean,
        isFreezingFog: Boolean,
        isDenseOvercastNight: Boolean,
        rainIntensityTier: Int
    ): SceneShaderParams {
        val lightFlag = if (isLightTheme) 1f else 0f
        if (isLightTheme) {
            return when (scene) {
                WeatherAtmosphereScene.SUNNY_DAY -> SceneShaderParams(
                    skyTop = Color(0xFF2E86DE),
                    skyMid = Color(0xFF6BB5F5),
                    skyBot = Color(0xFFCDE8FD),
                    cloudLit = Color(0xFFFFFFFF),
                    cloudShadow = Color(0xFF8DB2D6),
                    sunColor = Color(0xFFFFF4C4),
                    cloudCover = 0.0f,
                    cloudDarkness = 0.0f,
                    fogDensity = 0.0f,
                    sunIntensity = 1.0f,
                    isGoldenHour = 0f,
                    isNight = 0f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.GOLDEN_HOUR -> SceneShaderParams(
                    skyTop = Color(0xFF3B5998),
                    skyMid = Color(0xFFE88B6B),
                    skyBot = Color(0xFFFFD18C),
                    cloudLit = Color(0xFFFFF4E3),
                    cloudShadow = Color(0xFFB57B82),
                    sunColor = Color(0xFFFFBE70),
                    cloudCover = 0.34f,
                    cloudDarkness = 0.05f,
                    fogDensity = 0.08f,
                    sunIntensity = 1.0f,
                    isGoldenHour = 1f,
                    isNight = 0f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.PARTLY_CLOUDY_DAY -> SceneShaderParams(
                    skyTop = Color(0xFF3A88D6),
                    skyMid = Color(0xFF7EB8EE),
                    skyBot = Color(0xFFD5E9FA),
                    cloudLit = Color(0xFFFFFFFF),
                    cloudShadow = Color(0xFF7D99BA),
                    sunColor = Color(0xFFFFF4CC),
                    cloudCover = 0.56f,
                    cloudDarkness = 0.06f,
                    fogDensity = 0f,
                    sunIntensity = 0.80f,
                    isGoldenHour = 0f,
                    isNight = 0f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.OVERCAST_DAY -> SceneShaderParams(
                    skyTop = Color(0xFF687B90),
                    skyMid = Color(0xFF92A4B7),
                    skyBot = Color(0xFFC6D2DF),
                    cloudLit = Color(0xFFE5EDF5),
                    cloudShadow = Color(0xFF5E7185),
                    sunColor = Color(0xFFE2E8F0),
                    cloudCover = 0.88f,
                    cloudDarkness = 0.18f,
                    fogDensity = 0.14f,
                    sunIntensity = 0.10f,
                    isGoldenHour = 0f,
                    isNight = 0f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.MIST_FOG -> SceneShaderParams(
                    skyTop = if (isFreezingFog) Color(0xFF83A4C2) else Color(0xFF8C9FB3),
                    skyMid = if (isFreezingFog) Color(0xFFB4CFE4) else Color(0xFFBAC8D6),
                    skyBot = if (isFreezingFog) Color(0xFFE2F0FA) else Color(0xFFE4ECF3),
                    cloudLit = if (isFreezingFog) Color(0xFFEBF5FD) else Color(0xFFF3F7FB),
                    cloudShadow = if (isFreezingFog) Color(0xFF7896B2) else Color(0xFF8194A8),
                    sunColor = if (isFreezingFog) Color(0xFFDDF1FF) else Color(0xFFFDF4D2),
                    cloudCover = 0.46f,
                    cloudDarkness = 0.10f,
                    fogDensity = if (isDenseFog) 0.92f else 0.64f,
                    sunIntensity = if (isDay) 0.34f else 0.14f,
                    isGoldenHour = 0f,
                    isNight = if (isDay) 0f else 1f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.RAIN_3D -> SceneShaderParams(
                    skyTop = if (rainIntensityTier >= 2) Color(0xFF395069) else Color(0xFF48617B),
                    skyMid = if (rainIntensityTier >= 2) Color(0xFF5D7893) else Color(0xFF728CA6),
                    skyBot = if (rainIntensityTier >= 2) Color(0xFF93ABC0) else Color(0xFFACC0D2),
                    cloudLit = if (rainIntensityTier >= 2) Color(0xFFBFD0E0) else Color(0xFFD6E2EE),
                    cloudShadow = Color(0xFF3B5168),
                    sunColor = Color(0xFFE2E8F0),
                    cloudCover = if (rainIntensityTier >= 2) 0.94f else 0.80f,
                    cloudDarkness = if (rainIntensityTier >= 2) 0.38f else 0.27f,
                    fogDensity = if (rainIntensityTier >= 2) 0.28f else 0.16f,
                    sunIntensity = 0.0f,
                    isGoldenHour = 0f,
                    isNight = if (isDay) 0f else 1f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.FREEZING_RAIN_HAIL -> SceneShaderParams(
                    skyTop = Color(0xFF557A96),
                    skyMid = Color(0xFF85AAC2),
                    skyBot = Color(0xFFC2DCEB),
                    cloudLit = Color(0xFFE2F1FA),
                    cloudShadow = Color(0xFF4F728E),
                    sunColor = Color(0xFFE0F5FF),
                    cloudCover = 0.86f,
                    cloudDarkness = 0.28f,
                    fogDensity = 0.22f,
                    sunIntensity = 0.0f,
                    isGoldenHour = 0f,
                    isNight = if (isDay) 0f else 1f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.THUNDERSTORM_3D -> SceneShaderParams(
                    skyTop = Color(0xFF36425E),
                    skyMid = Color(0xFF5A6883),
                    skyBot = Color(0xFF8B98B0),
                    cloudLit = Color(0xFFB7C3D9),
                    cloudShadow = Color(0xFF2C3650),
                    sunColor = Color(0xFFC7D2FE),
                    cloudCover = 0.98f,
                    cloudDarkness = 0.48f,
                    fogDensity = 0.30f,
                    sunIntensity = 0.0f,
                    isGoldenHour = 0f,
                    isNight = if (isDay) 0f else 1f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.SNOW_3D -> SceneShaderParams(
                    skyTop = Color(0xFF6890B6),
                    skyMid = Color(0xFF9EC0DC),
                    skyBot = Color(0xFFDAEAF9),
                    cloudLit = Color(0xFFF5FAFF),
                    cloudShadow = Color(0xFF6B8DAE),
                    sunColor = Color(0xFFF0F8FF),
                    cloudCover = 0.78f,
                    cloudDarkness = 0.08f,
                    fogDensity = 0.26f,
                    sunIntensity = 0.14f,
                    isGoldenHour = 0f,
                    isNight = if (isDay) 0f else 1f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.CLEAR_NIGHT -> SceneShaderParams(
                    skyTop = Color(0xFF6E89B0),
                    skyMid = Color(0xFFA0B8D8),
                    skyBot = Color(0xFFD4E2F2),
                    cloudLit = Color(0xFFDDE9F6),
                    cloudShadow = Color(0xFF6982A6),
                    sunColor = Color(0xFFEDF4FC),
                    cloudCover = 0.10f,
                    cloudDarkness = 0.05f,
                    fogDensity = 0.0f,
                    sunIntensity = 0.22f,
                    isGoldenHour = 0f,
                    isNight = 1f,
                    isLightTheme = lightFlag,
                    milkyWay = 0.36f
                )
                WeatherAtmosphereScene.CLOUDY_NIGHT -> SceneShaderParams(
                    skyTop = Color(0xFF7A90AC),
                    skyMid = Color(0xFFA8BACF),
                    skyBot = Color(0xFFD6E1EE),
                    cloudLit = Color(0xFFDCE6F2),
                    cloudShadow = Color(0xFF6A809A),
                    sunColor = Color(0xFFE2ECF6),
                    cloudCover = if (isDenseOvercastNight) 0.90f else 0.62f,
                    cloudDarkness = 0.18f,
                    fogDensity = 0.10f,
                    sunIntensity = if (isDenseOvercastNight) 0.04f else 0.18f,
                    isGoldenHour = 0f,
                    isNight = 1f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
            }
        }

        // Vivid, high-contrast, unmistakable dark-mode palettes for all 11 weather scenes
        return when (scene) {
            WeatherAtmosphereScene.SUNNY_DAY -> SceneShaderParams(
                skyTop = Color(0xFF0D478A),
                skyMid = Color(0xFF1D72BD),
                skyBot = Color(0xFF52A4DE),
                cloudLit = Color(0xFFF5FAFF),
                cloudShadow = Color(0xFF315A87),
                sunColor = Color(0xFFFFF4C8),
                cloudCover = 0.0f,
                cloudDarkness = 0.03f,
                fogDensity = 0.0f,
                sunIntensity = 1.0f,
                isGoldenHour = 0f,
                isNight = 0f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.GOLDEN_HOUR -> SceneShaderParams(
                skyTop = Color(0xFF16204A),
                skyMid = Color(0xFF9A4352),
                skyBot = Color(0xFFE5873C),
                cloudLit = Color(0xFFFFD4A6),
                cloudShadow = Color(0xFF4A2542),
                sunColor = Color(0xFFFFCF86),
                cloudCover = 0.36f,
                cloudDarkness = 0.06f,
                fogDensity = 0.08f,
                sunIntensity = 1.0f,
                isGoldenHour = 1f,
                isNight = 0f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.PARTLY_CLOUDY_DAY -> SceneShaderParams(
                skyTop = Color(0xFF114480),
                skyMid = Color(0xFF246AAC),
                skyBot = Color(0xFF5697CE),
                cloudLit = Color(0xFFF2F8FF),
                cloudShadow = Color(0xFF324E72),
                sunColor = Color(0xFFFFF4CE),
                cloudCover = 0.56f,
                cloudDarkness = 0.08f,
                fogDensity = 0.0f,
                sunIntensity = 0.78f,
                isGoldenHour = 0f,
                isNight = 0f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.OVERCAST_DAY -> SceneShaderParams(
                skyTop = Color(0xFF243140),
                skyMid = Color(0xFF3A4A5E),
                skyBot = Color(0xFF53667C),
                cloudLit = Color(0xFF8FA2B8),
                cloudShadow = Color(0xFF1D2936),
                sunColor = Color(0xFFC8D6E5),
                cloudCover = 0.90f,
                cloudDarkness = 0.22f,
                fogDensity = 0.16f,
                sunIntensity = 0.08f,
                isGoldenHour = 0f,
                isNight = 0f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.MIST_FOG -> SceneShaderParams(
                skyTop = if (isFreezingFog) Color(0xFF21374D) else Color(0xFF283747),
                skyMid = if (isFreezingFog) Color(0xFF3B5A75) else Color(0xFF44576B),
                skyBot = if (isFreezingFog) Color(0xFF6389A8) else Color(0xFF687E93),
                cloudLit = if (isFreezingFog) Color(0xFFC6E2F9) else Color(0xFFB3C4D6),
                cloudShadow = if (isFreezingFog) Color(0xFF1D3247) else Color(0xFF243342),
                sunColor = if (isFreezingFog) Color(0xFFCAE9FF) else Color(0xFFF4EBD0),
                cloudCover = 0.44f,
                cloudDarkness = 0.12f,
                fogDensity = if (isDenseFog) 0.94f else 0.66f,
                sunIntensity = if (isDay) 0.30f else 0.16f,
                isGoldenHour = 0f,
                isNight = if (isDay) 0f else 1f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.RAIN_3D -> SceneShaderParams(
                skyTop = if (rainIntensityTier >= 2) Color(0xFF0A1624) else Color(0xFF102033),
                skyMid = if (rainIntensityTier >= 2) Color(0xFF16283E) else Color(0xFF1F354F),
                skyBot = if (rainIntensityTier >= 2) Color(0xFF253C57) else Color(0xFF314C6A),
                cloudLit = if (rainIntensityTier >= 2) Color(0xFF56708D) else Color(0xFF6E89A6),
                cloudShadow = Color(0xFF0B1624),
                sunColor = Color(0xFFA8C0D8),
                cloudCover = if (rainIntensityTier >= 2) 0.96f else 0.82f,
                cloudDarkness = if (rainIntensityTier >= 2) 0.42f else 0.28f,
                fogDensity = if (rainIntensityTier >= 2) 0.30f else 0.18f,
                sunIntensity = 0.0f,
                isGoldenHour = 0f,
                isNight = if (isDay) 0f else 1f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.FREEZING_RAIN_HAIL -> SceneShaderParams(
                skyTop = Color(0xFF0E2438),
                skyMid = Color(0xFF1C3D59),
                skyBot = Color(0xFF34607E),
                cloudLit = Color(0xFF86AECB),
                cloudShadow = Color(0xFF0D2033),
                sunColor = Color(0xFFCDEFFF),
                cloudCover = 0.88f,
                cloudDarkness = 0.30f,
                fogDensity = 0.22f,
                sunIntensity = 0.0f,
                isGoldenHour = 0f,
                isNight = if (isDay) 0f else 1f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.THUNDERSTORM_3D -> SceneShaderParams(
                skyTop = Color(0xFF080C1B),
                skyMid = Color(0xFF151D37),
                skyBot = Color(0xFF242D4C),
                cloudLit = Color(0xFF5B698E),
                cloudShadow = Color(0xFF070A16),
                sunColor = Color(0xFFC7D2FE),
                cloudCover = 0.98f,
                cloudDarkness = 0.50f,
                fogDensity = 0.28f,
                sunIntensity = 0.0f,
                isGoldenHour = 0f,
                isNight = if (isDay) 0f else 1f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.SNOW_3D -> SceneShaderParams(
                skyTop = Color(0xFF142944),
                skyMid = Color(0xFF28476B),
                skyBot = Color(0xFF4B6E92),
                cloudLit = Color(0xFFC2DAEF),
                cloudShadow = Color(0xFF19304D),
                sunColor = Color(0xFFEBF5FF),
                cloudCover = 0.80f,
                cloudDarkness = 0.12f,
                fogDensity = 0.28f,
                sunIntensity = 0.12f,
                isGoldenHour = 0f,
                isNight = if (isDay) 0f else 1f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.CLEAR_NIGHT -> SceneShaderParams(
                skyTop = Color(0xFF030816),
                skyMid = Color(0xFF0A1935),
                skyBot = Color(0xFF152D52),
                cloudLit = Color(0xFF4D6A91),
                cloudShadow = Color(0xFF050C1C),
                sunColor = Color(0xFFE6F0FC),
                cloudCover = 0.10f,
                cloudDarkness = 0.14f,
                fogDensity = 0.0f,
                sunIntensity = 0.20f,
                isGoldenHour = 0f,
                isNight = 1f,
                isLightTheme = lightFlag,
                milkyWay = 0.88f
            )
            WeatherAtmosphereScene.CLOUDY_NIGHT -> SceneShaderParams(
                skyTop = Color(0xFF070F1E),
                skyMid = Color(0xFF122038),
                skyBot = Color(0xFF1F3250),
                cloudLit = Color(0xFF536B8E),
                cloudShadow = Color(0xFF08101F),
                sunColor = Color(0xFFD2E0F0),
                cloudCover = if (isDenseOvercastNight) 0.90f else 0.62f,
                cloudDarkness = 0.24f,
                fogDensity = 0.12f,
                sunIntensity = if (isDenseOvercastNight) 0.04f else 0.18f,
                isGoldenHour = 0f,
                isNight = 1f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
        }
    }

    fun tryCreateSurface(): AgslAtmosphereSurface? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching { AgslAtmosphereSurface() }.getOrNull()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    internal class AgslAtmosphereSurface {
        private val shader = RuntimeShader(ATMOSPHERE_AGSL_SOURCE)
        private val paint = Paint().apply { isAntiAlias = false }
        private var lastWidth = -1f
        private var lastHeight = -1f
        private var lastWindSpeed = Float.NaN
        private var lastWindDir = Int.MIN_VALUE
        private var lastLightX = Float.NaN
        private var lastLightY = Float.NaN
        private var lastFlashX = Float.NaN
        private var lastFlashY = Float.NaN
        private var lastFlashIntensity = Float.NaN
        private var lastParallaxX = Float.NaN
        private var lastParallaxY = Float.NaN
        private var lastParams: SceneShaderParams? = null
        private var lastElapsed = Float.NaN
        private var cloudDriftX = 0.0
        private var cloudDriftY = 0.0
        private var fogDrift = 0.0
        private var virgaDrift = 0.0
        private var ditherPhase = 0.0

        fun draw(
            canvas: Canvas,
            width: Float,
            height: Float,
            elapsed: Float,
            windSpeedKmh: Double,
            windDirectionDegrees: Int,
            lightPos: Offset,
            flashPos: Offset,
            flashIntensity: Float,
            parallaxX: Float = 0f,
            parallaxY: Float = 0f,
            params: SceneShaderParams
        ) {
            val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.toFloat() else 10f
            val dtSec = if (lastElapsed.isFinite() && elapsed.isFinite()) {
                (elapsed - lastElapsed).toDouble().coerceIn(0.0, 0.25)
            } else {
                0.0
            }
            if (elapsed.isFinite()) {
                lastElapsed = elapsed
            }
            val dirRad = windDirectionDegrees.toDouble() * (Math.PI / 180.0)
            val windFactor = 0.016 + (safeWind.toDouble() / 34.0).coerceIn(0.0, 1.0) * 0.044
            cloudDriftX += -sin(dirRad) * windFactor * dtSec
            cloudDriftY += cos(dirRad) * 0.22 * windFactor * dtSec
            fogDrift += (0.018 + (safeWind.toDouble() / 38.0).coerceIn(0.0, 1.0) * 0.024) * dtSec
            virgaDrift += 0.34 * dtSec
            ditherPhase = (ditherPhase + dtSec * 0.13) % 1.0

            val safeW = width.coerceAtLeast(1f)
            val safeH = height.coerceAtLeast(1f)
            val lx = lightPos.x / safeW
            val ly = lightPos.y / safeH
            val fx = flashPos.x / safeW
            val fy = flashPos.y / safeH

            shader.setFloatUniform("uCloudDrift", cloudDriftX.toFloat(), cloudDriftY.toFloat())
            shader.setFloatUniform("uFogDrift", fogDrift.toFloat())
            shader.setFloatUniform("uVirgaDrift", virgaDrift.toFloat())
            shader.setFloatUniform("uDitherPhase", ditherPhase.toFloat())

            if (width != lastWidth || height != lastHeight) {
                lastWidth = width
                lastHeight = height
                shader.setFloatUniform("uResolution", width, height)
            }
            if (safeWind != lastWindSpeed) {
                lastWindSpeed = safeWind
                shader.setFloatUniform("uWindSpeed", safeWind)
            }
            if (windDirectionDegrees != lastWindDir) {
                lastWindDir = windDirectionDegrees
                shader.setFloatUniform("uWindDir", windDirectionDegrees.toFloat())
            }
            if (lx != lastLightX || ly != lastLightY) {
                lastLightX = lx
                lastLightY = ly
                shader.setFloatUniform("uLightPos", lx, ly)
            }
            if (fx != lastFlashX || fy != lastFlashY) {
                lastFlashX = fx
                lastFlashY = fy
                shader.setFloatUniform("uFlashPos", fx, fy)
            }
            if (flashIntensity != lastFlashIntensity) {
                lastFlashIntensity = flashIntensity
                shader.setFloatUniform("uFlashIntensity", flashIntensity)
            }
            if (parallaxX != lastParallaxX || parallaxY != lastParallaxY) {
                lastParallaxX = parallaxX
                lastParallaxY = parallaxY
                shader.setFloatUniform("uParallax", parallaxX, parallaxY)
            }
            if (params != lastParams) {
                lastParams = params
                shader.setFloatUniform("uCloudCover", params.cloudCover)
                shader.setFloatUniform("uCloudLow", params.cloudLow)
                shader.setFloatUniform("uCloudMid", params.cloudMid)
                shader.setFloatUniform("uCloudHigh", params.cloudHigh)
                shader.setFloatUniform("uCloudDarkness", params.cloudDarkness)
                shader.setFloatUniform("uFogDensity", params.fogDensity)
                shader.setFloatUniform("uSunIntensity", params.sunIntensity)
                shader.setFloatUniform("uIsGoldenHour", params.isGoldenHour)
                shader.setFloatUniform("uIsNight", params.isNight)
                shader.setFloatUniform("uIsLightTheme", params.isLightTheme)
                shader.setFloatUniform("uMilkyWay", params.milkyWay)

                setColorUniform("uSkyTop", params.skyTop)
                setColorUniform("uSkyMid", params.skyMid)
                setColorUniform("uSkyBot", params.skyBot)
                setColorUniform("uCloudLit", params.cloudLit)
                setColorUniform("uCloudShadow", params.cloudShadow)
                setColorUniform("uSunColor", params.sunColor)
            }

            // Re-assign shader reference so HWUI snapshots updated uniforms cleanly
            paint.shader = shader
            canvas.drawRect(0f, 0f, width, height, paint)
        }

        private fun setColorUniform(name: String, color: Color) {
            shader.setFloatUniform(name, color.red, color.green, color.blue, color.alpha)
        }
    }
}
