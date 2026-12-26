# Politique de sécurité — Météo Méru

La sécurité des utilisateurs et le respect strict de leur vie privée sont au cœur de **Météo Méru**.

---

## Versions prises en charge

Seule la branche courante publiée est maintenue avec des correctifs de sécurité :

| Version | Prise en charge |
| :--- | :---: |
| `4.5.x` | ✅ Oui |
| `< 4.9.5` | ❌ Non |

---

## Signaler une vulnérabilité

Si vous découvrez une faille de sécurité, une fuite potentielle de données ou un comportement à risque :

1. **N'ouvrez pas d'issue publique** sur GitHub.
2. Signalez le problème en privé via l'un des canaux suivants :
   - **GitHub Security Advisories** (onglet *Security → Report a vulnerability* sur [Amine2772/Meteo](https://github.com/Amine2772/Meteo/security)) ;
   - **Par e-mail** à [amineaboudrar48@gmail.com](mailto:amineaboudrar48@gmail.com) avec l'objet `[Sécurité] Météo Méru — <résumé court>`.

Merci d'inclure autant de détails que possible pour faciliter la reproduction et la correction :

- Version de l'application concernée (ex. `4.9.5`) et version d'Android ;
- Composant ou fichier source concerné ;
- Étapes de reproduction ou preuve de concept ;
- Impact potentiel évalué.

---

## Délai de prise en charge

- **Accusé de réception :** sous **72 heures** maximum.
- **Évaluation & correctif :** nous analysons le rapport, validons le correctif sans exposition publique prématurée et vous informons dès le déploiement de la mise à jour.

---

## Périmètre principal

Les zones considérées comme sensibles dans ce projet incluent notamment :

- Chiffrement strict HTTPS/TLS et validation des hôtes/URLs distantes (`Open-Meteo`, `MeteoAlarm`/`OpenDataSoft`, `RainViewer`, `EUMETSAT`, `NASA GIBS`, `Esri`, `API Géo`, `NOAA SWPC`, `World Atlas VIIRS`, `GitHub Releases`) ;
- Gestion des permissions Android (`ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` au premier plan uniquement, `POST_NOTIFICATIONS`, `VIBRATE` pour le retour haptique natif, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` optionnel écran éteint) ;
- Stockage local (Room SQLite, `SharedPreferences`, règles `backup_rules.xml` / `data_extraction_rules.xml`, `FileProvider`) et absence de persistance GPS ;
- Validation et bornage des entrées réseau (JSON, XML, GZIP, images/tuiles PNG) contre le déni de service ou les dépassements mémoire.
