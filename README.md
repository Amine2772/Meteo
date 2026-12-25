# Météo Méru

Application météo Android native ultra-locale conçue pour **Méru (60110, Oise)**, le **Vexin**, la **France** et le **monde entier**. Entièrement **bilingue Français / Anglais**, habillée d'un design **Liquid Glass (iOS 26)** et propulsée par **Kotlin 2.5**, **Jetpack Compose** et des shaders **AGSL 120 Hz (LTPO adaptatif)**.

[![Android](https://img.shields.io/badge/Android-API%2024%E2%80%9337%20(7.0%20%E2%86%92%2017)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Version](https://img.shields.io/badge/Version-4.7.1%20(Build%2053)-06B6D4)](https://github.com/Amine2772/Meteo/releases/latest)
[![Langues](https://img.shields.io/badge/Langues-FR%20%2F%20EN-8B5CF6)](#fonctionnalit%C3%A9s-principales)
[![Confidentialité](https://img.shields.io/badge/Cl%C3%A9s%20API-0%20requise-10B981)](#confidentialit%C3%A9)
[![CI](https://github.com/Amine2772/Meteo/actions/workflows/android-ci.yml/badge.svg)](https://github.com/Amine2772/Meteo/actions/workflows/android-ci.yml)
[![Licence](https://img.shields.io/badge/Licence-MIT-blue.svg)](LICENSE)

---

## Téléchargement & Installation

- **Dernière version (APK signé)** : téléchargez l'APK prêt à installer sur [GitHub Releases](https://github.com/Amine2772/Meteo/releases/latest) *(compatible Android 7.0 à Android 17)*.
- **Mises à jour automatiques (Obtainium)** : ajoutez l'URL du dépôt `https://github.com/Amine2772/Meteo` dans **Obtainium** pour recevoir automatiquement les nouvelles versions signées.
- **Vérification manuelle intégrée** : ouvrez *Paramètres → Vérifier les mises à jour* dans l'application.

---

## Fonctionnalités principales

- **Nouveautés v4.6.0 (Ergonomie & Modularité)** : **barre haute épurée** (3 icônes : Son, Partage, Réglages + nom complet de la ville et chevron d'accès rapide), **barre des villes repliable au défilement** avec retour en haut au clic sur l'onglet actif, **mode Simple encore plus léger** (sélecteur de modèles & Archives ERA5 repliés par défaut), **choix Simple / Expert dès l'onboarding**, **presets « Essentiel » / « Complet »** dans les Réglages et découpage modulaire (`WeatherScreen`, `WeatherTopBar`, `WeatherViewModel`).
- **Nouveautés v4.5.0 (Mode Simple & Expert)** : **langage météo clair par défaut** (FR/EN) pour tous (« Buée & Givre », « Brouillard & froid de vallée », « Aération & confort maison », « Normales de saison »), bascule instantanée vers le **mode Expert** (termes météorologiques techniques) et adaptation de l'export PNG partagé (`WeatherShareHelper`).
- **Nouveautés v4.4.0 (Craft & Engine)** : **verre optique AGSL intégral & flou backdrop réel**, **morphing spatial fluide**, **haptique native haute précision** (permission automatique `VIBRATE`), **cache `ThreadLocal` `DateFormatCache`** zéro-allocation, **préchauffage IO** (`Room` + `OkHttp/Moshi`), **optimisation R8 avancée** (`android.r8.optimizedResourceShrinking=true`, `-repackageclasses 'o'`, `-allowaccessmodification`) et règles de stabilité Compose étendues.
- **Nouveautés v4.3.0 (Craft)** : **verre optique AGSL** (lentille Liquid Glass à réfraction convexe, dispersion chromatique RGB et éclat Fresnel directionnel sur Android 13+), **physique météo des cartes** (éclaboussures de pluie animées `RAIN_SPLASH`, givre cristallin `FROST_RIM`, neige `SNOW_CAP` synchronisés avec le Voyage dans le Temps), **radar fluide** (crossfade advecté par le vent réel `1×`/`2×` + légende d'intensité bilingue) et **APK allégé** (polices variables Google Fonts & suppression des PNG `mipmap-xxxhdpi` redondants, ~440,5 Ko économisés).
- **Design Liquid Glass (iOS 26), Ergonomie native & Layout adaptatif** : sélecteurs tactiles glissables à effet verre liquide (`LiquidGlassSelector`), physique ressorts (`IosMotion`), **`SplashScreen` zéro-flash**, navigation Retour intelligente (`BackHandler` : `Time-Travel → Synthèse → quitter`), mise en page adaptative **2 colonnes (`≥ 600 dp`)**, support police XL (`fontScale ≥ 1.3f`) + TalkBack et **100 % bilingue Français / Anglais**.
- **Voyage dans le Temps Live (24h)** : curseur tactile temporel synchronisé en direct avec le ciel 3D, les températures, l'orientation et la force du vent, les courbes interactives et l'aperçu sonore DSP.
- **Atmosphère 3D AGSL & Météo physique** : ciel procédural GPU (Android 13+) avec positions astronomiques réelles du Soleil et de la Lune, 3 étages nuageux (`bas / moyen / élevé`), précipitations, éclairs synchronisés, micro-parallaxe gyroscope et cadence **LTPO adaptative (30 / 120 Hz)** avec mise en pause automatique hors écran.
- **Radar Pluie Hybride & Satellite IR animé** : bascule `Pluie ↔ Hybride ↔ Satellite`, superposition **RainViewer** + boucle satellite infrarouge 6 tranches **EUMETSAT Meteosat (10.8 µm)** (fallback mondial **NASA GIBS MODIS**) sur fond **ArcGIS Canvas**, sonde d'arrivée de la pluie (*nowcast* 15 min), anneaux de distance `10 / 25 / 50 km`, vecteur vent, plein écran, pincement et sur-zoom.
- **Prévisions multi-modèles & Indice de Confiance** : **AROME HD 1.3 km / ARPEGE 10 km** (Météo-France), **Fusion Multi-Sources** et **ECMWF IFS 25 km**, comparateur 3 modèles côte à côte, badge de confiance consensus, briefing contextuel intelligent et prévisions 7 jours détaillées (découpage horaire 72h).
- **Audio DSP Pro 32 kHz (100 % synthétisé localement)** : moteur procédural sans aucun fichier audio ni micro (gouttes Minnaert, grêle, tonnerre stéréo 2 phases synchronisé aux éclairs AGSL, chants d'oiseaux et grillons, réflexions précoces), **3 modes acoustiques** (`Extérieur ↔ Fenêtre ↔ Intérieur`), **contrôles média natifs (`MediaSession` / écran verrouillé / Bluetooth)**, **Mixage avec votre musique**, **Minuterie sommeil** (`15 / 30 / 60 min` avec fondu 2 min), **lecture écran éteint** optionnelle (`ForegroundService`) et **mini-mixeur 4 pistes**.
- **Astronomie 21h–05h, Espace & Climat** : frise de fenêtre nocturne 21h–05h, Lune 3D procédurale, indice Bortle / SQM **World Atlas VIIRS**, carte interactive des spots sombres cliquables avec itinéraire Maps, météo spatiale **NOAA SWPC** (Kp & alertes Ciel Clair / Aurores) et archives climatiques **ERA5 (1991–2020)**.
- **Vigilance officielle, Santé & Mobilité** : alertes départementales **Météo-France / OpenDataSoft / MeteoAlarm** (parser CAP), qualité de l'air **EAQI** & pollens **Copernicus CAMS** (6 taxons), planificateur d'activités 24h, garde-robe alignée sur le ressenti, conseils vélo/route, VMC (humidité absolue g/m³), sentiers et inversion thermique.
- **Widget Glance v2, Alertes & Partage Studio** : widget **Jetpack Glance** adaptatif (2×2 / 4×2 / 4×3) bilingue instantané avec barre de pluie 2h, alertes locales **WorkManager**, icône dynamique et partage de carte PNG enrichie.

---

## Sources de données publiques (0 clé API requise)

| Service | Usage dans l'application |
| :--- | :--- |
| **Open-Meteo** | Prévisions Météo-France (AROME HD / ARPEGE), ECMWF IFS, Qualité de l'air & pollens CAMS, Archives ERA5, Géocodage mondial |
| **Météo-France / OpenDataSoft / MeteoAlarm** | Vigilance météorologique officielle par département et bulletins tempêtes/orages (CAP) |
| **RainViewer** | Flux temporel et tuiles radar de précipitations en direct |
| **EUMETSAT Meteosat IR (`view.eumetsat.int`)** | Boucle satellite infrarouge 10.8 µm animée en 6 tranches (Europe, Afrique, Atlantique) |
| **NASA GIBS MODIS (`gibs.earthdata.nasa.gov`)** | Couche satellite nuages mondiale en secours hors couverture Meteosat |
| **Esri / ArcGIS Online** | Fonds de carte publics *Dark/Light Gray Canvas* et calques d'étiquettes géographiques |
| **API Géo (`geo.api.gouv.fr`)** | Recherche instantanée et géocodage inverse arrondi des communes françaises |
| **NOAA SWPC** | Indice géomagnétique planétaire Kp et vitesse du vent solaire |
| **World Atlas VIIRS (`djlorenz.github.io`)** | Luminosité artificielle du ciel nocturne (SQM & équivalent Bortle indicatif) |
| **GitHub Releases (`api.github.com`)** | Vérification manuelle optionnelle d'une nouvelle version APK depuis les paramètres |

---

## Architecture & Stack Technique

- **Langage & Build** : **Kotlin 2.5.0**, **AGP 9.5.3**, **Gradle 9.9.4**, **KSP 2.3.16**, **Compile SDK 37.1 (Android 17)**, **Target SDK 36**, **Min SDK 24 (Android 7.0)**.
- **UI 100 % Jetpack Compose** : **Compose BOM 2026.12.00** (Compose `1.13.1`, Material 3 `1.5.0`), shaders **AGSL**, physiques ressorts iOS (`IosMotion`), **Baseline Profile (`profileinstaller 1.4.1`)**, **`core-splashscreen 1.2.0`**, `compose_stability.conf`, `Modifier.drawWithCache` et rendu GPU (`graphicsLayer`).
- **Données, Réseau & Hors-ligne** : **Room SQLite** (cache *Stale-While-Revalidate* isolé par ville et modèle avec déduplication des requêtes), **OkHttp 5.5.1** (HTTP/2) + **Retrofit 3.0.0** + **Moshi Codegen**, **Jetpack Glance** et **WorkManager 2.12.0**.
- **Qualité & CI** : pipeline GitHub Actions automatisé exécutant `testDebugUnitTest`, `lintVitalRelease`, minification **R8** et vérification de signature `apksigner` à chaque build.

---

## Confidentialité

Météo Méru est **100 % gratuite et sans publicité** : **sans création de compte**, **sans serveur personnel**, **sans suivi GPS en arrière-plan** et **sans SDK publicitaire**.

- Version Markdown : [PRIVACY_POLICY.md](PRIVACY_POLICY.md)
- Version Web / Google Play : [privacy-policy.html](privacy-policy.html)

---

## Structure du dépôt

```text
Meteo/
├── app/                         # Module Android principal (Kotlin, Compose, Room, Glance, WorkManager)
│   ├── src/main/java/.../       # Architecture modulaire : audio/, data/, ui/components/{radar,astro,atmosphere}, widget/, worker/
│   ├── src/test/                # Tests unitaires JVM & Robolectric
│   └── src/androidTest/         # Tests instrumentés Android
├── gradle/                      # Version catalog (libs.versions.toml) & Gradle Wrapper
├── .github/workflows/           # Pipelines CI/CD Android (tests, lint, R8, release signée)
├── PRIVACY_POLICY.md            # Politique de confidentialité (Markdown)
├── privacy-policy.html          # Politique de confidentialité (HTML prêt pour GitHub Pages / Play Store)
├── metadata.json                # Métadonnées du projet
├── .env.example                 # Exemple de configuration locale (aucune clé obligatoire)
└── build.gradle.kts             # Configuration Gradle racine
```

---

## Compilation & Tests locaux

Prérequis : **JDK 21** et **Android SDK (API 37.1)**.

```bash
# Linux / macOS
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

```powershell
# Windows (PowerShell 5.1) — contrôle statique rapide
powershell -ExecutionPolicy Bypass -File scripts/preflight.ps1

# Contrôle statique + suite complète de tests unitaires & Robolectric
powershell -ExecutionPolicy Bypass -File scripts/preflight.ps1 -Test

# Compilation de l'APK de débogage
.\gradlew.bat assembleDebug
```

---

## Licence & Communauté

Ce projet est distribué sous licence **MIT** — voir [LICENSE](LICENSE) pour plus de détails.

- **Contribuer :** [CONTRIBUTING.md](CONTRIBUTING.md)
- **Code de conduite :** [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)
- **Sécurité :** [SECURITY.md](SECURITY.md)

---

## Contact

Développeur : **Amine** — [amineaboudrar48@gmail.com](mailto:amineaboudrar48@gmail.com)
