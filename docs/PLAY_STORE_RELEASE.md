# Guide de Publication Google Play — Météo Méru

Ce document regroupe les éléments prêts à copier/utiliser pour publier **Météo Méru** (`v3.6.0`, `versionCode = 29`) sur la Google Play Console.

---

## 1. URL publique de Politique de Confidentialité
- **URL GitHub Pages :** `https://amine2772.github.io/Meteo/privacy-policy.html`
- **Source :** [privacy-policy.html](../privacy-policy.html) (accessible aussi dans l'application via **Paramètres → Politique de Confidentialité → Version en ligne**).

---

## 2. Déclaration « Sécurité des données » (Data Safety — Play Console)
L'application ne possède aucun compte, aucun serveur développeur et aucun SDK publicitaire ou analytics (`AD_ID` absent).

| Question Play Console | Réponse recommandée |
| :--- | :--- |
| L'application collecte-t-elle ou partage-t-elle des types de données utilisateur requis ? | **Oui** (uniquement la **Localisation** si l'utilisateur active volontairement l'onglet Position GPS) |
| Toutes les données utilisateur collectées sont-elles chiffrées en transit ? | **Oui** (`usesCleartextTraffic="false"` et `MODERN_TLS` uniquement) |
| Proposer un moyen de demander la suppression des données ? | **Non requis** si traitement **éphémère uniquement** (ou indiquer la purge du cache dans l'app / contact `amineaboudrar48@gmail.com`) |
| Type de données : **Localisation approximative & précise** | **Collectée : Oui • Partagée : Non • Traitée de façon éphémère : Oui • Facultative : Oui** (Finalité : Fonctionnalités de l'application — affichage des prévisions, radar et vigilance de la commune actuelle au premier plan uniquement) |

---

## 3. Identifiant d'application (`applicationId`) — Décision avant le 1er upload
- Identifiant actuel dans [app/build.gradle.kts](../app/build.gradle.kts) : `com.aistudio.meteomeru.vjklra`.
- **Important :** une fois le premier `.aab` envoyé sur Google Play (même en test interne), cet `applicationId` est **définitif à vie**.
  - Si aucune app n'est encore créée sur la Play Console et que tu veux un identifiant propre, remplace `applicationId` par `fr.meteomeru.app` dans `app/build.gradle.kts` (ainsi que dans `PRIVACY_POLICY.md` et `privacy-policy.html`) **avant** le premier build `.aab`.
  - Si l'app existe déjà sur la Play Console sous `com.aistudio.meteomeru.vjklra`, conserve-le sans le modifier.

---

## 4. Générer le Keystore de signature & compiler le `.aab` Release
1. Crée la clé d'upload **hors du dépôt Git** (ex. à la racine locale du projet, déjà ignorée dans `.gitignore` — ne jamais la commiter) :
   ```bash
   keytool -genkeypair -v -keystore my-upload-key.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
   ```
2. Sauvegarde précieusement `my-upload-key.jks` et ses mots de passe (en activant **Play App Signing** sur la Play Console).
3. Exporte les variables d'environnement puis compile et vérifie :
   ```bash
   export KEYSTORE_PATH="./my-upload-key.jks"
   export STORE_PASSWORD="<ton_mot_de_passe_keystore>"
   export KEY_PASSWORD="<ton_mot_de_passe_cle>"

   ./gradlew testDebugUnitTest lintVitalRelease bundleRelease
   ```
   L'Android App Bundle prêt pour Google Play se trouvera dans `app/build/outputs/bundle/release/app-release.aab`.

---

## 5. Rappel test fermé Play Console (compte personnel)
Pour un compte développeur Google Play personnel créé après novembre 2023, Google impose un **test fermé avec au moins 12 testeurs inscrits pendant 14 jours consécutifs** avant d'ouvrir l'accès à la **Production**.

---

## 6. Activer l'intégration continue GitHub Actions (`docs/android-ci.yml`)
Le modèle prêt à l'emploi se trouve dans [docs/android-ci.yml](./android-ci.yml). Pour l'activer sur GitHub :
- **Via terminal :**
  ```bash
  gh auth refresh -s workflow
  mkdir -p .github/workflows && mv docs/android-ci.yml .github/workflows/android-ci.yml
  git add .github/workflows/android-ci.yml docs/android-ci.yml && git commit -m "ci: activer workflow Android CI" && git push
  ```
- **Ou via l'interface web GitHub :** onglet **Actions → New workflow → set up a workflow yourself**, puis copier le contenu de `docs/android-ci.yml` dans `.github/workflows/android-ci.yml`.
