---
name: meteo-meru-dev
description: >-
  Standard development workflow and reusable recipes for Météo Méru (Android /
  Jetpack Compose). Use this skill when adding features, preferences, UI cards,
  bug fixes, refactors, or unit/Robolectric tests in the Météo Méru repository.
---

# Météo Méru — Workflow de Développement

## 1. Démarrage de session
Avant d'explorer l'arborescence à l'aveugle :
1. Lire `docs/ARCHITECTURE.md` (carte des packages et points d'entrée).
2. Lire `docs/WORKPLAN.md` (état courant, backlog, décisions).
3. Respecter les règles de `GEMINI.md` (sécurité, bilingue FR/EN, Mode Simple/Expert, LTPO 120 Hz, PowerShell 5.1).

## 2. Recettes rapides

### Ajouter une préférence / option utilisateur
1. Déclarer la clé, la valeur par défaut et les accesseurs dans `util/WeatherPreferencesManager.kt`.
2. Exposer le contrôle dans `ui/components/SettingsDialog.kt` et/ou la section adaptée de `ui/components/settings/Settings*.kt`.
3. Mettre à jour les presets « Essentiel » / « Complet » (et `WelcomeOnboardingDialog.kt` si pertinent).
4. Ajouter les libellés FR et EN via `AppStrings.tr(...)` (et adapter `WeatherTerminologyMode` si terme technique).
5. Ajouter un test unitaire / Robolectric couvrant la valeur par défaut et les modes `SIMPLE` / `EXPERT`.

### Ajouter ou modifier une carte UI
1. Design **Liquid Glass** : `cornerRadius = 22.dp` sur les cartes principales, contraste lisible en thèmes Clair et Sombre (notamment sur modales sombres).
2. **Bilingue & Simple/Expert** : toute chaîne via `AppStrings.tr(...)` / `tr(...)` et respect de `WeatherTerminologyMode` (défaut `SIMPLE`).
3. **Compose 120 Hz / LTPO** :
   - Extraire `tr(...)`, `term(...)`, `isExpertTerminology()` dans un `val` **avant** toute lambda non-`@Composable` comme `Modifier.semantics { ... }`.
   - Différer les lectures d'états animés haute fréquence dans `graphicsLayer { }`, `onDrawWithContent { }` ou `placeWithLayer { }`.
   - Toute boucle `while (...)` contenant `withFrameNanos` doit respecter le pacing LTPO (`delay(...)`).
   - Utiliser `DateFormatCache` (jamais `SimpleDateFormat(` direct).

### Écrire ou mettre à jour des tests (JVM / Robolectric)
1. Réutiliser `createTestSampleReport(...)` depuis `app/src/test/java/fr/meteomeru/app/TestWeatherFixtures.kt`.
2. Placer le test dans la suite thématique correspondante (`WeatherCoreAndFormattersUnitTest`, `RepositoryCacheAndViewModelUnitTest`, `AstronomyAndAtmosphereUnitTest`, `VigilancePollenAndOutdoorUnitTest`, `AudioSoundscapeUnitTest`, ou un fichier `V*UnitTest.kt`).
3. Sous Robolectric (CI en `en_US`), initialiser `WeatherPreferencesManager.init(ctx)`, `setAppLanguage(ctx, AppLanguage.FRENCH)` et `AppStrings.currentLanguage = AppLanguage.FRENCH` dans `@Before` et restaurer dans `@After`.
4. Dans les dépôts factices SWR/cache, utiliser des timestamps strictement dans le passé (`System.currentTimeMillis() - 10L + n`).
5. Ne jamais utiliser `Thread.sleep` ni d'index fixe dans `AppVersionInfo.releaseHistory` (utiliser `associateBy { it.version }`).

## 3. Vérification avant push (local, sans téléphone requis)
- Contrôle statique rapide (< 1 s) :
  ```powershell
  powershell -ExecutionPolicy Bypass -File scripts/preflight.ps1
  ```
- Test ciblé rapide :
  ```powershell
  $env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.11'; $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  .\gradlew.bat testDebugUnitTest --tests "fr.meteomeru.app.MonTest" --no-daemon
  ```
- Contrôle complet (statique + tous les tests unitaires & Robolectric) :
  ```powershell
  powershell -ExecutionPolicy Bypass -File scripts/preflight.ps1 -Test
  ```
- Pour une release ou avant merge final : pousser sur `main` et vérifier `Android CI` (`lintVitalRelease` + R8 `assembleRelease`) via `gh run watch`.

## 4. Clôture de session
- Mettre à jour `docs/WORKPLAN.md` (éléments terminés, nouveaux suivis).
- Mettre à jour `docs/ARCHITECTURE.md` si des fichiers/packages ont été ajoutés, déplacés ou supprimés.
