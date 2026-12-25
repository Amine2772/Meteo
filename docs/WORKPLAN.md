# Plan de travail — Météo Méru

Document vivant de suivi des chantiers. **Mettre à jour à la fin de chaque session significative** pour garder une continuité immédiate d'un chat à l'autre.

## État courant
- **Dernière release publiée :** `v4.6.0` (Build `51`) — ergonomie aérée, barre haute 3 icônes, mode Simple repliable, onboarding Simple/Expert, presets Essentiel/Complet, découpage initial `WeatherScreen` / `WeatherTopBar` / `WeatherViewModel`.

## Terminé (session DX & productivité — post-v4.6.0)
- [x] Installation locale **headless** Android SDK (`cmdline-tools\latest` + `platforms;android-37.1`) — aucun téléphone requis pour compiler/tester.
- [x] Génération de `gradlew.bat` (Gradle `9.9.4`) et création de `local.properties` (gitignoré) + variables utilisateur `JAVA_HOME` / `ANDROID_HOME`.
- [x] Script de contrôle rapide `scripts/preflight.ps1` (alignement version, secrets Git, `.semantics`, LTPO `withFrameNanos`, `SimpleDateFormat`, `Thread.sleep`, + options `-Test` / `-Assemble` / `-Full`).
- [x] Documentation vivante : `docs/ARCHITECTURE.md` et `docs/WORKPLAN.md`.
- [x] Skill `.agents/skills/meteo-meru-dev/SKILL.md` + mise à jour de `GEMINI.md` (Section 5 locale + CI).
- [x] Découpage d'`ExampleUnitTest.kt` (3 816 L) en suites ciblées + `TestWeatherFixtures.kt`.
- [x] Optimisation GitHub Actions CI (cache `platforms;android-37.1` + check version `bump-version.ps1 -CheckOnly` dans `android-ci.yml`).
- [x] Rafraîchissement des docs (`README.md`, `CONTRIBUTING.md`, `docs/PLAY_STORE_RELEASE.md`).

## Backlog priorisé

### Technique / Modularité
- [ ] Découper progressivement les plus gros fichiers UI restants (>1 000 L) :
  - `ui/components/HomeAndForestSection.kt` (1 681 L)
  - `ui/components/NightSkyAstronomyEngine.kt` (1 419 L)
  - `ui/components/RainRadarCard.kt` (1 363 L)
  - `ui/components/PollenAllergyCard.kt` (1 357 L)
  - `ui/components/WeatherCurvesCard.kt` (1 211 L)
  - `ui/screens/WeatherViewModel.kt` (1 182 L) & `ui/screens/WeatherScreen.kt` (1 173 L)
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
