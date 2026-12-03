<div align="center">

# ☁️ Nuage

**La météo sans pistage, qui suit l'endroit où tu es.**

[![Dernière version](https://img.shields.io/github/v/release/VGioM/Nuage?label=version&color=1f6fc0)](../../releases/latest)
![Android 8+](https://img.shields.io/badge/Android-8%2B-3ddc84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff?logo=kotlin&logoColor=white)
[![Licence GPL-3.0](https://img.shields.io/badge/licence-GPL--3.0-blue)](LICENSE)

<img src="docs/screenshots/1-accueil.png" width="200" alt="Accueil" />
<img src="docs/screenshots/2-previsions.png" width="200" alt="Prévisions sur 10 jours" />
<img src="docs/screenshots/3-details.png" width="200" alt="Qualité de l'air, pollens, lune" />

</div>

---

## ✨ Fonctions

| | |
|---|---|
| 🎨 **Ciel animé** | Le fond suit le temps qu'il fait : soleil, nuages qui dérivent, pluie, neige, brume, orage, étoiles la nuit, lumière dorée au lever et au coucher du soleil. |
| 📍 **Ma position** | La météo de l'endroit où tu es, affichée tout de suite (dernière position connue) puis affinée par le GPS. Une position approximative suffit. |
| 🚗 **En déplacement** | En option, les widgets et les alertes suivent ta position même appli fermée : dès que le téléphone a bougé d'environ 1,5 km (sans réveiller le GPS), et au plus tard toutes les 15, 30 ou 60 min. |
| 🏙️ **Villes** | Autant de villes que tu veux, dans l'ordre de ton choix, avec leur heure locale ; glisse d'une page à l'autre. |
| 🌡️ **Maintenant** | Température, ressenti, temps, min et max du jour, résumé des prochaines heures. |
| ☔ **Pluie dans les 2 heures** | Au quart d'heure près : « Pluie vers 15:30 », avec un graphique. |
| 🗺️ **Radar de pluie** | La pluie des 2 dernières heures sur la carte, animée ; zoom, déplacement, légende. |
| 📅 **10 jours** | Temps, risque de pluie, écart min–max. **Touche un jour** : son détail heure par heure (graphiques température et ressenti, pluie, vent et rafales, UV, humidité), soleil et lune. |
| 📋 **Détails** | Indice UV, soleil, vent (boussole), précipitations, ressenti, humidité et point de rosée, **qualité de l'air** (indice européen), **pollens** (Europe), pression, visibilité, **lune** (phase, lever, coucher, prochaine pleine lune). |
| 🚨 **Vigilances officielles** | Celles de Météo-France (et des services des autres pays d'Europe, via MeteoAlarm) pour le département du lieu, avec les conseils ; notification pour l'orange et le rouge. |
| ⚠️ **Alertes** | Tirées des prévisions : orages, fortes pluies, vent violent, neige, verglas, grand froid, forte chaleur, UV très forts, et « pluie dans l'heure ». |
| ☀️ **Résumé du matin** | En option, chaque jour à l'heure choisie : la journée en une notification (temps, températures, pluie, vent, vigilances), même téléphone en veille. |
| 🖼️ **Fond d'écran animé** | Au choix : **le temps qu'il fait** là où tu es (soleil qui suit sa course, pluie selon son intensité, neige, brume, orage, lune dans sa vraie phase la nuit), **la Terre** éclairée comme en ce moment (lumières des villes côté nuit, ta position en vert, vue rapprochée sur l'écran verrouillé qui s'éloigne au déverrouillage) ou **la Lune** dans sa phase du jour. Il réutilise les prévisions et la position de Nuage : aucune requête en plus, rien n'est dessiné quand il est caché, le ciel s'anime 5 secondes puis se fige (ou en continu, ou fixe), figé en économie de batterie. Images de la Terre et de la Lune : NASA (domaine public). |
| 🧩 **Widgets** | Avec le ciel du moment en fond, ils s'adaptent à toutes les tailles (du 1×1 au grand, avec les heures et jusqu'à 8 jours). **Un lieu par widget** : Ma position, ou la ville de ton choix (appui long › Configurer). |
| 🎯 **Icônes dessinées** | Un vrai jeu d'icônes météo en couleur, le même dans l'appli, les widgets et les notifications, et la Lune dessinée dans sa phase réelle. |
| ⚙️ **Réglages rangés** | Par thème : position et actualisation, unités, notifications, fond d'écran, widgets, mises à jour, à propos. |
| 📏 **Unités** | °C ou °F ; km/h, m/s, mph ou nœuds ; mm ou pouces ; hPa, mmHg ou inHg ; km ou miles. |
| 🔄 **Mises à jour intégrées** | Nuage prévient quand une nouvelle version sort et l'installe ; si tu fermes la demande d'Android sans le vouloir, « Installer » revient aussitôt. |

<div align="center">
<img src="docs/screenshots/4-jour.png" width="200" alt="Détail d'un jour" />
<img src="docs/screenshots/5-radar.png" width="200" alt="Radar de pluie" />
<img src="docs/screenshots/8-vigilances.png" width="200" alt="Vigilances officielles" />
<br/>
<img src="docs/screenshots/6-villes.png" width="200" alt="Villes" />
<img src="docs/screenshots/7-reglages.png" width="200" alt="Réglages rangés par thème" />
<img src="docs/screenshots/9-widget.png" width="200" alt="Widgets de toutes les tailles" />
<br/>
<img src="docs/screenshots/10-fond-ecran.png" width="200" alt="Fond d'écran : la Terre en direct" />
</div>

## 🔒 Vie privée (et GrapheneOS)

- **Aucun compte, aucune publicité, aucun pistage.** Tes villes et réglages restent sur le téléphone.
- **Aucun service Google** : la position vient directement du GPS d'Android. Nuage marche donc tel quel sur GrapheneOS, sans Google Play.
- Seules les coordonnées des lieux affichés sont envoyées, sans identifiant, à des services publics et gratuits :
  - **[Open-Meteo](https://open-meteo.com)** : prévisions (meilleurs modèles de chaque pays, Météo-France AROME en France…), qualité de l'air et pollens ;
  - **OpenStreetMap** : noms des lieux, département (pour les vigilances), fond de carte du radar ;
  - **[MeteoAlarm](https://meteoalarm.org)** : vigilances officielles (le flux du pays entier : ta position n'est pas envoyée) ;
  - **[RainViewer](https://www.rainviewer.com)** : images du radar, seulement quand tu ouvres le radar.
- La lune est calculée sur le téléphone.

Les vigilances couvrent la France département par département. Pour les autres pays, elles suivent le découpage de chaque service national et ne se rattachent pas toujours à un lieu. Le flux allemand, trop lourd (~10 Mo), n'est pas téléchargé.

## 📥 Installer

Télécharge `Nuage-x.y.z.apk` dans la [dernière version](../../releases/latest) et ouvre-le sur le téléphone. Ensuite, Nuage se met à jour tout seul (Réglages › Mises à jour de Nuage).

## 🛠️ Compiler

```bash
./gradlew assembleDebug
```

JDK 21, Android SDK 37. Publication : `scripts/release.sh <version> "notes"` (APK signé localement).

## Licence

[GPL-3.0](LICENSE). Données météo, qualité de l'air et pollens : Open-Meteo (CC BY 4.0), avec les données CAMS de Copernicus. Vigilances : MeteoAlarm et les services météo nationaux. Radar : RainViewer. Cartes et noms des lieux : © les contributeurs d'OpenStreetMap (ODbL). Calculs de la lune d'après SunCalc (V. Agafonkin).
