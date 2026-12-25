# Architecture — Météo Méru

Carte synthétique du dépôt (**v4.7.0 / Build 52**, 111 fichiers Kotlin en `main`) pour orienter rapidement chaque session de développement sans ré-explorer tout l'arbre source.

## Structure des packages (`app/src/main/java/fr/meteomeru/app/`)

| Package | Fichiers | Rôle |
| :--- | :---: | :--- |
| *(racine)* | 2 | `MeteoApplication.kt` (init global, préchauffage IO), `MainActivity.kt` (`SplashScreen`, edge-to-edge, permissions) |
| `data/api/` | 7 | Clients HTTP publics sans clé API : Open-Meteo, Météo-France/MeteoAlarm CAP, RainViewer/EUMETSAT/NASA GIBS, ERA5/NOAA SWPC, World Atlas VIIRS |
| `data/local/` | 3 | Room SQLite (`AppDatabase.kt`, `WeatherCacheDao.kt`, `WeatherCacheEntity.kt`) — cache SWR isolé par ville et modèle |
| `data/model/` | 4 | Modèles immuables (`WeatherData.kt`, `CityLocation.kt`), historique des versions (`AppVersionInfo.kt`, `AppVersionLegacyHistory.kt`) |
| `data/repository/` | 3 | `IWeatherRepository.kt`, `WeatherRepository.kt` (SWR, TTL 10 min, déduplication), `WeatherReportAssembler.kt` |
| `ui/screens/` | 9 | Orchestration UI, pager multi-villes, barre haute, overlays, layout adaptatif 2 colonnes (`≥ 600 dp`) |
| `ui/components/` | 33 | Cartes météo, prévisions, radar (`RainRadarCard`, `RainRadarArrivalBadge`), pollens, qualité de l'air, planning activités, archives ERA5, onboarding, réglages, accueil/forêt (`HomeAndForestCalculators`, `ThermalInversionCard`, `HomeComfortCard`, `ForestTrailsCard`) |
| `ui/components/astro/` | 5 | Carte du ciel nocturne, éphémérides, profil Bortle/VIIRS, calculs physiques astronomiques |
| `ui/components/atmosphere/` | 3 | Shaders AGSL 3D, particules météo, renderers de scènes ciel |
| `ui/components/radar/` | 2 | Plein écran radar hybride & utilitaires de projection/tuiles |
| `ui/components/settings/` | 3 | Sections de `SettingsDialog` (apparence, icône/audio, alertes/à propos) |
| `ui/components/weathericon/` | 3 | Icônes météo animées modulaires |
| `ui/theme/` | 3 | Palette Liquid Glass, thèmes clair/sombre, typographie variable (`Outfit`, `Plus Jakarta Sans`) |
| `ui/util/` | 9 | Shaders Liquid Glass AGSL, flou backdrop, physique météo des cartes, haptique, animations `IosMotion`, formateurs |
| `util/` | 15 | Localisation FR/EN + terminologie Simple/Expert, préférences, favoris, partage PNG, mise à jour GitHub, capteurs, réseau |
| `util/audio/` | 3 | Moteur Audio DSP Pro 32 kHz, modèles de scènes sonores, `WeatherSoundscapeService` (`ForegroundService`) |
| `widget/` | 4 | Widget Jetpack Glance v2, receiver, Quick Settings Tile, updater |
| `worker/` | 4 | Alertes locales WorkManager, notifications, préférences & planification |

## Points d'entrée par besoin

