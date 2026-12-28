package fr.meteomeru.app.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import fr.meteomeru.app.data.api.LightPollutionAtlasService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.util.AppStrings
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class BortleSource { ATLAS, ESTIMATE, PENDING, UNAVAILABLE, FICTIONAL }

@Immutable
data class BortleProfile(
    val bortleClass: Int,
    val title: String,
    val sqm: String,
    val summary: String,
    val badgeColor: Color,
    val scorePenalty: Double,
    val source: BortleSource = BortleSource.ESTIMATE,
    /** Ratio artificial / natural sky brightness from the satellite atlas (null when not measured). */
    val lightPollutionIndex: Double? = null,
    val atlasYear: Int? = null,
    val atlasZone: String? = null
)

private fun haversineDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
        sin(dLon / 2) * sin(dLon / 2)
    val c = 2 * atan2(sqrt(a), sqrt((1 - a).coerceAtLeast(0.0)))
    return r * c
}

private val BORTLE_CLASS9_CITIES = setOf(
    "paris", "tokyo", "new york", "londres", "london", "madrid", "barcelone", "barcelona",
    "rome", "roma", "milan", "milano", "berlin", "amsterdam", "bruxelles", "brussels",
    "dubaï", "dubai", "alger", "casablanca", "montréal", "montreal", "le caire", "cairo",
    "los angeles", "chicago", "séoul", "seoul", "shanghai", "hong kong", "singapour", "singapore",
    "mexico", "são paulo", "istanbul", "moscou", "moscow", "athènes", "athens", "lisbonne", "lisbon"
)
private val BORTLE_CLASS8_CITIES = setOf(
    "lyon", "marseille", "lille", "rouen", "toulouse", "bordeaux", "nice", "nantes",
    "strasbourg", "montpellier", "rennes", "grenoble", "toulon", "roubaix", "tourcoing",
    "saint-denis", "argenteuil", "montreuil", "boulogne", "boulogne-billancourt", "nanterre", "créteil", "creteil",
    "tunis", "rabat", "oran", "marrakech", "dakar", "abidjan", "monaco", "genève", "geneve", "geneva",
    "saint-étienne", "saint-etienne", "mulhouse", "aix-en-provence", "cannes", "antibes"
)
private val BORTLE_CLASS7_CITIES = setOf(
    "cergy", "pontoise", "creil", "amiens", "reims", "dijon", "angers", "nîmes", "nimes",
    "clermont-ferrand", "tours", "orléans", "orleans", "metz", "nancy", "caen", "brest",
    "le havre", "versailles", "le mans", "perpignan", "besançon", "besancon", "limoges",
    "poitiers", "pau", "avignon", "annecy", "la rochelle", "biarritz", "bayonne", "valence",
    "chambéry", "chambery", "dunkerque", "valenciennes", "troyes", "meaux", "melun", "évry", "evry",
    "lausanne", "luxembourg", "tanger", "agadir", "fort-de-france", "pointe-à-pitre", "pointe-a-pitre"
)
private val BORTLE_CLASS6_CITIES = setOf(
    "beauvais", "compiègne", "compiegne", "chantilly", "nogent-sur-oise", "arras", "calais",
    "saint-quentin", "chartres", "évreux", "evreux", "blois", "bourges", "colmar", "béziers", "beziers",
    "carcassonne", "tarbes", "lorient", "vannes", "quimper", "saint-malo", "saint-brieuc",
    "cherbourg", "ajaccio", "bastia", "soissons", "laon", "deauville"
)
private val BORTLE_CLASS5_CITIES = setOf(
    "méru", "meru", "senlis", "chambly", "bornel", "l'isle-adam", "persan", "clermont",
    "gouvieux", "noyon", "gisors", "chamonix"
)
private val BORTLE_CLASS4_TOWNS = setOf(
    "amblainville", "andeville", "noailles", "chaumont-en-vexin"
)

private fun matchesMappedCityName(nameLower: String, citySet: Set<String>): Boolean {
    val clean = nameLower.substringBefore("(").substringBefore(",").trim()
    return clean in citySet
}

