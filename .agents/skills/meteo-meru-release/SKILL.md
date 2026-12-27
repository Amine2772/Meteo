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
- **Tests utilisateur sans téléphone branché** : l'utilisateur teste exclusivement via les APK signés GitHub Releases. Après un correctif à tester, lorsqu'il demande « push » ou « push apk », enchaîner directement la release signée complète (bump version/build → push `main` → `Android CI` verte → tag annoté → `Release Signed APK` vérifiée), sauf demande explicite d'un push code seul.

## Étape 1 — Incrémenter la version et aligner tous les fichiers
Pour une nouvelle version `vX.Y.Z` et un `buildNumber` séquentiel `N` (toujours `N = précédent + 1`) :
1. Ajouter l'entrée `vX.Y.Z` (`buildNumber = N`) en tête de `releaseHistory` dans `app/src/main/java/fr/meteomeru/app/data/model/AppVersionInfo.kt` (changelog FR/EN complet).
2. Exécuter le script centralisé de bump puis vérifier avec `-CheckOnly` :
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts/bump-version.ps1 -Version "X.Y.Z" -Build N
   powershell -ExecutionPolicy Bypass -File scripts/bump-version.ps1 -Version "X.Y.Z" -Build N -CheckOnly
   ```
   (Met à jour `app/build.gradle.kts`, `.github/workflows/release-apk.yml`, `README.md`, `SECURITY.md`, `PRIVACY_POLICY.md`, `privacy-policy.html` et vérifie `AppVersionInfo.kt`.)
3. Les tests d'historique (`WeatherCoreAndFormattersUnitTest`, `RepositoryCacheAndViewModelUnitTest`, `ApiContractParserUnitTest`, `V43`–`V45`) sont résilients aux nouveaux builds et n'ont plus besoin de retouche d'index manuelle.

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
