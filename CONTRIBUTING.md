# Guide de contribution — Météo Méru

Merci de votre intérêt pour **Météo Méru** ! Que ce soit pour signaler un bug, proposer une amélioration ou soumettre du code, vos contributions sont les bienvenues dans le respect du [Code de conduite](CODE_OF_CONDUCT.md).

---

## Prérequis & environnement local

- **JDK :** 21
- **Android SDK :** API 37.1 (`compileSdk = 37.1`, `targetSdk = 36`, `minSdk = 24`)
- **Stack :** Kotlin 2.5.0, AGP 9.5.3, Gradle 9.9.4, Jetpack Compose Material 3

### Commandes utiles

```bash
# Linux / macOS
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

```powershell
# Windows (PowerShell 5.1)
powershell -ExecutionPolicy Bypass -File scripts/preflight.ps1
powershell -ExecutionPolicy Bypass -File scripts/preflight.ps1 -Test
.\gradlew.bat assembleDebug
```

---

## Règles essentielles du projet

Toute contribution doit impérativement respecter l'architecture et les engagements de l'application :

1. **Zéro clé API obligatoire :** toutes les sources de données doivent rester publiques, gratuites et fonctionnelles sans inscription ni secret embarqué.
2. **Confidentialité stricte (*Privacy by Design*) :**
   - Aucun SDK d'analytics, aucun traceur publicitaire, aucun serveur personnel.
   - Aucune localisation en arrière-plan (`ACCESS_BACKGROUND_LOCATION`) et aucune persistance sur disque ou sauvegarde cloud des coordonnées GPS.
   - Tout nouveau domaine réseau doit être documenté dans [PRIVACY_POLICY.md](PRIVACY_POLICY.md) et [privacy-policy.html](privacy-policy.html).
3. **Fluidité 120 Hz & Jetpack Compose :**
   - Éviter les allocations répétées (`Paint`, `Stroke`, `Path`, chaînes) dans `drawBehind` / les phases de tracé ; privilégier `Modifier.drawWithCache` et `graphicsLayer`.
   - Vérifier la lisibilité et les contrastes en **thème Clair** et **thème Sombre**, y compris sur petits écrans (360 dp).
4. **Synchronisation Google AI Studio :** ne pas supprimer ni modifier les fichiers `metadata.json`, `.env.example` et le dossier `public/assets/aistudio/`.

---

## Processus de contribution

1. **Forkez** le dépôt puis créez une branche dédiée depuis `main` :
   - `feat/<nom-court>` pour une amélioration ou fonctionnalité
   - `fix/<nom-court>` pour une correction de bug
   - `docs/<nom-court>` pour la documentation
2. Appliquez vos modifications de façon ciblée et lisible, sans dupliquer de logique existante.
3. Utilisez des messages de commit conventionnels (ex. `fix(radar): ...`, `perf(ui): ...`, `docs: ...`).
4. Vérifiez que la compilation et les tests passent localement (`./gradlew assembleDebug` et `./gradlew testDebugUnitTest`).
5. Ouvrez une **Pull Request** vers `main` en remplissant le modèle proposé.

---

## Signaler un bug ou proposer une idée

- **Bug ou anomalie d'affichage :** utilisez le formulaire [Signaler un bug](.github/ISSUE_TEMPLATE/bug_report.yml).
- **Idée d'amélioration :** utilisez le formulaire [Proposer une amélioration](.github/ISSUE_TEMPLATE/feature_request.yml).
- **Faille de sécurité :** **n'ouvrez jamais d'issue publique** — consultez [SECURITY.md](SECURITY.md).
