# Plan de travail — Météo Méru

Document vivant de suivi des chantiers. **Mettre à jour à la fin de chaque session significative** pour garder une continuité immédiate d'un chat à l'autre.

## État courant
- **Dernière release publiée :** `v4.9.6` (Build `62`) — Audit complet arrière-plan 3D OpenGL ES 3.0 (VSync Choreographer, VBO orphaning, FBO ratio exact, flou modal 13-taps + `uBlurDim` + dirty-frame-on-demand, parallaxe Y alignée, reprise EGL transitoire, 10 aperçus 3D dont Heure dorée / Brouillard / Grêle / Nuit 0 % nuages), Audit audio Option A (boucles equal-power, anti-aliasing Butterworth 44,1→32 kHz, stéréo native oiseaux/grillons, anti-clic DSP, MediaSession sync) et hygiène technique (modularisation `WeatherCurvesCard`, `WeatherScreen`, `WeatherViewModel`).

## Terminé (v4.9.6 — Build 62 : Audit 3D OpenGL, Audit Audio Option A & Hygiène)
- [x] **Audit arrière-plan 3D (`WeatherGlShaders.kt`, `WeatherGlRenderer.kt`, `WeatherGlTextureView.kt`, `WeatherAtmosphere3DView.kt`, `WeatherScenePreviewPreset.kt`, `WeatherScreen.kt`)** : flou modal 13-taps + `uBlurDim` + rendu 1 frame à la demande en pause, VSync `Choreographer` + VBO orphaning + reset `dt`, FBO ratio exact (`computeExactAspectFboSize`), parallaxe Y unifiée, reprise EGL transitoire (`onGlSurfaceLost`), fix race `onSurfaceTextureDestroyed`, fix LTPO/Brush fallback Canvas, 10 aperçus 3D (`GOLDEN_HOUR`, `FOG`, `HAIL`, `NIGHT` 0/0/0) et `previewSunrise`/`previewSunset` isolés.
- [x] **Audit audio Option A (`WeatherAudioSampleBank.kt`, `WeatherDspEngine.kt`, `AudioWeatherManager.kt`, `WeatherSoundscapeService.kt`, `WeatherScreenSideEffects.kt`, `SettingsIconAndAudioSection.kt`)** : `MAX_THUNDER_SEC = 20`, `MAX_LOOP_SEC = 18`, stéréo native oiseaux/grillons, anti-aliasing Butterworth 44,1→32 kHz, normalisation stéréo liée, crossfade equal-power (`cos`/`sin`), fondus anti-clic DSP 35/120/300 ms, headroom tonnerre & head-shadowing symétrique, purge Early Reflections, resync `serviceIsPlaying` & `activeLayersSummary()`, `resolveSoundscapeWeatherInputs(...)` et sliders mixeur sans capture périmée.

## Terminé (Hygiène technique post-v4.9.5 : Modularisation & Docs)
- [x] **`WeatherCurvesCard.kt` (1 214 → 318 L)** : extraction de `WeatherCurvesControls.kt` (480 L : légende, tooltip, synthèse pied de carte) et `WeatherCurvesChartCanvas.kt` (559 L : gestes tactile/drag, courbes Bézier 2 couches, bulle magnétique, axes).
- [x] **`WeatherScreen.kt` (1 315 → 1 105 L)** : extraction des effets système/lifecycle dans `WeatherScreenSideEffects.kt` (180 L) et des 4 overlays flottants (`ScenePreviewResetPill`, `TimeTravelResetPill`, `EasterEggToastBanner`, `FloatingCityTabBarOverlay`) dans `WeatherScreenOverlays.kt` (475 L).
- [x] **`WeatherViewModel.kt` (1 282 → 1 215 L)** : extraction des orchestrations IO / batch / widget / cache dans `WeatherBatchOrchestrator.kt` (143 L).
- [x] **Documentation synchronisée** : `docs/WORKPLAN.md` et `docs/ARCHITECTURE.md` alignés sur `v4.9.5` (Build `61`, 130 fichiers Kotlin).

