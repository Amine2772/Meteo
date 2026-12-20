package fr.meteomeru.app.data.model

import fr.meteomeru.app.BuildConfig
import fr.meteomeru.app.util.AppStrings

data class VersionRelease(
    val version: String,
    val buildNumber: Int,
    val releaseDate: String,
    val title: String,
    val isMajor: Boolean = false,
    val changes: List<String>,
    val releaseDateEn: String? = null,
    val titleEn: String? = null,
    val changesEn: List<String>? = null
) {
    fun localizedReleaseDate(): String = if (AppStrings.isEn && releaseDateEn != null) releaseDateEn else releaseDate
    fun localizedTitle(): String = if (AppStrings.isEn && titleEn != null) titleEn else title
    fun localizedChanges(): List<String> = if (AppStrings.isEn && changesEn != null) changesEn else changes
}

object AppVersionInfo {
    const val currentVersionName: String = BuildConfig.VERSION_NAME
    const val currentVersionCode: Int = BuildConfig.VERSION_CODE

    val releaseHistory: List<VersionRelease> by lazy {
        listOf(
        VersionRelease(
            version = "3.7.0",
            buildNumber = 30,
            releaseDate = "20 Décembre 2026",
            releaseDateEn = "December 20, 2026",
            title = "Accueil Nouveaux Utilisateurs & Expérience 100 % Bilingue Français / Anglais",
            titleEn = "Welcome Onboarding & 100% Bilingual French / English Experience",
            isMajor = true,
            changes = listOf(
                "🟢 [ACCUEIL] Assistant de bienvenue au premier lancement : choix immédiat de la langue (Français / English), sélection des villes de démarrage, unités (°C/°F et km/h/mph) et localisation GPS optionnelle",
                "🔵 [BILINGUE] Traduction intégrale 100 % Français / Anglais sans redémarrage sur toute l'application : cartes météo, vigilances, radar pluie, qualité de l'air & pollens, planificateur d'activités, archives climatiques ERA5 et audio DSP",
                "🟣 [ASTRO] Astronomie & ciel nocturne bilingues : visibilité de la Voie lactée, planètes visibles à l'œil nu, carte interactive Spot Astro VIIRS, boussole et météo spatiale NOAA",
                "⚡ [SYSTÈME] Widget Glance, vignette Paramètres Rapides, notifications d'alertes, raccourcis Android, carte de partage PNG et historique des versions entièrement traduits"
            ),
            changesEn = listOf(
                "🟢 [ONBOARDING] First-launch Welcome Assistant: instant language selection (Français / English), starter cities picker, units (°C/°F and km/h/mph), and optional GPS location",
                "🔵 [BILINGUAL] 100% live French / English localization across the entire app without restarting: weather cards, warnings, rain radar, air quality & pollen, activity planner, ERA5 climate archive, and DSP audio",
                "🟣 [ASTRO] Bilingual astronomy & night sky: Milky Way visibility, naked-eye planets, interactive VIIRS Astro Spot map, compass labels, and NOAA space weather",
                "⚡ [SYSTEM] Glance widget, Quick Settings tile, alert notifications, Android app shortcuts, PNG share card, and release changelog fully translated"
            )
        ),
        VersionRelease(
            version = "3.6.0",
            buildNumber = 29,
            releaseDate = "14 Décembre 2026",
            releaseDateEn = "December 14, 2026",
            title = "Audit Complet v3 : Sécurité Frontalière & RGPD, Alertes Nocturnes, Perf 120 Hz & VIIRS IO",
            titleEn = "Full Audit v3: Border Safety & Privacy, Night Alerts, 120 Hz Perf & VIIRS IO",
            isMajor = true,
            changes = listOf(
                "🔴 [CRITIQUE] Sécurité, RGPD & Réseau : Saut de la persistance Room SQLite pour les positions GPS, fermeture garantie des réponses OkHttp sur annulation, filtre countryCode anti-faux-positifs frontaliers (Vigilance Météo-France) et verrouillage spinner GPS corrigé",
                "🟠 [MAJEUR] Alertes Nocturnes & Cycle de Vie : Canal dédié Aurores boréales, filtrage strictement nocturne (!isDay) pour Astro/Aurores, calculs polaires/minuit fiabilisés, goAsync() sur le widget Glance, reprise permission GPS ON_RESUME et sérialisation sans courses des gestionnaires",
                "⚡ [PERFORMANCE] VIIRS IO, Radar par Lots & 120 Hz : Précalcul ARGB de la carte pollution lumineuse sur Dispatchers.IO (@Immutable), tuiles radar limitées à 6 téléchargements groupés (putAll), comparateur multi-modèles allégé et suppression du uiState redondant (pluie fluide conservée au scroll vertical)",
                "🔵 [PRÉCISION] Radar & Carte Astro : Carte VIIRS isotrope 1:1, recentrage fluide ±0,5 tuile et dimensionnement plein écran 20:9, fournisseur GPS le plus frais et repli géo-API pour communes/codes postaux français",
                "🟢 [ERGONOMIE] Mode Clair, Audio DSP & Backup : Liste blanche explicite Auto Backup, correctifs contrastes mode clair (.readableOnSurface), garde-fous NaN/isFinite (DSP audio, climat, pollens, activités, Beaufort) et purge/ellipsage du partage PNG"
            ),
            changesEn = listOf(
                "🔴 [CRITICAL] Security, Privacy & Network: Skipped Room SQLite persistence for live GPS coordinates, guaranteed OkHttp response closure on cancellation, countryCode border guard for Météo-France warnings, and fixed GPS spinner lock",
                "🟠 [MAJOR] Night Alerts & Lifecycle: Dedicated Aurora Borealis notification channel, strict night-only (!isDay) filtering for Astro/Aurora alerts, reliable polar/midnight math, goAsync() on Glance widget, GPS permission refresh on ON_RESUME, and race-free manager serialization",
                "⚡ [PERFORMANCE] VIIRS IO, Batched Radar & 120 Hz: Precomputed ARGB light-pollution map on Dispatchers.IO (@Immutable), radar tiles capped at 6 batched downloads (putAll), lighter multi-model comparator, and smooth rain animation preserved while scrolling",
                "🔵 [PRECISION] Radar & Astro Map: Isotropic 1:1 VIIRS map, smooth ±0.5 tile recentering and 20:9 fullscreen sizing, freshest GPS provider selection, and geo-API fallback for French municipalities and postal codes",
                "🟢 [UX] Light Mode, DSP Audio & Backup: Explicit Auto Backup allowlist, light-mode contrast fixes (.readableOnSurface), NaN/isFinite guards across audio DSP/climate/pollen/activities/Beaufort, and cleaner PNG share card rendering"
            )
        ),
        VersionRelease(
            version = "3.5.0",
            buildNumber = 28,
            releaseDate = "13 Décembre 2026",
            releaseDateEn = "December 13, 2026",
            title = "Carte Interactive « Spot Astro » VIIRS, Alertes Astro/Aurores & Standards Communauté",
            titleEn = "Interactive VIIRS Astro Spot Map, Astro/Aurora Alerts & Community Standards",
            isMajor = true,
            changes = listOf(
                "🟣 [ASTRO] Carte Interactive « Spot Astro » Mondiale : Visualisation satellite NOAA/Lorenz VIIRS autour de n'importe quelle ville (rayon 15 / 30 / 50 km), détection du meilleur ciel noir, sondage tactile et itinéraire GPS en un clic",
                "🟠 [MAJEUR] Alertes Automatiques Nuit Astro & Aurores : Notification locale lorsque le ciel est dégagé et la Lune favorable ou l'indice géomagnétique Kp suffisant selon la latitude de votre ville",
                "⚡ [PERFORMANCE] Fluide 60/120 Hz & LTPO : Rythme pluie 60 fps LTPO, polices réelles Outfit et Plus Jakarta Sans intégrées, suppression du double padding de barre de navigation et mise en cache des Stroke",
                "🔵 [PRÉCISION] Fiabilité Données & Migration Room : Garde géographique des codes postaux, grammaire vigilance Météo-France suspendue, migration Room 1→2 sécurisée et cache atlas VIIRS borné",
                "🟢 [ERGONOMIE] Mode Clair, 360dp & Open Source : Contraste mode clair renforcé sur l'ensemble des cartes, ajustements écrans compacts 360dp, icône notification 24dp et standards GitHub (Licence MIT, Sécurité, Contribution)"
            ),
            changesEn = listOf(
                "🟣 [ASTRO] Worldwide Interactive Astro Spot Map: NOAA/Lorenz VIIRS satellite light-pollution map around any city (15 / 30 / 50 km radius), best dark-sky spot detection, tap-to-sample, and one-tap GPS directions",
                "🟠 [MAJOR] Automatic Astro & Aurora Alerts: Local notifications when skies are clear and the Moon is favorable or the geomagnetic Kp index meets your city's latitude threshold",
                "⚡ [PERFORMANCE] Smooth 60/120 Hz & LTPO: 60 fps LTPO rain cadence, bundled Outfit and Plus Jakarta Sans fonts, removed double navigation bar padding, and cached Stroke objects",
                "🔵 [PRECISION] Data Reliability & Room Migration: Geographic postal-code guards, improved Météo-France warning phrasing, safe Room 1→2 migration, and bounded VIIRS atlas cache",
                "🟢 [UX] Light Mode, 360dp & Open Source: Stronger light-mode contrast across cards, compact 360dp layout polish, 24dp notification icon, and GitHub community standards (MIT License, Security, Contributing)"
            )
        ),
        VersionRelease(
            version = "3.4.0",
            buildNumber = 27,
            releaseDate = "9 Décembre 2026",
            releaseDateEn = "December 9, 2026",
            title = "Moteur d'Astronomie Sphérique, Atlas VIIRS Mondial & Audit Performance / Sécurité",
            titleEn = "Spherical Astronomy Engine, Global VIIRS Atlas & Performance / Security Audit",
            isMajor = true,
            changes = listOf(
                "🟣 [ASTRO] Moteur d'Astronomie Sphérique Réel : Calcul exact de la visibilité de la Voie lactée, positions des planètes visibles à l'œil nu, crépuscules astronomiques et rafraîchissement NOAA Kp/vent solaire au démarrage",
                "🟣 [ASTRO] Atlas Mondial VIIRS pour Toutes les Villes : Mesure réelle de la brillance du ciel (SQM & classe de Bortle) via tuiles satellites 5°×5° sur l'ensemble du globe, sans aucune clé API",
                "⚡ [PERFORMANCE] APK Allégé & Audio DSP Optimisé : Suppression de kotlin-reflect (-2,5 Mo), synthèse DSP 4 couches à cadence de contrôle, widget à consommation nulle (updatePeriod=0) et requêtes ERA5 parallélisées",
                "🔴 [CRITIQUE] Audit Sécurité, Mémoire & Rafraîchissement : Actualisation manuelle 1-tap garantie sans conflit de déduplication, règles Auto Backup privées, élimination des fuites bitmaps radar et crash DST corrigé",
                "🟢 [ERGONOMIE] Pluie 3D Continue au Scroll & Vigilances : Maintien de l'animation de pluie pendant le défilement vertical, textes d'alerte Météo-France capitalisés/nettoyés et carte Hero compacte préservée"
            ),
            changesEn = listOf(
                "🟣 [ASTRO] Real Spherical Astronomy Engine: Exact Milky Way visibility, naked-eye planet positions, astronomical twilights, and startup NOAA Kp / solar wind refresh",
                "🟣 [ASTRO] Global VIIRS Atlas for Every City: Real zenith sky brightness (SQM & Bortle class) from 5°×5° satellite tiles worldwide with zero API key required",
                "⚡ [PERFORMANCE] Smaller APK & Optimized DSP Audio: Removed kotlin-reflect (-2.5 MB), control-rate 4-layer DSP synthesis, zero-drain widget (updatePeriod=0), and parallel ERA5 requests",
                "🔴 [CRITICAL] Security, Memory & Refresh Audit: Reliable 1-tap manual refresh without dedup conflicts, private Auto Backup rules, eliminated radar bitmap leaks, and fixed DST crash",
                "🟢 [UX] Continuous 3D Rain While Scrolling & Warnings: Rain animation stays live during vertical scroll, cleaned Météo-France warning capitalization, and preserved compact Hero card"
            )
        ),
        VersionRelease(
            version = "3.3.0",
            buildNumber = 26,
            releaseDate = "6 Décembre 2026",
            title = "Éradication des ANR 120 Hz, Stack Android 2026 & Fiabilisation Globale des Sources",
            isMajor = true,
            changes = listOf(
                "🔴 [CRITIQUE] Éradication Définitive des Gels ANR : Suppression de la récursion DerivedSnapshotState dans LazyColumn au changement de ville, retrait des IPC MotionPolicy sur le thread principal et stabilisation d'AutoResizedText",
                "⚡ [ARCHITECTURE] Montée de Stack Android 2026 (SDK 36) : Migration Compose BOM 2026.06, Lifecycle 2.10, Room 2.8.5, WorkManager 2.11, Glance 1.2, OkHttp 5.3, Retrofit 3.0 et KSP 2.3.14",
                "🔵 [PRÉCISION] Fiabilisation 100 % des Calculs : Harmonisation météo, pollens, qualité de l'air, sol, astronomie, bascule jour/nuit astronomique en direct et PullToRefreshBox débloqué",
                "🟢 [ERGONOMIE] Géolocalisation Android 13+ & Radar Dédupliqué : Géocodage asynchrone moderne, requêtes radar dédupliquées et barre d'onglets villes ancrée hors du pager"
            )
        ),
        VersionRelease(
            version = "3.2.0",
            buildNumber = 25,
            releaseDate = "6 Décembre 2026",
            title = "Refonte UX, Radar Pluie Plein Écran, Planificateur 24h, Atmosphère 3D & Partage Studio",
            isMajor = true,
            changes = listOf(
                "🟠 [MAJEUR] Radar Pluie Plein Écran & Pluie dans l'Heure : Superposition RainViewer + ArcGIS avec glisser illimité, zoom pincé jusqu'au niveau 11, vitesse 1×/2× et prévision 15 min dans l'heure",
                "🟠 [MAJEUR] Planificateur 24h, Comparateur 3 Modèles & Partage Studio : Meilleurs créneaux Course/Vélo/Linge/Jardin/Photo, garde-robe intelligente, consensus AROME/Multi-Sources/ECMWF et carte PNG partagée enrichie",
                "🟣 [IMMERSION] Atmosphère 3D (11 Scénarios) & Animations 120 Hz : Ciels dynamiques inspirés HyperOS, compteur odomètre, reflets verre, étoiles filantes et boussole plus court chemin",
                "🟢 [ERGONOMIE] Réglages 3 Onglets & Tableau de Bord Modulable : Cartes activables individuellement, températures en direct dans les onglets villes, widget Glance responsive (2×2 / 4×2 / 4×3) sur ville choisie",
                "🔵 [CONFIDENTIALITÉ] 100 % Sans Publicité & Namespace Propre : Suppression complète de tout SDK/code publicitaire, migration du package fr.meteomeru.app et mise en conformité RGPD"
            )
        ),
        VersionRelease(
            version = "3.1.0",
            buildNumber = 24,
            releaseDate = "25 Octobre 2026",
            title = "Audit Hiérarchie Compose, Modifier.drawWithCache, derivedStateOf & SurfaceSyncGroup <16ms",
            isMajor = true,
            changes = listOf(
                "🔴 [CORRECTIF] Résolution du Timeout SurfaceSyncGroup (MainActivityAliasDefault) : Engagement immédiat de la 1re frame Compose (setContent) et report post-frame des gestionnaires (Préférences, Connectivité, Icône dynamique)",
                "⚡ [COMPOSE] Implémentation de Modifier.drawWithCache : Mise en cache des Path de Bézier, Brush, Stroke et géométries sur les courbes 24h, les barres thermiques 7 jours, les cartes horaires, la boussole éolienne, la trajectoire solaire/lunaire, la frise de nuit noire et les jauges UV/pluie/humidité",
                "⚡ [ÉTATS DÉRIVÉS] Optimisation par derivedStateOf sur les Listes de Prévisions : Isolation des tranches horaires 24h, des bornes min/max sur 7 jours, des cumuls/tendances barométriques et des offsets de bannières pour éliminer les recompositions inutiles au défilement",
                "⚡ [DÉMARRAGE] Initialisation Lazy de Retrofit & Moshi + Déport IO de Room SQLite : Suppression de la réflexion et des accès disque sur le thread principal lors de la frame 0",
                "🔵 [COMPOSITEUR] Clés Stables & Pré-chargement Progressif du HorizontalPager : Stabilisation key() des lignes 7 jours et rendu exclusif de la ville active sur la frame 0"
            )
        ),
        VersionRelease(
            version = "3.0.0",
            buildNumber = 23,
            releaseDate = "25 Octobre 2026",
            title = "Moteur Ultra-Fluide 120 FPS, Zéro Allocation GC & En-tête Fixe Invariable",
            isMajor = true,
            changes = listOf(
                "⚡ [PERFORMANCE] Architecture d'En-tête Fixe 120 FPS : Séparation de la barre des villes dans le flux naturel de la liste pour éliminer tout saut géométrique (reflow) au défilement",
                "⚡ [PERFORMANCE] Verrouillage ScrollSpy & Saut Hybride : Désactivation du recalcul d'onglet pendant le défilement programmé au clic et saut instantané à 250 px de la cible suivi d'un glissement doux",
                "⚡ [PERFORMANCE] Pause Intelligente de l'Atmosphère 3D : Mise en veille automatique des particules de pluie/neige pendant le geste de scroll et relance fluide 150 ms après l'arrêt du doigt",
                "🔵 [GPU & MÉMOIRE] Zéro Allocation GC dans les Canvas : Pré-allocation des Path, Brush et tableaux primitifs (FloatArray) sur l'atmosphère 3D, les icônes météo, la boussole, la Lune 3D et les courbes 24h",
                "🔵 [GPU & MÉMOIRE] Allègement des Surfaces : Remplacement des flous temps réel coûteux sur les cartes par des surfaces opaques haute densité imitant la teinte exacte du verre dépoli",
                "🟢 [ARCHITECTURE] Annotations @Immutable & Multi-Threading : Activation du Strong Skipping Compose sur tous les modèles météo et déport des analyses lourdes sur Dispatchers.Default"
            )
        ),
        VersionRelease(
            version = "2.9.0",
            buildNumber = 22,
            releaseDate = "24 Octobre 2026",
            title = "Astrophysique Avancée, Météo Spatiale NOAA, ISS, Bortle & Archives Climatiques ERA5",
            isMajor = true,
            changes = listOf(
                "🟣 [ASTRO] Frise de « Vraie Nuit Noire » : Barre chronologique (crépuscule, clarté lunaire, nuit noire astronomique avec Soleil < -18° et Lune couchée) pour l'astrophotographie",
                "🟣 [ASTRO] Lune Procédurale 3D & Cycle Synodique : Terminateur géométrique convexe/concave exact selon l'illumination, âge de la Lune (29,53 j) et distance Terre-Lune (périgée/apogée)",
                "🟣 [ASTRO] Échelle Officielle de Bortle (Classes 1 à 9) : Évaluation automatique de la pollution lumineuse et de la brillance du ciel (SQM en mag/arcsec²) selon la commune",
                "🔵 [ESPACE] Météo Spatiale NOAA SWPC, ISS & Étoiles Filantes : Indice géomagnétique planétaire Kp en direct, vitesse du vent solaire (km/s), alerte d'aurores boréales (Kp >= 5), prochain passage visible de l'ISS et calendrier IAU des essaims météoritiques",
                "🟠 [CLIMAT] Archives Climatiques ERA5 (1991–2020) : Comparaison de la température du jour avec la normale de saison sur 30 ans, records historiques datés de chaleur/froid et bilan pluviométrique sur 30 jours"
            )
        ),
        VersionRelease(
            version = "2.8.0",
            buildNumber = 21,
            releaseDate = "22 Octobre 2026",
            title = "Module Maison & Aération VMC, Fenêtres de Toit & État des Sentiers Forestiers",
            isMajor = true,
            changes = listOf(
                "🟢 [MAISON] Conseiller d'Aération par Humidité Absolue (g/m³) : Calcul physique de la vapeur d'eau extérieure et projection de l'humidité relative intérieure à 19°C pour optimiser l'ouverture des fenêtres",
                "🟠 [HABITAT] Alerte Fenêtres de Toit (Velux) & Acoustique Nocturne : Croisement pluie instantanée et rafales pour prévenir les infiltrations et évaluer le bruit d'impact sur les vitrages",
                "🔵 [THERMIQUE] Indice de Déperdition Thermique Éolienne : Estimation du refroidissement accéléré des combles et murs par infiltration d'air sous vent fort et pluie froide",
                "🟢 [NATURE] État Réel des Sentiers & Sous-Bois : Lecture de l'humidité volumétrique et température du sol (0–7 cm) pour qualifier les chemins (Sol sec & porteur, Terre souple, Sols saturés/boueux, Croûte gelée)",
                "🟢 [NATURE] Créneau « Accalmie & Pétrichor » & Risque en Forêt : Détection de la fenêtre post-pluie sans vent (< 15 km/h) et maintien d'une alerte de chute de branches pendant 12h après fortes rafales"
            )
        ),
        VersionRelease(
            version = "2.7.0",
            buildNumber = 20,
            releaseDate = "21 Octobre 2026",
            title = "Barre de Rubriques, Mobilité Vélo/Route, Boussole Éolienne 3D & Baromètre",
            isMajor = false,
            changes = listOf(
                "🟠 [NAVIGATION] Barre de Rubriques Rapides : Accès direct par pilules compactes (Synthèse, Graphiques, Mobilité, Astro, Air) tenant à 100 % sur la largeur de l'écran sans troncature",
                "🔵 [MOBILITÉ] Carte Trajets Vélo & Adhérence Routière : Diagnostic en temps réel de l'état de la chaussée (sèche, humide, feuilles mortes glissantes, verglas), vent de face et équipement recommandé",
                "🔵 [VENT & PRESSION] Boussole 3D & Jauge Barométrique : Flèches directionnelles par heure, boussole vectorielle animée et tendance barométrique sur 3h (hPa/3h) avec seuil normal à 1013 hPa",
                "🟢 [ERGONOMIE] Ajustement Typographique Anti-Troncature : Optimisation des badges sur les demi-tuiles (Pluie continue, Dépression, Chaussée glissante) et repli nocturne automatique de la carte UV"
            )
        ),
        VersionRelease(
            version = "2.6.0",
            buildNumber = 19,
            releaseDate = "19 Octobre 2026",
            title = "Vigilance Officielle Météo-France, Tempêtes Nommées & Santé Pollinique CAMS",
            isMajor = true,
            changes = listOf(
                "🔴 [VIGILANCE] Flux Officiel Météo-France par Département : Isolation stricte des alertes départementales (ex. Oise 60 vs Val-d'Oise 95) et horaires de validité précis",
                "🟠 [TEMPÊTES] Détection des Tempêtes Nommées & Tornades : Extraction automatique des noms officiels Eumetnet (Austen, Boelo, etc.) et phénomènes tourbillonnaires depuis les bulletins CAP",
                "🟢 [CORRECTIF] Mémoire d'État du Bandeau d'Alerte : Sauvegarde de la fermeture manuelle (rememberSaveable) pour empêcher la réouverture intempestive lors du défilement vertical",
                "🟣 [SANTÉ] Module Allergies & Pollens Copernicus CAMS : Suivi en direct de 6 taxons (Graminées, Bouleau, Ambroisie, Olivier, Aulne, Armoise), indice RAEP (0 à 5) et analyse des symptômes oculaires et respiratoires"
            )
        ),
        VersionRelease(
            version = "2.5.0",
            buildNumber = 18,
            releaseDate = "18 Octobre 2026",
            title = "Système Multi-Villes, Favoris, Recherche Mondiale & Villes Secrètes Easter Eggs",
            isMajor = true,
            changes = listOf(
                "🟠 [MULTI-VILLES] Carrousel de Villes & Swipe Horizontal : Navigation fluide entre la position GPS en direct, Méru, Paris, Saint-Gratien et vos villes favorites",
                "🔵 [RECHERCHE] Moteur Hybride France & Monde : Recherche instantanée par nom de commune, code postal, abréviation (St/Ste) et géocodage mondial Open-Meteo",
                "🟣 [EASTER EGGS] 17 Destinations Secrètes & Climats Légendaires : Atlantide, Poudlard, Mordor, Tatooine, Hoth, Asgard, Wakanda, Fondcombe, Gotham City, Hawkins, Vice City, Hyrule, Bikinitown, Pôle Nord, Île de Pâques, Zone 51 et Méru 3000",
                "🟢 [SECRET] Laboratoire Développeur Caché : Accès secret en touchant 5 fois le titre de l'historique des versions dans les Paramètres pour explorer toutes les destinations spéciales"
            )
        ),
        VersionRelease(
            version = "2.4.1",
            buildNumber = 17,
            releaseDate = "17 Octobre 2026",
            title = "Optimisation Moteur, Stabilité Hors-Ligne, AROME HD & Refonte des Paramètres",
            isMajor = true,
            changes = listOf(
                "🔴 [CRITIQUE] Fiabilité Réseau & Déduplication : Élimination des faux statuts hors-ligne (débounce 1,5s), suppression des requêtes triplées au démarrage et avancement automatique du cache SQLite à l'heure courante (Europe/Paris)",
                "🔴 [CRITIQUE] Changement d'icône 100% Seamless & Géolocalisation IO : Éradication du crash Android (AMS), activation DONT_KILL_APP et déport du Geocoder GPS sur thread IO (zéro blocage UI)",
                "🟠 [MAJEUR] Paramètres & Rubriques Réorganisés : Restructuration en sections aérées (Station & Modèle, Affichage & Effets, Publicité réactive en direct, Versions, Confidentialité) et nettoyage réel du cache SQLite",
                "🟠 [MAJEUR] Refonte du radar de précipitations : Retrait temporaire de l'ancien module expérimental (remplacé depuis par le radar RainViewer + ArcGIS)",
                "🔵 [PRÉCISION] Moteur Météo & Magnus-Tetens : Alignement horodaté des probabilités de pluie AROME HD, formule physique de Magnus-Tetens pour le point de rosée et cohérence thermique (tempMax >= actuel >= tempMin)",
                "🔵 [PRÉCISION] Observation céleste & Courbes 24h : Calcul de la plus longue séquence nocturne continue (21h00 - 05h30) sans fusionner deux nuits, et alignement pixel-perfect du curseur 24h",
                "🟢 [ERGONOMIE] Historique des versions compact : Liste raccourcie et classée par importance avec boutons 'Voir plus' interactifs"
            )
        ),
        VersionRelease(
            version = "2.4.0",
            buildNumber = 16,
            releaseDate = "14 Octobre 2026",
            title = "Fiabilité Hors-Ligne, Icône Seamless, AROME HD & Éphéméride Nocturne",
            isMajor = true,
            changes = listOf(
                "🔴 [CRITIQUE] Fiabilisation hors-ligne intégrale : Élimination des faux statuts hors-ligne lors des transitions Wi-Fi/4G (débounce 1,5s), validation en direct via markOnline et suppression du bandeau cache intempestif au démarrage",
                "🔴 [CRITIQUE] Changement d'icône 100% Seamless : Élimination définitive du crash Android (AMS), activation sécurisée DONT_KILL_APP sans interruption de l'application et ancrage sur la ville principale",
                "🟠 [MAJEUR] Refonte du radar de précipitations : Retrait temporaire de l'ancien module (remplacé depuis par le radar RainViewer + ArcGIS)",
                "🔵 [PRÉCISION] Authenticité & cohérence AROME HD : Alignement parfait des températures entre carte Hero, carrousel horaire (Actuel), courbes 24h et extrêmes journaliers (tempMax >= actuel >= tempMin)",
                "🟢 [CORRECTION] Fenêtre d'observation céleste : Restriction stricte à la nuit noire astronomique (21h00 - 05h30) et élimination définitive de l'horaire erroné en pleine journée"
            )
        ),
        VersionRelease(
            version = "2.3.1",
            buildNumber = 15,
            releaseDate = "12 Octobre 2026",
            title = "Optimisations UI & UX, Marges Graphiques et Publicité Dark Mode",
            isMajor = false,
            changes = listOf(
                "Pills de l'aperçu du moment : Défilement horizontal (marquee) garanti sans coupure et textes concis",
                "Sélecteur de modèles : Simplification avec AROME HD, Multi-Sources et ECMWF sans libellés tronqués",
                "Badge éphéméride : Élargissement et simplification pour éviter la césure de mot en haut à droite",
                "Tag Icône live : Contraste rehaussé en blanc pur sur fond sombre avec point vert d'activité sous le titre",
                "Courbes 24h : Marge de respiration au-dessus et en-dessous pour éviter que les tracés ne frôlent les libellés d'axes",
                "Synchronisation du risque de pluie : Données harmonisées entre l'aperçu, la courbe 24h et les indicateurs d'atmosphère",
                "Publicité Native Dark Mode (#1e293b) & Option de suppression des publicités (In-App Ad-Free) dans les paramètres"
            )
        ),
        VersionRelease(
            version = "2.3.0",
            buildNumber = 14,
            releaseDate = "11 Octobre 2026",
            title = "Icône d'Application Premium & Dynamique selon la Météo",
            isMajor = true,
            changes = listOf(
                "Refonte complète de l'icône de l'application en qualité ultra haute définition 3D skeuomorphique et verre dépoli",
                "Changement d'icône dynamique en temps réel selon la météo actuelle à Méru (Soleil, Nuageux, Pluie, Orage, Neige)",
                "Icônes adaptatives vectorielles et déclinaisons matricielles haute résolution conformes aux standards Material You",
                "Indicateur d'icône live dans la barre supérieure et panneau de contrôle dédié dans les paramètres"
            )
        ),
        VersionRelease(
            version = "2.2.4",
            buildNumber = 13,
            releaseDate = "11 Octobre 2026",
            title = "Contraste Renforcé du Bandeau d'Alerte & Vigilance",
            isMajor = false,
            changes = listOf(
                "Contraste rehaussé pour le bandeau d'alerte et vigilance météo situé sous l'aperçu du moment",
                "Fond en verre dépoli sombre haute densité (80% d'opacité) avec bordure subtilement teintée selon le niveau de vigilance",
                "Badge d'identification de la vigilance contrasté et typographie blanche pure pour une lisibilité parfaite sur fond gris nuageux",
                "Détails des alertes et consignes de sécurité stylisés avec haute clarté visuelle"
            )
        ),
        VersionRelease(
            version = "2.2.3",
            buildNumber = 12,
            releaseDate = "11 Octobre 2026",
            title = "Contraste Élevé & Lisibilité Optimale sur Fond Gris",
            isMajor = false,
            changes = listOf(
                "Augmentation du contraste du message et du badge 'Aperçu du moment' pour une visibilité parfaite sur fond gris nuageux",
                "Fond de carte en verre dépoli haute densité (80% d'opacité) et typographie blanche nette avec badge cyan",
                "Ajustement du dégradé gris ardoise atmosphérique pour garantir un contraste irréprochable et un confort de lecture maximal",
                "Renforcement de l'opacité des surfaces glassmorphism sur l'ensemble de l'application"
            )
        ),
        VersionRelease(
            version = "2.2.2",
            buildNumber = 11,
            releaseDate = "11 Octobre 2026",
            title = "Dégradé Atmosphérique Unique par Condition Météo",
            isMajor = false,
            changes = listOf(
                "Dégradé vertical de couleur harmonieux représentant fidèlement le ciel selon le temps actuel",
                "Bleu ciel authentique et lumineux pour ciel dégagé (bleu azur au zénith vers ciel pur)",
                "Camaïeux ardoise et bleus profonds pour temps couvert, pluie et orage, sans aucune teinte orange parasite",
                "Rendu réaliste et immersif sublime sans couleur criarde"
            )
        ),
        VersionRelease(
            version = "2.2.1",
            buildNumber = 10,
            releaseDate = "11 Octobre 2026",
            title = "Couleur Unique par Condition Météo en Arrière-plan",
            isMajor = false,
            changes = listOf(
                "Arrière-plan monochrome épuré avec exactement une seule couleur harmonieuse par condition météo",
                "Suppression intégrale des teintes orangées parasites au crépuscule et à l'aube",
                "Nuages blancs lumineux et rayons solaires dorés cristallins sans halo orange",
                "Cohérence visuelle totale et lisibilité optimale des données météo"
            )
        ),
        VersionRelease(
            version = "2.2.0",
            buildNumber = 9,
            releaseDate = "11 Octobre 2026",
            title = "Atmosphère Ultra-Réaliste & Nuages Volumétriques",
            isMajor = false,
            changes = listOf(
                "Suppression complète des boules / orbes géométriques en arrière-plan",
                "Manteau nuageux volumétrique ultra-réaliste avec vagues harmoniques et liseré argenté (silver lining)",
                "Rayons crépusculaires solaires (God Rays) cinématiques avec flare anamorphique et diffusion Rayleigh",
                "Simulation d'averses et d'orages cinématiques avec rideaux de pluie (virga), buée sur l'objectif et éclairs ramifiés",
                "Ciel nocturne avec étoiles scintillantes de précision et traînées d'étoiles filantes",
                "Animation 100% continue et fluide cadencée au VSYNC sans aucune rupture de boucle"
            )
        ),
        VersionRelease(
            version = "2.1.0",
            buildNumber = 8,
            releaseDate = "08 Octobre 2026",
            title = "Icônes Claymorphism 3D & Briefing Météo Intelligent",
            isMajor = false,
            changes = listOf(
                "Remodelisation complète des icônes météo 3D Claymorphic conforme à la charte graphique de référence",
                "Nouveau briefing conversationnel intelligent en haut d'écran intégré au décor",
                "Courbe 24h avec repères visuels nets pour différencier température, humidité et pluie",
                "Défilement horizontal fluide des modes de courbes sans texte tronqué"
            )
        ),
        VersionRelease(
            version = "2.0.0",
            buildNumber = 7,
            releaseDate = "07 Octobre 2026",
            title = "Refonte Graphique Photoréaliste & Atmosphère Plein Écran",
            isMajor = true,
            changes = listOf(
                "Arrière-plan atmosphérique plein écran vivant et photoréaliste fidèle aux vidéos de démonstration météo de référence",
                "Simulation ultra-réaliste de pluie : traînées 3D multicouches orientées selon le vent de Méru, condensation et ruissellement de gouttes sur la vitre",
                "Orages immersifs avec flashs atmosphériques et éclairs électriques ramifiés procéduraux",
                "Ciel ensoleillé photoréaliste : disque solaire, rayons crépusculaires oscillants et poussières dorées en suspension",
                "Design Liquid Glassmorphism (verre dépoli translucide) pour toutes les cartes et indicateurs du tableau de bord",
                "Ciel nocturne avec constellation d'étoiles scintillantes et halo lunaire",
                "Optimisation GPU matérielle à 120 FPS constants avec zéro allocation mémoire par trame"
            )
        ),
        VersionRelease(
            version = "1.5.0",
            buildNumber = 6,
            releaseDate = "07 Octobre 2026",
            title = "Moteur visuel 2.5D/3D & Atmosphère vivante",
            isMajor = false,
            changes = listOf(
                "Moteur 2.5D/3D temps réel avec perspective dynamique réactive au toucher",
                "Effets météo immersifs selon conditions : pluie avec traînées inclinées selon le vent de Méru",
                "Gouttes d'eau sur vitre avec réfraction et reflets spéculaires",
                "Éclairs atmosphériques pour temps orageux et rayons solaires dorés pour ciel dégagé",
                "Optimisation extrême 120 FPS : zéro allocation mémoire dans les boucles de rendu (zéro saccade)",
                "Interrupteur d'activation / désactivation dans les Paramètres"
            )
        ),
        VersionRelease(
            version = "1.4.0",
            buildNumber = 5,
            releaseDate = "07 Octobre 2026",
            title = "Indice UV en temps réel & Recommandations",
            isMajor = false,
            changes = listOf(
                "Ajout de la nouvelle carte Indice UV en temps réel pour Méru",
                "Échelle colorimétrique OMS (Faible, Modéré, Élevé, Très élevé, Extrême)",
                "Conseils de protection solaire personnalisés et prévision du pic UV"
            )
        ),
        VersionRelease(
            version = "1.3.0",
            buildNumber = 4,
            releaseDate = "07 Octobre 2026",
            title = "Système de versioning & Panneau Paramètres",
            isMajor = false,
            changes = listOf(
                "Mise en place d'un système de versioning dynamique incrémental lié à BuildConfig",
                "Ajout du panneau complet 'Paramètres & À propos' avec historique des versions",
                "Gestion du cache local et affichage des métadonnées de l'application"
            )
        ),
        VersionRelease(
            version = "1.2.0",
            buildNumber = 3,
            releaseDate = "07 Octobre 2026",
            title = "Courbes interactives 24h & Visualisation",
            isMajor = false,
            changes = listOf(
                "Intégration d'un graphique interactif 24h avec splines cubiques de Bézier",
                "Visualisation des courbes de températures et de probabilités de pluie",
                "Curseur tactile d'inspection horaire en temps réel avec infobulle dynamique"
            )
        ),
        VersionRelease(
            version = "1.1.0",
            buildNumber = 2,
            releaseDate = "07 Octobre 2026",
            title = "Optimisations de fluidité 120 FPS",
            isMajor = false,
            changes = listOf(
                "Suppression des recompositions complètes par image de l'écran principal",
                "Passage au défilement accéléré matériellement sur le GPU",
                "Remplacement du défilement des heures par un LazyRow optimisé",
                "Zéro allocation mémoire lors des rotations de la boussole et des tracés Canvas"
            )
        ),
        VersionRelease(
            version = "1.0.0",
            buildNumber = 1,
            releaseDate = "07 Octobre 2026",
            title = "Lancement Initial Météo Méru",
            isMajor = true,
            changes = listOf(
                "Modèle AROME HD 1.3 km de Météo-France pour la commune de Méru (60110)",
                "Alertes météorologiques et vigilance en temps réel pour l'Oise",
                "Indice de qualité de l'air européen (EAQI), PM2.5, PM10, NO2, O3, SO2",
                "Vitesse du vent, rafales avec boussole dynamique et prévisions 7 jours"
            )
        )
        )
    }
}
