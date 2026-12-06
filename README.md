# Météo Méru

Application météo Android native ultra-locale conçue pour **Méru (60110, Oise)**, le **Vexin**, la **France** et le **monde entier**, développée en **Kotlin 2.2** et **Jetpack Compose** avec un moteur graphique optimisé pour **120 Hz**.

![Android](https://img.shields.io/badge/Android-API%2024%E2%80%9336-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Version](https://img.shields.io/badge/Version-3.1.0%20(Build%2024)-06B6D4)
![Confidentialité](https://img.shields.io/badge/Cl%C3%A9s%20API-0%20requise-10B981)

---

## Fonctionnalités principales

- **Prévisions haute précision multi-modèles** : bascule instantanée entre **AROME HD 1.3 km / ARPEGE 10 km** (Météo-France), **Fusion Multi-Sources** et **ECMWF IFS 25 km**.
- **Radar Pluie en Direct** : superposition des précipitations **RainViewer** sur fond de carte **ArcGIS Canvas** (Dark / Light) avec noms de villes nets au premier plan, glisser, pincement, double-tap, contrôle de vitesse (`1×` / `2×`) et sur-zoom précis jusqu'au niveau 11.
- **Carrousel horaire 24h & Courbes interactives** : inspection tactile par heure (température, humidité, probabilité et cumul de pluie, rafales, pression) avec retour haptique et splines de Bézier.
- **Prévisions 7 jours détaillées** : répartition Matin / Après-midi / Soir, cumuls, rafales, éphéméride solaire, indice UV max et taux de fiabilité par modèle.
- **Vigilance officielle & Santé** : alertes départementales **Météo-France / MeteoAlarm**, détection des tempêtes nommées, qualité de l'air européenne (**EAQI**) et pollens **Copernicus CAMS** (6 taxons, indice RAEP).
- **Mobilité, Habitat & Micro-climat** : conseils vélo/route, conseiller d'aération VMC (humidité absolue en g/m³), alerte fenêtres de toit, état des sentiers forestiers et détection d'inversion thermique dans la cuvette de l'Esches.
- **Astronomie, Espace & Climat** : trajectoire solaire, Lune 3D procédurale, frise de vraie nuit noire, classe de Bortle, météo spatiale **NOAA SWPC** (indice Kp & aurores) et archives climatiques **ERA5 (1991–2020)**.
- **Immersion & Ergonomie** : atmosphère 3D adaptative, synthétiseur d'ambiance sonore **DSP 4 couches** 100 % local, gestion multi-villes avec recherche sur les 35 000 communes françaises + monde, icône d'application dynamique, widget **Jetpack Glance**, alertes locales **WorkManager** et partage d'image PNG en un clic.

---

## Sources de données publiques (0 clé API requise)

| Service | Usage dans l'application |
| :--- | :--- |
| **Open-Meteo** | Prévisions Météo-France (AROME HD / ARPEGE), ECMWF IFS, Qualité de l'air & pollens CAMS, Archives ERA5, Géocodage mondial |
| **Météo-France / MeteoAlarm** | Vigilance météorologique officielle par département et bulletins tempêtes/orages |
| **RainViewer** | Flux temporel et tuiles radar de précipitations en direct |
| **Esri / ArcGIS Online** | Fonds de carte publics *Dark/Light Gray Canvas* et calques d'étiquettes géographiques |
| **API Géo (`geo.api.gouv.fr`)** | Recherche instantanée des communes françaises et codes postaux |
| **NOAA SWPC** | Indice géomagnétique planétaire Kp et vitesse du vent solaire |

---

## Architecture & Performances

- **UI 100 % Jetpack Compose (Material 3)** : thème clair / sombre adaptatif, physiques ressorts inspirées iOS (`IosMotion`), `Modifier.drawWithCache` et rendu GPU (`graphicsLayer`) sans allocations parasites.
- **Résilience hors-ligne** : cache local **Room SQLite** isolé par ville et modèle avec politique *Stale-While-Revalidate* (10 min) et déduplication des requêtes réseau concurrentes.
- **Réseau optimisé** : **OkHttp 4** (HTTP/2) + **Retrofit 2** + **Moshi Codegen**, avec cache mémoire borné pour les tuiles radar et les icônes vectorielles.

---

## Confidentialité

Météo Méru est **100 % gratuite et sans publicité** : **sans création de compte**, **sans serveur personnel**, **sans suivi GPS en arrière-plan** et **sans SDK publicitaire**.

- Version Markdown : [PRIVACY_POLICY.md](PRIVACY_POLICY.md)
- Version Web / Google Play : [privacy-policy.html](privacy-policy.html)

---

## Structure du dépôt

```text
Meteo/
├── app/                     # Module Android principal (Kotlin, Compose, Room, Glance, WorkManager)
│   ├── src/main/            # Code source, ressources, AndroidManifest.xml
│   ├── src/test/            # Tests unitaires JVM & Robolectric
│   └── src/androidTest/     # Tests instrumentés Android
├── gradle/                  # Version catalog (libs.versions.toml) & Gradle Wrapper
├── public/assets/aistudio/  # Ressources de synchronisation Google AI Studio
├── PRIVACY_POLICY.md        # Politique de confidentialité (Markdown)
├── privacy-policy.html      # Politique de confidentialité (HTML prêt pour GitHub Pages / Play Store)
├── metadata.json            # Métadonnées du projet
├── .env.example             # Exemple de configuration locale (aucune clé obligatoire)
└── build.gradle.kts         # Configuration Gradle racine
```

---

## Compilation & Tests locaux

Prérequis : **JDK 17+** et **Android SDK (API 36)**.

```bash
# Compiler l'APK de débogage
./gradlew assembleDebug

# Lancer la suite de tests unitaires & Robolectric
./gradlew testDebugUnitTest
```

---

## Contact

Développeur : **Amine** — [amineaboudrar48@gmail.com](mailto:amineaboudrar48@gmail.com)
