# Architecture — Météo Méru

Carte synthétique du dépôt (**v4.9.5 / Build 61** + modularisation post-v4.9.5, 130 fichiers Kotlin en `main`) pour orienter rapidement chaque session de développement sans ré-explorer tout l'arbre source.

## Structure des packages (`app/src/main/java/fr/meteomeru/app/`)

| Package | Fichiers | Rôle |
| :--- | :---: | :--- |
| *(racine)* | 2 | `MeteoApplication.kt` (init global, préchauffage IO), `MainActivity.kt` (`SplashScreen`, edge-to-edge, permissions) |
| `data/api/` | 8 | Clients HTTP publics sans clé API (Open-Meteo, Météo-France/MeteoAlarm CAP, RainViewer/EUMETSAT/NASA GIBS, ERA5/NOAA SWPC, World Atlas VIIRS) et recherche de villes (`CitySearchEngine.kt`) |
| `data/local/` | 3 | Room SQLite (`AppDatabase.kt` v3 + `MIGRATION_1_2`/`MIGRATION_2_3`, `WeatherCacheDao.kt`, `WeatherCacheEntity.kt`) — cache SWR + vigilance officielle hors-ligne (≤ 30 min) isolé par ville et modèle, schémas exportés dans `app/schemas/` |
| `data/model/` | 4 | Modèles immuables (`WeatherData.kt` avec alertes structurées/unités réactives, `CityLocation.kt`), historique des versions (`AppVersionInfo.kt`, `AppVersionLegacyHistory.kt`) |
| `data/repository/` | 3 | `IWeatherRepository.kt`, `WeatherRepository.kt` (SWR, TTL 10 min, déduplication, vigilance Room hors-ligne), `WeatherReportAssembler.kt` |
| `ui/screens/` | 11 | Orchestration UI, pager multi-villes, barre haute, overlays (`WeatherScreenOverlays.kt`), effets système (`WeatherScreenSideEffects.kt`), orchestration batch IO (`WeatherBatchOrchestrator.kt`), layout adaptatif 2 colonnes (`≥ 600 dp`) |
| `ui/components/` | 37 | Cartes météo, prévisions, courbes (`WeatherCurvesCard`, `WeatherCurvesControls`, `WeatherCurvesChartCanvas`, `WeatherCurvesMath`), radar (`RainRadarCard`, `RainRadarArrivalBadge`), pollens (`PollenAllergyCard`, `PollenHealthAnalyzer`), qualité de l'air, planning activités, archives ERA5 (`ClimateArchiveCard`), favoris (`CityFavoritesDialog`), onboarding, réglages, accueil/forêt (`HomeAndForestCalculators`, `ThermalInversionCard`, `HomeComfortCard`, `ForestTrailsCard`) |
| `ui/components/astro/` | 7 | Carte du ciel nocturne, éphémérides, profil Bortle/VIIRS, calculs physiques astronomiques, scoring des fenêtres nocturnes (`NightSkyWindowScorer.kt`), ciel profond & météo spatiale (`DeepSkyAndSpaceWeatherPanel.kt`) |
| `ui/components/atmosphere/` | 7 | Moteur OpenGL ES 3.0 (`WeatherGlShaders`, `WeatherGlRenderer`, `WeatherGlTextureView`), présets d'aperçu 3D live & statut GL (`WeatherScenePreviewPreset`), shaders AGSL 3D, particules météo, renderers de scènes ciel |
| `ui/components/radar/` | 3 | Plein écran radar hybride (`RainRadarFullscreenDialog.kt`), contrôleur partagé de tuiles/cache (`RainRadarTileController.kt`) & utilitaires de projection/tuiles (`RainRadarHelpers.kt`) |
| `ui/components/settings/` | 3 | Sections de `SettingsDialog` (apparence, icône/audio, alertes/à propos) |
| `ui/components/weathericon/` | 3 | Icônes météo animées modulaires |
| `ui/theme/` | 3 | Palette Liquid Glass, thèmes clair/sombre, typographie variable (`Outfit`, `Plus Jakarta Sans`) |
| `ui/util/` | 9 | Shaders Liquid Glass AGSL (`Modifier.Node`), flou backdrop, physique météo des cartes (`Modifier.Node`), haptique, animations `IosMotion`, formateurs |
| `util/` | 15 | Localisation FR/EN + terminologie Simple/Expert, préférences, favoris, partage PNG, mise à jour GitHub, capteurs, réseau |
| `util/audio/` | 4 | Moteur Audio hybride CC0/CC-BY (`WeatherAudioSampleBank`, 9 OGG Vorbis dont vent stéréo & grêle, crossfade 450 ms) + DSP Pro 4 couches 32 kHz, modèles de scènes sonores, `WeatherSoundscapeService` (`ForegroundService`) |
| `widget/` | 4 | Widget Jetpack Glance v2, receiver, Quick Settings Tile, updater |
| `worker/` | 4 | Alertes locales WorkManager, notifications, préférences & planification |

## Points d'entrée par besoin