## Terminé (v4.9.5 — Build 61 : Audio Naturel CC0 Stéréo)
- [x] **Vrais enregistrements CC0 stéréo** : remplacement du vent synthétisé par `sfx_wind_bed.ogg` (`felix.blume` / Blanket, CC0 1.0) et ajout de `sfx_hail.ogg` (`Ylmir`, CC0 1.0) pour grêle/grésil (9 OGG Vorbis dans `res/raw/`). Décodage stéréo natif (`windLoopRight`) et crossfade de boucle étendu de `60 ms` à **`450 ms`** (`WeatherAudioSampleBank.kt`, `docs/AUDIO_CREDITS.md`).
- [x] **Zéro son robotique / métallique** : remplacement des oscillateurs sinusoïdaux gouttes/vitre/grêle par des transitoires de bruit filtré organiques, suppression du retard fixe `11 ms` (comb-filter) sur le tonnerre, désactivation de la réverb extérieure, amortissement relevé abri, retrait du filtre sifflant `2100 Hz` neige, vent modulé par random-walk organique (92 % sample terrain), et suppression du fallback 8-bit oiseaux/grillons pendant le décodage OGG (`isSampleBankLoading`).

## Terminé (v4.9.4 — Build 60 : Bordures Douces, Soleil Pur & Framerate 60–120 Hz)
- [x] **Bordures & transitions** : contraste `liquidGlassCard` adouci (`GlassCardBorder`, `specularHighlightAlpha`), reflet vertical uniforme sur `LiquidGlassSegmentedBar` / `QuickJumpAnchorBar` (plus d'éclair gauche/droite au switch) et teinte d'icône animée sur `OutdoorActivityPlannerCard`.
- [x] **Soleil pur & netteté** : `SUNNY_DAY` forcé à `0 %` de nuages (sombre, clair & aperçu Soleil), flou de scroll restreint à Neige/Brouillard, FBO volumétrique rehaussé à `480 px`.
- [x] **Performance** : court-circuit idle réactivé sur `LiquidGlassOpticalLensNode`, découplage OpenGL Pass 1 (nuages en cache 30 fps) vs Pass 2+3 (pluie/gouttes/éclairs 60 fps), raymarch adaptatif 8–10 étapes.

## Terminé (v4.9.3 — Build 59 : Déblocage Animations/GL, Top Bar Fluide & Liquid Glass Chromé)
- [x] **Déblocage `isPowerSaveMode`** : l'économiseur de batterie Android ne coupe plus les animations Compose ni OpenGL ES 3.0 (il réduit simplement la cadence GL via `powerSaveModeFlow`). Statut temps réel `WeatherGlEngineStatus` affiché dans Paramètres.
- [x] **Top Bar sans cassure** : `TopAppBar` passé en `Color.Transparent`, ligne de 1 dp supprimée, `TopHeaderAtmosphericScrim` aligné sur `ext.headerBackground`.
- [x] **Liquid Glass chromé & courbes** : biseau diagonal prismatique/chromé et reflet diagonal sur `liquidGlassCard`, animation de tracé `WeatherCurvesCard` étendue de `0 %` à `100 %` sur `380 ms`.

## Terminé (v4.9.2 — Build 58 : Fiabilisation OpenGL ES 3.0, Nuages 3D & Aperçu Live)
- [x] **OpenGL ES 3.0 & nuages** : fallback `EGL_OPENGL_ES2_BIT` + logs `Log.e`, recalibrage complet de `evaluateCloudDensity()` / `evaluateCloudDensityFast()` (contraste Perlin-Worley étendu, profil vertical post-seuil, éclairage lunaire nocturne), flou GPU natif 9-tap dans Pass 2 (`uBlurAmount`).
- [x] **Liquid Glass & aperçu 3D** : translucidité cartes/header recalibrée WCAG (`GlassCardBackground` 65 %, `GlassCardBackgroundLight` 77 %), lecture Snapshot fixée dans `LiquidGlassOpticalLensNode`, pilule active `QuickJumpAnchorBar` translucide, sélecteur live `WeatherScenePreviewPreset` (Réel, Soleil, Nuages 3D, Pluie 3D, Orage, Neige 3D, Nuit).

## Terminé (v4.9.1 — Build 57 : Correctifs Perf OpenGL ES 3.0 & Audio)
- [x] **OpenGL ES 3.0 perf & cycle de vie (`001961d`)** : démontage asynchrone sans `join()` UI (`WeatherGlTextureView.kt`, `WeatherGlRenderer.kt`), rendu immédiat frame 0 + suppression overdraw fallback (`WeatherAtmosphere3DView.kt`), FBO 1/3 résolution, `sharedNoiseLutBytes`, `evaluateCloudDensityFast`, raymarch adaptatif 10–12 étapes (`WeatherGlShaders.kt`), cadence `20 fps` hors Hero (`WeatherScreen.kt`), clamp traits pluie proche caméra et garde buffer éclairs.
- [x] **Audio non bloquant & décodeur OGG sécurisé (`001961d`)** : `sampleLoaderScope` dédié + retry si échec (`AudioWeatherManager.kt`), recalcul `maxSourceSamples`/`maxInterleaved` sur `INFO_OUTPUT_FORMAT_CHANGED` et `MAX_EMPTY_POLLS = 500` (`WeatherAudioSampleBank.kt`).
- [x] **Tests & Lint** : 3 nouveaux tests dans `VisualOverhaulV49UnitTest.kt` (**259/259 tests verts**, 0 warning Kotlin, `lintDebug` : 0 erreur / 0 warning).

## Terminé (v4.9.0 — Build 56 : OpenGL ES 3.0, Liquid Glass, Audio Hybride & Soleil/Lune 3D)
- [x] **Moteur météo OpenGL ES 3.0 (`gl-atmosphere-engine`)** : `WeatherGlShaders.kt`, `WeatherGlRenderer.kt`, `WeatherGlTextureView.kt` dans `TextureView` (LUT tileable 256×256, nuages volumétriques 3D raymarchés 14 étapes, pluie/grêle/neige en perspective 3D, gouttes réfractives `uSceneTex` stick-slip, cycle de vie EGL sans fuite, fallback Canvas nettoyé).
- [x] **Restauration Liquid Glass (`liquid-glass-restore`)** : lentille optique AGSL active en permanence au repos (`LiquidGlassAgslEffect.kt`, cache 0-alloc), reflets spéculaires Fresnel/caustiques (`CardSurfaceModifier.kt`), flou de fond au scroll restauré (`WeatherScreen.kt`, `4.dp` hors Hero) et translucidité calibrée (`Color.kt`).
- [x] **Refonte Audio Hybride (enregistrements réels CC0/CC BY 4.0 + DSP 4 couches amélioré)** : ajout de 8 ressources OGG Vorbis dans `app/src/main/res/raw/` (~1,6 Mo, crédits dans `docs/AUDIO_CREDITS.md`), nouveau décodeur asynchrone hors Main Thread `WeatherAudioSampleBank.kt` (`MediaExtractor`/`MediaCodec` + downmix/resample 32 kHz + crossfade boucle 60 ms + fallback DSP automatique), orage immédiat (1,0–2,2 s au lieu de 4–14 s, intervalles 6–15 s / 8–20 s, synchro `thunderEnabled` pour rafales ≥ 65 km/h + pluie ≥ 1,5 mm, spectre audibles sur haut-parleur smartphone), pluie stéréo décorrelée, grêle en clics filtrés bruits courts, vent avec bruissement de feuillage (`1,4–3,2 kHz`), oiseaux phrasés réels (1,0–2,5 s init) et grillons stéréo. Suite `AudioSoundscapeUnitTest` enrichie.
- [x] **Courbes thermiques 7 paliers & Humidité violette (`thermal-curves-palette`)** : `WeatherCurvesMath.kt` (`-5 °C` bleu foncé → `34 °C` rouge, `buildThermalGradientStops`), `WeatherCurvesCard.kt` (légende dégradée, Humidité `#C084FC` / `#7E22CE` pointillée en Combinée, pleine en Humidité).
- [x] **Soleil & Lune 2.5D/3D photoréalistes (`celestial-icons-upgrade`)** : `SunMoonEphemerisCard.kt` en `.liquidGlassCard`, orbes d'en-tête/horizon/arc 2.5D, `MiniSculptedMoonBadge` et Lune 3D argentée réaliste (`AstroNightSkyComponents.kt`, `AstroNightSkyCard.kt`).
- [x] **Audit GPU & Tests (`verifier-v49`)** : correction des `pow(neg, 2.0)` NaN (GLSL & AGSL), mapping contraste Clair `#FACC15`/`#C084FC`, gardes anti-NaN simulateurs 3D/gouttes, et suite `VisualOverhaulV49UnitTest.kt` (256/256 tests verts, 0 warning Kotlin, 0 erreur Lint).

## Terminé (v4.8.0 — Build 55 : Refonte Ciels 3D, Cadres Fluides & Barres Compactes)
- [x] **Refonte arrière-plans météo (`atmosphere-overhaul`)** : `AtmosphereAgslShader.kt` (projection perspective 3D, fBm 4 octaves, bords nets, palettes vives Sombre/Clair pour les 11 scènes), `AtmosphereParticles.kt`, `AtmosphereSceneRenderers.kt`, `WeatherAtmosphere3DView.kt` (soleil & rayons, brume stratifiée, pluie nette + gouttes réalistes, flocons hexagonaux cristallins rotatifs, étoiles nettes), et `Color.kt` (translucidité Liquid Glass affinée).
- [x] **Transitions de cadres fluides (`frame-transitions`)** : `SmoothAnimations.kt` (`SmoothFrameSizeSpring`, `animateSize = true` dans `directionalTabTransition`), `OutdoorActivityPlannerCard.kt` (`Alignment.TopStart`, anneau ancré en haut, clip `16.dp`), `SettingsDialog.kt` (`animateSize = false`), et fix du saut de `12.dp` dans `ClimateArchiveCard.kt`.
- [x] **Barres compactes & badges (`compact-ui`)** : `WeatherCurvesCard.kt` (légende sur 1 ligne hors XL, sélecteur `32.dp`, tooltip compact), `MetricsGrid.kt` (`minFontSize` restauré, `PollutantBadge` sans `heightIn(min = 44.dp)`), et `PollenAllergyCard.kt` (en-têtes `40.dp` hors XL).
- [x] **Vérification (`verifier-v48`)** : `UiPolishAndAtmosphereV48UnitTest.kt` (238/238 tests verts, 0 warning Kotlin, 0 erreur Lint).

## Terminé (v4.7.2 — Build 54 : Correctifs UI & Scroll)
- [x] **Suppression de l'oscillation au scroll (`WeatherScreen.kt`, `WeatherCityPage.kt`)** : passage d'un `Column { AnimatedVisibility(CityTabBar); PullToRefreshBox(weight(1f)) }` à un `Box` à hauteur constante avec `PullToRefreshBox(fillMaxSize())` et `CityTabBar` flottante animée uniquement sur GPU (`graphicsLayer`).
- [x] **Restauration des proportions fines** : suppression des hauteurs minimales `48.dp` superflues sur les barres et puces compactes (`WeatherHeroCard.kt`, `CityTabBar.kt`, `QuickJumpAnchorBar.kt`, `LiquidGlassSelector.kt`, `ModelSelectorBar.kt`, `WeatherCurvesCard.kt`, `HourlyForecastRow.kt`, `WelcomeOnboardingDialog.kt`, `PollenAllergyCard.kt`) tout en préservant TalkBack et la police XL.

## Terminé (v4.7.1 — Build 53 : Vague d'ingénierie post-v4.7.0)
- [x] **Room hors-ligne vigilance, `exportSchema = true` & alertes réactives (`room-alerts`)** : Room v3 (`MIGRATION_2_3`, schéma versionné `app/schemas/fr.meteomeru.app.data.local.AppDatabase/3.json`), persistance de la vigilance officielle Météo-France en cache Room non-GPS restaurée hors-ligne uniquement dans la fenêtre 30 min (`OFFLINE_CACHE_MAX_AGE_MS`), champs physiques structurés + `localizedMetricBadge(units)`/`localizedDescription(units)` consommés par `AlertBannerCard` pour bascule métrique ↔ impérial instantanée, et suite `RoomVigilanceAndHttpOrchestrationUnitTest` avec serveur HTTP JDK 21 réel (302, payload surdimensionné/chunked, gzip-bomb, fallback Room HTTP 500/`IOException`).
- [x] **Migration `Modifier.composed` → `Modifier.Node` & suite `@Preview` étendue (`modifier-previews`)** : `LiquidGlassAgslEffect.kt` (`LayoutModifierNode`) et `CardWeatherPhysics.kt` (`DrawModifierNode` + `CompositionLocalConsumerModifierNode`) migrés sans aucune occurrence de `Modifier.composed`, 12 nouvelles `@Preview` debug ajoutées dans `WeatherCorePreviews.kt` (16 au total, couvrant cartes avancées et dialogues en Clair/Sombre, Simple/Expert, 360/600 dp, police 1,35×), et suite `ModifierNodesAndPreviewsUnitTest`.
- [x] **Modularisation cartes/moteurs, `androidTest` & fix cache SDK CI (`modular-cards`, `modular-large-ci`)** : extractions de `CitySearchEngine.kt` (`CityFavoritesDialog` 1 232 → 945 L), `DeepSkyAndSpaceWeatherPanel.kt` (`ClimateArchiveCard` 1 293 → 596 L), `RainRadarTileController.kt` (`RainRadarCard` 1 400 → 1 080 L & `RainRadarFullscreenDialog` 1 121 → 808 L, `noStore` obligatoire), `PollenHealthAnalyzer.kt` (`PollenAllergyCard` 1 501 → 931 L), `NightSkyWindowScorer.kt` (`NightSkyAstronomyEngine` 1 505 → 1 032 L) et `WeatherCurvesMath.kt` (`WeatherCurvesCard` 1 306 → 1 179 L) ; ajout des tests Compose instrumentés `WeatherCoreComposeInstrumentedTest.kt` ; correction des permissions `${SDK_ROOT}/platforms` + cache clé `v2` dans `.github/workflows/android-ci.yml` et `.github/workflows/release-apk.yml`.

## Terminé (Audit 360° v4.7.0 — Build 52)
- [x] **Données, Réseau & Sécurité (`data-sec`)** : fallback Room hors-ligne dans un contexte non annulé, alignement `expectedSource` (cache cycle + Room), TTL `lastSuccessfulReportsByCityId`, GPS approximatif Android 12+ (`≤ 10 km`), classification GPS frontalière sécurisée, `noStore` complet sur tuiles radar / VIIRS / vigilance GPS (redirections cross-origin désactivées), CAP stale → `Failure`, unités impériales dans les alertes physiques, allowlist APK stricte `github.com/Amine2772/Meteo/releases/download/*.apk`, compteurs ERA5 pluie/soleil indépendants, VIIRS 404 isolé par `(année, tuile)`, `updateDashboardModules` cold-start atomique, purge `shared_weather`, `app/lint.xml` valide.
- [x] **Audio DSP, Cycle de vie & Workers (`audio-lifecycle`)** : `MeteoQuickSettingsTileService` API 34+ (`PendingIntent`), survie de la lecture audio en arrière-plan (`MainActivity`/`MeteoApplication`/pause notification/focus transitoire), `engineGeneration` `AtomicLong`, `serviceStarted` synchronisé via `onDestroy`, IPC hors Main Thread, DSP `fadeOutGain` sans data race, sous-titres FR génériques, `WeatherAlertWorker` retry sur cache + purge Room + fuseau horaire ville, `WeatherNotificationScheduler` sérialisé via `Mutex`, `WeatherViewModel` annulation des jobs au changement de langue & synchro widget sur suppression favori.
- [x] **Performance 120 Hz LTPO, UI Core & A11y (`perf-ui-core`)** : short-circuit + cache quantifié AGSL au repos, `dynamicSkyBackdropBlur` restreint aux overlays, pause atmosphère sur swipe/scroll, fix race deep-link `AppNavigationBus`, hystérésis `CityTabBar`, fin de boucle 60 ms dans `WeatherTopBar`, `SideEffect` pour la langue, 100 % des composables skippables, `dewPoint ≤ temperature` en Time-Travel, formatage horaire EN (`DailyForecastSection`, `WindCompassView`), mode Simple sans jargon (`WeatherHeroCard`), empilement `MetricsGrid` à `fontScale ≥ 1,3×`, cibles tactiles ≥ 48 dp, 0 erreur Lint (`SuspiciousIndentation`, `WrongConstant`, `ConfigurationScreenWidthHeight`).
- [x] **Astronomie, Cartes Domaine & Accessibilité (`cards-domain-a11y`)** : crépuscules DST évalués au midi solaire, fenêtre nocturne d'hiver dynamique sans doublon DST, cœur galactique tropical sud, `resolveCityTimeZone` généralisé, `ClimateArchiveCard` (garde début de mois, barres proratisées, `liquidGlassCard` 22 dp, `observedRainDaysCount`/`observedSunDaysCount`), `OutdoorActivityPlannerCard` (lookahead pluie > 12 h, gardes `isFinite()`), `isMeruOrEsches` durci, vulgarisation Simple mode intégrale (`AirQuality`, `Pollen`, `Radar`, `Settings`, `ModelSelectorBar`), 7 switches `Settings` unifiés `Role.Switch`, KTX `toUri()`/`createBitmap()`.
- [x] **Nouvelles suites de tests v4.7** : `RoomAndDataAuditV47UnitTest`, `LifecycleAudioWorkerV47UnitTest`, `PerfAndCoreUiV47UnitTest`, `DomainAndCardsAuditV47UnitTest`.

## Terminé (passes DX, Qualité & Audit — post-v4.6.0)
- [x] Installation locale **headless** Android SDK (`cmdline-tools\latest` + `platforms;android-37.1`) — aucun téléphone requis pour compiler/tester.
- [x] Génération de `gradlew.bat` (Gradle `9.9.4`) et création de `local.properties` (gitignoré) + variables utilisateur `JAVA_HOME` / `ANDROID_HOME`.
- [x] Script de contrôle rapide `scripts/preflight.ps1` (version, secrets Git, `.semantics`, LTPO `withFrameNanos`, `SimpleDateFormat`, `Thread.sleep`, sécurité réseau/Manifest/XXE, `Text(...)` FR en dur) + options `-Test`, `-Filter`, `-Fast`, `-ComposeMetrics`.
- [x] Hook Git local `.githooks/pre-push` (`core.hooksPath=.githooks`) lançant `scripts/preflight.ps1` avant chaque push.
- [x] Fix du test Windows Robolectric `SecurityAndAuditV42UnitTest.weatherShareHelper_sanitizesPathTraversalCityIdAndHandlesHostileStrings` (contournement propre du séparateur `\`/`/` dans `FileProvider.SimplePathStrategy` tout en gardant toutes les assertions de sécurité actives) → **182/182 verts en local**.
- [x] Nettoyage des **111 warnings Kotlin** (`runSuspendQuietly`, `@OptIn(ExperimentalCoroutinesApi::class)`, nulls/casts/elvis, `@Suppress("DEPRECATION")` documentés) + `app/lint.xml` + métriques de stabilité Compose optionnelles (`-PenableComposeMetrics=true`).
- [x] Suite de `@Preview` Compose dans `app/src/debug/java/fr/meteomeru/app/ui/previews/WeatherCorePreviews.kt` (zéro impact release APK).
- [x] Documentation vivante : `docs/ARCHITECTURE.md` et `docs/WORKPLAN.md`.
- [x] Skills : `.agents/skills/meteo-meru-dev/SKILL.md`, `.agents/skills/meteo-meru-audit/SKILL.md` + mise à jour de `GEMINI.md`.
- [x] Découpage d'`ExampleUnitTest.kt` (3 816 L → 5 suites + `TestWeatherFixtures.kt`), `HomeAndForestSection.kt` (1 730 L → 4 fichiers) et extraction de `RainRadarArrivalBadge.kt`.
- [x] Optimisation GitHub Actions CI (cache `platforms;android-37.1` + check version `bump-version.ps1 -CheckOnly`).
- [x] Rafraîchissement des docs (`README.md`, `CONTRIBUTING.md`, `docs/PLAY_STORE_RELEASE.md`).

## Backlog priorisé

### Technique / Modularité
- [x] Découper `ui/screens/WeatherScreen.kt`, `ui/screens/WeatherViewModel.kt` et `ui/components/WeatherCurvesCard.kt` *(fait post-v4.9.5)*
- [ ] Découper progressivement les derniers fichiers > 1 000 L si de nouvelles fonctionnalités les enrichissent :
  - `ui/components/RainRadarCard.kt` (1 080 L), `ui/components/NightSkyAstronomyEngine.kt` (1 032 L)
- [ ] Ajouter un test dédié pour les nouvelles options du script `bump-version.ps1` ou un check CI de stabilité Compose si besoin.

### Publication Google Play
- [ ] Finaliser la décision d'`applicationId` (`com.aistudio.meteomeru.vjklra` vs `fr.meteomeru.app`) avant le tout premier upload `.aab` (cf. `docs/PLAY_STORE_RELEASE.md`).
- [ ] Préparer les captures d'écran Play Store FR/EN et la fiche store.

### Produit / Idées futures
- *(À compléter selon les prochaines demandes utilisateur)*

## Décisions & repères
- **Java local** : toujours pointer `JAVA_HOME` sur `C:\Program Files\Java\jdk-21.0.11` (le shim Oracle `javapath\java.exe` peut se bloquer dans la sandbox).
- **CI GitHub Actions** : reste l'autorité finale pour `testDebugUnitTest`, `lintVitalRelease`, R8 `assembleRelease` et signature `apksigner` des releases.
- **Release process** : voir `.agents/skills/meteo-meru-release/SKILL.md` et `scripts/bump-version.ps1`.
