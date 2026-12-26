# Crédits Audio — Météo Méru

Les enregistrements audio embarqués dans `app/src/main/res/raw/` sont utilisés en mode hybride avec le moteur DSP temps réel 4 couches (`FourLayerWeatherDsp`). Ils proviennent de la collection préparée (filtre passe-haut 35 Hz, égalisation de volume, fondus d'extrémité, encodage Ogg Vorbis mono 24/32 kHz) par [Lightweight-Weather-and-Skies](https://github.com/HimioneGranger/Lightweight-Weather-and-Skies).

| Ressource Android | Fichier source | Auteur | Licence | Origine |
| :--- | :--- | :--- | :--- | :--- |
| `sfx_thunder_1.ogg` | `thunder_var1.ogg` | Gregor Quendel | **CC BY 4.0** | [OpenGameArt — Thunder / Lightning Ambience](https://opengameart.org/content/thunder-lightning-ambience-field-recording) |
| `sfx_thunder_2.ogg` | `thunder_var2.ogg` | Gregor Quendel | **CC BY 4.0** | [OpenGameArt — Thunder / Lightning Ambience](https://opengameart.org/content/thunder-lightning-ambience-field-recording) |
| `sfx_thunder_3.ogg` | `thunder_var3.ogg` | Gregor Quendel | **CC BY 4.0** | [OpenGameArt — Thunder / Lightning Ambience](https://opengameart.org/content/thunder-lightning-ambience-field-recording) |
| `sfx_rain_soft.ogg` | `rain_soft.ogg` | barkenov | **CC0 1.0** | [Freesound — Soft rain.WAV](https://freesound.org/people/barkenov/sounds/640655/) |
| `sfx_rain_steady.ogg` | `rain_var1.ogg` | Ylmir | **CC0 1.0** | [OpenGameArt — Rain (loopable)](https://opengameart.org/content/rain-loopable) |
| `sfx_wind_bed.ogg` | `wind.ogg` | felix.blume *(éd. Porrumentzio)* | **CC0 1.0** | [Freesound #217506 — via Blanket](https://freesound.org/people/felix.blume/sounds/217506/) |
| `sfx_hail.ogg` | `rain_var3.ogg` | Ylmir | **CC0 1.0** | [OpenGameArt — Rain (loopable)](https://opengameart.org/content/rain-loopable) |
| `sfx_birds.ogg` | `nature/birds.ogg` | isaiah658 | **CC0 1.0** | [OpenGameArt — Ambient Bird Sounds](https://opengameart.org/content/ambient-bird-sounds) |
| `sfx_crickets.ogg` | `nature/insects.ogg` | Wolfgang_ | **CC0 1.0** | [OpenGameArt — Crickets Ambient Noise](https://opengameart.org/content/crickets-ambient-noise-loopable) |

### Note d'attribution CC BY 4.0 (Tonnerre)
- Extraits `sfx_thunder_1.ogg`, `sfx_thunder_2.ogg`, `sfx_thunder_3.ogg` : issus de *Thunder / Lightning Ambience – Field Recording* par **Gregor Quendel**, sous licence [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Adaptés (découpe, filtre passe-haut 35 Hz, niveau ajusté, fondus, mono 24 kHz Ogg Vorbis) ; aucune approbation de l'auteur d'origine n'est impliquée.
- En cas d'indisponibilité de décodage `MediaCodec` (ex. environnement JVM/Robolectric), le moteur bascule automatiquement sur la synthèse DSP pure sans interruption.
