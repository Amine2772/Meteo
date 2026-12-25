---
name: meteo-meru-release
description: >-
  Guides version bumps, multi-file alignment, GitHub Actions CI verification,
  and signed APK releases for the Météo Méru Android repository. Use this skill
  whenever preparing, tagging, verifying, or publishing a new Météo Méru release.
---

# Météo Méru — Procédure de Release & APK Signé

## Prérequis
- Vérifier que l'arbre git est propre (`git status --short`) et sur `main`.
- Ne jamais commiter ni exposer `my-upload-key.jks` ou des secrets de signature.
- Utiliser la syntaxe **Windows PowerShell 5.1** (`;` + `$LASTEXITCODE`).

## Étape 1 — Incrémenter la version et aligner tous les fichiers
Pour une nouvelle version `vX.Y.Z` et un `buildNumber` séquentiel `N` (toujours `N = précédent + 1`) :
1. `app/build.gradle.kts` (`versionCode`, `versionName`)
2. `app/src/main/java/fr/meteomeru/app/data/model/AppVersionInfo.kt` (ajouter l'entrée en tête de `releaseHistory` avec changelog FR/EN et `buildNumber = N`)
3. `.github/workflows/release-apk.yml` (vérifier la version/tag par défaut si référencée)
4. Documentation : `README.md`, `SECURITY.md`, `PRIVACY_POLICY.md`, `privacy-policy.html`
5. Tests d'historique et de version :
   - `app/src/test/java/fr/meteomeru/app/ExampleUnitTest.kt` (mettre à jour les assertions de version et **tous** les index `releaseHistory[...]` concernés avant de pousser)
   - `app/src/test/java/fr/meteomeru/app/ApiContractParserUnitTest.kt`
   - `app/src/test/java/fr/meteomeru/app/V43CraftUpgradesUnitTest.kt`
   - `app/src/test/java/fr/meteomeru/app/V44EngineAndCraftUnitTest.kt`
   - `app/src/test/java/fr/meteomeru/app/V45TerminologyModeUnitTest.kt`

## Étape 2 — Contrôles rapides pré-push
Avant `git push`, vérifier par recherche :
- Aucune référence résiduelle involontaire à l'ancien numéro de version dans les fichiers listés ci-dessus.
- Aucun appel `@Composable` (`tr(`, `term(`) ajouté dans une lambda `.semantics { }`.
- Aucune nouvelle boucle `withFrameNanos` sans pacing `delay(...)`.
- `git status --short` ne contient ni `my-upload-key.jks` ni fichier temporaire.

## Étape 3 — Push `main` et validation `Android CI`
1. Commiter et pousser sur `origin/main`.
2. Suivre le workflow `Android CI (Debug Tests + Release Lint & R8)` :
   ```powershell
   gh run list --repo Amine2772/Meteo --branch main --limit 3
   gh run watch <RUN_ID> --repo Amine2772/Meteo
   ```
3. En cas d'échec, inspecter les logs avec :
   ```powershell
   gh run view <RUN_ID> --repo Amine2772/Meteo --log-failed
   ```
   Corriger la cause racine avant de passer à l'étape suivante.

## Étape 4 — Taguer et publier l'APK signé
Uniquement une fois `Android CI` au vert (`conclusion: success`) sur le commit cible :
1. Créer et pousser le tag annoté :
   ```powershell
   git tag -a vX.Y.Z -m "Release vX.Y.Z (Build N)"; git push origin vX.Y.Z
   ```
2. Suivre le workflow `Release Signed APK (GitHub Releases)` :
   ```powershell
   gh run list --repo Amine2772/Meteo --limit 3
   gh run watch <RELEASE_RUN_ID> --repo Amine2772/Meteo
   ```
3. Vérifier la release publiée et ses assets (`MeteoMeru-vX.Y.Z.apk` + `.sha256`, `isDraft: false`, `isPrerelease: false`) :
   ```powershell
   gh release view vX.Y.Z --repo Amine2772/Meteo --json tagName,url,isDraft,isPrerelease,assets
   ```
