# Plan de travail — Météo Méru

Document vivant de suivi des chantiers. **Mettre à jour à la fin de chaque session significative** pour garder une continuité immédiate d'un chat à l'autre.

## État courant
- **Dernière release publiée :** `v4.6.0` (Build `51`) — ergonomie aérée, barre haute 3 icônes, mode Simple repliable, onboarding Simple/Expert, presets Essentiel/Complet, découpage initial `WeatherScreen` / `WeatherTopBar` / `WeatherViewModel`.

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
