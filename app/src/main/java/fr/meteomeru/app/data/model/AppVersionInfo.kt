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
                version = "5.0.2",
                buildNumber = 67,
                releaseDate = "29 Décembre 2026",
                releaseDateEn = "December 29, 2026",
                title = "Ultra-Audit 100 % : Sécurité, Stabilité, Glance, Audio/GL & Précision v5.0.2",
                titleEn = "100% Ultra-Audit: Security, Stability, Glance, Audio/GL & Precision v5.0.2",
                isMajor = false,
                changes = listOf(
                    "🔒 [SÉCURITÉ, RÉSEAU & CI/CD] Plafond anti-bombe gzip (4 Mo) et garde SQLite Room (1,5 Mo), redirections restreintes par fournisseur sans credentials, protection BadParcelableException sur les raccourcis/alias exportés, déduplication XML Atom O(N) bornée, SemVer strict dans AppUpdateChecker, chiffrement cloud backup et durcissement release-apk.yml (tests/lint avant décodage keystore, persist-credentials: false, verrou concurrency).",
                    "🧩 [WIDGET GLANCE, ICÔNES & DONNÉES] Correction de la limite Glance MAX_CHILDREN = 10 (les 8 segments de pluie 2 h s'affichent enfin tous au lieu de 5/8), resync immédiat des raccourcis et du widget après bascule d'icône dynamique (sans jamais cibler MainActivity non-exporté), fin des requêtes GPS fantômes avant fix, garde cacheKeyGeneration dans Room/SWR, écritures Favoris ordonnées et PRAGMA busy_timeout = 5000.",
                    "🌌 [OPENGL ES 3.0 & AUDIO] Correction du use-after-free natif SurfaceTexture, récupération EGL_CONTEXT_LOST/EGL_BAD_SURFACE, glInvalidateFramebuffer TBDR et ParallaxState atomique 64 bits ; récupération AudioTrack.ERROR_DEAD_OBJECT (Bluetooth/USB-C) et boucle written==0, sync serviceGeneration Pause↔Reprise, support PCM_FLOAT MediaCodec, crossfade pluie sans pop DC, suppression du pic sleep timer et flush des dénormaux DSP.",
                    "📱 [ANTI-CRASH NaN, COMPOSE 120 HZ & PARITÉ] Élimination de 8 crashs/freezes (NaN.roundToInt() dans AGSL/MetricsGrid/DailyDetailModal/HourlyForecastRow, clés LazyColumn dupliquées, NaN AirQualityDetailDialog, bornes VIIRS, boucle infinie applyFreePan), cycle de vie onDetach/onReset des Modifier.Node, cibles tactiles ≥ 44 dp, layouts 320 dp / police XL, astronomie polaire/DST/lune hémisphère sud et parité Simple/Expert intégrale (358/358 tests, 0 erreur Lint, 0 warning Kotlin)."
                ),
                changesEn = listOf(
                    "🔒 [SECURITY, NETWORK & CI/CD] 4 MB gzip-bomb cap and 1.5 MB Room SQLite guard, same-vendor credential-free redirects, BadParcelableException hardening on exported launcher aliases, O(N) bounded Atom XML deduplication, strict SemVer in AppUpdateChecker, cloud backup encryption flags, and hardened release-apk.yml (tests/lint before keystore decoding, persist-credentials: false, concurrency lock).",
                    "🧩 [GLANCE WIDGET, ICONS & DATA] Fixed Glance MAX_CHILDREN = 10 truncation (all 8 two-hour rain segments now render instead of 5/8), immediate shortcut and widget resync after dynamic icon switches (never targeting non-exported MainActivity), eliminated phantom GPS calls before first fix, added cacheKeyGeneration SWR guard, ordered Favorites persistence, and PRAGMA busy_timeout = 5000.",
                    "🌌 [OPENGL ES 3.0 & AUDIO] Fixed native SurfaceTexture use-after-free, added EGL_CONTEXT_LOST/EGL_BAD_SURFACE recovery, TBDR glInvalidateFramebuffer, and lock-free 64-bit ParallaxState; added AudioTrack.ERROR_DEAD_OBJECT recovery (Bluetooth/USB-C) and zero-write throttling, Pause↔Resume serviceGeneration sync, MediaCodec PCM_FLOAT decoding, click-free precip crossfading, sleep-timer pop fix, and DSP denormal flushing.",
                    "📱 [ANTI-CRASH NaN, COMPOSE 120 HZ & PARITY] Eliminated 8 crash/freeze vectors (NaN.roundToInt() in AGSL/MetricsGrid/DailyDetailModal/HourlyForecastRow, duplicate LazyColumn keys, AirQualityDetailDialog NaN, VIIRS bounds, applyFreePan infinite loop), Modifier.Node onDetach/onReset cleanup, ≥ 44 dp touch targets, 320 dp / XL-font layouts, polar/DST/southern-hemisphere astronomy fixes, and full Simple/Expert parity (358/358 tests, 0 Lint errors, 0 Kotlin warnings)."
                )
            ),
            VersionRelease(
                version = "5.0.1",
                buildNumber = 66,
                releaseDate = "28 Décembre 2026",
                releaseDateEn = "December 28, 2026",
                title = "Audit & Optimisations Interne : Audio, GPU, Compose 120 Hz & Données v5.0.1",
                titleEn = "Internal Audit & Optimizations: Audio, GPU, Compose 120 Hz & Data v5.0.1",
                isMajor = false,
                changes = listOf(
                    "🛡️ [AUDIO & CONCURRENCE] Correction d'un blocage potentiel (deadlock) lors d'un arrêt/relance rapide du son météo, suppression du rebond sonore en fin de minuterie de sommeil, fix de la race Dekker sur le chargement des samples OGG, synchronisation de génération du service en arrière-plan et nettoyage du buffer d'écho tonnerre DSP.",
                    "⚡ [OPENGL ES 3.0 & BATTERIE] Suppression d'une race double Choreographer, désactivation de GL_BLEND sur la passe opaque plein écran (gain GPU mobile TBDR), mise en cache statique correcte en nuit claire sans nuages, handshake sécurisé de propriété SurfaceTexture, bus d'essuyage vitre atomique 64 bits (AtomicLongArray), et micro-optimisations GLSL/capteur.",
                    "🚀 [COMPOSE 120 HZ & MÉMOIRE] Cycle de vie Bitmap fiabilisé dans le Studio de Partage (zéro Handler statique), élimination des recompositions pendant le pan radar et le scroll racine, observateur tactile d'essuyage attaché uniquement par temps humide, migration drawWithCache sur la fiche jour J et cache de crops radar stabilisé (+ conservation frame pendant le fondu Hybride).",
                    "📡 [DONNÉES, RÉSEAU & HYGIÈNE] Invalidation propre du consensus multi-modèles (dérive GPS, rafraîchissement manuel, changement FR/EN), -33 % d'appels HTTP hors France métropolitaine, gardes isFinite() et alignement horaire ISO, suppression des 10 HashMaps redondantes dans l'assembleur météo, garde monotone stale-generation Room/SWR, protections runSuspendQuietly sur les préférences et nettoyage général."
                ),
                changesEn = listOf(
                    "🛡️ [AUDIO & CONCURRENCY] Fixed a potential deadlock on rapid soundscape stop/restart, eliminated the end-of-sleep-timer volume bounce, resolved a Dekker race on OGG sample loading, synchronized foreground service generation tracking, and cleared the DSP thunder delay buffer.",
                    "⚡ [OPENGL ES 3.0 & BATTERY] Eliminated a double Choreographer callback race, disabled GL_BLEND on the opaque fullscreen pass (TBDR mobile GPU win), fixed static caching on clear cloudless nights, added safe SurfaceTexture ownership handshaking, switched the wipe bus to lock-free 64-bit AtomicLongArray packing, and tightened GLSL/sensor overhead.",
                    "🚀 [COMPOSE 120 HZ & MEMORY] Hardened Share Studio bitmap lifecycle (no static Handler), eliminated recompositions during radar panning and root scrolling, attached the wipe pointer observer only in wet scenes, moved Day Detail charts to drawWithCache, and stabilized the radar crop cache (+ previous-frame retention during Hybrid crossfades).",
                    "📡 [DATA, NETWORK & HYGIENE] Properly invalidated multi-model consensus (GPS drift, manual refresh, FR/EN switch), cut HTTP requests by 33% outside metropolitan France, added isFinite() guards and ISO hour alignment, removed 10 redundant HashMaps in the weather assembler, enforced monotonic SWR stale-generation floors, wrapped preference writes in runSuspendQuietly, and cleaned up dead code."
                )
            ),
            VersionRelease(
                version = "5.0.0",
                buildNumber = 65,
                releaseDate = "28 Décembre 2026",
                releaseDateEn = "December 28, 2026",
                title = "Ciel 3D Fluide, Multi-Modèles, Radar Vent & Studio Liquid Glass v5.0.0",
                titleEn = "Silky 3D Sky, Multi-Model Curves, Wind Radar & Liquid Glass Studio v5.0.0",
                isMajor = true,
                changes = listOf(
                    "🌌 [CIEL 3D FLUIDE, SEAMLESS & AURORES] Nuages volumétriques soyeux sans grain (suppression bruit blanc, jitter IGN, filtre bilinéaire 4-taps FBO), FBO 340×760 (-50 % pixels), raymarch adaptatif 7–8 pas, VSync lock-free anti-stutter, animation 100 % seamless sans coupure de reset, essuyage interactif des gouttes sur la vitre et aurore boréale 3D automatique selon l'indice Kp NOAA (+ aperçu dédié).",
                    "📊 [MULTI-MODÈLES & ENVELOPPE] Score de confiance temps réel, enveloppe min–max 24 h et courbes spaghetti (AROME, Multi-Sources, ECMWF) intégrés directement dans la carte Courbes et le sélecteur de modèles avec comparaison automatique légère en arrière-plan.",
                    "📅 [FICHE DÉTAILLÉE JOUR J] Modale Liquid Glass au tap sur une prévision 7 jours : courbe horaire interactive (ou 3 créneaux Matin/Après-midi/Soir), tuiles Pluie/Vent/UV, cycle solaire avec durée du jour, écart aux normales de saison 1991–2020 et bouton Time-Travel 3D direct.",
                    "🌬️ [RADAR VENT & ZOOM FLUIDE] Lignes de flux de vent animées sans surcoût API (toggle Vent ≥ 44 dp), double-tap zoom / recentrage fluide et synchronisation visuelle entre le bandeau d'arrivée de pluie et le curseur temporel.",
                    "🖼️ [STUDIO DE PARTAGE LIQUID GLASS] 3 formats d'export PNG (Story 9:16, Carte compacte, Nuit & Astro) avec aperçu en direct, rendu verre dépoli fidèle à la météo du moment et parité complète FR/EN & Simple/Expert."
                ),
                changesEn = listOf(
                    "🌌 [SILKY 3D SKY, SEAMLESS & AURORA] Smooth grain-free volumetric clouds (white-noise removal, IGN jitter, 4-tap FBO bilinear filter), 340×760 FBO (-50% pixels), adaptive 7–8 step raymarch, lock-free VSync pacing to eliminate stutter, 100% seamless continuous drift with zero reset cuts, interactive glass droplet wiping, and automatic 3D Aurora Borealis driven by NOAA Kp (+ live preview preset).",
                    "📊 [MULTI-MODEL & ENVELOPE] Real-time confidence headline, 24h min–max envelope, and spaghetti curves (AROME, Best Match, ECMWF) inside the Curves card and Model Selector with lightweight automatic background comparison.",
                    "📅 [DAY DETAIL MODAL] Liquid Glass modal from 7-day forecast rows featuring an interactive hourly curve (or Morning/Afternoon/Evening fallback), Rain/Wind/UV cards, sunrise/sunset arc with daylight duration, 1991–2020 seasonal deviation, and direct 3D Time-Travel preview.",
                    "🌬️ [WIND RADAR & SMOOTH ZOOM] Animated zero-API wind flow streamlines (≥ 44 dp Wind toggle), smooth double-tap zoom and spring recentering, plus live visual sync between the rain arrival badge and timeline slider.",
                    "🖼️ [LIQUID GLASS SHARE STUDIO] 3 PNG export templates (9:16 Story, Compact Card, Night & Astro) with live preview, weather-matched frosted glass styling, and full FR/EN & Simple/Expert parity."
                )
            ),
            VersionRelease(
                version = "4.9.8",
                buildNumber = 64,
                releaseDate = "27 Décembre 2026",
                releaseDateEn = "December 27, 2026",
                title = "Réalisme Audio : Soleil Calme Sans Vent & Brise Naturelle v4.9.8",
                titleEn = "Audio Realism: Wind-Free Calm Sun & Natural Breeze v4.9.8",
                isMajor = false,
                changes = listOf(
                    "☀️ [SOLEIL CALME SANS VENT] Ajout d'une zone morte de vent sous 10 km/h (`windGain = 0`) avec montée progressive entre 10 et 25 km/h. Les préréglages Plein soleil, Nuit calme et Brouillard n'injectent plus de vent artificiel et le résumé live n'affiche plus « Vent » / « Rafales » quand la couche vent est muette.",
                    "🌿 [FOND ATMOSPHÉRIQUE ULTRA-DOUX] Réduction forte du fond atmosphérique par temps calme (0.022–0.06) et retrait du souffle rose large bande qui imitait un vent continu entre les phrases d'oiseaux.",
                    "🍃 [FILTRAGE DYNAMIQUE DU VENT] Filtrage passe-bas dynamique et présence progressive du vrai sample stéréo sfx_wind_bed.ogg selon la vitesse du vent et les rafales : une brise légère reste douce et aérienne, les bourrasques n'arrivent que par vent fort.",
                    "🐦 [OISEAUX PLUS NATURELS] Chants d'oiseaux plus présents (0.44 → 0.56), phrases légèrement plus longues (5–9,5 s) et pauses plus courtes (1,2–3,6 s) par plein soleil calme."
                ),
                changesEn = listOf(
                    "☀️ [WIND-FREE CALM SUN] Added a calm wind dead-zone below 10 km/h (`windGain = 0`) with a smooth progressive ramp from 10 to 25 km/h. Sunny, Quiet Night, and Fog presets no longer force artificial wind and the live summary omits Wind/Gusts when the wind layer is silent.",
                    "🌿 [ULTRA-QUIET OUTDOOR BED] Lowered atmospheric bed gain in calm weather (0.022–0.06) and removed broadband pink hiss that sounded like constant background wind between bird phrases.",
                    "🍃 [DYNAMIC WIND FILTERING] Applied speed-dependent low-pass filtering and progressive presence to the real stereo sfx_wind_bed.ogg sample so light breezes stay airy while heavy gusts only emerge in strong wind.",
                    "🐦 [MORE NATURAL BIRDSONG] Raised birdsong presence (0.44 → 0.56), slightly longer phrases (5–9.5 s), and shorter pauses (1.2–3.6 s) on calm sunny days."
                )
            ),
            VersionRelease(
                version = "4.9.7",
                buildNumber = 63,
                releaseDate = "27 Décembre 2026",
                releaseDateEn = "December 27, 2026",
                title = "Audit Complet 4 Piliers : Sécurité, Lifecycle, Radar & Parité v4.9.7",
                titleEn = "Full 4-Pillar Audit: Security, Lifecycle, Radar & Parity v4.9.7",
                isMajor = false,
                changes = listOf(
                    "🔒 [SÉCURITÉ & RÉSEAU] Protection XXE fail-closed (rejet DOCTYPE/ENTITY), allowlist HTTPS sur les redirections 3xx, validation stricte tag/path/%2f sur AppUpdateChecker (+ FORCE_NETWORK sans redirection), retries restreints à GET/HEAD avec support 429/Retry-After, désamorçage 2027 de l'atlas VIIRS (plancher permanent 2024), et cache disque contourné sur Pull-to-Refresh.",
                    "🔄 [LIFECYCLE, FUITES & WIDGETS] Comptage d'activités dans MeteoApplication (fin de la coupure son/réseau sur empilement MainActivityAlias vs MainActivity), reconstruction Room FR↔EN préservant les villes live, deep-links AppNavigationBus consommés dans la page cible (+ fermeture modales), sync des raccourcis après bascule d'icône, cooldowns d'alertes commit()és, annulation WorkManager sans widget actif, tuile QS unlockAndRun, et DateFormatCache borné LRU.",
                    "⚡ [RADAR, PERF UI & ACCESSIBILITÉ] Éviction Snapshot groupée et rétention 2 frames en plein écran Hybride (-30 % de pic RAM), cibles tactiles ≥ 44 dp (Radar, rayons AstroSpot), lambdas mémorisées sur LiquidGlassSegmentedBar, morph de fermeture sur IosLiquidAlertDialog, keys LazyRow et axes Y adaptés aux polices XL.",
                    "🌐 [PARITÉ SIMPLE/EXPERT & MÉTIER] Masquage complet de EAQI (partage), ERA5 (climat), Bortle/SQM/VIIRS (Astro) en mode Simple, plage nocturne Astro dynamique, countryCode = FR explicite sur POPULAR_FRENCH_CITIES et vérification retour compress() + purge bornée dans WeatherShareHelper."
                ),
                changesEn = listOf(
                    "🔒 [SECURITY & NETWORK] Fail-closed XXE protection (reject DOCTYPE/ENTITY), HTTPS 3xx redirect allowlist, strict tag/path/%2f validation in AppUpdateChecker (+ FORCE_NETWORK, no redirects), GET/HEAD retry guard with 429/Retry-After support, permanent 2024 VIIRS atlas fallback floor, and Pull-to-Refresh bypassing OkHttp disk cache.",
                    "🔄 [LIFECYCLE, LEAKS & WIDGETS] Activity-counted foreground/background transitions in MeteoApplication (fixes MainActivityAlias vs MainActivity stacking teardown), FR↔EN Room rebuild preserving live cities, deep-link pendingSectionJump consumed inside target page (+ overlay dismissal), shortcut resync on icon swap, commit()ed alert cooldowns, WorkManager cancellation with zero widgets, QS tile unlockAndRun, and bounded LRU DateFormatCache.",
                    "⚡ [RADAR, UI PERF & A11Y] Batched Snapshot tile eviction and 2-frame fullscreen Hybrid retention (-30% peak RAM), ≥ 44 dp touch targets (Radar, AstroSpot chips), memoized LiquidGlassSegmentedBar providers, IosLiquidAlertDialog exit morph, LazyRow keys, and XL-font Y-axis padding.",
                    "🌐 [SIMPLE/EXPERT PARITY & DOMAIN] Hidden EAQI (share), ERA5 (climate), and Bortle/SQM/VIIRS (Astro) jargon in Simple mode, dynamic Astro night span, explicit countryCode = FR on POPULAR_FRENCH_CITIES, and compress() return check + bounded purge in WeatherShareHelper."
                )
            ),
            VersionRelease(
                version = "4.9.6",
                buildNumber = 62,
                releaseDate = "27 Décembre 2026",
                releaseDateEn = "December 27, 2026",
                title = "Audit Complet 3D OpenGL, Audio Naturel & Hygiène v4.9.6",
                titleEn = "Full 3D OpenGL, Natural Audio & Code Hygiene Audit v4.9.6",
                isMajor = false,
                changes = listOf(
                    "🌌 [ARRIÈRE-PLAN 3D & VSYNC] Synchronisation VSync Choreographer (60/30/20 fps sans judder 120 Hz), VBO orphaning anti-stall, reset dt au réveil, FBO au ratio d'aspect exact en portrait/paysage/tablette, et parallaxe Y unifiée (ciel, Soleil, Voie Lactée, étoiles et nuages 3D).",
                    "🪟 [FLOU MODAL 13-TAPS & RÉACTIVITÉ] Flou GPU 2 anneaux sans ghosting avec atténuation douce des particules/étoiles/gouttes (uBlurDim), rendu « 1 frame à la demande » derrière les modales, invalidation complète du cache Pass 1, et reprise EGL automatique après perte de surface transitoire.",
                    "🎨 [10 APERÇUS 3D & NUIT ÉTOILÉE] Ajout des aperçus Heure dorée, Brouillard et Grêle dans Paramètres, Nuit 100 % étoilée (0 % nuages), sunrise/sunset isolés en mode aperçu, et pluie temps réel cohérente (15 min × 4).",
                    "🎧 [AUDIT AUDIO OPTION A] Crossfade de boucle equal-power (fin du pompage -3 dB), filtre anti-aliasing Butterworth 44,1→32 kHz, stéréo native oiseaux & grillons, fondus anti-clic tonnerre/oiseaux/précipitations, headroom recalibré, MediaSession resynchronisée et sous-titre complet au changement de mode.",
                    "🧹 [HYGIÈNE TECHNIQUE] Modularisation de WeatherCurvesCard, WeatherScreen et WeatherViewModel (zéro changement fonctionnel) et synchronisation de WORKPLAN.md / ARCHITECTURE.md."
                ),
                changesEn = listOf(
                    "🌌 [3D BACKDROP & VSYNC] Choreographer VSync pacing (60/30/20 fps with zero 120 Hz judder), anti-stall VBO orphaning, resume dt reset, exact aspect-ratio FBO across portrait/landscape/tablet viewports, and unified Y parallax across sky, Sun, Milky Way, stars, and 3D clouds.",
                    "🪟 [13-TAP MODAL BLUR & REACTIVITY] Smooth 2-ring GPU modal blur with soft particle/star/droplet attenuation (uBlurDim), on-demand dirty single-frame rendering while paused, full Pass 1 cache invalidation, and automatic EGL recovery after transient surface loss.",
                    "🎨 [10 3D PREVIEWS & STARRY NIGHT] Added Golden Hour, Fog, and Hail 3D preview presets in Settings, cloudless 100% starry Night preset, isolated preview sunrise/sunset, and coherent live rain scaling (15 min × 4).",
                    "🎧 [AUDIO AUDIT OPTION A] Equal-power loop crossfades (no -3 dB dip), Butterworth 44.1→32 kHz anti-aliasing filter, native stereo birds & crickets, click-free thunder/bird/precip fades, recalibrated headroom, resynced MediaSession state, and full mode-cycle notification subtitles.",
                    "🧹 [TECHNICAL HYGIENE] Modularized WeatherCurvesCard, WeatherScreen, and WeatherViewModel (zero behavioral change) and synced WORKPLAN.md / ARCHITECTURE.md."
                )
            ),
            VersionRelease(
                version = "4.9.5",
                buildNumber = 61,
                releaseDate = "26 Décembre 2026",
                releaseDateEn = "December 26, 2026",
                title = "Refonte Audio Naturelle CC0 (Zéro Son Robotique) v4.9.5",
                titleEn = "Natural CC0 Audio Overhaul (Zero Robotic Artifacts) v4.9.5",
                isMajor = false,
                changes = listOf(
                    "🎧 [VRAIS ENREGISTREMENTS CC0 STÉRÉO] Remplacement du vent synthétisé par le vrai enregistrement terrain stéréo sfx_wind_bed.ogg (felix.blume / Blanket, CC0 1.0) et ajout de sfx_hail.ogg (Ylmir, CC0 1.0) pour la grêle/grésil. Crossfade de boucle étendu de 60 ms à 450 ms et décodage stéréo natif (windLoopRight).",
                    "🌿 [ZÉRO BIP OU EFFET MÉTALLIQUE] Suppression des oscillateurs sinusoïdaux sur les gouttes, la vitre et la grêle (remplacés par des transitoires de bruit filtré organiques). Suppression du retard fixe 11 ms (comb-filtering) sur le tonnerre, désactivation de la réverb boîte en fer en mode Extérieur, amortissement relevé sur la résonance abri et retrait du filtre sifflant 2100 Hz sur la neige.",
                    "🍃 [VENT ORGANIQUE & DÉMARRAGE PROPRE] Remplacement des 2 sinus périodiques du vent par une modulation random-walk aléatoire lissée (92 % vrai sample terrain). Suppression du fallback synthétique 8-bit oiseaux/grillons pendant le décodage initial des OGG."
                ),
                changesEn = listOf(
                    "🎧 [REAL STEREO CC0 FIELD RECORDINGS] Replaced synthesized wind with the real stereo field recording sfx_wind_bed.ogg (felix.blume / Blanket, CC0 1.0) and added sfx_hail.ogg (Ylmir, CC0 1.0) for sleet/hail. Extended seamless loop crossfade from 60 ms to 450 ms with native stereo decoding (windLoopRight).",
                    "🌿 [ZERO BEEPS OR METALLIC RINGING] Replaced sinusoidal droplet, glass-tap, and hail oscillators with soft organic filtered noise transients. Removed the fixed 11 ms thunder comb-filter delay, disabled exterior room reflections, increased shelter damping, and replaced the 2100 Hz whistling filter on snow with a warm low-pass hush.",
                    "🍃 [ORGANIC WIND & CLEAN STARTUP] Replaced periodic dual-sine wind LFOs with smooth stochastic random-walk gusts (92% real wind recording). Suppressed 8-bit synth bird/cricket fallback while OGG samples finish decoding off the main thread."
                )
            ),
            VersionRelease(
                version = "4.9.4",
                buildNumber = 60,
                releaseDate = "26 Décembre 2026",
                releaseDateEn = "December 26, 2026",
                title = "Bordures Douces, Soleil Pur sans Nuages, Pluie Nette & Framerate 60–120 Hz v4.9.4",
                titleEn = "Softer Borders, Clear Cloudless Sun, Sharp Rain & Smooth 60–120 Hz v4.9.4",
                isMajor = false,
                changes = listOf(
                    "🎨 [BORDURES DOUCES & TRANSITIONS PROPRES] Contraste des bordures Liquid Glass adouci sur les cartes (GlassCardBorder, specularHighlightAlpha réduit). Remplacement du dégradé horizontal par un reflet vertical uniforme sur LiquidGlassSegmentedBar & QuickJumpAnchorBar (plus d'éclair blanc rapide à gauche/droite au switch) et teinte d'icône animée en douceur sur Créneaux & Activités.",
                    "☀️ [SOLEIL PUR & FOND 100 % NET] Suppression des nuages parasites sur le ciel dégagé (SUNNY_DAY cloudCover = 0 % en sombre et clair + aperçu Soleil 0/0/0). Flou de défilement réservé uniquement aux scènes Neige / Brouillard : les scènes Soleil, Nuages, Pluie, Orage et Nuit restent 100 % nettes au scroll, avec FBO volumétrique rehaussé à 480 px.",
                    "⚡ [FRAMERATE 60–120 HZ FLUIDE] Réactivation du court-circuit idle sur LiquidGlassOpticalLensNode (zéro passe FBO hors interaction), découplage OpenGL ES 3.0 entre Pass 1 (nuages en cache 30 fps) et Pass 2+3 (pluie, gouttes & éclairs à 60 fps), et raymarch adaptatif 8–10 étapes."
                ),
                changesEn = listOf(
                    "🎨 [SOFTER BORDERS & CLEAN TRANSITIONS] Softened Liquid Glass card border contrast (GlassCardBorder & reduced specularHighlightAlpha). Replaced horizontal rim gradient with a horizontally uniform vertical chrome rim on LiquidGlassSegmentedBar & QuickJumpAnchorBar (eliminates left/right bright flashes on switch), plus smooth animated icon tint on the Activity Planner.",
                    "☀️ [CLEAR SUN & SHARP SKY] Removed stray clouds from clear sunny skies (SUNNY_DAY cloudCover = 0% in dark & light themes + 0/0/0 Sunny preview). Restricted scroll frost-blur strictly to Snow/Fog scenes so Sunny, Cloudy, Rain, Storm, and Night stay razor-sharp while scrolling, with volumetric FBO sharpened to 480 px.",
                    "⚡ [SMOOTH 60–120 HZ FRAMERATE] Restored idle short-circuit on LiquidGlassOpticalLensNode (zero idle offscreen FBO passes), decoupled OpenGL ES 3.0 Pass 1 (30 fps cached clouds) from Pass 2+3 (60 fps rain, droplets & lightning), and tightened adaptive raymarch to 8–10 steps."
                )
            ),
            VersionRelease(
                version = "4.9.3",
                buildNumber = 59,
                releaseDate = "26 Décembre 2026",
                releaseDateEn = "December 26, 2026",
                title = "Déblocage Animations & OpenGL ES 3.0, Top Bar Fluide & Liquid Glass Chromé v4.9.3",
                titleEn = "Unlocked Animations & OpenGL ES 3.0, Seamless Top Bar & Chrome Liquid Glass v4.9.3",
                isMajor = false,
                changes = listOf(
                    "⚡ [ANIMATIONS & OPENGL ES 3.0 DÉBLOQUÉS] L'économiseur de batterie Android (isPowerSaveMode) ne coupe plus les animations Compose (Créneaux & Activités, Courbes 24h, Liquid Glass) ni le moteur 3D OpenGL ES 3.0 : il réduit simplement en douceur la cadence GL via powerSaveModeFlow. Ajout du statut temps réel du moteur GL dans Paramètres (WeatherGlEngineStatus).",
                    "🌈 [TOP BAR SANS CASSURE DE CONTRASTE] Suppression du double mélange sur TopAppBar (containerColor transparent) et de la ligne dure de 1 dp sous QuickJumpAnchorBar. TopHeaderAtmosphericScrim part désormais exactement de ext.headerBackground pour un fondu continu dans le ciel 3D.",
                    "✨ [LIQUID GLASS CHROMÉ & COURBES FLUIDES] Biseau diagonal chromé/prismatique (blanc spéculaire → cyan glacé → cristal fumé → lavande argenté) et reflet diagonal sur liquidGlassCard, LiquidGlassSegmentedBar et QuickJumpAnchorBar. Animation de tracé des courbes 24h étendue de 0 à 100 % en 380 ms."
                ),
                changesEn = listOf(
                    "⚡ [ANIMATIONS & OPENGL ES 3.0 UNLOCKED] Android Battery Saver (isPowerSaveMode) no longer kills Compose animations (Activity Planner, 24h Curves, Liquid Glass) or the OpenGL ES 3.0 sky engine; it gently lowers GL frame rate via powerSaveModeFlow instead. Added live GL engine status diagnostics in Settings (WeatherGlEngineStatus).",
                    "🌈 [SEAMLESS TOP BAR GRADIENT] Removed double-blended header background on TopAppBar (transparent containerColor) and removed the hard 1 dp line beneath QuickJumpAnchorBar. TopHeaderAtmosphericScrim now starts cleanly from ext.headerBackground for a smooth dissolve into the 3D sky.",
                    "✨ [CHROME LIQUID GLASS & SMOOTH CURVES] Upgraded liquidGlassCard, LiquidGlassSegmentedBar, and QuickJumpAnchorBar with diagonal chrome-prismatic bezels (specular white → icy cyan → smoked crystal → silver-lavender) and curved diagonal glass gloss. Extended 24h curve mode-switch sweep reveal to 0%→100% over 380 ms."
                )
            ),
            VersionRelease(
                version = "4.9.2",
                buildNumber = 58,
                releaseDate = "26 Décembre 2026",
                releaseDateEn = "December 26, 2026",
                title = "Fix OpenGL ES 3.0 Nuages 3D, Vrai Liquid Glass & Aperçu 3D v4.9.2",
                titleEn = "OpenGL ES 3.0 3D Clouds Fix, True Liquid Glass & 3D Preview v4.9.2",
                isMajor = false,
                changes = listOf(
                    "☁️ [OPENGL ES 3.0 FIABILISÉ & NUAGES 3D VISIBLES] Ajout du fallback EGL_OPENGL_ES2_BIT + logs Log.e explicites dans initEgl30()/compileShader()/linkProgram() pour éviter la bascule silencieuse sur le fallback 2D. Recalibrage complet de evaluateCloudDensity() (contraste Perlin-Worley étendu, profil vertical après seuil, érosion sur les bords et éclairage nocturne lunaire rehaussé) + flou GPU natif 9-tap dans Pass 2 (uBlurAmount).",
                    "🧊 [VRAI LIQUID GLASS RESTAURÉ] Cartes et en-tête passés en verre translucide calibré WCAG (GlassCardBackground 65 %, headerBackground translucide, GlassCardBackgroundLight 77 %), double bordure interne spéculaire, correction de la souscription Snapshot dans LiquidGlassOpticalLensNode, réfraction/dispersion Fresnel amplifiées et pilule active QuickJumpAnchorBar translucide.",
                    "🎬 [APERÇU SCÈNE 3D EN DIRECT] Sélecteur de prévisualisation météo 3D intégré dans Paramètres (Réel, Soleil, Nuages 3D, Pluie 3D, Orage, Neige 3D, Nuit) avec pilule de retour instantané à la météo réelle."
                ),
                changesEn = listOf(
                    "☁️ [RELIABLE OPENGL ES 3.0 & VISIBLE 3D CLOUDS] Added EGL_OPENGL_ES2_BIT fallback + explicit Log.e diagnostics in initEgl30()/compileShader()/linkProgram() so devices never silently fall back to 2D Canvas. Recalibrated evaluateCloudDensity() (expanded Perlin-Worley contrast, post-threshold vertical profile, edge-only erosion, and lifted lunar night lighting) plus native 9-tap Pass 2 GPU blur (uBlurAmount).",
                    "🧊 [TRUE LIQUID GLASS RESTORED] Upgraded cards and header to WCAG-verified translucent glass (GlassCardBackground 65%, translucent headerBackground, GlassCardBackgroundLight 77%), added inner depth rim sheen, fixed Snapshot observation in LiquidGlassOpticalLensNode, boosted AGSL Fresnel refraction/dispersion, and made QuickJumpAnchorBar's active pill translucent.",
                    "🎬 [LIVE 3D SCENE PREVIEW] Added a live 3D weather scene preview selector in Settings (Live, Sunny, 3D Clouds, 3D Rain, Storm, 3D Snow, Night) with a one-tap reset pill to return to real weather."
                )
            ),
            VersionRelease(
                version = "4.9.1",
                buildNumber = 57,
                releaseDate = "26 Décembre 2026",
                releaseDateEn = "December 26, 2026",
                title = "Correctifs Perf OpenGL ES 3.0, Audio Non-Bloquant & Anti-Overdraw v4.9.1",
                titleEn = "OpenGL ES 3.0 Perf, Non-Blocking Audio & Anti-Overdraw v4.9.1",
                isMajor = false,
                changes = listOf(
                    "⚡ [OPENGL ES 3.0 FLUIDE & SANS FREEZE] Démontage asynchrone non bloquant du thread GL (requestStopAsync, zéro join() sur le Main Thread), rendu immédiat de la frame 0 (plus d'écran noir au lancement en pause), suppression de l'overdraw du dégradé fallback après la 1re frame GL.",
                    "🔋 [BATTERIE & GPU -60 %] FBO volumétrique passé à 1/3 de résolution avec LUT de bruit 256×256 partagée en cache process-level, ombre solaire rapide (evaluateCloudDensityFast), boucle raymarch adaptative 10–12 étapes et cadence réduite à 20 fps sous les cartes floutées au scroll (réveil instantané en Time-Travel).",
                    "🌧️ [PLUIE 3D & ÉCLAIRS BLINDÉS] Longueur des traits de pluie proche caméra bornée (maxStreakPx) et garde anti-débordement sur le buffer d'éclairs fractals.",
                    "🎧 [AUDIO NON BLOQUANT & DÉCODEUR SÉCURISÉ] Décodage OGG Vorbis déplacé sur un pool IO parallèle (Mute/Volume/Stop instantanés dès l'ouverture), recalcul du buffer lors de INFO_OUTPUT_FORMAT_CHANGED (plus de troncature stéréo) et garde MAX_EMPTY_POLLS anti-boucle."
                ),
                changesEn = listOf(
                    "⚡ [SMOOTH FREEZE-FREE OPENGL ES 3.0] Non-blocking async GL thread teardown (requestStopAsync, zero Main Thread join()), immediate frame 0 render (no black flash when paused at launch), and skipped fallback gradient overdraw once the first GL frame commits.",
                    "🔋 [GPU & BATTERY OPTIMIZATIONS] Scaled volumetric cloud FBO to 1/3 resolution with a process-cached 256×256 noise LUT, lightweight shadow-ray density sampling (evaluateCloudDensityFast), adaptive 10–12 step raymarch, and 20 fps pacing while scrolled beneath blurred cards (instant wake on Time-Travel).",
                    "🌧️ [BOUNDED 3D RAIN & LIGHTNING] Clamped near-camera rain streak pixel lengths (maxStreakPx) and guarded fractal lightning vertex buffer writes against overflow.",
                    "🎧 [NON-BLOCKING AUDIO & SAFE DECODER] Moved OGG Vorbis decoding onto a dedicated parallel IO scope (instant Mute/Volume/Stop during startup), recomputed sample bounds on INFO_OUTPUT_FORMAT_CHANGED (fixes stereo truncation), and added a MAX_EMPTY_POLLS guard."
                )
            ),
            VersionRelease(
                version = "4.9.0",
                buildNumber = 56,
                releaseDate = "26 Décembre 2026",
                releaseDateEn = "December 26, 2026",
                title = "OpenGL ES 3.0, Liquid Glass, Audio Hybride & Soleil/Lune 3D v4.9",
                titleEn = "OpenGL ES 3.0, Liquid Glass, Hybrid Audio & 3D Sun/Moon v4.9",
                isMajor = true,
                changes = listOf(
                    "☁️ [MOTEUR MÉTÉO OPENGL ES 3.0] Nouveau moteur 100 % maison dans une TextureView (LUT tileable 256×256 sans couture Adreno/Mali) : vrais nuages volumétriques 3D raymarchés (Beer-Lambert, Henyey-Greenstein, éclairs internes), pluie/grêle/neige en vraie perspective 3D (flocons hexagonaux cristallins), gouttes d'eau réfractives sur la vitre et fallback Canvas nettoyé des traits artificiels.",
                    "🫧 [LIQUID GLASS RESTAURÉ] Lentille optique AGSL active en permanence au repos (cache 0 allocation par frame) et intensifiée au glissement, reflets spéculaires et liseré Fresnel/caustique renforcés sur les cartes, léger flou de fond au scroll restauré (4 dp hors Hero) sans figer le ciel 3D.",
                    "🎧 [AUDIO HYBRIDE CC0/CC-BY + DSP 4 COUCHES] 8 enregistrements de terrain OGG Vorbis (pluie, vent, orage, oiseaux, grillons — ~1,6 Mo, crédits dans docs/AUDIO_CREDITS.md) décodés hors Main Thread (WeatherAudioSampleBank) avec crossfade boucle 60 ms, fallback DSP automatique, orage immédiat et spectre audible sur smartphone.",
                    "🌡️ [COURBES THERMIQUES 7 PALIERS & HUMIDITÉ VIOLETTE] Graduation météo -5 °C (bleu foncé) → 0 °C (bleu) → 7 °C (bleu clair) → 14 °C (vert) → 20 °C (jaune) → 27 °C (orange) → 34 °C (rouge), pastille de légende dégradée et Humidité en Violet / Lavande (pointillé léger en Combinée, plein en Humidité) pour zéro confusion.",
                    "🌙 [SOLEIL & LUNE 2.5D/3D PHOTORÉALISTES] Carte éphéméride en verre Liquid Glass, orbe céleste d'en-tête, Lever/Coucher sur horizon lumineux, orbes d'arc 2.5D et Lune 3D argentée réaliste (mers lunaires, cratères, lumière cendrée et terminateur astronomique précis).",
                    "🧪 [AUDIT GPU & TESTS] Correction des pow() négatifs NaN en GLSL/AGSL, contraste mode Clair renforcé pour #FACC15 et #C084FC, cycle de vie EGL/GL sans fuite et nouvelle suite VisualOverhaulV49UnitTest (256/256 tests verts, 0 warning Kotlin, 0 erreur Lint)."
                ),
                changesEn = listOf(
                    "☁️ [OPENGL ES 3.0 WEATHER ENGINE] Brand-new original TextureView engine (seamless 256×256 LUT, zero Adreno/Mali seams): true 3D raymarched volumetric clouds (Beer-Lambert, Henyey-Greenstein scattering, internal storm flashes), 3D perspective rain/hail/snow (crystalline hexagonal flakes), live refractive glass water droplets, and cleaned-up Canvas fallback.",
                    "🫧 [LIQUID GLASS RESTORED] AGSL optical lens stays active at rest (zero-alloc cache) and intensifies on drag, enriched specular Fresnel/caustic card rims, subtle 4 dp scroll backdrop blur restored below the Hero card without freezing the 3D sky.",
                    "🎧 [HYBRID CC0/CC-BY AUDIO + 4-LAYER DSP] 8 real field recordings in OGG Vorbis (rain, wind, thunder, birds, crickets — ~1.6 MB, credits in docs/AUDIO_CREDITS.md) decoded off-main-thread (WeatherAudioSampleBank) with 60 ms loop crossfades, automatic DSP fallback, immediate thunder, and smartphone-audible spectrum.",
                    "🌡️ [7-STOP THERMAL CURVES & VIOLET HUMIDITY] Vivid scale from -5 °C (deep blue) → 0 °C (blue) → 7 °C (light blue) → 14 °C (green) → 20 °C (yellow) → 27 °C (orange) → 34 °C (red), gradient legend pill, and distinct dashed Violet/Lavender humidity in Combined mode (solid in Humidity mode).",
                    "🌙 [PHOTOREALISTIC 2.5D/3D SUN & MOON] Liquid Glass ephemeris card, header celestial orb, luminous sunrise/sunset horizon icons, 2.5D arc orbs, and silver-pearl 3D Moon with lunar maria, rim-lit craters, earthshine, and accurate terminator.",
                    "🧪 [GPU AUDIT & TESTS] Fixed Adreno/Mali pow(neg, 2.0) NaN hazards in GLSL/AGSL, Light-mode WCAG contrast mappings for #FACC15 and #C084FC, leak-free EGL/GL teardown, and new VisualOverhaulV49UnitTest suite (256/256 tests passing, 0 Kotlin warnings, 0 Lint errors)."
                )
            ),
            VersionRelease(
                version = "4.8.0",
                buildNumber = 55,
                releaseDate = "25 Décembre 2026",
                releaseDateEn = "December 25, 2026",
                title = "Refonte Arrière-Plans 3D Nets, Cadres Fluides & Barres Compactes v4.8",
                titleEn = "Crisp 3D Weather Skies, Smooth Frames & Slim Bars v4.8",
                isMajor = true,
                changes = listOf(
                    "🌌 [REFONTE TOTALE ARRIÈRE-PLANS 3D] Nouveau shader AGSL en perspective 3D (fBm 4 octaves sculpté à contours nets) et palettes vives distinctes pour les 11 scènes météo en modes Sombre et Clair : rayons de soleil & lens-flare, nuages sculptés, brume stratifiée & éclats de givre, pluie contrastée + gouttes sur vitre réalistes, éclairs fractals, flocons hexagonaux cristallins rotatifs et étoiles nettes avec reflets à 4 branches. Translucidité Liquid Glass affinée pour laisser respirer le ciel tout en préservant le contraste.",
                    "✨ [TRANSITIONS DE CADRES FLUIDES] Animation de taille fluide (IosMotion.SmoothFrameSizeSpring) sur les onglets d'activités (ex. Jardin ↔ Courir / Vélo) avec anneau de score ancré en haut et clip 16 dp pour éliminer tout saut brutal de cadre. Correction du saut d'espacement de 12 dp sur les Archives climatiques.",
                    "📏 [BARRES COMPACTES & PROPORTIONS] Légende Température / Humidité / Pluie ramenée sur une seule ligne fine dans les courbes 24 h (FlowRow conservé en police XL), sélecteur à 32 dp, tooltip compact, correction des badges MetricsGrid (minFontSize restauré, PollutantBadge affiné) et en-têtes Pollen ajustés à 40 dp hors mode XL.",
                    "🧪 [TESTS & QUALITÉ] Nouvelle suite de tests UiPolishAndAtmosphereV48UnitTest (238/238 tests verts, 0 warning Kotlin, 0 erreur Lint)."
                ),
                changesEn = listOf(
                    "🌌 [CRISP 3D WEATHER SKIES OVERHAUL] New 3D perspective AGSL shader (sculpted 4-octave fBm with crisp cloud rims) and vivid distinct palettes across all 11 weather scenes in Dark and Light modes: sunbeams & lens flare, sculpted cumulus, stratified mist & frost glints, crisp rain curtains + realistic glass beads, fractal lightning, rotating crystalline hexagonal snowflakes, and pinpoint stars with 4-point glints. Refined Liquid Glass translucency lets the sky shine through while keeping high contrast.",
                    "✨ [SMOOTH CARD FRAME TRANSITIONS] Added smooth height spring animations (IosMotion.SmoothFrameSizeSpring) on activity tabs (e.g. Gardening ↔ Running / Cycling) with a top-anchored score ring and 16 dp clipping to eliminate abrupt 1-frame snaps. Fixed the 12 dp gap jump in Climate Archives.",
                    "📏 [SLIM BARS & PROPORTIONS] Brought the 24h chart Temperature / Humidity / Rain legend back onto a single sleek row (FlowRow retained for XL font scale), slimmed the mode selector to 32 dp and scrub tooltip padding, restored MetricsGrid badge minFontSize values, removed oversized PollutantBadge height, and adjusted Pollen headers to 40 dp outside XL mode.",
                    "🧪 [TESTS & QUALITY] Added UiPolishAndAtmosphereV48UnitTest suite (238/238 tests passing, 0 Kotlin warnings, 0 Lint errors)."
                )
            ),
            VersionRelease(
                version = "4.7.2",
                buildNumber = 54,
                releaseDate = "25 Décembre 2026",
                releaseDateEn = "December 25, 2026",
                title = "Correctif Scroll CityTabBar & Proportions Fines v4.7.2",
                titleEn = "CityTabBar Scroll Fix & Slim Proportions v4.7.2",
                isMajor = false,
                changes = listOf(
                    "⚡ [SCROLL 120 HZ STABLE] Suppression de l'oscillation verticale à l'arrêt du défilement : la barre des villes devient une surcouche flottante animée uniquement sur GPU (graphicsLayer) au-dessus d'un conteneur de hauteur constante.",
                    "✨ [PROPORTIONS ÉPURÉES] Restauration des hauteurs fines sur la barre « vs normale mens. » de la carte Hero, la pilule Time-Travel, la barre des villes, les raccourcis rapides, le sélecteur Liquid Glass, le sélecteur de modèles et les puces compactes tout en préservant TalkBack et le mode police XL."
                ),
                changesEn = listOf(
                    "⚡ [STABLE 120 HZ SCROLL] Eliminated the vertical bounce loop when stopping a scroll: the city tab bar is now a floating GPU-only overlay (graphicsLayer) over a constant-height container.",
                    "✨ [SLIM PROPORTIONS] Restored sleek heights on the Hero \"vs monthly norm.\" footer bar, Time-Travel pill, city tab bar, quick-jump anchor bar, Liquid Glass selector, model selector, and compact inline chips while preserving TalkBack and XL font scaling."
                )
            ),
            VersionRelease(
                version = "4.7.1",
                buildNumber = 53,
                releaseDate = "25 Décembre 2026",
                releaseDateEn = "December 25, 2026",
                title = "Fiabilité Hors-Ligne, Modifier.Node & Modularité v4.7.1",
                titleEn = "Offline Reliability, Modifier.Node & Modularity v4.7.1",
                isMajor = false,
                changes = listOf(
                    "🛡️ [VIGILANCE HORS-LIGNE ROOM V3] Persistance locale des bulletins officiels Météo-France (MIGRATION_2_3, exportSchema = true) avec restauration automatique sous 30 min hors-ligne. Les positions GPS restent strictement exclues de Room.",
                    "🔄 [ALERTES RÉACTIVES AUX UNITÉS] Basculer °C ↔ °F, km/h ↔ mph ou hPa ↔ inHg met instantanément à jour les descriptions et badges des bannières d'alerte sans rappel réseau.",
                    "⚡ [COMPOSE MODIFIER.NODE] Migration complète de LiquidGlassAgslEffect et CardWeatherPhysics vers Modifier.Node (0 usage de Modifier.composed) pour un scroll 120 Hz encore plus léger.",
                    "🧩 [MODULARITÉ & TESTS] Extraction de CitySearchEngine, DeepSkyAndSpaceWeatherPanel, RainRadarTileController (noStore obligatoire), PollenHealthAnalyzer, NightSkyWindowScorer et WeatherCurvesMath. Ajout des previews debug étendues, tests HTTP réels, tests Compose instrumentés et correction du cache SDK 37.1 CI."
                ),
                changesEn = listOf(
                    "🛡️ [OFFLINE VIGILANCE ROOM V3] Persists official Météo-France bulletins locally (MIGRATION_2_3, exportSchema = true) with automatic restoration within the 30-minute offline window. GPS locations remain strictly excluded from Room.",
                    "🔄 [LIVE UNIT-REACTIVE ALERTS] Toggling °C ↔ °F, km/h ↔ mph, or hPa ↔ inHg immediately updates alert banner descriptions and badges without re-fetching.",
                    "⚡ [COMPOSE MODIFIER.NODE] Migrated LiquidGlassAgslEffect and CardWeatherPhysics from deprecated Modifier.composed to Modifier.Node for leaner 120 Hz scrolling.",
                    "🧩 [MODULARITY & TESTS] Extracted CitySearchEngine, DeepSkyAndSpaceWeatherPanel, RainRadarTileController (mandatory noStore), PollenHealthAnalyzer, NightSkyWindowScorer, and WeatherCurvesMath. Added expanded debug previews, real HTTP tests, Compose instrumented tests, and CI SDK 37.1 cache permission fix."
                )
            ),
            VersionRelease(
                version = "4.7.0",
                buildNumber = 52,
                releaseDate = "25 Décembre 2026",
                releaseDateEn = "December 25, 2026",
                title = "Audit 360° v4.7 — Fiabilité Hors-Ligne, Vie Privée GPS, Audio DSP & 120 Hz LTPO",
                titleEn = "360° Audit v4.7 — Offline Reliability, GPS Privacy, DSP Audio & 120 Hz LTPO",
                isMajor = true,
                changes = listOf(
                    "🛡️ [FIABILITÉ & VIE PRIVÉE GPS] Fallback hors-ligne Room réparé dans un contexte sain, isolation stricte des clés de cache par modèle/pays, tolérance GPS approximatif Android 12+ (≤ 10 km), mode no-store complet sur tuiles radar / VIIRS / vigilance GPS (redirections cross-origin bloquées) et allowlist APK GitHub durcie.",
                    "🎧 [AUDIO DSP, CYCLE DE VIE & WIDGETS] Lecture en arrière-plan préservée lors de la pause notification ou d'une perte de focus transitoire, suppression des courses critiques DSP/service (AtomicLong + IPC hors Main Thread), tuile Quick Settings conforme Android 14+ (PendingIntent) et retries WorkManager fiabilisés.",
                    "⚡ [FLUIDITÉ 120 HZ LTPO & ACCESSIBILITÉ] Rendu AGSL mis en cache et court-circuité au repos, flou d'arrière-plan limité aux modales, suppression du clignotement 60 ms du voyant audio, 100 % des composables skippables, cibles tactiles ≥ 48 dp, mise en page adaptative police XL (≥ 1,3×) et sémantique TalkBack complète.",
                    "🌌 [PRÉCISION ASTRONOMIE, CLIMAT & MODE SIMPLE] Correction des crépuscules lors des changements d'heure (DST), fenêtre nocturne d'hiver dynamique, compteurs pluie/soleil ERA5 indépendants, détection de pluie au jardinage > 12 h, parité horaire EN complète et vulgarisation intégrale du mode Simple.",
                    "🧪 [QUALITÉ & TESTS] Zéro warning Kotlin, zéro erreur Lint, 4 nouvelles suites de tests unitaires et Robolectric couvrant Room, DSP/FGS, LTPO/UI et calculs astronomiques/climatiques."
                ),
                changesEn = listOf(
                    "🛡️ [RELIABILITY & GPS PRIVACY] Fixed Room offline fallback in a healthy coroutine context, strict per-model/country cache key isolation, Android 12+ Approximate Location support (≤ 10 km), full no-store routing on GPS radar / VIIRS / vigilance requests (cross-origin redirects blocked), and hardened GitHub APK allowlist.",
                    "🎧 [DSP AUDIO, LIFECYCLE & WIDGETS] Background soundscape preserved on notification pause and transient audio-focus loss, eliminated DSP/service race conditions (AtomicLong + off-main-thread IPC), Android 14+ Quick Settings Tile PendingIntent compliance, and reliable WorkManager retries.",
                    "⚡ [120 HZ LTPO PERFORMANCE & A11Y] Cached and idle-short-circuited AGSL lens effect, backdrop blur restricted to modal overlays, removed 60 ms audio dot loop, 100% skippable composables, ≥ 48 dp touch targets, large-font (≥ 1.3×) adaptive layouts, and full TalkBack semantics.",
                    "🌌 [ASTRONOMY, CLIMATE & SIMPLE MODE PRECISION] Fixed ±1h DST twilight offset, dynamic winter night prime window, independent ERA5 rain/sun day counters, >12h gardening rain lookahead, full EN hour localization, and complete plain-language Simple mode parity.",
                    "🧪 [QUALITY & TESTS] Zero Kotlin warnings, zero Lint errors, and 4 new unit/Robolectric test suites covering Room, DSP/FGS, LTPO/UI, and astronomy/climate calculators."
                )
            ),
            VersionRelease(
                version = "4.6.0",
                buildNumber = 51,
                releaseDate = "25 Décembre 2026",
                releaseDateEn = "December 25, 2026",
                title = "Ergonomie & Modularité v4.6 — Barre haute épurée, Mode Simple repliable & Onboarding",
                titleEn = "Ergonomics & Modularity v4.6 — Clean Header, Collapsible Simple Mode & Onboarding",
                isMajor = true,
                changes = listOf(
                    "🎯 [EN-TÊTE AÉRÉ] Pilule d'actions réduite à 3 icônes (Son, Partage, Réglages) : le nom complet de la ville respire avec un chevron d'accès direct au gestionnaire de villes.",
                    "✨ [BARRE DES VILLES REPLIABLE & RETOUR EN HAUT] La barre des villes se replie en douceur au défilement et réapparaît lors du swipe horizontal ; toucher l'onglet actif remonte immédiatement en haut.",
                    "🪶 [MODE SIMPLE ÉPURÉ] Le sélecteur de modèles (Source auto) et les Archives ERA5 démarrent repliés en mode Simple et dépliés en mode Expert. Dernières formulations techniques (« écart au point de rosée », « nébulosité nocturne ») adaptées.",
                    "🚀 [ONBOARDING & PRESETS] Choix Simple / Expert intégré dès l'écran de bienvenue, et raccourcis « Essentiel » / « Complet » pour les sections dans les Réglages.",
                    "🧩 [ARCHITECTURE & OUTILLAGE] Découpage modulaire de WeatherScreen, WeatherTopBar et WeatherViewModel, script centralisé scripts/bump-version.ps1 et tests releaseHistory indépendants des index fixes."
                ),
                changesEn = listOf(
                    "🎯 [CLEANER HEADER] Action pill trimmed to 3 icons (Sound, Share, Settings) so full city names fit cleanly with a chevron tapping straight into the city manager.",
                    "✨ [COLLAPSIBLE CITY BAR & SCROLL-TO-TOP] City tabs collapse smoothly while scrolling down and reappear during horizontal swipes; tapping the active tab scrolls straight back to top.",
                    "🪶 [STREAMLINED SIMPLE MODE] Forecast model selector (Auto source) and ERA5 Climate Archives start collapsed in Simple mode and expanded in Expert mode. Remaining technical prose ('dew point spread', 'nighttime cloud cover') adapted.",
                    "🚀 [ONBOARDING & PRESETS] Simple / Expert choice built into the welcome onboarding, plus one-tap 'Essential' / 'Full' module presets in Settings.",
                    "🧩 [MODULAR ARCHITECTURE & TOOLING] Split WeatherScreen, WeatherTopBar, and WeatherViewModel into focused files, added scripts/bump-version.ps1, and made releaseHistory tests index-agnostic."
                )
            ),
            VersionRelease(
                version = "4.5.2",
                buildNumber = 50,
                releaseDate = "25 Décembre 2026",
                releaseDateEn = "December 25, 2026",
                title = "Audit v4.5.2 — Sécurité WMS, Partage Simple/Expert & CI déterministe",
                titleEn = "Audit v4.5.2 — WMS Security, Simple/Expert Share & Deterministic CI",
                isMajor = false,
                changes = listOf(
                    "🛡️ [SÉCURITÉ RADAR WMS] Validation stricte du paramètre ISO-8601 UTC (TIME=) dans RainViewerService.buildSatelliteCloudTileUrl afin de prévenir toute injection de paramètre de requête EUMETSAT.",
                    "✨ [PARTAGE SIMPLE ↔ EXPERT] Adaptation dynamique de la carte PNG partagée (WeatherShareHelper) au mode de terminologie actif : « Buée / rosée » en mode Simple et « Point rosée » en mode Expert (FR/EN).",
                    "🧪 [FIABILITÉ CI] Correction de la cause racine du flake de timing dans ExampleUnitTest.testStaleWhileRevalidate10MinuteTtl (horodatage de cache +1 ms dans le futur déclenchant la garde anti-dérive d'horloge)."
                ),
                changesEn = listOf(
                    "🛡️ [WMS RADAR SECURITY] Strict ISO-8601 UTC validation for the TIME= query parameter in RainViewerService.buildSatelliteCloudTileUrl to prevent EUMETSAT query-parameter injection.",
                    "✨ [SIMPLE ↔ EXPERT SHARE] Exported PNG share card (WeatherShareHelper) now adapts to the active terminology mode: 'Mist / dew' in Simple mode and 'Dew point' in Expert mode (FR/EN).",
                    "🧪 [CI RELIABILITY] Fixed root cause of the timing flake in ExampleUnitTest.testStaleWhileRevalidate10MinuteTtl (future +1 ms cacheTimestamp tripping the clock-skew guard)."
                )
            ),
            VersionRelease(
                version = "4.5.1",
                buildNumber = 49,
                releaseDate = "25 Décembre 2026",
                releaseDateEn = "December 25, 2026",
                title = "Audit complet v4.5.1 — Fiabilité, Sécurité & DateFormatCache",
                titleEn = "Full Audit v4.5.1 — Reliability, Security & DateFormatCache",
                isMajor = false,
                changes = listOf(
                    "🇫🇷 [VIGILANCE & GÉOCODAGE] Ajout explicite de countryCode = \"FR\" dans fetchFromFrenchGouvApi (geo.api.gouv.fr) pour garantir une détection cohérente du département et de la vigilance Météo-France dès l'ajout d'une ville française.",
                    "⚡ [PERF RADAR] Remplacement de l'allocation directe SimpleDateFormat dans RainRadarCard par DateFormatCache (ThreadLocal zéro-allocation) pour des frames encore plus fluides lors du changement de fuseau ou de langue.",
                    "🛡️ [AUDIT SÉCURITÉ & CONCURRENCE] Vérification intégrale de la couche réseau (HTTPS strict, bornes mémoire, XXE désactivé), des boucles withFrameNanos (cadence LTPO), de la localisation FR/EN et du mode Simple ↔ Expert."
                ),
                changesEn = listOf(
                    "🇫🇷 [WARNINGS & GEOCODING] Explicitly set countryCode = \"FR\" in fetchFromFrenchGouvApi (geo.api.gouv.fr) to ensure consistent French department and official Météo-France warning resolution when adding cities.",
                    "⚡ [RADAR PERF] Replaced direct SimpleDateFormat allocation in RainRadarCard with ThreadLocal DateFormatCache (zero-allocation) for smoother frame updates on timezone or language switches.",
                    "🛡️ [SECURITY & CONCURRENCY AUDIT] Full audit pass across networking (strict HTTPS, bounded payloads, XXE disabled), LTPO-paced withFrameNanos loops, FR/EN localization, and Simple ↔ Expert terminology mode."
                )
            ),
            VersionRelease(
                version = "4.5.0",
                buildNumber = 48,
                releaseDate = "25 Décembre 2026",
                releaseDateEn = "December 25, 2026",
                title = "Mode Simple & Expert v4.5 — Météo lisible pour tous",
                titleEn = "Simple & Expert Mode v4.5 — Clear Weather for Everyone",
                isMajor = true,
                changes = listOf(
                    "💬 [MODE SIMPLE PAR DÉFAUT] Tous les termes techniques sont remplacés par un langage clair et humain (FR/EN) : « Buée & Givre », « Brouillard & froid de vallée », « Aération & confort maison », « Normales de saison », « Part. fines / Poussières / Trafic », « Perturbation / Temps stable » et « Nuages • Direct ».",
                    "🧪 [SWITCH SIMPLE ↔ EXPERT] Nouveau sélecteur Liquid Glass persistant dans Paramètres → Affichage pour basculer instantanément entre le langage clair et les termes météo pro (QNH, point de rosée, EAQI, PM2.5/NO₂, Copernicus CAMS, ERA5, inversion thermique, EUMETSAT IR).",
                    "⚡ [INSTANTANÉ & RÉTROCOMPATIBLE] Propagation via CompositionLocal (LocalTerminologyMode) sans recharger les données ni perdre vos réglages."
                ),
                changesEn = listOf(
                    "💬 [SIMPLE MODE BY DEFAULT] Technical jargon is replaced with clear everyday wording (FR/EN): 'Mist & Frost', 'Valley Fog & Cold Pool', 'Home Ventilation & Comfort', 'Seasonal Normals', 'Fine part. / Dust / Traffic', 'Low / Steady', and 'Clouds • Live'.",
                    "🧪 [SIMPLE ↔ EXPERT SWITCH] New persistent Liquid Glass selector in Settings → Display to toggle instantly between clear wording and pro meteorology terms (QNH, dew point, EAQI, PM2.5/NO₂, Copernicus CAMS, ERA5, thermal inversion, EUMETSAT IR).",
                    "⚡ [INSTANT & SEAMLESS] Propagated via CompositionLocal (LocalTerminologyMode) with zero network reload or lost preferences."
                )
            ),
            VersionRelease(
                version = "4.4.1",
                buildNumber = 47,
                releaseDate = "25 Décembre 2026",
                releaseDateEn = "December 25, 2026",
                title = "Cohérence Design Liquid Glass v4.4.1",
                titleEn = "Liquid Glass Design Consistency v4.4.1",
                isMajor = false,
                changes = listOf(
                    "📐 [GRILLE 2×2 ÉQUILIBRÉE] Alignement exact des hauteurs (IntrinsicSize.Max + fillMaxHeight) sur Précipitations/Humidité et Point de rosée/Visibilité : le carré Visibilité est désormais identique aux autres (valeur 25 sp, badges pleine largeur harmonisés).",
                    "✨ [SURFACE LIQUID GLASS UNIFIÉE] Activation de Modifier.liquidGlassCard sur les cartes principales (Métriques, Courbes, Radar, 7 jours, Briefing, Pluie 1h, Pollen, Habitat/Forêt et Pied de page) pour des reflets spéculaires cohérents partout.",
                    "🎯 [RAYONS, ESPACEMENTS & PADDING] Échelle stricte 28 dp (Hero/Onboarding) / 22 dp (cartes dashboard) / 24 dp (modales & dialogs), espacements uniformisés à 12 dp, padding interne 16 dp et hauteur minimale adaptative sur les badges polluants."
                ),
                changesEn = listOf(
                    "📐 [BALANCED 2×2 GRID] Exact sibling height alignment (IntrinsicSize.Max + fillMaxHeight) across Precipitation/Humidity and Dew Point/Visibility: Visibility card now matches its siblings (25 sp readout, unified full-width status badges).",
                    "✨ [UNIFIED LIQUID GLASS SURFACE] Rolled out Modifier.liquidGlassCard across core cards (Metrics, Curves, Radar, 7-day, Briefing, Next-hour Rain, Pollen, Home/Forest, and Footer) for consistent specular highlights everywhere.",
                    "🎯 [RADII, SPACING & PADDING] Strict 28 dp (Hero/Onboarding) / 22 dp (dashboard cards) / 24 dp (modals & dialogs) corner scale, unified 12 dp spacing, 16 dp card padding, and adaptive min-height on pollutant badges."
                )
            ),
            VersionRelease(
                version = "4.4.0",
                buildNumber = 46,
                releaseDate = "25 Décembre 2026",
                releaseDateEn = "December 25, 2026",
                title = "Craft & Engine v4.4 — Verre AGSL Intégral, Flou Backdrop, Morphing Spatial, Haptique & R8",
                titleEn = "Craft & Engine v4.4 — Full AGSL Glass, Backdrop Blur, Spatial Morph, Haptics & R8",
                isMajor = true,
                changes = listOf(
                    "✨ [VERRE AGSL & FLOU BACKDROP] Réfraction optique Liquid Glass étendue, flou d'arrière-plan réel synchronisé et morphing spatial fluide des cartes et modales.",
                    "📳 [HAPTIQUE NATIVE] Retour haptique haute précision (permission VIBRATE) sur les sélecteurs, le curseur Voyage dans le Temps et les interactions clés.",
                    "⚡ [MOTEUR & CACHE DATES] Cache ThreadLocal DateFormatCache zéro-allocation sur l'assemblage météo, vigilance, radar et archives + préchauffage IO de Room et OkHttp/Moshi.",
                    "📦 [R8 & STABILITÉ COMPOSE] Shrinking de ressources optimisé R8, repackageclasses/allowaccessmodification et règles de stabilité Compose étendues pour des frames encore plus fluides."
                ),
                changesEn = listOf(
                    "✨ [AGSL GLASS & BACKDROP BLUR] Expanded Liquid Glass optical refraction, synced live backdrop blur, and fluid spatial morphing across cards and modals.",
                    "📳 [NATIVE HAPTICS] High-precision native haptic feedback (VIBRATE permission) on selectors, the Time-Travel scrubber, and key interactions.",
                    "⚡ [ENGINE & DATE CACHE] Zero-allocation ThreadLocal DateFormatCache across weather assembly, vigilance, radar, and archives plus off-main Room and OkHttp/Moshi warm-up.",
                    "📦 [R8 & COMPOSE STABILITY] Optimized R8 resource shrinking, repackageclasses/allowaccessmodification, and expanded Compose stability rules for smoother frames."
                )
            ),
            VersionRelease(
                version = "4.3.0",
                buildNumber = 45,
                releaseDate = "25 Décembre 2026",
                releaseDateEn = "December 25, 2026",
                title = "Craft v4.3 — Verre Optique AGSL, Physique des Cartes, Radar Fluide & APK Allégé",
                titleEn = "Craft v4.3 — AGSL Optical Glass, Card Physics, Fluid Radar & Slim APK",
                isMajor = true,
                changes = listOf(
                    "✨ [VERRE OPTIQUE AGSL] Lentille optique Liquid Glass accélérée GPU (réfraction convexe, dispersion chromatique RGB sur les bords courbes et éclat Fresnel directionnel, Android 13+ avec repli Canvas API 24–32).",
                    "🌧️ [PHYSIQUE DES CARTES] Physique météo sur l'arête supérieure des cartes phares : éclaboussures de pluie animées (RAIN_SPLASH), givre cristallin (FROST_RIM) et neige (SNOW_CAP) synchronisés avec le Voyage dans le Temps.",
                    "🛰 [RADAR FLUIDE] Crossfade radar/satellite advecté par le vent réel (vitesse 1×/2×) et légende d'intensité compacte bilingue FR/EN.",
                    "📦 [APK ALLÉGÉ] Migration vers les polices variables Google Fonts (Outfit & Plus Jakarta Sans, 2 fichiers TTF au lieu de 10) et suppression des 12 PNG mipmap-xxxhdpi redondants (~440,5 Ko économisés)."
                ),
                changesEn = listOf(
                    "✨ [AGSL OPTICAL GLASS] GPU-accelerated Liquid Glass optical lens (convex refraction, subtle RGB chromatic dispersion along curved edges, and directional Fresnel sheen on Android 13+ with Canvas fallback on API 24–32).",
                    "🌧️ [CARD PHYSICS] Weather surface physics along key cards' top edge: animated rain splashes (RAIN_SPLASH), crystalline frost rim (FROST_RIM), and snow cap (SNOW_CAP) synced with Time-Travel.",
                    "🛰 [FLUID RADAR] Wind-advected crossfade animation across radar/satellite time frames (1×/2× speed) and a compact bilingual FR/EN intensity legend.",
                    "📦 [SLIM APK] Migrated to official Google Fonts variable fonts (Outfit & Plus Jakarta Sans, 2 TTF files instead of 10) and removed 12 redundant mipmap-xxxhdpi PNGs (~440.5 KB saved)."
                )
            ),
            VersionRelease(
                version = "4.2.0",
                buildNumber = 44,
                releaseDate = "25 Décembre 2026",
                releaseDateEn = "December 25, 2026",
                title = "Architecture Modulaire v4.2 — Refactoring Pur & Maintenabilité",
                titleEn = "Modular Architecture v4.2 — Pure Refactoring & Maintainability",
                isMajor = true,
                changes = listOf(
                    "🧩 [ARCHITECTURE] Découpage modulaire sans régression de WeatherRepository (WeatherReportAssembler), MeteoFranceVigilanceService (VigilanceCapParser), NightSkyAstronomyEngine (NightSkyPhysicsCalculator) et AppVersionInfo (AppVersionLegacyHistory).",
                    "🚀 [DÉMARRAGE & NATIF] SplashScreen Android 12+, Baseline Profile ciblé, MediaSession lockscreen (lecture/pause/navigation) et BackHandler prédictif (enableOnBackInvokedCallback).",
                    "📱 [ADAPTATIF & TABLETTE] Layout adaptatif 2 colonnes (≥ 600 dp), plafonds de largeur sur les modales Liquid Glass et prise en charge grand texte (fontScale jusqu'à 2.0×).",
                    "🛡️ [FIABILITÉ & AUDIT] Durcissement complet post-audit : cibles tactiles, accessibilité TalkBack, localisation FR/EN intégrale, préservation à 100 % des API et couverture de tests."
                ),
                changesEn = listOf(
                    "🧩 [ARCHITECTURE] Pure zero-regression modular split of WeatherRepository (WeatherReportAssembler), MeteoFranceVigilanceService (VigilanceCapParser), NightSkyAstronomyEngine (NightSkyPhysicsCalculator), and AppVersionInfo (AppVersionLegacyHistory).",
                    "🚀 [STARTUP & NATIVE] Android 12+ SplashScreen, targeted Baseline Profile, lockscreen MediaSession (play/pause/skip), and predictive BackHandler (enableOnBackInvokedCallback).",
                    "📱 [ADAPTIVE & TABLET] 2-column adaptive layout (≥ 600 dp), max-width caps on Liquid Glass dialogs, and large-text support (fontScale up to 2.0×).",
                    "🛡️ [RELIABILITY & AUDIT] Full post-audit hardening: touch targets, TalkBack semantics, complete FR/EN localization, 100% preserved APIs, and unit test coverage."
                )
            ),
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
            )
        ) + AppVersionLegacyHistory.entries
    }
}
