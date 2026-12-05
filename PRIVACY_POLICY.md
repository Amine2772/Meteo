# Politique de Confidentialité — Météo Méru

**Dernière mise à jour :** 7 octobre 2026  
**Application :** Météo Méru (Android)  
**Éditeur / Développeur :** Équipe Météo Méru  
**Contact :** amineaboudrar48@gmail.com  

---

## 1. Introduction
La présente Politique de Confidentialité décrit la manière dont l'application mobile **Météo Méru** (« l'Application ») traite les données des utilisateurs lors de son utilisation sur le système d'exploitation Android et sur le Google Play Store.

Nous accordons une importance primordiale au respect de votre vie privée et à la protection de vos données personnelles, conformément au Règlement Général sur la Protection des Données (RGPD) et aux règles de confidentialité de Google Play.

---

## 2. Données de Localisation Géographique (Location Data)

### 2.1 Utilisation par défaut
Par défaut, **Météo Méru** est configurée pour fournir les prévisions météorologiques, les modélisations à haute résolution AROME HD (1.3 km) de Météo-France et les alertes de vigilance spécifiquement pour la ville de **Méru (code postal 60110, département de l'Oise, France)** et ses environs immédiats.  
Dans ce mode standard, **aucune coordonnée GPS en temps réel n'est collectée** auprès de votre appareil.

### 2.2 Données de localisation approximative ou précise (si activée)
Si une fonctionnalité optionnelle de géolocalisation automatique est activée par l'utilisateur pour adapter les prévisions lors de déplacements :
- **Finalité unique :** Les coordonnées de latitude et longitude sont utilisées exclusivement en mémoire volatile sur l'appareil pour interroger les API de prévisions météorologiques (Open-Meteo, Météo-France) correspondant au secteur géographique demandé.
- **Non-conservation :** Vos coordonnées géographiques précises ne sont **ni enregistrées**, **ni stockées de façon permanente** sur nos serveurs.
- **Non-partage :** Vos données de position ne sont jamais vendues, cédées, louées ou partagées à des fins de profilage ou de ciblage commercial.
- **Accès en arrière-plan :** L'Application **ne suit pas** votre position géographique en arrière-plan (Background Location).

---

## 3. Données Techniques et Réseau

Pour communiquer avec les serveurs météorologiques publics, l'Application utilise les autorisations réseau suivantes :
- `android.permission.INTERNET` : Permet le téléchargement des bulletins météorologiques, des courbes horaires et des données d'observation.
- `android.permission.ACCESS_NETWORK_STATE` : Permet de vérifier si l'appareil dispose d'une connexion active (Wi-Fi ou cellulaire) avant d'émettre des requêtes et d'éviter les erreurs réseau.

Ces requêtes transmettent les en-têtes réseau techniques standards (tels que l'adresse IP temporaire de connexion) directement aux fournisseurs d'infrastructure pour la transmission des paquets HTTP/HTTPS. Aucune donnée d'identification personnelle n'est associée à ces requêtes.

---

## 4. Publicités (Google AdMob / Google Mobile Ads)

L'Application peut intégrer la bibliothèque **Google Mobile Ads SDK (Google AdMob)** pour afficher des bandeaux ou encarts publicitaires non intrusifs :
- Google AdMob peut collecter et traiter des identifiants anonymisés liés à l'appareil (identifiant publicitaire Android / Advertising ID) ainsi que des données d'interaction publicitaire, conformément aux [Règles de confidentialité de Google](https://policies.google.com/privacy).
- Vous pouvez à tout moment réinitialiser ou désactiver la personnalisation des annonces directement dans les paramètres de votre smartphone Android :  
  *Paramètres > Google > Annonces > Réinitialiser l'identifiant publicitaire ou supprimer l'identifiant publicitaire.*
- Conformément aux exigences du Google Play Store, l'Application déclare sa conformité publicitaire dans la Google Play Console.

---

## 5. Stockage Local sur l'Appareil

L'Application conserve uniquement des préférences locales sur le terminal de l'utilisateur (par exemple : activation des effets 3D atmosphériques, modèle météo favori tel qu'AROME HD ou ECMWF).  
Ces préférences restent cantonnées à l'espace de stockage privé de l'Application (SharedPreferences / DataStore) et sont automatiquement effacées si vous désinstallez l'Application.

---

## 6. Protection des Enfants

L'Application ne s'adresse pas spécifiquement aux enfants de moins de 13 ans et ne collecte sciemment aucune donnée personnelle auprès de mineurs. Le contenu météorologique est classé tout public (IARC / PEGI 3).

---

## 7. Vos Droits

Conformément à la réglementation applicable (RGPD), vous disposez du droit d'accès, de rectification et d'opposition au traitement de toute donnée potentielle.  
Puisque **Météo Méru** ne requiert aucune création de compte, aucun mot de passe ni identifiant nominatif, aucune donnée privée n'est reliée à votre identité civile.

Pour toute question ou demande concernant la présente Politique de Confidentialité, vous pouvez contacter l'équipe à l'adresse e-mail :  
📧 **amineaboudrar48@gmail.com**

---

## 8. Modifications de la Politique de Confidentialité

Nous nous réservons le droit de mettre à jour la présente politique afin de refléter d'éventuelles évolutions techniques, légales ou fonctionnelles de l'Application. La version à jour sera toujours consultable au sein du référentiel et sur la fiche de l'Application sur le Google Play Store.