/**
 * Resolves the light-pollution profile of a city, in order of reliability:
 *  1. REAL satellite atlas value (D. Lorenz World Atlas, NOAA VIIRS) when already downloaded/cached;
 *  2. local Falchi-2016 based estimate for known cities while the atlas loads (or offline);
 *  3. honest "loading" / "unavailable" state — never a fabricated Bortle class.
 */
internal fun resolveBortleProfile(
    city: CityLocation,
    atlas: LightPollutionAtlasService.SkyBrightnessSample? = null,
    atlasPending: Boolean = false,
    isExpert: Boolean = false
): BortleProfile {
    if (city.id.startsWith("egg_")) return resolveHeuristicBortleProfile(city, isExpert)
    if (atlas != null) return atlasBortleProfile(city, atlas, isExpert)
    val heuristic = resolveHeuristicBortleProfile(city, isExpert)
    if (heuristic.bortleClass > 0) return heuristic
    return if (atlasPending) {
        BortleProfile(
            bortleClass = 0,
            title = AppStrings.tr("Pollution lumineuse : analyse en cours…", "Light pollution: analyzing…"),
            sqm = AppStrings.tr("Atlas satellite…", "Satellite atlas…"),
            summary = AppStrings.tr(
                "Téléchargement de la mesure satellite de pollution lumineuse pour ${city.name}.",
                "Downloading satellite light-pollution reading for ${city.name}."
            ),
            badgeColor = Color(0xFF94A3B8),
            scorePenalty = 0.0,
            source = BortleSource.PENDING
        )
    } else {
        heuristic
    }
}

/**
 * Converts the atlas zenith brightness into an INDICATIVE Bortle class. Mapping follows the atlas author's
 * own comparison with U.S. National Park Service sky surveys (yellow zones are most often Bortle 5,
 * orange most often Bortle 6) rather than the over-optimistic correspondences found online.
 */
private fun atlasBortleProfile(
    city: CityLocation,
    atlas: LightPollutionAtlasService.SkyBrightnessSample,
    isExpert: Boolean
): BortleProfile {
    val zone = atlas.zone
    val bortleClass = atlas.bortleClass
    val label = when (bortleClass) {
        1 -> AppStrings.tr("Ciel noir exceptionnel", "Exceptional dark sky")
        2 -> AppStrings.tr("Ciel très sombre", "Truly dark sky")
        3 -> AppStrings.tr("Ciel rural sombre", "Dark rural sky")
        4 -> AppStrings.tr("Transition rurale", "Rural transition")
        5 -> AppStrings.tr("Ciel périurbain", "Suburban sky")
        6 -> AppStrings.tr("Banlieue lumineuse", "Bright suburb")
        7 -> AppStrings.tr("Transition urbaine", "Urban transition")
        8 -> AppStrings.tr("Ciel urbain dense", "City sky")
        else -> AppStrings.tr("Hyper-centre urbain", "Inner-city sky")
    }
    val badgeColor = when (bortleClass) {
        1, 2, 3 -> Color(0xFF10B981)
        4 -> Color(0xFF22C55E)
        5 -> Color(0xFF84CC16)
        6 -> Color(0xFFEAB308)
        7 -> Color(0xFFF59E0B)
        8 -> Color(0xFFF97316)
        else -> Color(0xFFEF4444)
    }
    val scorePenalty = when (bortleClass) {
        1 -> -0.4
        2 -> -0.3
        3 -> -0.2
        4 -> 0.0
        5 -> 0.6
        6 -> 1.4
        7 -> 2.6
        8 -> 4.2
        else -> 5.6
    }
    val sqmText = String.format(AppStrings.locale, "%.2f", atlas.sqm)
    val lpi = atlas.lightPollutionIndex
    val lpiText = if (lpi < 10.0) String.format(AppStrings.locale, "%.1f", lpi) else lpi.roundToInt().toString()
    return BortleProfile(
        bortleClass = bortleClass,
        title = if (isExpert) "$label (≈ Bortle $bortleClass)" else "$label ($bortleClass/9)",
        sqm = if (isExpert) "SQM $sqmText • zone $zone" else AppStrings.tr("Noirceur $sqmText", "Darkness $sqmText"),
        summary = if (isExpert) {
            AppStrings.tr(
                "Atlas satellite ${atlas.atlasYear} pour ${city.name} : ciel au zénith à $sqmText mag/arcsec², éclairage artificiel ≈ ${lpiText}× la lueur naturelle du ciel.",
                "Satellite atlas ${atlas.atlasYear} for ${city.name}: zenith sky brightness $sqmText mag/arcsec², artificial light ≈ ${lpiText}× natural skyglow."
            )
        } else {
            AppStrings.tr(
                "Atlas satellite ${atlas.atlasYear} pour ${city.name} : noirceur du ciel $sqmText, éclairage artificiel ≈ ${lpiText}× la lueur naturelle du ciel.",
                "Satellite atlas ${atlas.atlasYear} for ${city.name}: sky darkness $sqmText, artificial light ≈ ${lpiText}× natural skyglow."
            )
        },
        badgeColor = badgeColor,
        scorePenalty = scorePenalty,
        source = BortleSource.ATLAS,
        lightPollutionIndex = lpi,
        atlasYear = atlas.atlasYear,
        atlasZone = zone
    )
}

