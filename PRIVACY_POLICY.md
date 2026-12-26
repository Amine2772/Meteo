# Politique de Confidentialité — Météo Méru

- **Dernière mise à jour :** 25 décembre 2026
- **Application :** Météo Méru (`com.aistudio.meteomeru.vjklra` — v4.9.2)
- **Éditeur / Développeur :** Amine
- **Contact :** [amineaboudrar48@gmail.com](mailto:amineaboudrar48@gmail.com)

> **En résumé :** Météo Méru est **100 % gratuite et sans publicité**. Elle fonctionne **sans création de compte**, **sans serveur personnel**, **sans suivi GPS en arrière-plan**, **sans collecte de données personnelles** et **sans SDK publicitaire**. Vos données météo et réglages sont stockés localement sur votre appareil.

---

## 1. Aucune collecte de données personnelles

Météo Méru est conçue selon le principe de minimisation des données (*Privacy by Design*) :

- **Aucun compte utilisateur** : aucune inscription, adresse e-mail, nom, numéro de téléphone ou identifiant personnel n'est demandé.
- **Aucun serveur développeur** : l'éditeur ne collecte, n'héberge, ne loue ni ne vend aucune donnée utilisateur.
- **Aucun outil d'analyse ou de pistage comportemental** : l'application n'embarque aucun SDK d'analytics tiers ni traceur publicitaire.

---

## 2. Données de localisation (GPS au premier plan uniquement)

L'application vous permet de consulter la météo de Méru (60110), de n'importe quelle commune française ou ville mondiale sans jamais activer la géolocalisation.

Si vous choisissez volontairement d'activer l'onglet **Position GPS** :

- Les autorisations `ACCESS_FINE_LOCATION` et `ACCESS_COARSE_LOCATION` sont utilisées **uniquement au premier plan** lorsque vous ouvrez ou actualisez l'onglet GPS.
- L'application **ne demande jamais** l'autorisation de localisation en arrière-plan (`ACCESS_BACKGROUND_LOCATION`).
- Vos coordonnées géographiques (latitude / longitude) sont transmises de manière strictement ponctuelle via HTTPS aux services météo publics afin d'obtenir vos prévisions locales, le radar pluie, la vigilance départementale et la luminosité du ciel nocturne. Le service système Android (`Geocoder`) et Google Play Services Location (`FusedLocationProvider`) peuvent être sollicités localement au premier plan pour obtenir la position et le nom de la commune. Elles ne sont jamais enregistrées sur un serveur distant ni liées à votre identité.
- Vous pouvez révoquer l'accès à la localisation à tout moment depuis les paramètres système d'Android sans affecter le reste de l'application.

---

## 3. Services tiers et API publiques consultés

Pour afficher des bulletins météorologiques scientifiques et un radar en direct, l'application effectue uniquement des requêtes HTTPS chiffrées vers les fournisseurs publics suivants :

| Fournisseur | Domaines interrogés | Données transmises | Finalité |
| :--- | :--- | :--- | :--- |
| **Open-Meteo** | `api.open-meteo.com`, `air-quality-api.open-meteo.com`, `archive-api.open-meteo.com`, `geocoding-api.open-meteo.com` | Coordonnées de la ville consultée ou terme de recherche | Prévisions AROME HD / ARPEGE (Météo-France), ECMWF IFS, qualité de l'air & pollens Copernicus CAMS, archives ERA5, recherche mondiale |
| **Météo-France / OpenDataSoft / MeteoAlarm** | `public.opendatasoft.com`, `feeds.meteoalarm.org` | Aucune donnée personnelle (code département uniquement / flux publics) | Alertes officielles de vigilance météorologique et bulletins tempêtes/orages |
| **RainViewer** | `api.rainviewer.com`, `tilecache.rainviewer.com` | Indices de tuiles cartographiques autour de la ville affichée | Flux temporel et calques radar de précipitations en direct |
| **EUMETSAT & NASA GIBS** | `view.eumetsat.int`, `gibs.earthdata.nasa.gov` | Indices de tuiles cartographiques / emprise géographique autour de la ville affichée | Couche satellite nuages infrarouge temps réel (Meteosat en Europe/Afrique/Atlantique, MODIS ailleurs dans le monde, sans clé API) |
| **Esri / ArcGIS Online** | `services.arcgisonline.com` | Indices de tuiles cartographiques autour de la ville affichée | Fonds de carte *Dark/Light Gray Canvas* et noms de villes (sans clé API) |
| **API Géo (Gouvernement Français)** | `geo.api.gouv.fr` | Nom de commune, code postal ou coordonnées GPS arrondies (~110 m) pour le géocodage inverse en France | Recherche et identification des 35 000 communes françaises |
| **NOAA SWPC** | `services.swpc.noaa.gov` | Aucune coordonnée personnelle (flux global planétaire) | Indice géomagnétique planétaire Kp et vitesse du vent solaire |
| **World Atlas VIIRS (D. Lorenz / GitHub Pages)** | `djlorenz.github.io` | Indice de tuile statique 5°×5° (aucune coordonnée GPS exacte ni identifiant ; non persisté pour la position GPS) | Luminosité artificielle du ciel nocturne (SQM / échelle de Bortle) |
| **GitHub Releases (optionnel, manuel)** | `api.github.com` | Aucune donnée personnelle (en-tête `User-Agent` générique de version uniquement) | Vérification manuelle d'une nouvelle version APK **uniquement** sur appui explicite du bouton « Vérifier » dans les paramètres |