| Besoin | Fichiers clés |
| :--- | :--- |
| **Ajouter une préférence / un preset** | `util/WeatherPreferencesManager.kt` → `ui/components/SettingsDialog.kt` → `ui/components/settings/Settings*.kt` → `ui/components/WelcomeOnboardingDialog.kt` (si onboarding) |
| **Traductions FR/EN & Mode Simple/Expert** | `util/AppLocalization.kt` (`AppStrings.tr(...)`, `WeatherTerminologyMode`) • Export PNG : `util/WeatherShareHelper.kt` |
| **État écran & rafraîchissement** | `ui/screens/WeatherViewModel.kt`, `ui/screens/WeatherScreen.kt`, `ui/screens/WeatherCityPage.kt`, `ui/screens/CityPagerScrollCoordinator.kt` |
| **Barre haute & navigation rapide** | `ui/screens/WeatherTopBar.kt`, `ui/screens/QuickJumpAnchorBar.kt`, `ui/screens/WeatherScreenOverlays.kt` |
| **Tableau de bord & sections** | `ui/screens/WeatherDashboardContent.kt`, `ui/screens/DashboardSectionLayout.kt` |
| **Données, cache SWR & modèles météo** | `data/repository/WeatherRepository.kt`, `data/repository/WeatherReportAssembler.kt`, `data/local/AppDatabase.kt`, `data/local/WeatherCacheDao.kt` |
| **APIs & sécurité réseau/XML** | `data/api/OpenMeteoApi.kt`, `data/api/RainViewerService.kt` (validation `isoUtcTime`), `data/api/MeteoFranceVigilanceService.kt`, `data/api/VigilanceCapParser.kt` (`FEATURE_PROCESS_DOCDECL = false`), `data/api/ClimateAndSpaceHelper.kt`, `data/api/LightPollutionAtlasService.kt` |
| **Radar pluie / satellite** | `ui/components/RainRadarCard.kt`, `ui/components/radar/RainRadarFullscreenDialog.kt`, `ui/components/radar/RainRadarHelpers.kt`, `ui/components/RainNextHourCard.kt` |
| **Astronomie & météo spatiale** | `ui/components/NightSkyAstronomyEngine.kt`, `ui/components/AstroSpotMapCard.kt`, `ui/components/astro/*` |
| **Atmosphère 3D & Liquid Glass** | `ui/components/WeatherAtmosphere3DView.kt`, `ui/components/atmosphere/*`, `ui/util/LiquidGlassAgslEffect.kt`, `ui/util/BackdropBlurEffect.kt`, `ui/util/CardWeatherPhysics.kt`, `ui/util/MotionPolicy.kt` |
| **Audio DSP 32 kHz** | `util/AudioWeatherManager.kt`, `util/WeatherSoundscapeManager.kt`, `util/audio/WeatherDspEngine.kt`, `util/audio/SoundscapeModels.kt`, `util/audio/WeatherSoundscapeService.kt` |
| **Widget & notifications** | `widget/MeteoMeruGlanceWidget.kt`, `widget/WeatherWidgetUpdater.kt`, `worker/WeatherAlertWorker.kt`, `worker/WeatherNotificationScheduler.kt` |
| **Formatage de dates zéro-alloc** | `util/DateFormatCache.kt` (`ThreadLocal` — jamais `SimpleDateFormat(` ailleurs) |
| **Versioning & releases** | `data/model/AppVersionInfo.kt`, `scripts/bump-version.ps1`, `.github/workflows/release-apk.yml` |
| **Tests unitaires & Robolectric** | `app/src/test/java/fr/meteomeru/app/` (fixtures partagées : `TestWeatherFixtures.kt`) |
| **Previews Compose (debug uniquement)** | `app/src/debug/java/fr/meteomeru/app/ui/previews/WeatherCorePreviews.kt` (Clair/Sombre, Simple/Expert, 360/600 dp, police XL) |
| **Outillage, Lint & CI** | `scripts/preflight.ps1` (`-Test`, `-Filter`, `-Fast`, `-ComposeMetrics`), `.githooks/pre-push`, `app/lint.xml`, `gradlew.bat`, `.github/workflows/*` |

## Conventions clés
- **Liquid Glass** : cartes principales en `cornerRadius = 22.dp`, contraste lisible sur modales sombres.
- **Compose 120 Hz / LTPO** : pas de `tr()`/`term()` dans `.semantics { }` ; toute boucle `withFrameNanos` doit respecter le pacing LTPO (`delay(...)`).
- **Tests Robolectric** : initialiser de manière synchrone la locale `AppLanguage.FRENCH` dans `@Before` et restaurer dans `@After` ; timestamps SWR strictement dans le passé ; assertions d'historique par `versionName` (jamais par index fixe).
