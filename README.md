# Météo Méru

Application météo Android native ultra-locale conçue pour **Méru (60110, Oise)**, le **Vexin**, la **France** et le **monde entier**, développée en **Kotlin 2.2** et **Jetpack Compose** avec un moteur graphique optimisé pour **120 Hz**.

![Android](https://img.shields.io/badge/Android-API%2024%E2%80%9336-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Version](https://img.shields.io/badge/Version-3.6.0%20(Build%2029)-06B6D4)
![Confidentialité](https://img.shields.io/badge/Cl%C3%A9s%20API-0%20requise-10B981)
![Licence](https://img.shields.io/badge/Licence-MIT-blue.svg)

---

## Fonctionnalités principales

- **Prévisions haute précision multi-modèles & Consensus** : bascule instantanée entre **AROME HD 1.3 km / ARPEGE 10 km** (Météo-France), **Fusion Multi-Sources** et **ECMWF IFS 25 km**, avec comparateur 3 modèles côte à côte et score de consensus.
- **Pluie dans l'heure (15 min) & Radar Pluie Plein Écran** : bandeau contextuel *nowcast* par tranches de 15 minutes et superposition **RainViewer** sur fond de carte **ArcGIS Canvas** (Dark / Light) avec vue modale plein écran, glisser illimité, pincement, double-tap, contrôle de vitesse (`1×` / `2×`) et sur-zoom précis jusqu'au niveau 11.
- **Carrousel horaire 24h & Courbes interactives** : inspection tactile par heure (température, humidité, probabilité et cumul de pluie, rafales, pression) avec marqueur minuit (`J+1`), retour haptique et splines de Bézier.
- **Prévisions 7 jours détaillées** : répartition Matin / Après-midi / Soir, découpage heure par heure sur 72h (J0–J+2), cumuls, rafales, éphéméride solaire, indice UV max et taux de fiabilité par modèle.
- **Planificateur d'Activités (24h) & Garde-Robe Intelligente** : calcul automatique des meilleurs créneaux horaires pour **Course, Vélo, Séchage du linge, Jardin/Auto et Photo (Golden Hour)**, accompagné de micro-badges vestimentaires contextuels.
- **Vigilance officielle & Santé** : alertes départementales **Météo-France / MeteoAlarm**, détection des tempêtes nommées, qualité de l'air européenne (**EAQI**) et pollens **Copernicus CAMS** (6 taxons, indice RAEP).
- **Mobilité, Habitat & Micro-climat** : conseils vélo/route, conseiller d'aération VMC (humidité absolue en g/m³), alerte fenêtres de toit, état des sentiers forestiers et détection d'inversion thermique dans la cuvette de l'Esches.
- **Astronomie, Espace & Climat** : trajectoire solaire, Lune 3D procédurale, frise de vraie nuit noire, classe de Bortle et carte interactive **Spot Astro** (VIIRS mondial 15–50 km avec détection du meilleur ciel noir et itinéraire), météo spatiale **NOAA SWPC** (indice Kp, alertes **Nuit Astro & Aurores** automatiques) et archives climatiques **ERA5 (1991–2020)**.
- **Immersion, Personnalisation & Partage Studio** : tableau de bord modulable par carte, onglets villes avec températures en direct et rafraîchissement global des favoris, atmosphère 3D adaptative, synthétiseur d'ambiance sonore **DSP 4 couches** 100 % local, icône d'application dynamique, widget **Jetpack Glance** adaptatif (2×2 / 4×2 / 4×3) sur la ville de votre choix, alertes locales **WorkManager** et partage d'image PNG enrichie (qualité de l'air + prévisions 6h).

---

## Sources de données publiques (0 clé API requise)

| Service | Usage dans l'application |
| :--- | :--- |
| **Open-Meteo** | Prévisions Météo-France (AROME HD / ARPEGE), ECMWF IFS, Qualité de l'air & pollens CAMS, Archives ERA5, Géocodage mondial |
| **Météo-France / OpenDataSoft / MeteoAlarm** | Vigilance météorologique officielle par département et bulletins tempêtes/orages |
| **RainViewer** | Flux temporel et tuiles radar de précipitations en direct |
| **Esri / ArcGIS Online** | Fonds de carte publics *Dark/Light Gray Canvas* et calques d'étiquettes géographiques |
| **API Géo (`geo.api.gouv.fr`)** | Recherche instantanée et géocodage inverse arrondi des communes françaises |
| **NOAA SWPC** | Indice géomagnétique planétaire Kp et vitesse du vent solaire |
| **World Atlas VIIRS (`djlorenz.github.io`)** | Luminosité artificielle du ciel nocturne (SQM & équivalent Bortle indicatif) |

---

## Architecture & Performances

- **UI 100 % Jetpack Compose (Material 3)** : thème clair / sombre adaptatif, physiques ressorts inspirées iOS (`IosMotion`), `Modifier.drawWithCache` et rendu GPU (`graphicsLayer`) sans allocations parasites.
- **Résilience hors-ligne** : cache local **Room SQLite** isolé par ville et modèle avec politique *Stale-While-Revalidate* (10 min) et déduplication des requêtes réseau concurrentes.
- **Réseau optimisé** : **OkHttp 5** (HTTP/2) + **Retrofit 3** + **Moshi Codegen**, avec cache mémoire borné pour les tuiles radar, l'atlas VIIRS et les icônes vectorielles.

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

## Licence & Communauté

Ce projet est distribué sous licence **MIT** — voir [LICENSE](LICENSE) pour plus de détails.

- **Contribuer :** [CONTRIBUTING.md](CONTRIBUTING.md)
- **Code de conduite :** [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)
- **Sécurité :** [SECURITY.md](SECURITY.md)

---

## Contact

Développeur : **Amine** — [amineaboudrar48@gmail.com](mailto:amineaboudrar48@gmail.com)
