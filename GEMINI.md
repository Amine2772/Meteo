# Météo Méru — Règles du projet

> **Repères rapides (à lire en début de session)** : [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) (carte des packages et points d'entrée), [docs/WORKPLAN.md](docs/WORKPLAN.md) (plan de travail vivant), [.agents/skills/meteo-meru-dev/SKILL.md](.agents/skills/meteo-meru-dev/SKILL.md) (recettes de dev), [.agents/skills/meteo-meru-audit/SKILL.md](.agents/skills/meteo-meru-audit/SKILL.md) (audit 7 piliers) et [.agents/skills/meteo-meru-release/SKILL.md](.agents/skills/meteo-meru-release/SKILL.md) (procédure de release).

## 1. Sécurité & Secrets
- Ne jamais commiter, modifier, afficher ni exposer `my-upload-key.jks` ou tout secret/mot de passe de signature.
- Ne jamais désactiver les protections réseau ou XML (`usesCleartextTraffic="false"`, `FEATURE_PROCESS_DOCDECL = false`, allowlists HTTPS strictes).
- Valider strictement tout paramètre injecté dans une URL externe (ex. `isoUtcTime` validé par regex ISO-8601 UTC `^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$` avant ajout à `&TIME=` dans `RainViewerService.kt`).
- Conserver `FLAG_IMMUTABLE` sur tous les `PendingIntent` et `android:exported="false"` sur les services internes (ex. `WeatherSoundscapeService`).

## 2. Bilingue FR/EN & Mode Simple / Expert
- Toute chaîne visible par l'utilisateur doit exister en **français et en anglais** (`AppStrings.tr(...)` / `tr(...)`).
- Respecter **`WeatherTerminologyMode`** (défaut : `SIMPLE`) sur tous les écrans **et** sur les exports (ex. passer `LocalTerminologyMode.current` à `WeatherShareHelper`).
- En tests unitaires, vérifier explicitement le comportement `SIMPLE` et `EXPERT` (ne pas supposer qu'un libellé expert est affiché par défaut).

## 3. Compose 120 Hz / LTPO & Design
- Ne jamais appeler une fonction `@Composable` (`tr(...)`, `term(...)`, `isExpertTerminology()`) à l'intérieur d'une lambda non-`@Composable` comme `Modifier.semantics { ... }` : toujours extraire la valeur dans un `val` avant.
- Différer la lecture des états animés haute fréquence dans `graphicsLayer { }`, `onDrawWithContent { }` ou `placeWithLayer { }` pour éviter les recompositions plein écran.
- Ne jamais utiliser de boucle `while (true) { withFrameNanos { ... } }` non-pacée : respecter le pacing LTPO (`delay(16L)` / `delay(32L)`) pour préserver l'autonomie et éviter `AppNotIdleException` sous Espresso/Robolectric.
- Respecter la cohérence visuelle Liquid Glass (cartes principales en `cornerRadius = 22.dp`, pas de fine barre blanche artefactuelle en haut des bulles, contraste lisible sur les modales sombres comme Qualité de l'air).

## 4. Tests unitaires & Robolectric
- Les runners GitHub Actions utilisent la locale `en_US`. Tout test Robolectric qui vérifie du texte français doit initialiser de façon synchrone `WeatherPreferencesManager.init(ctx)`, `setAppLanguage(ctx, AppLanguage.FRENCH)` et `AppStrings.currentLanguage = AppLanguage.FRENCH` dans `@Before` et restaurer l'état dans `@After`.
- Sous Robolectric, `MediaSession.controller.playbackState` peut retourner `null` : prévoir le fallback de lecture sur `mPlaybackState` si nécessaire.
- Dans les dépôts factices de tests SWR/cache, utiliser des timestamps strictement dans le passé (ex. `System.currentTimeMillis() - 10L + n`) pour éviter les revalidations flaky liées à un `ageMs < 0`.
- Ne pas utiliser `Thread.sleep` dans les tests.
- Préférer les assertions par `versionName` (et l'ordre strict des `buildNumber`) plutôt que des index fixes dans `AppVersionInfo.releaseHistory` lors de la mise à jour ou de l'ajout de tests.

## 5. Environnement Windows & CI
- Shell hôte : **Windows PowerShell 5.1** (enchaîner avec `;` et vérifier `$LASTEXITCODE` ; ne jamais utiliser `&&`, `||` ni des utilitaires POSIX).
- **Java local** : pointer `JAVA_HOME` sur `C:\Program Files\Java\jdk-21.0.11` (le shim Oracle `javapath\java.exe` peut se bloquer dans la sandbox).
- **Vérification locale (sans téléphone requis)** : utiliser `powershell -ExecutionPolicy Bypass -File scripts/preflight.ps1` (contrôle statique < 1 s) puis `scripts/preflight.ps1 -Test` (ou `.\gradlew.bat testDebugUnitTest --tests "..." --no-daemon`) avant de pousser.
- **Autorité finale CI** : GitHub Actions (`Android CI`) reste la validation finale pour `testDebugUnitTest`, `lintVitalRelease`, build R8 `assembleRelease` et signature `apksigner` des releases.
