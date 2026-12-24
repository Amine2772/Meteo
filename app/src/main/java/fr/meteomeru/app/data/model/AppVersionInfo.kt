package fr.meteomeru.app.data.model

import androidx.compose.runtime.Immutable
import fr.meteomeru.app.BuildConfig
import fr.meteomeru.app.util.AppStrings

@Immutable
data class VersionRelease(
    val version: String,
    val buildNumber: Int,
    val releaseDate: String,
    val title: String,
    val isMajor: Boolean = false,
    val changes: List<String>,
    val releaseDateEn: String? = null,
    val titleEn: String? = null,
    val changesEn: List<String>? = null
) {
    fun localizedReleaseDate(): String = if (AppStrings.isEn && releaseDateEn != null) releaseDateEn else releaseDate
    fun localizedTitle(): String = if (AppStrings.isEn && titleEn != null) titleEn else title
    fun localizedChanges(): List<String> = if (AppStrings.isEn && changesEn != null) changesEn else changes
}

object AppVersionInfo {
    const val currentVersionName: String = BuildConfig.VERSION_NAME
    const val currentVersionCode: Int = BuildConfig.VERSION_CODE

    val releaseHistory: List<VersionRelease> by lazy {
        listOf(
        VersionRelease(
            version = "4.1.0",
            buildNumber = 43,
            releaseDate = "24 Décembre 2026",
            releaseDateEn = "December 24, 2026",
            title = "Audio DSP Pro v4.1 — Réalisme 32 kHz & Mixeur",
            titleEn = "Audio DSP Pro v4.1 — 32 kHz Realism & Mixer",
            isMajor = true,
            changes = listOf(
                "🎧 [MOTEUR DSP 32 kHz] Réécriture du synthétiseur 4 couches zéro-allocation (PRNG XorShift32, LUT sinus 2048, pool 8 gouttes/bulles de Minnaert, tonnerre stéréo 2 phases, 4 motifs d'oiseaux, grillons stéréo désaccordés et matrice de réflexions précoces 4 taps).",
                "🪟 [MODE FENÊTRE & ANTI-CLIC] Nouvelle perspective « Près d'une fenêtre » (impacts sur vitre & résonance douce 3,6 kHz) et fondu anti-clic 50 ms à l'arrêt ou en pause.",
                "🎚️ [MIXEUR & CONFORTS] Mixeur 4 couches dépliable (Pluie / Vent / Fond / Événements), bascule « Mixer avec ma musique », lecture écran éteint (ForegroundService mediaPlayback), minuterie sommeil (15/30/60 min avec fondu 2 min) et synchronisation éclair/tonnerre AGSL."
            ),
            changesEn = listOf(
                "🎧 [32 kHz DSP ENGINE] Rewrote the zero-allocation 4-layer synthesizer (XorShift32 PRNG, 2048-point sine LUT, 8-slot Minnaert droplet pool, 2-phase stereo thunder, 4 bird motifs, detuned stereo crickets, and 4-tap early reflections matrix).",
                "🪟 [WINDOW MODE & ANTI-CLICK] Added 'By a window' acoustic perspective (glass tap impacts & soft 3.6 kHz resonance) and a 50 ms anti-click fade-out on stop/pause.",
                "🎚️ [MIXER & PLAYBACK] Collapsible 4-layer mixer (Rain / Wind / Bed / Events), 'Mix with my music' toggle, screen-off playback (mediaPlayback ForegroundService), sleep timer (15/30/60m with 2 min fade), and AGSL lightning/thunder sync."
            )
        ),
        VersionRelease(
            version = "4.0.3",
            buildNumber = 42,
            releaseDate = "24 Décembre 2026",
            releaseDateEn = "December 24, 2026",
            title = "Cohérence Synthèse Live & conseils vestimentaires",
            titleEn = "Live Briefing Badge & Clothing Advice Consistency",
            isMajor = false,
            changes = listOf(
                "📶 [BADGE CACHE] La carte de synthèse affiche désormais « En cache » lorsque le téléphone est en ligne (et « Hors-ligne » uniquement sans connexion réseau).",
                "🧥 [CONSEILS TENUE] Alignement des deux pastilles de tenue sur la température ressentie avec les mêmes seuils (plus de contradiction « Veste légère » + « Manteau »)."
            ),
            changesEn = listOf(
                "📶 [CACHE BADGE] Briefing card now shows 'Cached' when online and 'Offline' only when disconnected.",
                "🧥 [OUTFIT ADVICE] Aligned both clothing pills on apparent temperature with identical thresholds (no more 'Light jacket' + 'Warm coat' contradiction)."
            )
        ),
        VersionRelease(
            version = "4.0.2",
            buildNumber = 41,
            releaseDate = "24 Décembre 2026",
            releaseDateEn = "December 24, 2026",
            title = "Reflets Liquid Glass naturels & lisibilité Qualité d'Air",
            titleEn = "Natural Liquid Glass Rims & Air Quality Contrast",
            isMajor = false,
            changes = listOf(
                "✨ [LIQUID GLASS] Remplacement de la barre blanche droite au-dessus des bulles sélectionnées par un reflet vertical dégradé épousant naturellement la courbe de la pilule (sélecteurs, barre rapide et curseur 24h).",
                "🌬️ [QUALITÉ D'AIR] Correction du titre « Qualité de l'Air à ... » illisible (noir sur fond sombre) via contentColor = textPrimary sur IosLiquidAlertDialog et couleur explicite."
            ),
            changesEn = listOf(
                "✨ [LIQUID GLASS] Replaced the flat white top highlight line on active pills with a subtle vertical rim gradient that naturally follows the rounded border (selectors, quick-jump bar & 24h scrubber).",
                "🌬️ [AIR QUALITY] Fixed unreadable dark title text in the Air Quality detail dialog by setting contentColor = textPrimary on IosLiquidAlertDialog and an explicit title color."
            )
        ),
        VersionRelease(
            version = "4.0.1",
            buildNumber = 40,
            releaseDate = "24 Décembre 2026",
            releaseDateEn = "December 24, 2026",
            title = "Audit Complet v4.0.1 : Alertes Fiables, Batterie, i18n & Accessibilité",
            titleEn = "Full Audit v4.0.1: Reliable Alerts, Battery, i18n & Accessibility",
            isMajor = false,
            changes = listOf(
                "🔴 [ALERTES & DONNÉES] Rejet d'un flux OpenDataSoft périmé (zéro faux Vert en cache), prise en charge de <cap:message_type> Cancel/Error, garde modèle Room au démarrage, runSuspendCatching, alignement ERA5 aujourd'hui et PoP ECMWF réactivée.",
                "⚡ [BATTERIE, GPU & SATELLITE] Pause lifecycle (ON_START/ON_STOP) du gyroscope et des boucles visuelles, décodage RGB_565 (-50 % RAM) + disque circulaire EUMETSAT et court-circuits AGSL/radar.",
                "🌍 [i18n, A11Y & RGPD] Heures localisées (EN/FR) et noms de villes sur toute l'interface, carte VIIRS accessible TalkBack, cibles tactiles agrandies, onboarding adaptatif et politique de confidentialité v4.0.1 synchronisée (EUMETSAT & NASA GIBS)."
            ),
            changesEn = listOf(
                "🔴 [ALERTS & DATA] Reject stale OpenDataSoft payloads (no false-Green cache poisoning), parse <cap:message_type> Cancel/Error, fix Room cold-start source mismatch, runSuspendCatching, ERA5 today-date alignment, and re-enabled ECMWF PoP.",
                "⚡ [BATTERY, GPU & SATELLITE] Lifecycle-gated (ON_START/ON_STOP) gyroscope & background animation loops, EUMETSAT RGB_565 decoding (-50% RAM) + circular disk coverage, and AGSL/radar short-circuits.",
                "🌍 [i18n, A11Y & GDPR] Localized hours (EN/FR) and city names across all surfaces, TalkBack semantics on VIIRS spot map, larger touch targets, responsive onboarding bars, and synced v4.0.1 privacy policy (EUMETSAT & NASA GIBS)."
            )
        ),
        VersionRelease(
            version = "4.0.0",
            buildNumber = 39,
            releaseDate = "24 Décembre 2026",
            releaseDateEn = "December 24, 2026",
            title = "Refonte Profonde v4.0 : Radar Hybride, Ciel 3 Couches, Astro & Liquid Glass",
            titleEn = "Deep Upgrade v4.0: Hybrid Radar, 3-Layer Sky, Astro & Liquid Glass",
            isMajor = true,
            changes = listOf(
                "🛰 [RADAR HYBRIDE & EUMETSAT] Sélecteur Liquid Glass 3 modes « Pluie ↔ Hybride ↔ Satellite », boucle satellite IR Meteosat 6 images (~2h30), crossfade GPU fluide, anneaux de distance (10/25/50 km) et vecteur vent au repère ville.",
                "🌤 [ATMOSPHÈRE 3 COUCHES] Positionnement astronomique réel du Soleil et de la Lune (live sous le doigt en Voyage dans le Temps), nuages bas/moyens/hauts séparés en AGSL et micro-parallaxe gyroscope douce (30 fps LTPO préservé).",
                "🔭 [ASTRO & SITES NOIRS] Timeline nocturne 21h→05h scorant nuages, Lune et rosée optique pour cibler le meilleur créneau, carte de spots noirs cliquables avec relèvement/gain Bortle/itinéraire Maps et alerte « Ciel clair / Fenêtre Aurore ».",
                "🔮 [VOYAGE DANS LE TEMPS & COURBES] Projection de la direction du vent, rail crépusculaire solaire + bulle flottante, gradient thermique continu et synthèse contextuelle en 2 phrases avec badge de fiabilité inter-modèles.",
                "✨ [POLISH & WIDGET v2] Modificateur Liquid Glass unifié, transitions requestDismiss, onboarding rememberSaveable, widget Glance v2 FR/EN instantané avec barre de pluie 2h et refactorings zéro-allocation."
            ),
            changesEn = listOf(
                "🛰 [HYBRID RADAR & EUMETSAT] 3-mode Liquid Glass switcher 'Rain ↔ Hybrid ↔ Satellite', animated 6-step Meteosat IR loop (~2.5h), smooth GPU crossfade, fullscreen distance rings (10/25/50 km), and live wind vector arrow.",
                "🌤 [3-LAYER ATMOSPHERE] Astronomical Sun & Moon positioning (live during Time-Travel), altitude-separated low/mid/high AGSL clouds, and smooth gyroscope micro-parallax (preserving 30 fps LTPO pacing).",
                "🔭 [ASTRO & DARK SPOTS] 21h→05h prime viewing timeline scoring cloud layers, moonlight, and optical dew risk, tappable dark-sky spots with bearing/Bortle gain/Maps directions, and 'Clear Sky / Aurora Window' alerts.",
                "🔮 [TIME-TRAVEL & CURVES] Projected wind direction, solar twilight scrubber with floating preview bubble, thermal gradient curve fill, 2-sentence contextual briefing, and inter-model reliability badge.",
                "✨ [POLISH & WIDGET v2] Unified Liquid Glass card modifier, modal requestDismiss transitions, rememberSaveable onboarding, instant FR/EN Glance widget v2 with 2h mini rain bar, and zero-alloc cleanups."
            )
        ),
        VersionRelease(
            version = "3.11.1",
            buildNumber = 38,
            releaseDate = "24 Décembre 2026",
            releaseDateEn = "December 24, 2026",
            title = "Audit v6 : Fiabilité Satellite IR, Voyage dans le Temps, Audio & Perf 120 Hz",
            titleEn = "Audit v6: Satellite IR, Time-Travel, Audio Safety & 120 Hz Perf",
            isMajor = false,
            changes = listOf(
                "🛰 [SATELLITE IR] Chargement EUMETSAT/NASA indépendant de RainViewer, pause auto de la boucle radar en mode Satellite, normalisation antiméridien ±180°, bascule dynamique au pan plein écran et décodage RGB_565 (2× moins de RAM).",
                "🔮 [VOYAGE DANS LE TEMPS] Suppression des fausses alertes d'inversion thermique, projection de la visibilité (brouillard levé en direct), retour à « Direct » synchronisé (carte horaire & scroll), et label du curseur qui suit la capsule avec support TalkBack.",
                "👆 [GESTES LIQUID GLASS] Annulation propre sans faux clic sur interruption système/scroll parent, seuil horizontal recalibré pour ne plus détourner le scroll vertical, et glissement fluide sans allocation de coroutine par frame.",
                "🛡 [FIABILITÉ & AUDIO] Élimination de la race condition use-after-release sur AudioTrack, harmonisation horaire ECMWF/neige, alignement journalier par date, cache Room effectiveSource.id, protection onLanguageChanged & widget cible, runSuspendCatching, contention I/O VIIRS supprimée et concurrence bornée sur le rafraîchissement multi-villes.",
                "⚡ [PERF 120 Hz & LTPO] Veille 30 fps réelle sur scènes calmes, overdraw AGSL supprimé, cache d'uniformes JNI (~3 appels/frame vs 22), ressorts morts retirés et nettoyage R8/code mort."
            ),
            changesEn = listOf(
                "🛰 [SATELLITE IR] Independent EUMETSAT/NASA loading (no longer blocked by RainViewer), playback loop paused in Satellite mode, antimeridian ±180° tileX normalization, dynamic provider switch on fullscreen pan, and RGB_565 decoding (2× less RAM).",
                "🔮 [TIME-TRAVEL] Fixed false thermal inversion alerts, projected visibilityMeters to clear morning fog, synced return-to-Live state (detail strip & scroll), thumb-following label, and TalkBack semantics.",
                "👆 [LIQUID GLASS GESTURES] Proper cancellation handling preventing accidental taps on system cancel/parent scroll, tuned horizontal slop so vertical scrolling isn't hijacked, and zero per-touch coroutine allocations.",
                "🛡 [RELIABILITY & AUDIO] Eliminated AudioTrack use-after-release race, fixed hourly ECMWF/snow harmonization, date-aligned dailyDto indexing, Room effectiveSource.id labeling, onLanguageChanged race & widget target fix, runSuspendCatching, non-blocking VIIRS peek(), and bounded multi-city refresh.",
                "⚡ [120 Hz & LTPO PERF] True 30 fps pacing on calm scenes, eliminated full-screen AGSL overdraw, cached JNI shader uniforms (~3/frame vs 22), removed dead springs, and R8/dead-code cleanup."
            )
        ),
        VersionRelease(
            version = "3.11.0",
            buildNumber = 37,
            releaseDate = "23 Décembre 2026",
            releaseDateEn = "December 23, 2026",
            title = "Voyage dans le Temps Live, Satellite IR & Stack Android 17",
            titleEn = "Live Time-Travel Sky, Satellite IR Radar & Android 17 Stack",
            isMajor = true,
            changes = listOf(
                "🔮 [VOYAGE DANS LE TEMPS] Glissez sur le nouveau curseur Liquid Glass sous la frise horaire (24h) : le ciel AGSL en arrière-plan (soleil, coucher doré, nuit étoilée, pluie, orage), la température Hero, le ressenti, le vent et l'icône évoluent instantanément sous votre doigt.",
                "↺ [RETOUR AU DIRECT] Une pilule flottante Liquid Glass « Revenir à maintenant » (et un badge dans le Hero) permettent de retrouver le direct en un tap ; réinitialisation automatique au changement de ville.",
                "🛰 [RADAR SATELLITE IR] Nouveau sélecteur Liquid Glass glissable « Pluie Radar ↔ Satellite IR » (inline et plein écran) : nuages infrarouges temps réel Meteosat (EUMETSAT) en Europe/Afrique/Atlantique et NASA GIBS MODIS ailleurs dans le monde, sans clé API.",
                "💧 [SONDE D'ARRIVÉE] Badge temps réel directement sur la carte radar (« Pluie dans ~X min ici », « Pluie en cours • Accalmie ~X min » ou « Zone sèche (2h) »).",
                "⚙️ [STACK ANDROID 17] Mise à jour complète Gradle 9.9.4, AGP 9.5.3, Kotlin 2.5.0, KSP 2.3.16, compileSdk 37.1, Compose BOM 2026.12.00, OkHttp 5.5.1, WorkManager 2.12.0, Lifecycle 2.11.1 et GitHub Actions v6/v7."
            ),
            changesEn = listOf(
                "🔮 [TIME-TRAVEL SKY] Slide the new Liquid Glass scrubber beneath the 24h hourly strip: the full-screen AGSL sky (sun, golden hour, starry night, rain, storm), Hero temperature, feels-like, wind, and icon morph live under your finger.",
                "↺ [BACK TO LIVE] A floating Liquid Glass 'Back to now' pill (and Hero badge) snaps right back to live conditions in one tap; auto-resets when switching cities.",
                "🛰 [SATELLITE IR RADAR] New draggable Liquid Glass 'Rain Radar ↔ Satellite IR' switcher (inline & fullscreen): live Meteosat IR clouds (EUMETSAT) across Europe/Africa/Atlantic and NASA GIBS MODIS globally, with zero API keys.",
                "💧 [ARRIVAL PROBE] Real-time rain arrival badge directly on the radar map ('Rain here in ~X min', 'Raining now • Clearing ~X min', or 'Dry zone (2h)').",
                "⚙️ [ANDROID 17 STACK] Full upgrade to Gradle 9.9.4, AGP 9.5.3, Kotlin 2.5.0, KSP 2.3.16, compileSdk 37.1, Compose BOM 2026.12.00, OkHttp 5.5.1, WorkManager 2.12.0, Lifecycle 2.11.1, and GitHub Actions v6/v7."
            )
        ),
        VersionRelease(
            version = "3.10.0",
            buildNumber = 36,
            releaseDate = "23 Décembre 2026",
            releaseDateEn = "December 23, 2026",
            title = "Sélecteurs Liquid Glass Glissables (iOS 26) & Animation UV",
            titleEn = "Draggable Liquid Glass Selectors (iOS 26) & UV Animation",
            isMajor = true,
            changes = listOf(
                "✨ [LIQUID GLASS AU DOIGT] Nouveaux sélecteurs interactifs style Apple iOS 26 : maintenez le doigt sur un bouton pour le soulever avec halo optique et bordure cristalline, puis glissez directement vers la catégorie souhaitée avec retour haptique à chaque cran.",
                "🎛️ [DÉPLOYÉ PARTOUT] Actif sur la barre de navigation haute (Synthèse / Graphiques / Mobilité / Air / Astro — fusion metaball conservée), Modèles Météo, Courbes 24h, Planificateur d'Activités, onglets Réglages, Langue, Thème, Unités, Acoustique et Onboarding (FR/EN et °C/°F).",
                "☀️ [ANIMATION UV] Correction de l'ouverture/fermeture de la carte Indice UV la nuit : rotation fluide du chevron (0° ↔ 180°) et dépliage/repliage en accordéon élastique avec retour tactile."
            ),
            changesEn = listOf(
                "✨ [DRAGGABLE LIQUID GLASS] New Apple iOS 26-style interactive selectors: press and hold to lift the lens with optical bloom and crystalline rim, then drag directly to any category with crisp haptic ticks on every boundary.",
                "🎛️ [EVERYWHERE] Deployed across Top Quick-Jump Bar (Overview / Charts / Mobility / Air / Astro — metaball merge preserved), Forecast Models, 24h Charts, Activity Planner, Settings tabs, Language, Theme, Units, Acoustics, and Onboarding (FR/EN & °C/°F).",
                "☀️ [UV ANIMATION] Fixed UV Index card expand/collapse at night: smooth rotating chevron (0° ↔ 180°) and spring accordion unfolding with haptic feedback."
            )
        ),
        VersionRelease(
            version = "3.9.2",
            buildNumber = 35,
            releaseDate = "23 Décembre 2026",
            releaseDateEn = "December 23, 2026",
            title = "Audit Complet v5 : Fiabilité Données, Sécurité RGPD, UX/A11Y & Perf AGSL",
            titleEn = "Full Audit v5: Data Truth, GDPR Security, UX/A11Y & AGSL Perf",
            isMajor = false,
            changes = listOf(
                "🔴 [ALERTES & DONNÉES] Isolation stricte du niveau officiel Météo-France (zéro escalade locale), suppression du repli UV max et invalidation cache diurne, préservation du cumul horaire (15 min vs 60 min), protection des codes critiques ECMWF (verglas/neige/orage) et neige sous 0,5 °C.",
                "🌙 [ASTRO & VENT] Jour polaire géré proprement (0/10, indisponible), visibilité gardée par disponibilité réelle, sonde plateau Esches vérifiée, direction du vent synchronisée au cache horaire (N/D si absente) et inversion widget limitée à la nuit sèche.",
                "🛡️ [STABILITÉ & RGPD] Helper runSuspendCatching (le worker ne désactive plus le widget), atomicité onLanguageChanged, AudioTrack hors Main Thread, client HTTP no-store sans cache disque pour le GPS (arrondi 3 décimales), liste blanche stricte GitHub Releases et network_security_config.xml.",
                "♿ [UX, A11Y & CLAIR] Suppression du double clic dans la barre supérieure, sémantique Role.Tab sur les onglets, contrastes mode Clair renforcés (widget vigilance, CheckCircle, Switch), Hero adaptatif fontScale et replay onboarding annulable au bouton Retour.",
                "⚡ [PERF AGSL & LTPO] Shader volumétrique optimisé (fBm 3/2 octaves + garde atan), cadence ~30 FPS sur scènes calmes pour économiser les écrans LTPO (pluie/neige/orage toujours 120 Hz au scroll) et nettoyage du code mort."
            ),
            changesEn = listOf(
                "🔴 [ALERTS & DATA] Strict Météo-France official alert level isolation (no local threshold escalation), removed UV daily-max fallback and invalidated stale daytime UV, preserved hourly precipitation totals (15m vs 60m), protected critical ECMWF WMO codes (ice/snow/storm) and snow below 0.5°C.",
                "🌙 [ASTRO & WIND] Proper polar day handling (0/10, unavailable), visibility guarded by availability, verified Esches plateau probe, wind direction synced from hourly cache (N/A when missing), and widget inversion risk limited to dry nights.",
                "🛡️ [STABILITY & GDPR] Added runSuspendCatching helper (worker no longer cancels widget updates), atomic onLanguageChanged, off-main-thread AudioTrack silencing, disk-cache-free no-store HTTP client for GPS (3-decimal rounding), strict GitHub Releases URL allowlist, and network_security_config.xml.",
                "♿ [UX, A11Y & LIGHT] Removed duplicate clickables in top bar, added Role.Tab tab semantics, improved Light-mode contrast (widget warning pill, CheckCircle, Switch), fontScale-resilient Hero sizing, and back-dismissible onboarding replay.",
                "⚡ [AGSL & LTPO PERF] Optimized volumetric shader (3/2-octave fBm + atan guard), ~30 FPS cadence on calm scenes for LTPO battery savings (rain/snow/storm stay smooth at 120 Hz during scroll), and dead-code cleanup."
            )
        ),
        VersionRelease(
            version = "3.9.1",
            buildNumber = 34,
            releaseDate = "21 Décembre 2026",
            releaseDateEn = "December 21, 2026",
            title = "Pluie 120 Hz Sans Freeze & Fusion Liquid Glass Directe",
            titleEn = "Zero-Freeze 120Hz Rain & Direct Liquid Glass Merge",
            isMajor = false,
            changes = listOf(
                "⚡ [PLUIE 120 HZ] Suppression du gel à l'arrêt du scroll : boucle withFrameNanos continue sans delay(8ms) sur vrai appareil, retrait de isPagerScrolling et du délai mort de 150 ms à la reprise.",
                "✨ [LIQUID GLASS DIRECT] Remplacement du tube externe par une fusion metaball concave directe entre les deux boutons adjacents (Synthèse / Graphiques / Mobilité / Air / Astro), pilotée en continu par le scroll à 0 recomposition."
            ),
            changesEn = listOf(
                "⚡ [120HZ RAIN] Eliminated freeze when stopping scroll: continuous withFrameNanos loop with zero delay(8ms) on real devices, removed isPagerScrolling pause and the 150 ms resume hangover.",
                "✨ [DIRECT LIQUID GLASS] Replaced the outer tube with a true concave metaball merge directly between the two adjacent buttons (Overview / Charts / Mobility / Air / Astro), continuously scroll-linked with 0 recompositions."
            )
        ),
        VersionRelease(
            version = "3.9.0",
            buildNumber = 33,
            releaseDate = "21 Décembre 2026",
            releaseDateEn = "December 21, 2026",
            title = "Animations Météo Cinéma AGSL & Système de Mouvement iOS 26 Liquid Glass",
            titleEn = "Cinematic AGSL Weather Engine & iOS 26 Liquid Glass Motion",
            isMajor = true,
            changes = listOf(
                "🔵 [SHADER GPU AGSL] Nouveau moteur ciel & nuages volumétriques Android 13+ (fBm 4 octaves, auto-ombrage Beer-Lambert, diffusion solaire de Mie, brouillard volumétrique, Voie lactée organique, flash intra-nuageux et dithering OLED 8 bits).",
                "🟣 [PARTICULES CINÉMA] Fallback doux à sprites gaussiens pré-cachés (API 24–32), pluie 3 plans + micro-condensation stick-slip, neige bokeh en profondeur de champ, 8 éclairs fractals apériodiques et étoiles B/A/G/K.",
                "🟢 [ICÔNES HÉRO] Pluie et neige à chute continue vers le bas (fondu entrée/sortie), parallaxe nuageuse opposée, respiration coronale et double flash d'éclair.",
                "⚡ [FUSION LIQUIDE] Au scroll, les boutons Synthèse / Graphiques / Mobilité / Air / Astro fusionnent fluidement en une capsule Liquid Glass unifiée (0 recomposition, 100 % GPU).",
                "🟠 [MODALES iOS 26] Nouveaux wrappers IosLiquidModal & IosLiquidAlertDialog à ressort (ouverture & fermeture fluides) déployés sur Réglages, Villes, Qualité de l'Air, Pollens, Modèles, Radar plein écran, Confidentialité et Onboarding.",
                "✨ [CONTRÔLES FLUIDES] Étirement élastique liquide sur les pilules segmentées (Modèles, Courbes, Réglages), transitions directionnelles d'onglets, voile spéculaire tactile bounceClick et animateItem sur les villes favorites."
            ),
            changesEn = listOf(
                "🔵 [AGSL GPU SHADER] New Android 13+ volumetric sky & cloud engine (4-octave rotated fBm, Beer-Lambert self-shadowing, Mie solar scattering, volumetric fog, organic Milky Way, intra-cloud storm glow, and 8-bit OLED anti-banding dither).",
                "🟣 [CINEMATIC PARTICLES] Soft Gaussian sprite fallback (API 24–32), 3-plane parallax rain + stick-slip micro-condensation, depth-of-field bokeh snow, 8 aperiodic fractal lightning bolts, and B/A/G/K stars.",
                "🟢 [HERO ICONS] Continuous downward rain/snow fall with smooth fade-in/out, opposing cloud parallax, corona breathing, and natural double-flash lightning.",
                "⚡ [LIQUID FUSION] As you scroll, the Overview / Charts / Mobility / Air / Astro buttons smoothly fuse into a single unified Liquid Glass capsule (0 recompositions, 100% GPU).",
                "🟠 [iOS 26 MODALS] New spring-driven IosLiquidModal & IosLiquidAlertDialog (fluid open & close) deployed across Settings, Cities, Air Quality, Pollen, Models, Fullscreen Radar, Privacy Policy, and Onboarding.",
                "✨ [FLUID CONTROLS] Elastic liquid stretch on segmented pills (Models, Charts, Settings), directional tab slide transitions, tactile specular bounceClick sheen, and animateItem on favorite cities."
            )
        ),
        VersionRelease(
            version = "3.8.0",
            buildNumber = 32,
            releaseDate = "21 Décembre 2026",
            releaseDateEn = "December 21, 2026",
            title = "Plateforme Android 15–17, Per-App Language, Vérificateur MAJ & Perf 120 Hz",
            titleEn = "Android 15–17 Platform, Per-App Language, Update Checker & 120Hz Perf",
            isMajor = true,
            changes = listOf(
                "🔵 [PLATEFORME] Ajout de MeteoApplication (initialisation cache HTTP et préférences dès le démarrage), migration de backup_rules/data_extraction_rules et découpe écran displayCutoutPadding dans les réglages.",
                "🟣 [LANGUE] Support natif Android 13+ Per-App Language (locales_config.xml + synchronisation LocaleManager) et relocalisation temps réel complète de ClimateArchiveSummary (mois et sources ERA5).",
                "🟢 [MISE À JOUR] Nouveau vérificateur manuel de mises à jour GitHub Releases (api.github.com/repos/Amine2772/Meteo/releases/latest) sans suivi ni tâche en arrière-plan.",
                "🟠 [NOTIFICATIONS] Bandeau d'alerte ambre avec lien direct vers les paramètres système Android lorsque les notifications sont bloquées (actualisé à chaque retour ON_RESUME).",
                "⚡ [PERF 120 HZ] Radar pluie zéro-allocation (tuiles 3×3/5×5 précalculées + cache de recadrage), CityTabBar et WeatherCurvesCard optimisés (drawWithCache, garde NaN, alignement axe X) et WeatherShareHelper factorisé.",
                "🎧 [AUDIO DSP] Correctif du bug gouttes fantômes en mode Neige + Sous abri, enveloppes control-rate pour grillons/tonnerre/oiseaux et suppression des appels requestAudioFocus redondants.",
                "🌙 [ASTRO & UV] Terminateur lunaire 3D astronomiquement exact sans allocation, critères d'aurores boréales unifiés entre la carte et le moteur, et jauge UV pondérée sur l'échelle OMS."
            ),
            changesEn = listOf(
                "🔵 [PLATFORM] Added MeteoApplication (immediate HTTP cache and preferences init at startup), updated backup_rules/data_extraction_rules, and added displayCutoutPadding in settings.",
                "🟣 [LANGUAGE] Native Android 13+ Per-App Language support (locales_config.xml + LocaleManager sync) and full live FR/EN re-localization of ClimateArchiveSummary (months and ERA5 sources).",
                "🟢 [UPDATES] New manual GitHub Releases update checker (api.github.com/repos/Amine2772/Meteo/releases/latest) with zero tracking or background polling.",
                "🟠 [NOTIFICATIONS] Amber warning banner with a direct link to Android app notification settings when notifications are blocked (refreshed on every ON_RESUME).",
                "⚡ [120HZ PERF] Zero-alloc Rain Radar (precomputed 3×3/5×5 tile specs + crop cache), optimized CityTabBar and WeatherCurvesCard (drawWithCache, NaN guards, aligned X-axis ticks), and refactored WeatherShareHelper.",
                "🎧 [DSP AUDIO] Fixed phantom raindrop ticks in Snow + Sheltered mode, control-rate envelopes for crickets/thunder/birds, and skipped redundant requestAudioFocus calls.",
                "🌙 [ASTRO & UV] Zero-alloc astronomically accurate 3D Moon terminator, unified Aurora criteria between UI and engine, and WHO-weighted UV spectrum gradient."
            )
        ),
        VersionRelease(
            version = "3.7.1",
            buildNumber = 31,
            releaseDate = "20 Décembre 2026",
            releaseDateEn = "December 20, 2026",
            title = "Audit Complet v4 : Traduction 100 % Temps Réel, Correctifs Stabilité & Perf 120 Hz",
            titleEn = "Full Audit v4: 100% Real-Time Localization, Stability Fixes & 120 Hz Perf",
            isMajor = false,
            changes = listOf(
                "🔵 [TRADUCTION] Bascule FR ↔ EN instantanée sur toutes les villes, caches Room, widget Glance, tuile rapide, raccourcis, canaux de notification (sécurisés en processus froid), géocodage et heures locales (HH:mm / HH'h'mm)",
                "🟢 [QUALITÉ] Historique des 31 versions 100 % bilingue, échelle pollens RAEP corrigée (grains/m³), grammaire astronomie/vigilances affinée et unités respectées (mph / °F)",
                "🔴 [STABILITÉ] Correctifs Onboarding (GPS, annulation recherche, replay favoris, anti-skip), bug DST lever soleil, balade calme contiguë, gardes NaN (boussole vélo, UV, courbes), fallback RAM GPS, baromètre et partage PNG horodaté",
                "⚡ [PERFORMANCE] Vigilances Météo-France/MeteoAlarm en parallèle, réutilisation /v1/forecast, cache 404 VIIRS 2025, scan NOAA optimisé, doublon tuile supprimé et affichage 360dp renforcé"
            ),
            changesEn = listOf(
                "🔵 [LOCALIZATION] Instant live FR ↔ EN switching across all cities, Room caches, Glance widget, Quick Settings tile, shortcuts, cold-process-safe notification channels, geocoding, and local clock format (HH:mm / HH'h'mm)",
                "🟢 [QUALITY] Complete 31-release bilingual changelog, fixed RAEP pollen scale (grains/m³), refined astronomy/warning grammar, and consistent user units (mph / °F)",
                "🔴 [STABILITY] Fixed Onboarding (GPS sync, search cancellation, favorite-preserving replay, anti-skip), DST sunrise shift, contiguous calm-walk window, NaN guards (bike compass, UV, bars), GPS RAM fallback, partial barometer burst, and timestamped PNG share",
                "⚡ [PERFORMANCE] Parallel Météo-France/MeteoAlarm warnings, reused /v1/forecast fallback, cached VIIRS 2025 404, faster NOAA tail scan, removed duplicate tile refresh, and 360dp layout polish"
            )
        ),
        VersionRelease(
            version = "3.7.0",
            buildNumber = 30,
            releaseDate = "20 Décembre 2026",
            releaseDateEn = "December 20, 2026",
            title = "Accueil Nouveaux Utilisateurs & Expérience 100 % Bilingue Français / Anglais",
            titleEn = "Welcome Onboarding & 100% Bilingual French / English Experience",
            isMajor = true,
            changes = listOf(
                "🟢 [ACCUEIL] Assistant de bienvenue au premier lancement : choix immédiat de la langue (Français / English), sélection des villes de démarrage, unités (°C/°F et km/h/mph) et localisation GPS optionnelle",
                "🔵 [BILINGUE] Traduction intégrale 100 % Français / Anglais sans redémarrage sur toute l'application : cartes météo, vigilances, radar pluie, qualité de l'air & pollens, planificateur d'activités, archives climatiques ERA5 et audio DSP",
                "🟣 [ASTRO] Astronomie & ciel nocturne bilingues : visibilité de la Voie lactée, planètes visibles à l'œil nu, carte interactive Spot Astro VIIRS, boussole et météo spatiale NOAA",
                "⚡ [SYSTÈME] Widget Glance, vignette Paramètres Rapides, notifications d'alertes, raccourcis Android, carte de partage PNG et historique des versions entièrement traduits"
            ),
            changesEn = listOf(
                "🟢 [ONBOARDING] First-launch Welcome Assistant: instant language selection (Français / English), starter cities picker, units (°C/°F and km/h/mph), and optional GPS location",
                "🔵 [BILINGUAL] 100% live French / English localization across the entire app without restarting: weather cards, warnings, rain radar, air quality & pollen, activity planner, ERA5 climate archive, and DSP audio",
                "🟣 [ASTRO] Bilingual astronomy & night sky: Milky Way visibility, naked-eye planets, interactive VIIRS Astro Spot map, compass labels, and NOAA space weather",
                "⚡ [SYSTEM] Glance widget, Quick Settings tile, alert notifications, Android app shortcuts, PNG share card, and release changelog fully translated"
            )
        ),
        VersionRelease(
            version = "3.6.0",
            buildNumber = 29,
            releaseDate = "14 Décembre 2026",
            releaseDateEn = "December 14, 2026",
            title = "Audit Complet v3 : Sécurité Frontalière & RGPD, Alertes Nocturnes, Perf 120 Hz & VIIRS IO",
            titleEn = "Full Audit v3: Border Safety & Privacy, Night Alerts, 120 Hz Perf & VIIRS IO",
            isMajor = true,
            changes = listOf(
                "🔴 [CRITIQUE] Sécurité, RGPD & Réseau : Saut de la persistance Room SQLite pour les positions GPS, fermeture garantie des réponses OkHttp sur annulation, filtre countryCode anti-faux-positifs frontaliers (Vigilance Météo-France) et verrouillage spinner GPS corrigé",
                "🟠 [MAJEUR] Alertes Nocturnes & Cycle de Vie : Canal dédié Aurores boréales, filtrage strictement nocturne (!isDay) pour Astro/Aurores, calculs polaires/minuit fiabilisés, goAsync() sur le widget Glance, reprise permission GPS ON_RESUME et sérialisation sans courses des gestionnaires",
                "⚡ [PERFORMANCE] VIIRS IO, Radar par Lots & 120 Hz : Précalcul ARGB de la carte pollution lumineuse sur Dispatchers.IO (@Immutable), tuiles radar limitées à 6 téléchargements groupés (putAll), comparateur multi-modèles allégé et suppression du uiState redondant (pluie fluide conservée au scroll vertical)",
                "🔵 [PRÉCISION] Radar & Carte Astro : Carte VIIRS isotrope 1:1, recentrage fluide ±0,5 tuile et dimensionnement plein écran 20:9, fournisseur GPS le plus frais et repli géo-API pour communes/codes postaux français",
                "🟢 [ERGONOMIE] Mode Clair, Audio DSP & Backup : Liste blanche explicite Auto Backup, correctifs contrastes mode clair (.readableOnSurface), garde-fous NaN/isFinite (DSP audio, climat, pollens, activités, Beaufort) et purge/ellipsage du partage PNG"
            ),
            changesEn = listOf(
                "🔴 [CRITICAL] Security, Privacy & Network: Skipped Room SQLite persistence for live GPS coordinates, guaranteed OkHttp response closure on cancellation, countryCode border guard for Météo-France warnings, and fixed GPS spinner lock",
                "🟠 [MAJOR] Night Alerts & Lifecycle: Dedicated Aurora Borealis notification channel, strict night-only (!isDay) filtering for Astro/Aurora alerts, reliable polar/midnight math, goAsync() on Glance widget, GPS permission refresh on ON_RESUME, and race-free manager serialization",
                "⚡ [PERFORMANCE] VIIRS IO, Batched Radar & 120 Hz: Precomputed ARGB light-pollution map on Dispatchers.IO (@Immutable), radar tiles capped at 6 batched downloads (putAll), lighter multi-model comparator, and smooth rain animation preserved while scrolling",
                "🔵 [PRECISION] Radar & Astro Map: Isotropic 1:1 VIIRS map, smooth ±0.5 tile recentering and 20:9 fullscreen sizing, freshest GPS provider selection, and geo-API fallback for French municipalities and postal codes",
                "🟢 [UX] Light Mode, DSP Audio & Backup: Explicit Auto Backup allowlist, light-mode contrast fixes (.readableOnSurface), NaN/isFinite guards across audio DSP/climate/pollen/activities/Beaufort, and cleaner PNG share card rendering"
            )
        ),
        VersionRelease(
            version = "3.5.0",
            buildNumber = 28,
            releaseDate = "13 Décembre 2026",
            releaseDateEn = "December 13, 2026",
            title = "Carte Interactive « Spot Astro » VIIRS, Alertes Astro/Aurores & Standards Communauté",
            titleEn = "Interactive VIIRS Astro Spot Map, Astro/Aurora Alerts & Community Standards",
            isMajor = true,
            changes = listOf(
                "🟣 [ASTRO] Carte Interactive « Spot Astro » Mondiale : Visualisation satellite NOAA/Lorenz VIIRS autour de n'importe quelle ville (rayon 15 / 30 / 50 km), détection du meilleur ciel noir, sondage tactile et itinéraire GPS en un clic",
                "🟠 [MAJEUR] Alertes Automatiques Nuit Astro & Aurores : Notification locale lorsque le ciel est dégagé et la Lune favorable ou l'indice géomagnétique Kp suffisant selon la latitude de votre ville",
                "⚡ [PERFORMANCE] Fluide 60/120 Hz & LTPO : Rythme pluie 60 fps LTPO, polices réelles Outfit et Plus Jakarta Sans intégrées, suppression du double padding de barre de navigation et mise en cache des Stroke",
                "🔵 [PRÉCISION] Fiabilité Données & Migration Room : Garde géographique des codes postaux, grammaire vigilance Météo-France soignée, migration Room 1→2 sécurisée et cache atlas VIIRS borné",
                "🟢 [ERGONOMIE] Mode Clair, 360dp & Open Source : Contraste mode clair renforcé sur l'ensemble des cartes, ajustements écrans compacts 360dp, icône notification 24dp et standards GitHub (Licence MIT, Sécurité, Contribution)"
            ),
            changesEn = listOf(
                "🟣 [ASTRO] Worldwide Interactive Astro Spot Map: NOAA/Lorenz VIIRS satellite light-pollution map around any city (15 / 30 / 50 km radius), best dark-sky spot detection, tap-to-sample, and one-tap GPS directions",
                "🟠 [MAJOR] Automatic Astro & Aurora Alerts: Local notifications when skies are clear and the Moon is favorable or the geomagnetic Kp index meets your city's latitude threshold",
                "⚡ [PERFORMANCE] Smooth 60/120 Hz & LTPO: 60 fps LTPO rain cadence, bundled Outfit and Plus Jakarta Sans fonts, removed double navigation bar padding, and cached Stroke objects",
                "🔵 [PRECISION] Data Reliability & Room Migration: Geographic postal-code guards, improved Météo-France warning phrasing, safe Room 1→2 migration, and bounded VIIRS atlas cache",
                "🟢 [UX] Light Mode, 360dp & Open Source: Stronger light-mode contrast across cards, compact 360dp layout polish, 24dp notification icon, and GitHub community standards (MIT License, Security, Contributing)"
            )
        ),
        VersionRelease(
            version = "3.4.0",
            buildNumber = 27,
            releaseDate = "9 Décembre 2026",
            releaseDateEn = "December 9, 2026",
            title = "Moteur d'Astronomie Sphérique, Atlas VIIRS Mondial & Audit Performance / Sécurité",
            titleEn = "Spherical Astronomy Engine, Global VIIRS Atlas & Performance / Security Audit",
            isMajor = true,
            changes = listOf(
                "🟣 [ASTRO] Moteur d'Astronomie Sphérique Réel : Calcul exact de la visibilité de la Voie lactée, positions des planètes visibles à l'œil nu, crépuscules astronomiques et rafraîchissement NOAA Kp/vent solaire au démarrage",
                "🟣 [ASTRO] Atlas Mondial VIIRS pour Toutes les Villes : Mesure réelle de la brillance du ciel (SQM & classe de Bortle) via tuiles satellites 5°×5° sur l'ensemble du globe, sans aucune clé API",
                "⚡ [PERFORMANCE] APK Allégé & Audio DSP Optimisé : Suppression de kotlin-reflect (-2,5 Mo), synthèse DSP 4 couches à cadence de contrôle, widget à consommation nulle (updatePeriod=0) et requêtes ERA5 parallélisées",
                "🔴 [CRITIQUE] Audit Sécurité, Mémoire & Rafraîchissement : Actualisation manuelle 1-tap garantie sans conflit de déduplication, règles Auto Backup privées, élimination des fuites bitmaps radar et crash DST corrigé",
                "🟢 [ERGONOMIE] Pluie 3D Continue au Scroll & Vigilances : Maintien de l'animation de pluie pendant le défilement vertical, textes d'alerte Météo-France capitalisés/nettoyés et carte Hero compacte préservée"
            ),
            changesEn = listOf(
                "🟣 [ASTRO] Real Spherical Astronomy Engine: Exact Milky Way visibility, naked-eye planet positions, astronomical twilights, and startup NOAA Kp / solar wind refresh",
                "🟣 [ASTRO] Global VIIRS Atlas for Every City: Real zenith sky brightness (SQM & Bortle class) from 5°×5° satellite tiles worldwide with zero API key required",
                "⚡ [PERFORMANCE] Smaller APK & Optimized DSP Audio: Removed kotlin-reflect (-2.5 MB), control-rate 4-layer DSP synthesis, zero-drain widget (updatePeriod=0), and parallel ERA5 requests",
                "🔴 [CRITICAL] Security, Memory & Refresh Audit: Reliable 1-tap manual refresh without dedup conflicts, private Auto Backup rules, eliminated radar bitmap leaks, and fixed DST crash",
                "🟢 [UX] Continuous 3D Rain While Scrolling & Warnings: Rain animation stays live during vertical scroll, cleaned Météo-France warning capitalization, and preserved compact Hero card"
            )
        ),
        VersionRelease(
            version = "3.3.0",
            buildNumber = 26,
            releaseDate = "6 Décembre 2026",
            releaseDateEn = "December 6, 2026",
            title = "Éradication des ANR 120 Hz, Stack Android 2026 & Fiabilisation Globale des Sources",
            titleEn = "120 Hz ANR Eradication, Android 2026 Stack & Global Source Reliability",
            isMajor = true,
            changes = listOf(
                "🔴 [CRITIQUE] Éradication Définitive des Gels ANR : Suppression de la récursion DerivedSnapshotState dans LazyColumn au changement de ville, retrait des IPC MotionPolicy sur le thread principal et stabilisation d'AutoResizedText",
                "⚡ [ARCHITECTURE] Montée de Stack Android 2026 (SDK 36) : Migration Compose BOM 2026.06, Lifecycle 2.10, Room 2.8.5, WorkManager 2.11, Glance 1.2, OkHttp 5.3, Retrofit 3.0 et KSP 2.3.14",
                "🔵 [PRÉCISION] Fiabilisation 100 % des Calculs : Harmonisation météo, pollens, qualité de l'air, sol, astronomie, bascule jour/nuit astronomique en direct et PullToRefreshBox débloqué",
                "🟢 [ERGONOMIE] Géolocalisation Android 13+ & Radar Dédupliqué : Géocodage asynchrone moderne, requêtes radar dédupliquées et barre d'onglets villes ancrée hors du pager"
            ),
            changesEn = listOf(
                "🔴 [CRITICAL] Definitive ANR Elimination: Removed DerivedSnapshotState recursion in LazyColumn on city switch, moved MotionPolicy IPC off main thread, and stabilized AutoResizedText",
                "⚡ [ARCHITECTURE] Android 2026 Stack Upgrade (SDK 36): Migrated to Compose BOM 2026.06, Lifecycle 2.10, Room 2.8.5, WorkManager 2.11, Glance 1.2, OkHttp 5.3, Retrofit 3.0, and KSP 2.3.14",
                "🔵 [PRECISION] 100% Calculation Reliability: Harmonized weather, pollen, air quality, soil, astronomy, live astronomical day/night switch, and fixed PullToRefreshBox",
                "🟢 [UX] Android 13+ Geolocation & Deduplicated Radar: Modern async geocoding, deduplicated radar requests, and city tab bar anchored outside the pager"
            )
        ),
        VersionRelease(
            version = "3.2.0",
            buildNumber = 25,
            releaseDate = "6 Décembre 2026",
            releaseDateEn = "December 6, 2026",
            title = "Refonte UX, Radar Pluie Plein Écran, Planificateur 24h, Atmosphère 3D & Partage Studio",
            titleEn = "UX Redesign, Fullscreen Rain Radar, 24h Planner, 3D Atmosphere & Studio Share",
            isMajor = true,
            changes = listOf(
                "🟠 [MAJEUR] Radar Pluie Plein Écran & Pluie dans l'Heure : Superposition RainViewer + ArcGIS avec glisser illimité, zoom pincé jusqu'au niveau 11, vitesse 1×/2× et prévision 15 min dans l'heure",
                "🟠 [MAJEUR] Planificateur 24h, Comparateur 3 Modèles & Partage Studio : Meilleurs créneaux Course/Vélo/Linge/Jardin/Photo, garde-robe intelligente, consensus AROME/Multi-Sources/ECMWF et carte PNG partagée enrichie",
                "🟣 [IMMERSION] Atmosphère 3D (11 Scénarios) & Animations 120 Hz : Ciels dynamiques inspirés HyperOS, compteur odomètre, reflets verre, étoiles filantes et boussole plus court chemin",
                "🟢 [ERGONOMIE] Réglages 3 Onglets & Tableau de Bord Modulable : Cartes activables individuellement, températures en direct dans les onglets villes, widget Glance responsive (2×2 / 4×2 / 4×3) sur ville choisie",
                "🔵 [CONFIDENTIALITÉ] 100 % Sans Publicité & Namespace Propre : Suppression complète de tout SDK/code publicitaire, migration du package fr.meteomeru.app et mise en conformité RGPD"
            ),
            changesEn = listOf(
                "🟠 [MAJOR] Fullscreen Rain Radar & Next-Hour Rain: RainViewer + ArcGIS overlay with unlimited pan, pinch-zoom up to level 11, 1×/2× speed, and 15-min next-hour nowcast",
                "🟠 [MAJOR] 24h Planner, 3-Model Comparator & Studio Share: Best windows for Running/Cycling/Laundry/Garden/Photo, smart outfit advisor, AROME/Best Match/ECMWF consensus, and enriched PNG share card",
                "🟣 [IMMERSION] 3D Atmosphere (11 Scenarios) & 120 Hz Animations: Dynamic skies, odometer temperature counter, glass reflections, shooting stars, and shortest-path wind compass",
                "🟢 [UX] 3-Tab Settings & Modular Dashboard: Toggleable cards, live temperatures in city tabs, and responsive Glance widget (2×2 / 4×2 / 4×3) for your chosen city",
                "🔵 [PRIVACY] 100% Ad-Free & Clean Namespace: Removed all ad SDKs/code, migrated package to fr.meteomeru.app, and aligned with GDPR privacy standards"
            )
        ),
        VersionRelease(
            version = "3.1.0",
            buildNumber = 24,
            releaseDate = "25 Octobre 2026",
            releaseDateEn = "October 25, 2026",
            title = "Audit Hiérarchie Compose, Modifier.drawWithCache, derivedStateOf & SurfaceSyncGroup <16ms",
            titleEn = "Compose Hierarchy Audit, drawWithCache, derivedStateOf & <16ms SurfaceSyncGroup",
            isMajor = true,
            changes = listOf(
                "🔴 [CORRECTIF] Résolution du Timeout SurfaceSyncGroup (MainActivityAliasDefault) : Engagement immédiat de la 1re frame Compose (setContent) et report post-frame des gestionnaires (Préférences, Connectivité, Icône dynamique)",
                "⚡ [COMPOSE] Implémentation de Modifier.drawWithCache : Mise en cache des Path de Bézier, Brush, Stroke et géométries sur les courbes 24h, les barres thermiques 7 jours, les cartes horaires, la boussole éolienne, la trajectoire solaire/lunaire, la frise de nuit noire et les jauges UV/pluie/humidité",
                "⚡ [ÉTATS DÉRIVÉS] Optimisation par derivedStateOf sur les Listes de Prévisions : Isolation des tranches horaires 24h, des bornes min/max sur 7 jours, des cumuls/tendances barométriques et des offsets de bannières pour éliminer les recompositions inutiles au défilement",
                "⚡ [DÉMARRAGE] Initialisation Lazy de Retrofit & Moshi + Déport IO de Room SQLite : Suppression de la réflexion et des accès disque sur le thread principal lors de la frame 0",
                "🔵 [COMPOSITEUR] Clés Stables & Pré-chargement Progressif du HorizontalPager : Stabilisation key() des lignes 7 jours et rendu exclusif de la ville active sur la frame 0"
            ),
            changesEn = listOf(
                "🔴 [FIX] SurfaceSyncGroup Timeout Fix: Immediate first Compose frame commit with post-frame deferral of preferences, connectivity, and dynamic icon managers",
                "⚡ [COMPOSE] Modifier.drawWithCache Rollout: Cached Bézier Paths, Brushes, Strokes, and geometries across 24h curves, 7-day bars, hourly cards, compass, solar/lunar arcs, dark-sky strip, and UV/rain gauges",
                "⚡ [DERIVED STATE] derivedStateOf Forecast Optimizations: Isolated 24h slices, 7-day min/max bounds, pressure trends, and banner offsets to eliminate scroll recompositions",
                "⚡ [STARTUP] Lazy Retrofit/Moshi & Off-Main Room IO: Removed reflection and disk I/O from the main thread on Frame 0",
                "🔵 [COMPOSITOR] Stable Keys & Progressive HorizontalPager Preload: Stabilized 7-day row keys and Frame 0 rendering focused on the active city"
            )
        ),
        VersionRelease(
            version = "3.0.0",
            buildNumber = 23,
            releaseDate = "25 Octobre 2026",
            releaseDateEn = "October 25, 2026",
            title = "Moteur Ultra-Fluide 120 FPS, Zéro Allocation GC & En-tête Fixe Invariable",
            titleEn = "Ultra-Smooth 120 FPS Engine, Zero GC Allocations & Stable Fixed Header",
            isMajor = true,
            changes = listOf(
                "⚡ [PERFORMANCE] Architecture d'En-tête Fixe 120 FPS : Séparation de la barre des villes dans le flux naturel de la liste pour éliminer tout saut géométrique (reflow) au défilement",
                "⚡ [PERFORMANCE] Verrouillage ScrollSpy & Saut Hybride : Désactivation du recalcul d'onglet pendant le défilement programmé au clic et saut instantané à 250 px de la cible suivi d'un glissement doux",
                "⚡ [PERFORMANCE] Pause Intelligente de l'Atmosphère 3D : Mise en veille automatique des particules de pluie/neige pendant le geste de scroll et relance fluide 150 ms après l'arrêt du doigt",
                "🔵 [GPU & MÉMOIRE] Zéro Allocation GC dans les Canvas : Pré-allocation des Path, Brush et tableaux primitifs (FloatArray) sur l'atmosphère 3D, les icônes météo, la boussole, la Lune 3D et les courbes 24h",
                "🔵 [GPU & MÉMOIRE] Allègement des Surfaces : Remplacement des flous temps réel coûteux sur les cartes par des surfaces opaques haute densité imitant la teinte exacte du verre dépoli",
                "🟢 [ARCHITECTURE] Annotations @Immutable & Multi-Threading : Activation du Strong Skipping Compose sur tous les modèles météo et déport des analyses lourdes sur Dispatchers.Default"
            ),
            changesEn = listOf(
                "⚡ [PERFORMANCE] 120 FPS Fixed-Header Architecture: Decoupled the city tab bar from the list flow to prevent scroll reflows",
                "⚡ [PERFORMANCE] ScrollSpy Lock & Hybrid Jump: Disabled tab recalculation during programmatic tap scrolling with smooth glide near targets",
                "⚡ [PERFORMANCE] Smart 3D Atmosphere Pacing: Automatic particle throttling during gestures with smooth resume",
                "🔵 [GPU & MEMORY] Zero-GC Canvas Rendering: Pre-allocated Paths, Brushes, and primitive FloatArrays across 3D atmosphere, weather icons, compass, 3D Moon, and 24h curves",
                "🔵 [GPU & MEMORY] Lighter Card Surfaces: Replaced costly real-time blur passes with high-density frosted-glass surface styling",
                "🟢 [ARCHITECTURE] @Immutable Models & Off-Main Threading: Enabled Compose strong skipping across weather models and moved heavy analytics to Dispatchers.Default"
            )
        ),
        VersionRelease(
            version = "2.9.0",
            buildNumber = 22,
            releaseDate = "24 Octobre 2026",
            releaseDateEn = "October 24, 2026",
            title = "Astrophysique Avancée, Météo Spatiale NOAA, ISS, Bortle & Archives Climatiques ERA5",
            titleEn = "Advanced Astrophysics, NOAA Space Weather, ISS, Bortle & ERA5 Climate Archive",
            isMajor = true,
            changes = listOf(
                "🟣 [ASTRO] Frise de « Vraie Nuit Noire » : Barre chronologique (crépuscule, clarté lunaire, nuit noire astronomique avec Soleil < -18° et Lune couchée) pour l'astrophotographie",
                "🟣 [ASTRO] Lune Procédurale 3D & Cycle Synodique : Terminateur géométrique convexe/concave exact selon l'illumination, âge de la Lune (29,53 j) et distance Terre-Lune (périgée/apogée)",
                "🟣 [ASTRO] Échelle Officielle de Bortle (Classes 1 à 9) : Évaluation automatique de la pollution lumineuse et de la brillance du ciel (SQM en mag/arcsec²) selon la commune",
                "🔵 [ESPACE] Météo Spatiale NOAA SWPC, ISS & Étoiles Filantes : Indice géomagnétique planétaire Kp en direct, vitesse du vent solaire (km/s), alerte d'aurores boréales (Kp >= 5), prochain passage visible de l'ISS et calendrier IAU des essaims météoritiques",
                "🟠 [CLIMAT] Archives Climatiques ERA5 (1991–2020) : Comparaison de la température du jour avec la normale de saison sur 30 ans, records historiques datés de chaleur/froid et bilan pluviométrique sur 30 jours"
            ),
            changesEn = listOf(
                "🟣 [ASTRO] True Dark-Sky Timeline: Chronological strip showing twilight, moonlight, and astronomical darkness (Sun < -18° with Moon down) for astrophotography",
                "🟣 [ASTRO] Procedural 3D Moon & Synodic Cycle: Exact convex/concave terminator geometry from illumination, lunar age (29.53 d), and Earth-Moon distance",
                "🟣 [ASTRO] Official Bortle Scale (Classes 1–9): Automatic light-pollution rating and zenith sky brightness (SQM in mag/arcsec²) per city",
                "🔵 [SPACE] NOAA SWPC Space Weather & Meteor Showers: Live planetary Kp index, solar wind speed (km/s), aurora alerts, and IAU meteor shower calendar",
                "🟠 [CLIMATE] ERA5 Climate Archive (1991–2020): Comparison against 30-year seasonal normals, dated temperature extremes, and 30-day rainfall balance"
            )
        ),
        VersionRelease(
            version = "2.8.0",
            buildNumber = 21,
            releaseDate = "22 Octobre 2026",
            releaseDateEn = "October 22, 2026",
            title = "Module Maison & Aération VMC, Fenêtres de Toit & État des Sentiers Forestiers",
            titleEn = "Home Ventilation Advisor, Skylight Alerts & Forest Trail Conditions",
            isMajor = true,
            changes = listOf(
                "🟢 [MAISON] Conseiller d'Aération par Humidité Absolue (g/m³) : Calcul physique de la vapeur d'eau extérieure et projection de l'humidité relative intérieure à 19°C pour optimiser l'ouverture des fenêtres",
                "🟠 [HABITAT] Alerte Fenêtres de Toit (Velux) & Acoustique Nocturne : Croisement pluie instantanée et rafales pour prévenir les infiltrations et évaluer le bruit d'impact sur les vitrages",
                "🔵 [THERMIQUE] Indice de Déperdition Thermique Éolienne : Estimation du refroidissement accéléré des combles et murs par infiltration d'air sous vent fort et pluie froide",
                "🟢 [NATURE] État Réel des Sentiers & Sous-Bois : Lecture de l'humidité volumétrique et température du sol (0–7 cm) pour qualifier les chemins (Sol sec & porteur, Terre souple, Sols saturés/boueux, Croûte gelée)",
                "🟢 [NATURE] Créneau « Accalmie & Pétrichor » & Risque en Forêt : Détection de la fenêtre post-pluie sans vent (< 15 km/h) et maintien d'une alerte de chute de branches pendant 12h après fortes rafales"
            ),
            changesEn = listOf(
                "🟢 [HOME] Absolute-Humidity Ventilation Advisor (g/m³): Computes outdoor vapor density and projected indoor humidity at 19°C for optimal window airing",
                "🟠 [HOME] Skylight Rain Alert & Night Acoustics: Combines instant rain and gusts to warn of leaks and rain noise on roof windows",
                "🔵 [THERMAL] Wind-Driven Heat-Loss Index: Estimates accelerated wall/attic cooling under strong wind and cold rain",
                "🟢 [NATURE] Forest Trail Conditions: Uses volumetric soil moisture and 0–7 cm soil temperature to classify trail firmness (Dry, Soft, Muddy, Frozen)",
                "🟢 [NATURE] Post-Rain Calm Window & Woodland Risk: Detects calm dry windows (< 15 km/h) and retains branch-fall warnings for 12h after strong gusts"
            )
        ),
        VersionRelease(
            version = "2.7.0",
            buildNumber = 20,
            releaseDate = "21 Octobre 2026",
            releaseDateEn = "October 21, 2026",
            title = "Barre de Rubriques, Mobilité Vélo/Route, Boussole Éolienne 3D & Baromètre",
            titleEn = "Section Bar, Cycling/Road Mobility, 3D Wind Compass & Barometer",
            isMajor = false,
            changes = listOf(
                "🟠 [NAVIGATION] Barre de Rubriques Rapides : Accès direct par pilules compactes (Synthèse, Graphiques, Mobilité, Astro, Air) tenant à 100 % sur la largeur de l'écran sans troncature",
                "🔵 [MOBILITÉ] Carte Trajets Vélo & Adhérence Routière : Diagnostic en temps réel de l'état de la chaussée (sèche, humide, feuilles mortes glissantes, verglas), vent de face et équipement recommandé",
                "🔵 [VENT & PRESSION] Boussole 3D & Jauge Barométrique : Flèches directionnelles par heure, boussole vectorielle animée et tendance barométrique sur 3h (hPa/3h) avec seuil normal à 1013 hPa",
                "🟢 [ERGONOMIE] Ajustement Typographique Anti-Troncature : Optimisation des badges sur les demi-tuiles (Pluie continue, Dépression, Chaussée glissante) et repli nocturne automatique de la carte UV"
            ),
            changesEn = listOf(
                "🟠 [NAVIGATION] Quick Section Pills: Compact navigation bar (Summary, Charts, Mobility, Astro, Air) fitting screen width without clipping",
                "🔵 [MOBILITY] Cycling & Road Grip Card: Live road-surface assessment (dry, wet, slippery leaves, black ice), headwind, and recommended gear",
                "🔵 [WIND & PRESSURE] 3D Compass & Barometer Gauge: Hourly direction arrows, animated vector compass, and 3h pressure trend (hPa/3h) around 1013 hPa",
                "🟢 [UX] Anti-Truncation Typography: Refined compact tile badges and automatic nighttime hiding of the UV card"
            )
        ),
        VersionRelease(
            version = "2.6.0",
            buildNumber = 19,
            releaseDate = "19 Octobre 2026",
            releaseDateEn = "October 19, 2026",
            title = "Vigilance Officielle Météo-France, Tempêtes Nommées & Santé Pollinique CAMS",
            titleEn = "Official Météo-France Warnings, Named Storms & CAMS Pollen Health",
            isMajor = true,
            changes = listOf(
                "🔴 [VIGILANCE] Flux Officiel Météo-France par Département : Isolation stricte des alertes départementales (ex. Oise 60 vs Val-d'Oise 95) et horaires de validité précis",
                "🟠 [TEMPÊTES] Détection des Tempêtes Nommées & Tornades : Extraction automatique des noms officiels Eumetnet (Austen, Boelo, etc.) et phénomènes tourbillonnaires depuis les bulletins CAP",
                "🟢 [CORRECTIF] Mémoire d'État du Bandeau d'Alerte : Sauvegarde de la fermeture manuelle (rememberSaveable) pour empêcher la réouverture intempestive lors du défilement vertical",
                "🟣 [SANTÉ] Module Allergies & Pollens Copernicus CAMS : Suivi en direct de 6 taxons (Graminées, Bouleau, Ambroisie, Olivier, Aulne, Armoise), indice RAEP (0 à 5) et analyse des symptômes oculaires et respiratoires"
            ),
            changesEn = listOf(
                "🔴 [WARNING] Official Météo-France Departmental Feed: Strict per-department alert isolation (e.g., Oise 60 vs Val-d'Oise 95) with exact validity windows",
                "🟠 [STORMS] Named Storm & Tornado Detection: Automatic extraction of official storm names and tornado warnings from CAP bulletins",
                "🟢 [FIX] Alert Banner Dismiss State: Saved manual dismissal via rememberSaveable to prevent reopening while scrolling",
                "🟣 [HEALTH] Copernicus CAMS Pollen Module: Live tracking for 6 pollen taxa (Grass, Birch, Ragweed, Olive, Alder, Mugwort) with 0–5 risk index"
            )
        ),
        VersionRelease(
            version = "2.5.0",
            buildNumber = 18,
            releaseDate = "18 Octobre 2026",
            releaseDateEn = "October 18, 2026",
            title = "Système Multi-Villes, Favoris, Recherche Mondiale & Villes Secrètes Easter Eggs",
            titleEn = "Multi-City System, Favorites, Global Search & Secret Easter-Egg Cities",
            isMajor = true,
            changes = listOf(
                "🟠 [MULTI-VILLES] Carrousel de Villes & Swipe Horizontal : Navigation fluide entre la position GPS en direct, Méru, Paris, Saint-Gratien et vos villes favorites",
                "🔵 [RECHERCHE] Moteur Hybride France & Monde : Recherche instantanée par nom de commune, code postal, abréviation (St/Ste) et géocodage mondial Open-Meteo",
                "🟣 [EASTER EGGS] 17 Destinations Secrètes & Climats Légendaires : Atlantide, Poudlard, Mordor, Tatooine, Hoth, Asgard, Wakanda, Fondcombe, Gotham City, Hawkins, Vice City, Hyrule, Bikinitown, Pôle Nord, Île de Pâques, Zone 51 et Méru 3000",
                "🟢 [SECRET] Laboratoire Développeur Caché : Accès secret en touchant 5 fois le titre de l'historique des versions dans les Paramètres pour explorer toutes les destinations spéciales"
            ),
            changesEn = listOf(
                "🟠 [MULTI-CITY] City Carousel & Horizontal Swipe: Smooth swiping between live GPS location and your favorite cities",
                "🔵 [SEARCH] Hybrid France & World Search: Instant lookup by city name, postal code, abbreviations, and global Open-Meteo geocoding",
                "🟣 [EASTER EGGS] Secret Destinations & Legendary Climates: Explore hidden cities including Atlantis, Hogwarts, Santa's Village, and Méru Year 3000",
                "🟢 [SECRET] Hidden Developer Lab: Tap the changelog header 5 times in Settings to unlock special destinations"
            )
        ),
        VersionRelease(
            version = "2.4.1",
            buildNumber = 17,
            releaseDate = "17 Octobre 2026",
            releaseDateEn = "October 17, 2026",
            title = "Optimisation Moteur, Stabilité Hors-Ligne, AROME HD & Refonte des Paramètres",
            titleEn = "Engine Optimization, Offline Stability, AROME HD & Settings Redesign",
            isMajor = true,
            changes = listOf(
                "🔴 [CRITIQUE] Fiabilité Réseau & Déduplication : Élimination des faux statuts hors-ligne (débounce 1,5s), suppression des requêtes triplées au démarrage et avancement automatique du cache SQLite à l'heure courante (Europe/Paris)",
                "🔴 [CRITIQUE] Changement d'icône 100% Seamless & Géolocalisation IO : Éradication du crash Android (AMS), activation DONT_KILL_APP et déport du Geocoder GPS sur thread IO (zéro blocage UI)",
                "🟠 [MAJEUR] Paramètres & Rubriques Réorganisés : Restructuration en sections aérées (Station & Modèle, Affichage & Effets, Publicité réactive en direct, Versions, Confidentialité) et nettoyage réel du cache SQLite",
                "🟠 [MAJEUR] Refonte du radar de précipitations : Retrait temporaire de l'ancien module expérimental (remplacé depuis par le radar RainViewer + ArcGIS)",
                "🔵 [PRÉCISION] Moteur Météo & Magnus-Tetens : Alignement horodaté des probabilités de pluie AROME HD, formule physique de Magnus-Tetens pour le point de rosée et cohérence thermique (tempMax >= actuel >= tempMin)",
                "🔵 [PRÉCISION] Observation céleste & Courbes 24h : Calcul de la plus longue séquence nocturne continue (21h00 - 05h30) sans fusionner deux nuits, et alignement pixel-perfect du curseur 24h",
                "🟢 [ERGONOMIE] Historique des versions compact : Liste raccourcie et classée par importance avec boutons 'Voir plus' interactifs"
            ),
            changesEn = listOf(
                "🔴 [CRITICAL] Network Reliability & Deduplication: Removed false offline states (1.5s debounce), eliminated duplicate startup requests, and synced SQLite cache time",
                "🔴 [CRITICAL] Seamless Icon Switching & IO Geocoder: Fixed Android AMS crash with DONT_KILL_APP and moved GPS Geocoder to IO thread",
                "🟠 [MAJOR] Reorganized Settings: Cleaner sections (Station & Model, Display & Effects, Changelog, Privacy) with real SQLite cache clearing",
                "🟠 [MAJOR] Rain Radar Overhaul: Retired the legacy experimental module (later replaced by RainViewer + ArcGIS)",
                "🔵 [PRECISION] Weather Engine & Magnus-Tetens: Timestamp-aligned AROME HD rain probabilities, dew-point physics, and min/max thermal consistency",
                "🔵 [PRECISION] Stargazing & 24h Curves: Computed the longest continuous nighttime window (21:00–05:30) and pixel-aligned 24h scrub cursor",
                "🟢 [UX] Compact Changelog: Shortened expandable release history with interactive 'Show more' buttons"
            )
        ),
        VersionRelease(
            version = "2.4.0",
            buildNumber = 16,
            releaseDate = "14 Octobre 2026",
            releaseDateEn = "October 14, 2026",
            title = "Fiabilité Hors-Ligne, Icône Seamless, AROME HD & Éphéméride Nocturne",
            titleEn = "Offline Reliability, Seamless Icon, AROME HD & Night Ephemeris",
            isMajor = true,
            changes = listOf(
                "🔴 [CRITIQUE] Fiabilisation hors-ligne intégrale : Élimination des faux statuts hors-ligne lors des transitions Wi-Fi/4G (débounce 1,5s), validation en direct via markOnline et suppression du bandeau cache intempestif au démarrage",
                "🔴 [CRITIQUE] Changement d'icône 100% Seamless : Élimination définitive du crash Android (AMS), activation sécurisée DONT_KILL_APP sans interruption de l'application et ancrage sur la ville principale",
                "🟠 [MAJEUR] Refonte du radar de précipitations : Retrait temporaire de l'ancien module (remplacé depuis par le radar RainViewer + ArcGIS)",
                "🔵 [PRÉCISION] Authenticité & cohérence AROME HD : Alignement parfait des températures entre carte Hero, carrousel horaire (Actuel), courbes 24h et extrêmes journaliers (tempMax >= actuel >= tempMin)",
                "🟢 [CORRECTION] Fenêtre d'observation céleste : Restriction stricte à la nuit noire astronomique (21h00 - 05h30) et élimination définitive de l'horaire erroné en pleine journée"
            ),
            changesEn = listOf(
                "🔴 [CRITICAL] Complete Offline Reliability: Eliminated false offline banners on Wi-Fi/4G transitions (1.5s debounce) with live markOnline validation",
                "🔴 [CRITICAL] Seamless Icon Switching: Fixed Android AMS crash using safe DONT_KILL_APP updates",
                "🟠 [MAJOR] Rain Radar Overhaul: Temporarily removed the legacy radar (subsequently replaced by RainViewer + ArcGIS)",
                "🔵 [PRECISION] AROME HD Thermal Consistency: Aligned current temperatures across Hero card, hourly row, 24h curves, and daily extremes",
                "🟢 [FIX] Stargazing Window: Restricted observation windows strictly to nighttime hours (21:00–05:30)"
            )
        ),
        VersionRelease(
            version = "2.3.1",
            buildNumber = 15,
            releaseDate = "12 Octobre 2026",
            releaseDateEn = "October 12, 2026",
            title = "Optimisations UI & UX, Marges Graphiques et Publicité Dark Mode",
            titleEn = "UI & UX Optimizations, Chart Margins & Dark Mode Polish",
            isMajor = false,
            changes = listOf(
                "Pills de l'aperçu du moment : Défilement horizontal (marquee) garanti sans coupure et textes concis",
                "Sélecteur de modèles : Simplification avec AROME HD, Multi-Sources et ECMWF sans libellés tronqués",
                "Badge éphéméride : Élargissement et simplification pour éviter la césure de mot en haut à droite",
                "Tag Icône live : Contraste rehaussé en blanc pur sur fond sombre avec point vert d'activité sous le titre",
                "Courbes 24h : Marge de respiration au-dessus et en dessous pour éviter que les tracés ne frôlent les libellés d'axes",
                "Synchronisation du risque de pluie : Données harmonisées entre l'aperçu, la courbe 24h et les indicateurs d'atmosphère",
                "Publicité Native Dark Mode (#1e293b) & Option de suppression des publicités (In-App Ad-Free) dans les paramètres"
            ),
            changesEn = listOf(
                "Summary pills: Smooth unclipped horizontal marquee with concise labels",
                "Model selector: Streamlined AROME HD, Best Match, and ECMWF labels without truncation",
                "Ephemeris badge: Wider layout to prevent awkward word wrapping",
                "Live icon tag: Improved white-on-dark contrast with active status dot",
                "24h curves: Added top/bottom breathing room away from axis labels",
                "Rain-risk sync: Harmonized probabilities across summary, 24h curve, and atmosphere indicators",
                "Dark Mode polish (#1e293b) and ad-free settings option (later superseded by 100% ad-free release)"
            )
        ),
        VersionRelease(
            version = "2.3.0",
            buildNumber = 14,
            releaseDate = "11 Octobre 2026",
            releaseDateEn = "October 11, 2026",
            title = "Icône d'Application Premium & Dynamique selon la Météo",
            titleEn = "Premium Dynamic Weather-Adaptive App Icon",
            isMajor = true,
            changes = listOf(
                "Refonte complète de l'icône de l'application en qualité ultra haute définition 3D skeuomorphique et verre dépoli",
                "Changement d'icône dynamique en temps réel selon la météo actuelle à Méru (Soleil, Nuageux, Pluie, Orage, Neige)",
                "Icônes adaptatives vectorielles et déclinaisons matricielles haute résolution conformes aux standards Material You",
                "Indicateur d'icône live dans la barre supérieure et panneau de contrôle dédié dans les paramètres"
            ),
            changesEn = listOf(
                "Redesigned app icon in high-definition 3D frosted-glass style",
                "Real-time dynamic app icon synced with live weather (Sun, Cloudy, Rain, Storm, Snow)",
                "Adaptive vector and high-density mipmap icons compliant with Material You",
                "Live icon indicator in the top bar and dedicated controls in Settings"
            )
        ),
        VersionRelease(
            version = "2.2.4",
            buildNumber = 13,
            releaseDate = "11 Octobre 2026",
            releaseDateEn = "October 11, 2026",
            title = "Contraste Renforcé du Bandeau d'Alerte & Vigilance",
            titleEn = "Enhanced Contrast for Alert & Warning Banner",
            isMajor = false,
            changes = listOf(
                "Contraste rehaussé pour le bandeau d'alerte et vigilance météo situé sous l'aperçu du moment",
                "Fond en verre dépoli sombre haute densité (80% d'opacité) avec bordure subtilement teintée selon le niveau de vigilance",
                "Badge d'identification de la vigilance contrasté et typographie blanche pure pour une lisibilité parfaite sur fond gris nuageux",
                "Détails des alertes et consignes de sécurité stylisés avec haute clarté visuelle"
            ),
            changesEn = listOf(
                "Stronger contrast on the weather warning banner below the Hero card",
                "High-density frosted dark surface (80% opacity) with alert-level tinted border",
                "High-contrast warning badge and crisp typography for overcast backgrounds",
                "Styled alert details and safety recommendations for clear readability"
            )
        ),
        VersionRelease(
            version = "2.2.3",
            buildNumber = 12,
            releaseDate = "11 Octobre 2026",
            releaseDateEn = "October 11, 2026",
            title = "Contraste Élevé & Lisibilité Optimale sur Fond Gris",
            titleEn = "High Contrast & Optimal Readability on Overcast Skies",
            isMajor = false,
            changes = listOf(
                "Augmentation du contraste du message et du badge 'Aperçu du moment' pour une visibilité parfaite sur fond gris nuageux",
                "Fond de carte en verre dépoli haute densité (80% d'opacité) et typographie blanche nette avec badge cyan",
                "Ajustement du dégradé gris ardoise atmosphérique pour garantir un contraste irréprochable et un confort de lecture maximal",
                "Renforcement de l'opacité des surfaces glassmorphism sur l'ensemble de l'application"
            ),
            changesEn = listOf(
                "Improved contrast on the summary message and badge over cloudy gray backgrounds",
                "High-density frosted card background (80% opacity) with crisp typography",
                "Tuned atmospheric slate gradient for comfortable reading",
                "Increased opacity on glassmorphic surfaces throughout the app"
            )
        ),
        VersionRelease(
            version = "2.2.2",
            buildNumber = 11,
            releaseDate = "11 Octobre 2026",
            releaseDateEn = "October 11, 2026",
            title = "Dégradé Atmosphérique Unique par Condition Météo",
            titleEn = "Dedicated Atmospheric Gradient per Weather Condition",
            isMajor = false,
            changes = listOf(
                "Dégradé vertical de couleur harmonieux représentant fidèlement le ciel selon le temps actuel",
                "Bleu ciel authentique et lumineux pour ciel dégagé (bleu azur au zénith vers ciel pur)",
                "Camaïeux ardoise et bleus profonds pour temps couvert, pluie et orage, sans aucune teinte orange parasite",
                "Rendu réaliste et immersif sublime sans couleur criarde"
            ),
            changesEn = listOf(
                "Harmonious vertical sky gradient matching current weather conditions",
                "Authentic bright azure-to-horizon sky blue for clear weather",
                "Deep slate and blue tones for overcast, rain, and storm without unwanted orange casts",
                "Balanced, immersive visual rendering"
            )
        ),
        VersionRelease(
            version = "2.2.1",
            buildNumber = 10,
            releaseDate = "11 Octobre 2026",
            releaseDateEn = "October 11, 2026",
            title = "Couleur Unique par Condition Météo en Arrière-plan",
            titleEn = "Clean Unified Sky Color per Weather Condition",
            isMajor = false,
            changes = listOf(
                "Arrière-plan monochrome épuré avec exactement une seule couleur harmonieuse par condition météo",
                "Suppression intégrale des teintes orangées parasites au crépuscule et à l'aube",
                "Nuages blancs lumineux et rayons solaires dorés cristallins sans halo orange",
                "Cohérence visuelle totale et lisibilité optimale des données météo"
            ),
            changesEn = listOf(
                "Clean atmospheric background using one cohesive palette per condition",
                "Removed unwanted orange tinting at dawn and dusk",
                "Bright white clouds and clean golden sunbeams",
                "Consistent visual hierarchy and readability across cards"
            )
        ),
        VersionRelease(
            version = "2.2.0",
            buildNumber = 9,
            releaseDate = "11 Octobre 2026",
            releaseDateEn = "October 11, 2026",
            title = "Atmosphère Ultra-Réaliste & Nuages Volumétriques",
            titleEn = "Ultra-Realistic Atmosphere & Volumetric Clouds",
            isMajor = false,
            changes = listOf(
                "Suppression complète des boules / orbes géométriques en arrière-plan",
                "Manteau nuageux volumétrique ultra-réaliste avec vagues harmoniques et liseré argenté (silver lining)",
                "Rayons crépusculaires solaires (God Rays) cinématiques avec flare anamorphique et diffusion Rayleigh",
                "Simulation d'averses et d'orages cinématiques avec rideaux de pluie (virga), buée sur l'objectif et éclairs ramifiés",
                "Ciel nocturne avec étoiles scintillantes de précision et traînées d'étoiles filantes",
                "Animation 100% continue et fluide cadencée au VSYNC sans aucune rupture de boucle"
            ),
            changesEn = listOf(
                "Removed geometric background orbs completely",
                "Volumetric layered clouds with harmonic waves and silver lining",
                "Cinematic solar god rays with lens flare and Rayleigh scattering",
                "Realistic rain and storm scenes with rain curtains, glass mist, and branched lightning",
                "Night sky with twinkling stars and shooting-star trails",
                "Continuous VSync-paced animation loop"
            )
        ),
        VersionRelease(
            version = "2.1.0",
            buildNumber = 8,
            releaseDate = "08 Octobre 2026",
            releaseDateEn = "October 8, 2026",
            title = "Icônes Claymorphism 3D & Briefing Météo Intelligent",
            titleEn = "3D Claymorphism Icons & Smart Weather Briefing",
            isMajor = false,
            changes = listOf(
                "Remodélisation complète des icônes météo 3D Claymorphic conforme à la charte graphique de référence",
                "Nouveau briefing conversationnel intelligent en haut d'écran intégré au décor",
                "Courbe 24h avec repères visuels nets pour différencier température, humidité et pluie",
                "Défilement horizontal fluide des modes de courbes sans texte tronqué"
            ),
            changesEn = listOf(
                "Redesigned 3D claymorphic weather icons",
                "New conversational smart daily briefing at the top of the screen",
                "24h curves with clear visual markers for temperature, humidity, and rain",
                "Smooth horizontal scrolling of curve mode pills without truncation"
            )
        ),
        VersionRelease(
            version = "2.0.0",
            buildNumber = 7,
            releaseDate = "07 Octobre 2026",
            releaseDateEn = "October 7, 2026",
            title = "Refonte Graphique Photoréaliste & Atmosphère Plein Écran",
            titleEn = "Photorealistic UI Redesign & Fullscreen Atmosphere",
            isMajor = true,
            changes = listOf(
                "Arrière-plan atmosphérique plein écran vivant et photoréaliste fidèle aux vidéos de démonstration météo de référence",
                "Simulation ultra-réaliste de pluie : traînées 3D multicouches orientées selon le vent de Méru, condensation et ruissellement de gouttes sur la vitre",
                "Orages immersifs avec flashs atmosphériques et éclairs électriques ramifiés procéduraux",
                "Ciel ensoleillé photoréaliste : disque solaire, rayons crépusculaires oscillants et poussières dorées en suspension",
                "Design Liquid Glassmorphism (verre dépoli translucide) pour toutes les cartes et indicateurs du tableau de bord",
                "Ciel nocturne avec constellation d'étoiles scintillantes et halo lunaire",
                "Optimisation GPU matérielle à 120 FPS constants avec zéro allocation mémoire par trame"
            ),
            changesEn = listOf(
                "Live fullscreen atmospheric background inspired by modern weather apps",
                "Realistic multi-layer rain simulation driven by local wind with glass condensation and trickling droplets",
                "Immersive thunderstorms with atmospheric flashes and procedural lightning",
                "Photorealistic sunny sky with solar disc, crepuscular rays, and golden dust motes",
                "Liquid glassmorphism styling across dashboard cards and indicators",
                "Night sky with twinkling starfield and lunar halo",
                "Hardware-accelerated 120 FPS rendering with zero per-frame allocations"
            )
        ),
        VersionRelease(
            version = "1.5.0",
            buildNumber = 6,
            releaseDate = "07 Octobre 2026",
            releaseDateEn = "October 7, 2026",
            title = "Moteur visuel 2.5D/3D & Atmosphère vivante",
            titleEn = "2.5D/3D Visual Engine & Live Atmosphere",
            isMajor = false,
            changes = listOf(
                "Moteur 2.5D/3D temps réel avec perspective dynamique réactive au toucher",
                "Effets météo immersifs selon conditions : pluie avec traînées inclinées selon le vent de Méru",
                "Gouttes d'eau sur vitre avec réfraction et reflets spéculaires",
                "Éclairs atmosphériques pour temps orageux et rayons solaires dorés pour ciel dégagé",
                "Optimisation extrême 120 FPS : zéro allocation mémoire dans les boucles de rendu (zéro saccade)",
                "Interrupteur d'activation / désactivation dans les Paramètres"
            ),
            changesEn = listOf(
                "Real-time 2.5D/3D engine with dynamic perspective",
                "Immersive weather effects including wind-angled rain streaks",
                "Water droplets on glass with specular highlights",
                "Atmospheric lightning for storms and golden sunbeams for clear skies",
                "120 FPS zero-allocation render loops",
                "Enable/disable toggle in Settings"
            )
        ),
        VersionRelease(
            version = "1.4.0",
            buildNumber = 5,
            releaseDate = "07 Octobre 2026",
            releaseDateEn = "October 7, 2026",
            title = "Indice UV en temps réel & Recommandations",
            titleEn = "Live UV Index & Sun Protection Advice",
            isMajor = false,
            changes = listOf(
                "Ajout de la nouvelle carte Indice UV en temps réel pour Méru",
                "Échelle colorimétrique OMS (Faible, Modéré, Élevé, Très élevé, Extrême)",
                "Conseils de protection solaire personnalisés et prévision du pic UV"
            ),
            changesEn = listOf(
                "Added live UV Index card",
                "WHO color scale (Low, Moderate, High, Very high, Extreme)",
                "Personalized sun protection guidance and UV peak forecast"
            )
        ),
        VersionRelease(
            version = "1.3.0",
            buildNumber = 4,
            releaseDate = "07 Octobre 2026",
            releaseDateEn = "October 7, 2026",
            title = "Système de versioning & Panneau Paramètres",
            titleEn = "Versioning System & Settings Panel",
            isMajor = false,
            changes = listOf(
                "Mise en place d'un système de versioning dynamique incrémental lié à BuildConfig",
                "Ajout du panneau complet 'Paramètres & À propos' avec historique des versions",
                "Gestion du cache local et affichage des métadonnées de l'application"
            ),
            changesEn = listOf(
                "Dynamic incremental versioning linked to BuildConfig",
                "Added complete 'Settings & About' panel with release history",
                "Local cache management and app metadata display"
            )
        ),
        VersionRelease(
            version = "1.2.0",
            buildNumber = 3,
            releaseDate = "07 Octobre 2026",
            releaseDateEn = "October 7, 2026",
            title = "Courbes interactives 24h & Visualisation",
            titleEn = "Interactive 24h Curves & Visualization",
            isMajor = false,
            changes = listOf(
                "Intégration d'un graphique interactif 24h avec splines cubiques de Bézier",
                "Visualisation des courbes de températures et de probabilités de pluie",
                "Curseur tactile d'inspection horaire en temps réel avec infobulle dynamique"
            ),
            changesEn = listOf(
                "Interactive 24h chart with cubic Bézier splines",
                "Temperature and rain-probability curve visualizations",
                "Real-time touch scrub cursor with dynamic tooltip"
            )
        ),
        VersionRelease(
            version = "1.1.0",
            buildNumber = 2,
            releaseDate = "07 Octobre 2026",
            releaseDateEn = "October 7, 2026",
            title = "Optimisations de fluidité 120 FPS",
            titleEn = "120 FPS Smoothness Optimizations",
            isMajor = false,
            changes = listOf(
                "Suppression des recompositions complètes par image de l'écran principal",
                "Passage au défilement accéléré matériellement sur le GPU",
                "Remplacement du défilement des heures par un LazyRow optimisé",
                "Zéro allocation mémoire lors des rotations de la boussole et des tracés Canvas"
            ),
            changesEn = listOf(
                "Eliminated full-screen per-frame recompositions",
                "Switched to GPU hardware-accelerated scrolling",
                "Replaced hourly scroll row with optimized LazyRow",
                "Zero memory allocations during compass rotations and Canvas draws"
            )
        ),
        VersionRelease(
            version = "1.0.0",
            buildNumber = 1,
            releaseDate = "07 Octobre 2026",
            releaseDateEn = "October 7, 2026",
            title = "Lancement Initial Météo Méru",
            titleEn = "Initial Launch of Météo Méru",
            isMajor = true,
            changes = listOf(
                "Modèle AROME HD 1.3 km de Météo-France pour la commune de Méru (60110)",
                "Alertes météorologiques et vigilance en temps réel pour l'Oise",
                "Indice de qualité de l'air européen (EAQI), PM2.5, PM10, NO2, O3, SO2",
                "Vitesse du vent, rafales avec boussole dynamique et prévisions 7 jours"
            ),
            changesEn = listOf(
                "Météo-France AROME HD 1.3 km model for Méru (60110, France)",
                "Real-time weather alerts and warnings for the Oise department",
                "European Air Quality Index (EAQI) with PM2.5, PM10, NO2, O3, SO2",
                "Wind speed, gusts with dynamic compass, and 7-day forecast"
            )
        )
        )
    }
}