Comme pour toute connexion Internet, ces serveurs tiers reçoivent techniquement votre adresse IP afin de renvoyer la réponse réseau, conformément à leurs politiques de confidentialité respectives.

---

## 4. Autorisations Android demandées

| Autorisation | Caractère | Justification |
| :--- | :--- | :--- |
| `INTERNET` | Automatique | Télécharger les bulletins météo, vigilances, tuiles radar et recherches de communes |
| `ACCESS_NETWORK_STATE` | Automatique | Détecter le passage hors-ligne et basculer automatiquement sur le cache local |
| `VIBRATE` | Automatique | Retour haptique natif haute précision sur les sélecteurs, le curseur Voyage dans le Temps et les interactions clés (sans collecte ni réseau) |
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | Facultative | Obtenir les prévisions pour votre position actuelle dans l'onglet GPS (premier plan uniquement) |
| `POST_NOTIFICATIONS` | Facultative | Afficher les alertes locales configurées par vos soins (vigilance, pluie imminente, inversion thermique, soirée Astro & aurores boréales) et la notification discrète du lecteur audio |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Facultative | Maintenir l'ambiance météo synthétisée en arrière-plan écran éteint uniquement si vous activez l'option « Lecture écran éteint » |

---

## 5. Stockage 100 % local, Audio DSP, Widget et Partage

Toutes les données de personnalisation et de confort sont stockées **exclusivement sur votre appareil** :

- **Base locale Room SQLite & caches locaux :** conservent temporairement les derniers bulletins météo et tuiles de pollution lumineuse des villes enregistrées (jamais les coordonnées GPS) pour une consultation hors-ligne rapide. Vous pouvez purger ce cache à tout moment depuis **Paramètres → Vider le cache**.
- **Préférences locales (`SharedPreferences`) & Sauvegarde Android (Auto Backup) :** mémorise vos villes favorites non-GPS, unités (°C/°F, km/h/m/s/mph, hPa/mmHg), thème (Clair/Sombre/Système), modules du tableau de bord, modèle actif, préférences d'alertes, icône dynamique et réglages audio. Seuls ces réglages non sensibles et favoris manuels peuvent être inclus dans Android Auto Backup (Google Drive chiffré par votre compte Android) ; la base Room, les coordonnées GPS, l'état WorkManager/widgets/notifications, l'icône dynamique et le cache atlas VIIRS en sont strictement exclus (`backup_rules.xml` & `data_extraction_rules.xml`).
- **Ambiance sonore météo (DSP 32 kHz, 4 couches)** : les ambiances sonores (pluie, vent, neige, tonnerre, oiseaux, grillons) sont **synthétisées procéduralement à 100 % sur l'appareil**. L'application n'accède jamais au microphone et ne télécharge aucun fichier audio tiers.
- **Widget écran d'accueil (Jetpack Glance) & Alertes locales (WorkManager)** : le widget et les vérifications périodiques d'alertes s'exécutent localement pour la ville configurée et n'utilisent pas votre GPS en arrière-plan.
- **Partage de bulletin météo** : la génération d'une carte météo PNG temporaire via `FileProvider` n'est déclenchée que lorsque vous appuyez explicitement sur le bouton **Partager**.

---

## 6. Publicité et monétisation

- Météo Méru est **100 % gratuite et sans publicité**.
- Aucun SDK publicitaire tiers (tel que Google Mobile Ads / AdMob) n'est inclus dans l'application, aucune bannière publicitaire n'est affichée et aucun identifiant publicitaire Android (`AD_ID`) n'est collecté ni partagé.

---

## 7. Sécurité, conformité RGPD et droits des utilisateurs

- **Chiffrement en transit** : l'ensemble des échanges avec les API météorologiques et cartographiques s'effectue exclusivement via **HTTPS (TLS)**.
- **Suppression et contrôle total** : puisque aucune donnée personnelle n'est stockée sur des serveurs développeur, la purge du cache dans les Paramètres ou la désinstallation de l'application efface immédiatement les données et caches locaux sur l'appareil (et vous pouvez désactiver Android Auto Backup dans les paramètres système Android).
- **Protection des mineurs** : Météo Méru est une application d'information météorologique grand public ne collectant aucune donnée personnelle, y compris auprès des enfants de moins de 13 ans.
- **Droits RGPD (Union européenne)** : pour toute question relative à la protection de vos données ou demande d'information, vous pouvez nous écrire directement à l'adresse ci-dessous.

---

## 8. Modifications et contact

Cette politique de confidentialité peut être mise à jour en cas d'évolution technique ou réglementaire. La date figurant en haut de cette page indique la dernière révision en vigueur.

- **E-mail développeur :** [amineaboudrar48@gmail.com](mailto:amineaboudrar48@gmail.com)
- **Dépôt du projet :** [github.com/Amine2772/Meteo](https://github.com/Amine2772/Meteo)
