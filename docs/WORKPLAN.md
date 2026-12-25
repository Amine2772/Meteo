# Plan de travail — Météo Méru

Document vivant de suivi des chantiers. **Mettre à jour à la fin de chaque session significative** pour garder une continuité immédiate d'un chat à l'autre.

## État courant
- **Dernière release publiée :** `v4.7.0` (Build `52`) — audit 360° complet (sécurité/vie privée GPS, fiabilité hors-ligne Room, Audio DSP & cycle de vie FGS, Android 14+ Tile, 120 Hz LTPO & accessibilité TalkBack/fontScale ≥ 1,3×, précision astronomie/climat/jardinage, mode Simple intégral FR/EN, 0 warning Kotlin, 0 erreur Lint).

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
- [ ] Découper progressivement les plus gros fichiers UI restants (>1 000 L) :
  - `ui/components/NightSkyAstronomyEngine.kt` (1 419 L)
  - `ui/components/RainRadarCard.kt` (~1 360 L)
  - `ui/components/PollenAllergyCard.kt` (1 357 L)
  - `ui/components/WeatherCurvesCard.kt` (1 211 L)
  - `ui/screens/WeatherViewModel.kt` (1 274 L) & `ui/screens/WeatherScreen.kt` (1 222 L)
- [ ] Ajouter un test dédié pour les nouvelles options du script `bump-version.ps1` ou un check CI de stabilité Compose si besoin.

### Publication Google Play
- [ ] Finaliser la décision d'`applicationId` (`com.aistudio.meteomeru.vjklra` vs `fr.meteomeru.app`) avant le tout premier upload `.aab` (cf. `docs/PLAY_STORE_RELEASE.md`).
- [ ] Préparer les captures d'écran Play Store FR/EN et la fiche store.

### Produit / Idées futures
- *(À compléter selon les prochaines demandes utilisateur)*

## Décisions & repères
- **Java local** : toujours pointer `JAVA_HOME` sur `C:\Program Files\Java\jdk-21.0.11` (le shim Oracle `javapath\java.exe` peut se bloquer dans la sandbox).
- **Point connu Windows Robolectric** : `SecurityAndAuditV42UnitTest.weatherShareHelper_sanitizesPathTraversalCityIdAndHandlesHostileStrings` retourne `false` sur Windows (à investiguer côté `FileProvider` / séparateur `\` vs `/` — passe sur Linux CI).
- **CI GitHub Actions** : reste l'autorité finale pour `testDebugUnitTest`, `lintVitalRelease`, R8 `assembleRelease` et signature `apksigner` des releases.
- **Release process** : voir `.agents/skills/meteo-meru-release/SKILL.md` et `scripts/bump-version.ps1`.