/**
 * Local fallback estimate (works offline, instant) based on published VIIRS / World Atlas zones
 * (Falchi et al., 2016) for known French & international cities.
 * For unknown cities returns an honest unavailable state (bortleClass = 0) instead of fabricating "Bortle 4".
 */
private fun resolveHeuristicBortleProfile(city: CityLocation, isExpert: Boolean): BortleProfile {
    val nameLower = city.name.lowercase(Locale.FRANCE).trim()
    val postal = city.postalCode.trim()
    val deptLower = city.department.lowercase(Locale.FRANCE)
    val isInMetroFrance = city.latitude in 41.0..51.5 && city.longitude in -5.5..10.0
    val isFrenchPostal = isInMetroFrance && postal.length == 5 && postal.all { it.isDigit() }
    val distParisKm = haversineDistanceKm(city.latitude, city.longitude, 48.8566, 2.3522)

    return when {
        // Easter Egg dark-sky locations
        city.id == "egg_atlantide" || city.id == "egg_poudlard" || city.id == "egg_polenord" -> BortleProfile(
            bortleClass = 1,
            title = if (isExpert) {
                AppStrings.tr("Classe 1 : Ciel noir fictif (Bortle 1)", "Class 1: Fictional dark sky (Bortle 1)")
            } else {
                AppStrings.tr("Ciel noir fictif (1/9)", "Fictional dark sky (1/9)")
            },
            sqm = if (isExpert) "SQM ~21.9 mag/arcsec²" else AppStrings.tr("Noirceur ~21.9", "Darkness ~21.9"),
            summary = if (isExpert) {
                AppStrings.tr(
                    "Lieu imaginaire / polaire sans pollution lumineuse à ${city.name} (magn. limite ~7.6).",
                    "Fictional / polar location with zero light pollution in ${city.name} (limiting mag ~7.6)."
                )
            } else {
                AppStrings.tr(
                    "Lieu imaginaire / polaire sans pollution lumineuse à ${city.name}.",
                    "Fictional / polar location with zero light pollution in ${city.name}."
                )
            },
            badgeColor = Color(0xFF10B981),
            scorePenalty = -0.4,
            source = BortleSource.FICTIONAL
        )

        city.id == "egg_meru3000" -> BortleProfile(
            bortleClass = 3,
            title = if (isExpert) {
                AppStrings.tr("Classe 3 : Ciel futuriste (Bortle 3)", "Class 3: Futuristic sky (Bortle 3)")
            } else {
                AppStrings.tr("Ciel futuriste (3/9)", "Futuristic sky (3/9)")
            },
            sqm = if (isExpert) "SQM ~21.5 mag/arcsec²" else AppStrings.tr("Noirceur ~21.5", "Darkness ~21.5"),
            summary = AppStrings.tr(
                "Scénario futuriste zéro-halo à ${city.name}. Voie Lactée détaillée du zénith à l'horizon.",
                "Futuristic zero-glow scenario in ${city.name}. Detailed Milky Way from zenith to horizon."
            ),
            badgeColor = Color(0xFF10B981),
            scorePenalty = -0.2,
            source = BortleSource.FICTIONAL
        )

        // CLASSE 9 : Hyper-centres métropolitains mondiaux & Paris intra-muros
        // Uses exact city match & French-geo postal guard so "Le Touquet-Paris-Plage", "Venice" or US ZIP 75201 never misclassify!
        (isFrenchPostal && postal.startsWith("75")) ||
            (isInMetroFrance && deptLower.contains("paris (75)")) ||
            distParisKm <= 13.0 ||
            matchesMappedCityName(nameLower, BORTLE_CLASS9_CITIES) -> BortleProfile(
            bortleClass = 9,
            title = if (isExpert) {
                AppStrings.tr("Classe 9 : Hyper-centre urbain (Bortle 9 • est.)", "Class 9: Inner-city sky (Bortle 9 • est.)")
            } else {
                AppStrings.tr("Hyper-centre urbain (9/9 • est.)", "Inner-city sky (9/9 • est.)")
            },
            sqm = if (isExpert) "SQM ~17.5 mag/arcsec²" else AppStrings.tr("Noirceur ~17.5", "Darkness ~17.5"),
            summary = if (isExpert) {
                AppStrings.tr(
                    "Voie Lactée invisible à ${city.name}. Fort dôme lumineux urbain (magn. limite ~3.8–4.0). Seuls la Lune, les planètes brillantes et les étoiles majeures restent accessibles à l'œil nu.",
                    "Milky Way invisible in ${city.name}. Strong urban light dome (limiting mag ~3.8–4.0). Only the Moon, bright planets, and major stars remain visible naked-eye."
                )
            } else {
                AppStrings.tr(
                    "Voie Lactée invisible à ${city.name}. Fort halo lumineux urbain : seuls la Lune, les planètes brillantes et les étoiles majeures restent accessibles à l'œil nu.",
                    "Milky Way invisible in ${city.name}. Strong urban light glow: only the Moon, bright planets, and major stars remain visible naked-eye."
                )
            },
            badgeColor = Color(0xFFEF4444),
            scorePenalty = 5.6
        )

        // CLASSE 8 : Grandes métropoles & couronne urbaine dense
        matchesMappedCityName(nameLower, BORTLE_CLASS8_CITIES) ||
            (isFrenchPostal && (
                postal.startsWith("690") || postal.startsWith("130") || postal.startsWith("590") ||
                    postal.startsWith("760") || postal.startsWith("310") || postal.startsWith("330") ||
                    postal.startsWith("060") || postal.startsWith("440") || postal.startsWith("670") ||
                    postal.startsWith("340") || postal.startsWith("350") || postal.startsWith("92") ||
                    postal.startsWith("93") || postal.startsWith("94")
                )) ||
            distParisKm <= 23.0 -> BortleProfile(
            bortleClass = 8,
            title = if (isExpert) {
                AppStrings.tr("Classe 8 : Ciel urbain dense (Bortle 8 • est.)", "Class 8: City sky (Bortle 8 • est.)")
            } else {
                AppStrings.tr("Ciel urbain dense (8/9 • est.)", "City sky (8/9 • est.)")
            },
            sqm = if (isExpert) "SQM ~18.4 mag/arcsec²" else AppStrings.tr("Noirceur ~18.4", "Darkness ~18.4"),
            summary = if (isExpert) {
                AppStrings.tr(
                    "Fond de ciel fortement blanchi par l'éclairage urbain à ${city.name} (magn. limite ~4.3). Voie Lactée invisible ; observation privilégiée de la Lune, des planètes et des amas brillants au télescope.",
                    "Sky strongly washed out by city lighting in ${city.name} (limiting mag ~4.3). Milky Way invisible; best for Moon, planets, and bright clusters."
                )
            } else {
                AppStrings.tr(
                    "Fond de ciel fortement blanchi par l'éclairage urbain à ${city.name}. Voie Lactée invisible ; observation privilégiée de la Lune, des planètes et des amas brillants.",
                    "Sky strongly washed out by city lighting in ${city.name}. Milky Way invisible; best for Moon, planets, and bright clusters."
                )
            },
            badgeColor = Color(0xFFF97316),
            scorePenalty = 4.2
        )

        // CLASSE 7 : Agglomérations & Pôles périurbains denses
        matchesMappedCityName(nameLower, BORTLE_CLASS7_CITIES) ||
            (isFrenchPostal && (postal.startsWith("950") || postal == "60100" || postal.startsWith("800"))) ||
            distParisKm <= 35.0 -> BortleProfile(
            bortleClass = 7,
            title = if (isExpert) {
                AppStrings.tr("Classe 7 : Transition urbaine (Bortle 7 • est.)", "Class 7: Urban transition (Bortle 7 • est.)")
            } else {
                AppStrings.tr("Transition urbaine (7/9 • est.)", "Urban transition (7/9 • est.)")
            },
            sqm = if (isExpert) "SQM ~19.2 mag/arcsec²" else AppStrings.tr("Noirceur ~19.2", "Darkness ~19.2"),
            summary = if (isExpert) {
                AppStrings.tr(
                    "Halo lumineux marqué sur tout l'horizon à ${city.name} (magn. limite ~4.8). Voie Lactée très faible ou indiscernable ; objets Messier brillants accessibles au télescope.",
                    "Strong light dome across the horizon in ${city.name} (limiting mag ~4.8). Milky Way very faint or invisible; bright Messier objects accessible by telescope."
                )
            } else {
                AppStrings.tr(
                    "Halo lumineux marqué sur tout l'horizon à ${city.name}. Voie Lactée très faible ou indiscernable ; Lune, planètes et étoiles vives accessibles.",
                    "Strong light dome across the horizon in ${city.name}. Milky Way very faint or invisible; Moon, planets, and bright stars remain visible."
                )
            },
            badgeColor = Color(0xFFF59E0B),
            scorePenalty = 2.6
        )

        // CLASSE 6 : Villes moyennes (Beauvais, Compiègne, Chantilly, ...)
        matchesMappedCityName(nameLower, BORTLE_CLASS6_CITIES) ||
            (isFrenchPostal && (postal == "60000" || postal == "60200" || postal == "60500")) -> BortleProfile(
            bortleClass = 6,
            title = if (isExpert) {
                AppStrings.tr("Classe 6 : Banlieue lumineuse (Bortle 6 • est.)", "Class 6: Bright suburb (Bortle 6 • est.)")
            } else {
                AppStrings.tr("Banlieue lumineuse (6/9 • est.)", "Bright suburb (6/9 • est.)")
            },
            sqm = if (isExpert) "SQM ~19.8 mag/arcsec²" else AppStrings.tr("Noirceur ~19.8", "Darkness ~19.8"),
            summary = if (isExpert) {
                AppStrings.tr(
                    "Voie Lactée faiblement perceptible au zénith par nuit très transparente à ${city.name} (magn. limite ~5.3). Bon potentiel en planétaire et ciel profond brillant.",
                    "Milky Way faintly visible overhead on very clear nights in ${city.name} (limiting mag ~5.3). Good for planets and bright deep-sky targets."
                )
            } else {
                AppStrings.tr(
                    "Voie Lactée faiblement perceptible au zénith par nuit très claire à ${city.name}. Bon potentiel pour les planètes et les constellations.",
                    "Milky Way faintly visible overhead on very clear nights in ${city.name}. Good for planets and constellations."
                )
            },
            badgeColor = Color(0xFFEAB308),
            scorePenalty = 1.4
        )

        // CLASSE 5 : Ciel périurbain (Méru centre, Senlis, couronne 35–48 km de Paris — Falchi 2016)
        matchesMappedCityName(nameLower, BORTLE_CLASS5_CITIES) ||
            (isFrenchPostal && (postal == "60110" || postal == "60300")) ||
            distParisKm <= 48.0 -> BortleProfile(
            bortleClass = 5,
            title = if (isExpert) {
                AppStrings.tr("Classe 5 : Ciel périurbain (Bortle 5 • est.)", "Class 5: Suburban sky (Bortle 5 • est.)")
            } else {
                AppStrings.tr("Ciel périurbain (5/9 • est.)", "Suburban sky (5/9 • est.)")
            },
            sqm = if (isExpert) "SQM ~20.4 mag/arcsec²" else AppStrings.tr("Noirceur ~20.4", "Darkness ~20.4"),
            summary = if (distParisKm <= 75.0) {
                if (isExpert) {
                    AppStrings.tr(
                        "Estimation Falchi/VIIRS pour ${city.name} : Voie Lactée visible au zénith par nuit claire mais halo francilien présent au Sud. La campagne voisine (Vexin/Thelle) descend vers Bortle 4.",
                        "Falchi/VIIRS estimate for ${city.name}: Milky Way visible overhead on clear nights with a southern Paris glow. Nearby countryside (Vexin/Thelle) reaches Bortle 4."
                    )
                } else {
                    AppStrings.tr(
                        "Estimation locale pour ${city.name} : Voie Lactée visible au zénith par nuit claire, avec un halo urbain au Sud. La campagne voisine offre un ciel nettement plus sombre.",
                        "Local estimate for ${city.name}: Milky Way visible overhead on clear nights with a southern glow. Nearby countryside offers a noticeably darker sky."
                    )
                }
            } else {
                AppStrings.tr(
                    "Estimation périurbaine pour ${city.name} : Voie Lactée perceptible au zénith par nuit transparente, halo lumineux modéré vers les agglomérations voisines.",
                    "Suburban estimate for ${city.name}: Milky Way visible overhead on clear nights, moderate light glow toward nearby towns."
                )
            },
            badgeColor = Color(0xFF84CC16),
            scorePenalty = 0.6
        )

        // CLASSE 4 : Communes rurales identifiées en lisière Vexin / Thelle
        matchesMappedCityName(nameLower, BORTLE_CLASS4_TOWNS) -> BortleProfile(
            bortleClass = 4,
            title = if (isExpert) {
                AppStrings.tr("Classe 4 : Transition rurale (Bortle 4 • est.)", "Class 4: Rural transition (Bortle 4 • est.)")
            } else {
                AppStrings.tr("Transition rurale (4/9 • est.)", "Rural transition (4/9 • est.)")
            },
            sqm = if (isExpert) "SQM ~20.9 mag/arcsec²" else AppStrings.tr("Noirceur ~20.9", "Darkness ~20.9"),
            summary = AppStrings.tr(
                "Secteur rural autour de ${city.name} : Voie Lactée visible au zénith par nuit sans Lune, halo modéré vers l'horizon sud (Paris/Cergy).",
                "Rural area around ${city.name}: Milky Way visible overhead on moonless nights, moderate glow toward the southern horizon."
            ),
            badgeColor = Color(0xFF22C55E),
            scorePenalty = 0.0
        )

        // INDISPONIBLE : Ne jamais inventer "Bortle 4 / Voie Lactée bien visible" pour une ville inconnue !
        else -> BortleProfile(
            bortleClass = 0,
            title = AppStrings.tr("Pollution lumineuse : indisponible", "Light pollution: unavailable"),
            sqm = AppStrings.tr("Hors ligne", "Offline"),
            summary = AppStrings.tr(
                "Atlas satellite non téléchargé pour ${city.name} (pas de connexion ou zone hors couverture 65°S–75°N). L'indice repose uniquement sur la météo nocturne (nuages, Lune, humidité et visibilité).",
                "Satellite atlas not downloaded for ${city.name} (offline or outside 65°S–75°N coverage). Score uses night weather only (clouds, Moon, humidity, visibility)."
            ),
            badgeColor = Color(0xFF94A3B8),
            scorePenalty = 0.0,
            source = BortleSource.UNAVAILABLE
        )
    }
}