| Besoin | Fichiers clés |
| :--- | :--- |
| **Ajouter une préférence / un preset** | `util/WeatherPreferencesManager.kt` → `ui/components/SettingsDialog.kt` → `ui/components/settings/Settings*.kt` → `ui/components/WelcomeOnboardingDialog.kt` (si onboarding) |
| **Traductions FR/EN & Mode Simple/Expert** | `util/AppLocalization.kt` (`AppStrings.tr(...)`, `WeatherTerminologyMode`) • Export PNG : `util/WeatherShareHelper.kt` |
| **État écran & rafraîchissement** | `ui/screens/WeatherViewModel.kt`, `ui/screens/WeatherBatchOrchestrator.kt`, `ui/screens/WeatherScreen.kt`, `ui/screens/WeatherScreenSideEffects.kt`, `ui/screens/WeatherCityPage.kt`, `ui/screens/CityPagerScrollCoordinator.kt` |
| **Barre haute & navigation rapide** | `ui/screens/WeatherTopBar.kt`, `ui/screens/QuickJumpAnchorBar.kt`, `ui/screens/WeatherScreenOverlays.kt` |
| **Tableau de bord & sections** | `ui/screens/WeatherDashboardContent.kt`, `ui/screens/DashboardSectionLayout.kt` |
| **Données, cache SWR, schémas Room & alertes** | `data/repository/WeatherRepository.kt`, `data/repository/WeatherReportAssembler.kt`, `data/local/AppDatabase.kt`, `data/local/WeatherCacheDao.kt`, `app/schemas/`, `ui/components/AlertBannerCard.kt` |
| **APIs, recherche & sécurité réseau/XML** | `data/api/OpenMeteoApi.kt`, `data/api/CitySearchEngine.kt`, `data/api/RainViewerService.kt` (validation `isoUtcTime`), `data/api/MeteoFranceVigilanceService.kt`, `data/api/VigilanceCapParser.kt` (`FEATURE_PROCESS_DOCDECL = false`), `data/api/ClimateAndSpaceHelper.kt`, `data/api/LightPollutionAtlasService.kt` |
| **Radar pluie / satellite** | `ui/components/RainRadarCard.kt`, `ui/components/radar/RainRadarFullscreenDialog.kt`, `ui/components/radar/RainRadarTileController.kt`, `ui/components/radar/RainRadarHelpers.kt`, `ui/components/RainNextHourCard.kt` |
| **Courbes & Pollens** | `ui/components/WeatherCurvesCard.kt`, `ui/components/WeatherCurvesControls.kt`, `ui/components/WeatherCurvesChartCanvas.kt`, `ui/components/WeatherCurvesMath.kt`, `ui/components/PollenAllergyCard.kt`, `ui/components/PollenHealthAnalyzer.kt` |
| **Astronomie, climat & météo spatiale** | `ui/components/NightSkyAstronomyEngine.kt`, `ui/components/astro/NightSkyWindowScorer.kt`, `ui/components/astro/DeepSkyAndSpaceWeatherPanel.kt`, `ui/components/ClimateArchiveCard.kt`, `ui/components/AstroSpotMapCard.kt`, `ui/components/astro/*` |
| **Atmosphère 3D & Liquid Glass (`Modifier.Node`)** | `ui/components/WeatherAtmosphere3DView.kt`, `ui/components/atmosphere/*`, `ui/util/LiquidGlassAgslEffect.kt`, `ui/util/BackdropBlurEffect.kt`, `ui/util/CardWeatherPhysics.kt`, `ui/util/MotionPolicy.kt` |
| **Audio DSP 32 kHz** | `util/AudioWeatherManager.kt`, `util/WeatherSoundscapeManager.kt`, `util/audio/WeatherDspEngine.kt`, `util/audio/SoundscapeModels.kt`, `util/audio/WeatherSoundscapeService.kt` |
| **Widget & notifications** | `widget/MeteoMeruGlanceWidget.kt`, `widget/WeatherWidgetUpdater.kt`, `worker/WeatherAlertWorker.kt`, `worker/WeatherNotificationScheduler.kt` |
| **Formatage de dates zéro-alloc** | `util/DateFormatCache.kt` (`ThreadLocal` — jamais `SimpleDateFormat(` ailleurs) |
| **Versioning & releases** | `data/model/AppVersionInfo.kt`, `scripts/bump-version.ps1`, `.github/workflows/release-apk.yml` |
| **Tests unitaires, Robolectric & instrumentés** | `app/src/test/java/fr/meteomeru/app/` (fixtures partagées : `TestWeatherFixtures.kt`, HTTP/Room : `RoomVigilanceAndHttpOrchestrationUnitTest.kt`, Modifier.Node/Previews : `ModifierNodesAndPreviewsUnitTest.kt`) • `app/src/androidTest/java/fr/meteomeru/app/WeatherCoreComposeInstrumentedTest.kt` |
| **Previews Compose (debug uniquement)** | `app/src/debug/java/fr/meteomeru/app/ui/previews/WeatherCorePreviews.kt` (16 `@Preview` : cartes principales, radar, climat, pollens, activités, courbes/prévisions, dialogues AQI/favoris/réglages — Clair/Sombre, Simple/Expert, 360/600 dp, police 1,35×) |
| **Outillage, Lint & CI** | `scripts/preflight.ps1` (`-Test`, `-Filter`, `-Fast`, `-ComposeMetrics`), `.githooks/pre-push`, `app/lint.xml`, `gradlew.bat`, `.github/workflows/*` |

## Conventions clés
- **Liquid Glass** : cartes principales en `cornerRadius = 22.dp`, contraste lisible sur modales sombres.
- **Compose 120 Hz / LTPO** : pas de `tr()`/`term()` dans `.semantics { }` ; toute boucle `withFrameNanos` doit respecter le pacing LTPO (`delay(...)`).
- **Tests Robolectric** : initialiser de manière synchrone la locale `AppLanguage.FRENCH` dans `@Before` et restaurer dans `@After` ; timestamps SWR strictement dans le passé ; assertions d'historique par `versionName` (jamais par index fixe).
