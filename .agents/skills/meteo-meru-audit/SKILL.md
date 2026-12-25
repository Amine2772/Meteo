---
name: meteo-meru-audit
description: >-
  Structured 7-pillar pre-release and quality audit checklist for Météo Méru
  (security, concurrency/SWR, 120 Hz Compose stability, Liquid Glass UI & a11y,
  FR/EN & Simple/Expert parity, tests, and R8/CI). Use whenever auditing,
  reviewing, or hardening the Météo Méru codebase before a release.
---

# Météo Méru — Grille d'Audit (7 Piliers)

## 1. Sécurité & Secrets
- [ ] Aucun secret, keystore (`my-upload-key.jks`), `local.properties` ou `.env` suivi/stagé dans Git.
- [ ] `android:usesCleartextTraffic="false"` et `android:exported="false"` sur `WeatherSoundscapeService` et les composants internes.
- [ ] Zéro URL `http://` en dur dans `data/api/`.
- [ ] Protection XXE active (`FEATURE_PROCESS_DOCDECL = false` / `disallow-doctype-decl`) dans `VigilanceCapParser.kt`.
- [ ] Validation stricte de tout paramètre externe injecté dans une URL (ex. regex ISO-8601 UTC pour `&TIME=` dans `RainViewerService.kt`).
- [ ] `FLAG_IMMUTABLE` sur tous les `PendingIntent`, sanitisation nom de fichier + confinement `FileProvider` dans `WeatherShareHelper.kt`.

## 2. Concurrence, Cache SWR & Résilience
- [ ] Aucune ingestion silencieuse de `CancellationException` : utiliser `runSuspendCatching` / `runSuspendQuietly` dans les coroutines (jamais `runCatching` nu dans une fonction `suspend`).
- [ ] Isolation stricte du cache SWR par ville et par modèle ; déduplication des requêtes in-flight.
- [ ] Changement rapide de ville annule la sélection obsolète sans empoisonner un rafraîchissement manuel (`forceRefresh`).
- [ ] Bornes mémoire & timeouts réseau cohérents sur tous les clients HTTP.

## 3. Compose 120 Hz, LTPO & Stabilité
- [ ] Zéro boucle `while` contenant `withFrameNanos` sans pacing LTPO (`delay(...)` / intervalle adaptatif).
- [ ] Zéro allocation `SimpleDateFormat(` hors `DateFormatCache.kt`.
- [ ] Lectures d'états animés haute fréquence différées dans `graphicsLayer { }`, `onDrawWithContent { }` ou `placeWithLayer { }`.
- [ ] Lancer `powershell -ExecutionPolicy Bypass -File scripts/preflight.ps1 -ComposeMetrics` et vérifier l'absence de classes modèles instables non inscrites dans `app/compose_stability.conf`.

## 4. Liquid Glass UI, Adaptatif & Accessibilité
- [ ] Cartes principales cohérentes (`cornerRadius = 22.dp`), pas d'artefact blanc en haut des bulles.
- [ ] Contraste lisible en thèmes **Clair** et **Sombre** (y compris modales sombres comme Qualité de l'air).
- [ ] Vérifier les rendus `@Preview` (`app/src/debug/java/fr/meteomeru/app/ui/previews/WeatherCorePreviews.kt`) en `360 dp`, `600 dp` (2 colonnes) et `fontScale ≥ 1.3f`.
- [ ] Zéro appel `@Composable` (`tr()`, `term()`, `isExpertTerminology()`) dans `.semantics { }` (extraire en `val` avant).

## 5. Bilingue FR/EN & Mode Simple / Expert
- [ ] Toute chaîne visible existe en **FR et EN** (`AppStrings.tr(...)` / `tr(...)`).
- [ ] Aucun `Text("...")` français en dur.
- [ ] `WeatherTerminologyMode` (défaut `SIMPLE`) respecté sur **tous** les écrans et sur les exports (`WeatherShareHelper`).

## 6. Qualité Code & Tests
- [ ] `powershell -ExecutionPolicy Bypass -File scripts/preflight.ps1 -Test` → **0 erreur statique**, **0 warning Kotlin**, **100 % des tests verts**.
- [ ] Tests Robolectric FR : init synchrone `AppLanguage.FRENCH` dans `@Before` + restauration dans `@After`.
- [ ] Aucun `Thread.sleep` dans `app/src/test/`, timestamps SWR strictement dans le passé, assertions d'historique par `versionName`.

## 7. R8, Lint & Release CI
- [ ] `lintVitalRelease` & `assembleRelease` (R8 + `optimizedResourceShrinking`) verts en CI GitHub Actions.
- [ ] Vérification d'alignement version (`scripts/bump-version.ps1 -Version X.Y.Z -Build N -CheckOnly`).
- [ ] Pour publier un APK signé, suivre `.agents/skills/meteo-meru-release/SKILL.md`.
