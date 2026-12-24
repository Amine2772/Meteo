package fr.meteomeru.app.ui.components

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real-time GPU volumetric sky & cloud shader (Android 13+ / API 33+ AGSL / SkSL).
 * Renders physical sky gradients with 8-bit anti-banding dither, 2-layer rotated fBm drifting clouds
 * with Beer-Lambert directional self-shadowing, Mie solar scattering, noise-modulated crepuscular
 * rays, volumetric fog, an organic Milky Way dust band, and intra-cloud storm illumination.
 *
 * Strictly zero heap allocations per frame. Falls back gracefully to soft feathered Canvas sprites
 * on API 24–32 or software/Robolectric canvases.
 */
internal object AtmosphereAgslShader {

    internal const val ATMOSPHERE_AGSL_SOURCE: String = """
uniform float2 uResolution;
uniform float uTime;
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

float fbm(float2 p) {
    float value = 0.0;
    float amp = 0.54;
    float2x2 rot = float2x2(0.80, 0.60, -0.60, 0.80);
    for (int i = 0; i < 3; i++) {
        value += amp * noise(p);
        p = rot * p * 2.06 + float2(11.7, 7.3);
        amp *= 0.48;
    }
    return value;
}

float fbm2(float2 p) {
    float value = 0.60 * noise(p);
    float2x2 rot = float2x2(0.80, 0.60, -0.60, 0.80);
    value += 0.40 * noise(rot * p * 2.04 + float2(11.7, 7.3));
    return value;
}

half4 main(float2 fragCoord) {
    float2 res = max(uResolution, float2(1.0, 1.0));
    float2 uv = fragCoord / res;
    float aspect = res.x / res.y;
    float2 pAspect = float2((uv.x - 0.5) * aspect, uv.y);
    float2 lightAspect = float2((uLightPos.x - 0.5) * aspect, uLightPos.y) + uParallax * 0.014;

    // 1. Physical sky dome gradient (zenith -> mid -> horizon)
    float hTop = smoothstep(0.0, 0.52, uv.y);
    float hBot = smoothstep(0.42, 1.0, uv.y);
    float3 sky = mix(uSkyTop.rgb, uSkyMid.rgb, hTop);
    sky = mix(sky, uSkyBot.rgb, hBot);

    // 2. Organic Milky Way dust band on clear dark nights (zero geometric ovals)
    if (uMilkyWay > 0.01) {
        float2 mwShift = uParallax * 0.008;
        float2 mwCoord = float2(
            (uv.x - 0.46 - mwShift.x) * cos(0.44) - (uv.y - 0.36 - mwShift.y) * sin(0.44),
            (uv.x - 0.46 - mwShift.x) * sin(0.44) + (uv.y - 0.36 - mwShift.y) * cos(0.44)
        );
        float band = exp(-mwCoord.y * mwCoord.y * 42.0) * smoothstep(0.88, 0.16, uv.y);
        float dust = fbm(float2(mwCoord.x * 5.2 + 1.3, mwCoord.y * 9.5 + 4.1));
        float rift = smoothstep(0.32, 0.72, dust);
        float3 mwColor = mix(float3(0.32, 0.40, 0.72), float3(0.76, 0.85, 0.98), rift * 0.65);
        float mwStrength = band * (0.28 + 0.72 * rift) * uMilkyWay;
        sky += mwColor * mwStrength * (uIsLightTheme > 0.5 ? 0.08 : 0.16);
        // Subtle cool airglow near the horizon
        float airglow = exp(-pow(uv.y - 0.88, 2.0) * 18.0);
        sky += float3(0.06, 0.13, 0.22) * airglow * (1.0 - uIsLightTheme) * 0.45;
    }

    // 3. Mie solar scattering & soft noise-modulated crepuscular rays
    float2 toLight = pAspect - lightAspect;
    float distLight = length(toLight);
    if (uSunIntensity > 0.01) {
        float core = exp(-distLight * distLight * 240.0);
        float innerMie = exp(-distLight * 6.2);
        float outerMie = exp(-distLight * 2.1);
        float2 safeToLight = (dot(toLight, toLight) < 1e-8) ? float2(1e-4, 0.0) : toLight;
        float rayAngle = atan(safeToLight.y, safeToLight.x);
        float rayNoise = fbm2(float2(rayAngle * 4.2 + uTime * 0.02, distLight * 1.4 - uTime * 0.012));
        float rayMask = smoothstep(0.05, 0.35, distLight) * smoothstep(1.25, 0.20, distLight);
        float downMask = smoothstep(-0.35, 0.25, toLight.y);
        float crepuscular = pow(max(rayNoise, 0.0), 2.1) * rayMask * downMask * (1.0 - uCloudCover * 0.55);

        float glowScale = uSunIntensity * (uIsLightTheme > 0.5 ? 0.42 : 0.72);
        sky += uSunColor.rgb * (innerMie * 0.32 + outerMie * 0.16) * glowScale;
        sky += uSunColor.rgb * crepuscular * 0.15 * glowScale;
        sky = mix(sky, float3(1.0, 0.99, 0.96), clamp(core * uSunIntensity * (uIsLightTheme > 0.5 ? 0.78 : 0.92), 0.0, 0.95));

        if (uIsGoldenHour > 0.01) {
            float horizonWarm = exp(-pow(uv.y - 0.80, 2.0) * 6.5);
            sky += float3(0.95, 0.46, 0.22) * horizonWarm * uIsGoldenHour * (uIsLightTheme > 0.5 ? 0.16 : 0.26);
        }
    }

    // 4. Volumetric 3-layer drifting clouds (High cirrus / Mid altocumulus / Low stratus deck)
    float maxLayer = max(uCloudCover, max(uCloudLow, max(uCloudMid, uCloudHigh)));
    if (maxLayer > 0.02) {
        float dirRad = uWindDir * 0.0174532925;
        float windFactor = 0.012 + clamp(uWindSpeed / 36.0, 0.0, 1.0) * 0.036;
        float2 drift = float2(-sin(dirRad), cos(dirRad) * 0.18) * (uTime * windFactor);

        // Layer A: High translucent cirrus wisps (slowest drift, smallest parallax, upper altitude)
        float highMask = 0.0;
        if (uCloudHigh > 0.02 && uv.y < 0.66) {
            float2 pHigh = float2(pAspect.x * 2.25, uv.y * 4.9) + drift * 0.46 - uParallax * 0.028;
            float nHigh = fbm(pHigh + float2(3.1, 1.4));
            highMask = smoothstep(0.62 - uCloudHigh * 0.26, 0.88, nHigh) * smoothstep(0.66, 0.08, uv.y);
            float3 highTint = mix(uCloudLit.rgb, float3(0.92, 0.96, 1.0), 0.28);
            sky = mix(sky, mix(sky, highTint, 0.56), highMask * (uIsNight > 0.5 ? 0.26 : 0.38));
        }

        // Layer B: Mid volumetric altocumulus / stratocumulus deck with Beer-Lambert self-shadowing
        float midDensity = 0.0;
        if (uCloudMid > 0.02 && uv.y > 0.02 && uv.y < 0.82) {
            float2 pMid = float2(pAspect.x * 1.65, uv.y * 3.25) + drift * 1.00 - uParallax * 0.056;
            float nMid = fbm(pMid);
            float midThresh = mix(0.68, 0.26, clamp(uCloudMid, 0.0, 1.0));
            midDensity = smoothstep(midThresh, midThresh + 0.34, nMid);
            float vertFade = smoothstep(0.02, 0.16, uv.y) * smoothstep(0.82, 0.20, uv.y);
            midDensity *= vertFade;

            if (midDensity > 0.001) {
                float2 dirToLight = normalize(lightAspect - pAspect + float2(0.0001, -0.0001));
                float nLitSample = fbm2(pMid + dirToLight * 0.16);
                float litAmount = clamp(0.52 + (nMid - nLitSample) * 2.4, 0.0, 1.0);
                float silverLining = exp(-distLight * 3.2) * smoothstep(0.05, 0.45, midDensity) * (1.0 - midDensity * 0.55);

                float3 midCol = mix(uCloudShadow.rgb, uCloudLit.rgb, litAmount);
                midCol = mix(midCol, uSunColor.rgb, clamp(silverLining * (uIsNight > 0.5 ? 0.22 : 0.42), 0.0, 0.55));
                midCol *= mix(1.0, 0.62, uCloudDarkness);

                if (uFlashIntensity > 0.002) {
                    float2 flashAspect = float2((uFlashPos.x - 0.5) * aspect, uFlashPos.y);
                    float fDist = length(pAspect - flashAspect);
                    float cloudGlow = exp(-fDist * fDist * 4.5) * uFlashIntensity * (0.35 + midDensity * 0.95);
                    midCol += float3(0.78, 0.84, 1.0) * cloudGlow * 1.15;
                    sky += float3(0.68, 0.76, 1.0) * exp(-fDist * 2.1) * uFlashIntensity * 0.22;
                }

                sky = mix(sky, midCol, midDensity * (uIsLightTheme > 0.5 ? 0.58 : 0.74));
            }
        }
        if (midDensity <= 0.001 && uFlashIntensity > 0.002) {
            float2 flashAspect = float2((uFlashPos.x - 0.5) * aspect, uFlashPos.y);
            float fDist = length(pAspect - flashAspect);
            sky += float3(0.72, 0.80, 1.0) * exp(-fDist * 2.2) * uFlashIntensity * 0.30;
        }

        // Layer C: Low stratus / cumulus deck (fastest drift, deepest parallax, lower altitude, darker underside)
        if (uCloudLow > 0.02 && uv.y > 0.20 && uv.y < 0.95) {
            float2 pLow = float2(pAspect.x * 1.38, uv.y * 2.75) + drift * 1.62 - uParallax * 0.092;
            float nLow = fbm2(pLow + float2(7.4, 2.9));
            float lowThresh = mix(0.70, 0.28, clamp(uCloudLow, 0.0, 1.0));
            float lowDensity = smoothstep(lowThresh, lowThresh + 0.32, nLow);
            float lowVert = smoothstep(0.20, 0.44, uv.y) * smoothstep(0.95, 0.40, uv.y);
            lowDensity *= lowVert;

            float lowLit = clamp(0.42 + (1.0 - uv.y) * 0.35, 0.0, 1.0);
            float3 lowBase = uCloudShadow.rgb * 0.82;
            float3 lowCol = mix(lowBase, uCloudLit.rgb * 0.90, lowLit * 0.75);
            lowCol *= mix(1.0, 0.58, uCloudDarkness);

            if (uFlashIntensity > 0.002) {
                float2 flashAspect = float2((uFlashPos.x - 0.5) * aspect, uFlashPos.y);
                float fDist = length(pAspect - flashAspect);
                lowCol += float3(0.76, 0.82, 1.0) * exp(-fDist * fDist * 3.8) * uFlashIntensity * lowDensity * 0.85;
            }

            sky = mix(sky, lowCol, lowDensity * (uIsLightTheme > 0.5 ? 0.56 : 0.72));
        }
    } else if (uFlashIntensity > 0.002) {
        float2 flashAspect = float2((uFlashPos.x - 0.5) * aspect, uFlashPos.y);
        float fDist = length(pAspect - flashAspect);
        sky += float3(0.72, 0.80, 1.0) * exp(-fDist * 2.2) * uFlashIntensity * 0.35;
    }

    // 5. Volumetric rolling fog / valley mist banks
    if (uFogDensity > 0.01 && uv.y > 0.14) {
        float fogDrift = uTime * (0.016 + clamp(uWindSpeed / 40.0, 0.0, 1.0) * 0.022);
        float fA = fbm2(float2(pAspect.x * 1.45 + fogDrift, uv.y * 3.8 + 2.2));
        float fB = fbm2(float2(pAspect.x * 2.35 - fogDrift * 0.68, uv.y * 5.2 + 7.1));
        float fogField = (fA * 0.62 + fB * 0.38);
        float fogVert = smoothstep(0.14, 0.68, uv.y) * smoothstep(1.06, 0.64, uv.y);
        float fogAlpha = clamp(fogField * fogVert * uFogDensity * 0.82, 0.0, 0.72);
        float3 fogTint = mix(uSkyBot.rgb, uCloudLit.rgb, 0.45);
        sky = mix(sky, fogTint, fogAlpha);
    }

    // 6. Subtle 8-bit triangular anti-banding dither (eliminates gradient stripes on OLED)
    float dither = (hash21(fragCoord + fract(uTime * 0.13) * 19.0) - 0.5) * (1.0 / 255.0);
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
                    skyTop = Color(0xFF8CC5F4),
                    skyMid = Color(0xFFC9E6FC),
                    skyBot = Color(0xFFEDF6FD),
                    cloudLit = Color(0xFFFFFFFF),
                    cloudShadow = Color(0xFFCBDCEB),
                    sunColor = Color(0xFFFFF3C4),
                    cloudCover = 0.16f,
                    cloudDarkness = 0.0f,
                    fogDensity = 0.0f,
                    sunIntensity = 1.0f,
                    isGoldenHour = 0f,
                    isNight = 0f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.GOLDEN_HOUR -> SceneShaderParams(
                    skyTop = Color(0xFFAAC2DF),
                    skyMid = Color(0xFFF3D4BE),
                    skyBot = Color(0xFFFCEEE1),
                    cloudLit = Color(0xFFFFF4E6),
                    cloudShadow = Color(0xFFD5B6B8),
                    sunColor = Color(0xFFFDBA74),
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
                    skyTop = Color(0xFF9AC5EB),
                    skyMid = Color(0xFFD4E6F7),
                    skyBot = Color(0xFFF1F6FB),
                    cloudLit = Color(0xFFFDFEFF),
                    cloudShadow = Color(0xFFB4C6DA),
                    sunColor = Color(0xFFFEF3C7),
                    cloudCover = 0.56f,
                    cloudDarkness = 0.08f,
                    fogDensity = 0f,
                    sunIntensity = 0.72f,
                    isGoldenHour = 0f,
                    isNight = 0f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.OVERCAST_DAY -> SceneShaderParams(
                    skyTop = Color(0xFFB9C6D4),
                    skyMid = Color(0xFFD7E0EA),
                    skyBot = Color(0xFFEDF2F6),
                    cloudLit = Color(0xFFE7EDF3),
                    cloudShadow = Color(0xFF9BAAB9),
                    sunColor = Color(0xFFE2E8F0),
                    cloudCover = 0.88f,
                    cloudDarkness = 0.20f,
                    fogDensity = 0.14f,
                    sunIntensity = 0.10f,
                    isGoldenHour = 0f,
                    isNight = 0f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.MIST_FOG -> SceneShaderParams(
                    skyTop = if (isFreezingFog) Color(0xFFC2D5E6) else Color(0xFFC7D3DF),
                    skyMid = if (isFreezingFog) Color(0xFFDCE8F3) else Color(0xFFE2E9F0),
                    skyBot = Color(0xFFF2F6FA),
                    cloudLit = if (isFreezingFog) Color(0xFFE6F0FA) else Color(0xFFF1F5F9),
                    cloudShadow = Color(0xFFAAB8C7),
                    sunColor = if (isFreezingFog) Color(0xFFDCEEFF) else Color(0xFFFDF4D2),
                    cloudCover = 0.44f,
                    cloudDarkness = 0.10f,
                    fogDensity = if (isDenseFog) 0.92f else 0.62f,
                    sunIntensity = if (isDay) 0.34f else 0.14f,
                    isGoldenHour = 0f,
                    isNight = if (isDay) 0f else 1f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.RAIN_3D -> SceneShaderParams(
                    skyTop = Color(0xFFA6B9CC),
                    skyMid = Color(0xFFCBD8E6),
                    skyBot = Color(0xFFE7EEF5),
                    cloudLit = Color(0xFFDCE6F0),
                    cloudShadow = Color(0xFF7B8FA6),
                    sunColor = Color(0xFFE2E8F0),
                    cloudCover = if (rainIntensityTier >= 2) 0.94f else 0.78f,
                    cloudDarkness = if (rainIntensityTier >= 2) 0.32f else 0.22f,
                    fogDensity = if (rainIntensityTier >= 2) 0.28f else 0.16f,
                    sunIntensity = 0.0f,
                    isGoldenHour = 0f,
                    isNight = if (isDay) 0f else 1f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.FREEZING_RAIN_HAIL -> SceneShaderParams(
                    skyTop = Color(0xFFADC4D6),
                    skyMid = Color(0xFFD2E2EE),
                    skyBot = Color(0xFFECF3F8),
                    cloudLit = Color(0xFFE6F0F8),
                    cloudShadow = Color(0xFF839BB0),
                    sunColor = Color(0xFFE0F2FE),
                    cloudCover = 0.86f,
                    cloudDarkness = 0.24f,
                    fogDensity = 0.22f,
                    sunIntensity = 0.0f,
                    isGoldenHour = 0f,
                    isNight = if (isDay) 0f else 1f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.THUNDERSTORM_3D -> SceneShaderParams(
                    skyTop = Color(0xFF8D9DB0),
                    skyMid = Color(0xFFB3C0CF),
                    skyBot = Color(0xFFD7E0EA),
                    cloudLit = Color(0xFFC8D3E0),
                    cloudShadow = Color(0xFF56667A),
                    sunColor = Color(0xFFC7D2FE),
                    cloudCover = 0.98f,
                    cloudDarkness = 0.44f,
                    fogDensity = 0.32f,
                    sunIntensity = 0.0f,
                    isGoldenHour = 0f,
                    isNight = if (isDay) 0f else 1f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.SNOW_3D -> SceneShaderParams(
                    skyTop = Color(0xFFBFD4E8),
                    skyMid = Color(0xFFE0ECF6),
                    skyBot = Color(0xFFF5F9FC),
                    cloudLit = Color(0xFFF4F8FC),
                    cloudShadow = Color(0xFF9FB4C8),
                    sunColor = Color(0xFFEFF6FF),
                    cloudCover = 0.78f,
                    cloudDarkness = 0.08f,
                    fogDensity = 0.28f,
                    sunIntensity = 0.14f,
                    isGoldenHour = 0f,
                    isNight = if (isDay) 0f else 1f,
                    isLightTheme = lightFlag,
                    milkyWay = 0f
                )
                WeatherAtmosphereScene.CLEAR_NIGHT -> SceneShaderParams(
                    skyTop = Color(0xFFB2C4DE),
                    skyMid = Color(0xFFD5E1F0),
                    skyBot = Color(0xFFEDF2F8),
                    cloudLit = Color(0xFFE6EEF7),
                    cloudShadow = Color(0xFF9FB2C9),
                    sunColor = Color(0xFFE2E8F0),
                    cloudCover = 0.10f,
                    cloudDarkness = 0.05f,
                    fogDensity = 0.0f,
                    sunIntensity = 0.22f,
                    isGoldenHour = 0f,
                    isNight = 1f,
                    isLightTheme = lightFlag,
                    milkyWay = 0.35f
                )
                WeatherAtmosphereScene.CLOUDY_NIGHT -> SceneShaderParams(
                    skyTop = Color(0xFFB4C2D4),
                    skyMid = Color(0xFFD2DCE8),
                    skyBot = Color(0xFFEBF0F5),
                    cloudLit = Color(0xFFDFE7F0),
                    cloudShadow = Color(0xFF8C9EB2),
                    sunColor = Color(0xFFE2E8F0),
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

        // Natural, restrained cinematic dark-mode palettes (never neon or saturated AI gradients)
        return when (scene) {
            WeatherAtmosphereScene.SUNNY_DAY -> SceneShaderParams(
                skyTop = Color(0xFF0A2444),
                skyMid = Color(0xFF144272),
                skyBot = Color(0xFF286699),
                cloudLit = Color(0xFFBBD7F0),
                cloudShadow = Color(0xFF1D3F66),
                sunColor = Color(0xFFFDE6A8),
                cloudCover = 0.18f,
                cloudDarkness = 0.05f,
                fogDensity = 0.0f,
                sunIntensity = 0.92f,
                isGoldenHour = 0f,
                isNight = 0f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.GOLDEN_HOUR -> SceneShaderParams(
                skyTop = Color(0xFF141830),
                skyMid = Color(0xFF3E2942),
                skyBot = Color(0xFF7A4138),
                cloudLit = Color(0xFFF5B88E),
                cloudShadow = Color(0xFF2B1D2E),
                sunColor = Color(0xFFFEC88A),
                cloudCover = 0.36f,
                cloudDarkness = 0.08f,
                fogDensity = 0.10f,
                sunIntensity = 0.95f,
                isGoldenHour = 1f,
                isNight = 0f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.PARTLY_CLOUDY_DAY -> SceneShaderParams(
                skyTop = Color(0xFF0C1E38),
                skyMid = Color(0xFF17365B),
                skyBot = Color(0xFF2B527A),
                cloudLit = Color(0xFF8CAEC9),
                cloudShadow = Color(0xFF152840),
                sunColor = Color(0xFFFDE6A8),
                cloudCover = 0.56f,
                cloudDarkness = 0.12f,
                fogDensity = 0.0f,
                sunIntensity = 0.62f,
                isGoldenHour = 0f,
                isNight = 0f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.OVERCAST_DAY -> SceneShaderParams(
                skyTop = Color(0xFF0E1622),
                skyMid = Color(0xFF1B2635),
                skyBot = Color(0xFF2A384B),
                cloudLit = Color(0xFF5A6D82),
                cloudShadow = Color(0xFF121C29),
                sunColor = Color(0xFF9FB4C9),
                cloudCover = 0.90f,
                cloudDarkness = 0.24f,
                fogDensity = 0.16f,
                sunIntensity = 0.08f,
                isGoldenHour = 0f,
                isNight = 0f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.MIST_FOG -> SceneShaderParams(
                skyTop = if (isDay) Color(0xFF141E2B) else Color(0xFF0A111B),
                skyMid = if (isDay) Color(0xFF243242) else Color(0xFF16212E),
                skyBot = if (isDay) Color(0xFF394B5E) else Color(0xFF243242),
                cloudLit = if (isFreezingFog) Color(0xFF90B2CE) else Color(0xFF8396A8),
                cloudShadow = Color(0xFF16212E),
                sunColor = if (isFreezingFog) Color(0xFFBAE0FD) else Color(0xFFEFE6C8),
                cloudCover = 0.42f,
                cloudDarkness = 0.14f,
                fogDensity = if (isDenseFog) 0.94f else 0.64f,
                sunIntensity = if (isDay) 0.30f else 0.16f,
                isGoldenHour = 0f,
                isNight = if (isDay) 0f else 1f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.RAIN_3D -> SceneShaderParams(
                skyTop = if (isDay) Color(0xFF0A1320) else Color(0xFF060B15),
                skyMid = if (isDay) Color(0xFF142235) else Color(0xFF0E1828),
                skyBot = if (isDay) Color(0xFF21344D) else Color(0xFF182538),
                cloudLit = if (isDay) Color(0xFF4B617A) else Color(0xFF2E3F56),
                cloudShadow = Color(0xFF09101C),
                sunColor = Color(0xFF94ADC4),
                cloudCover = if (rainIntensityTier >= 2) 0.96f else 0.80f,
                cloudDarkness = if (rainIntensityTier >= 2) 0.36f else 0.24f,
                fogDensity = if (rainIntensityTier >= 2) 0.30f else 0.18f,
                sunIntensity = 0.0f,
                isGoldenHour = 0f,
                isNight = if (isDay) 0f else 1f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.FREEZING_RAIN_HAIL -> SceneShaderParams(
                skyTop = Color(0xFF0A1524),
                skyMid = Color(0xFF15273D),
                skyBot = Color(0xFF233B55),
                cloudLit = Color(0xFF5D7A96),
                cloudShadow = Color(0xFF0C1826),
                sunColor = Color(0xFFBAE6FD),
                cloudCover = 0.86f,
                cloudDarkness = 0.26f,
                fogDensity = 0.24f,
                sunIntensity = 0.0f,
                isGoldenHour = 0f,
                isNight = if (isDay) 0f else 1f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.THUNDERSTORM_3D -> SceneShaderParams(
                skyTop = Color(0xFF060A14),
                skyMid = Color(0xFF101729),
                skyBot = Color(0xFF1C253B),
                cloudLit = Color(0xFF43506B),
                cloudShadow = Color(0xFF060911),
                sunColor = Color(0xFFC7D2FE),
                cloudCover = 0.98f,
                cloudDarkness = 0.46f,
                fogDensity = 0.30f,
                sunIntensity = 0.0f,
                isGoldenHour = 0f,
                isNight = if (isDay) 0f else 1f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.SNOW_3D -> SceneShaderParams(
                skyTop = Color(0xFF0D1928),
                skyMid = Color(0xFF1B2C42),
                skyBot = Color(0xFF2C425C),
                cloudLit = Color(0xFF7B93AC),
                cloudShadow = Color(0xFF142131),
                sunColor = Color(0xFFDCEBFF),
                cloudCover = 0.80f,
                cloudDarkness = 0.14f,
                fogDensity = 0.32f,
                sunIntensity = 0.10f,
                isGoldenHour = 0f,
                isNight = if (isDay) 0f else 1f,
                isLightTheme = lightFlag,
                milkyWay = 0f
            )
            WeatherAtmosphereScene.CLEAR_NIGHT -> SceneShaderParams(
                skyTop = Color(0xFF030812),
                skyMid = Color(0xFF091426),
                skyBot = Color(0xFF12233C),
                cloudLit = Color(0xFF3E536E),
                cloudShadow = Color(0xFF050B16),
                sunColor = Color(0xFFDCE6F2),
                cloudCover = 0.10f,
                cloudDarkness = 0.18f,
                fogDensity = 0.0f,
                sunIntensity = 0.18f,
                isGoldenHour = 0f,
                isNight = 1f,
                isLightTheme = lightFlag,
                milkyWay = 0.82f
            )
            WeatherAtmosphereScene.CLOUDY_NIGHT -> SceneShaderParams(
                skyTop = Color(0xFF070C16),
                skyMid = Color(0xFF121C2E),
                skyBot = Color(0xFF1E2C42),
                cloudLit = Color(0xFF42556E),
                cloudShadow = Color(0xFF080E1A),
                sunColor = Color(0xFFCBD5E1),
                cloudCover = if (isDenseOvercastNight) 0.90f else 0.62f,
                cloudDarkness = 0.28f,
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
            val wrappedTime = elapsed % 3600f
            val safeW = width.coerceAtLeast(1f)
            val safeH = height.coerceAtLeast(1f)
            val lx = lightPos.x / safeW
            val ly = lightPos.y / safeH
            val fx = flashPos.x / safeW
            val fy = flashPos.y / safeH

            shader.setFloatUniform("uTime", wrappedTime)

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
