<div align="center">

# ☁️ Nuage

**La météo sans pistage, qui suit l'endroit où tu es.**

[![Dernière version](https://img.shields.io/github/v/release/VGioM/Nuage?label=version&color=1f6fc0)](../../releases/latest)
![Android 8+](https://img.shields.io/badge/Android-8%2B-3ddc84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff?logo=kotlin&logoColor=white)
[![Licence GPL-3.0](https://img.shields.io/badge/licence-GPL--3.0-blue)](LICENSE)

<img src="docs/screenshots/1-accueil.png" width="200" alt="Accueil" />
<img src="docs/screenshots/2-previsions.png" width="200" alt="Prévisions sur 10 jours et détails" />
<img src="docs/screenshots/3-pluie.png" width="200" alt="Pluie dans les 2 heures" />

</div>

---

## ✨ Fonctions

| | |
|---|---|
| 🎨 **Ciel animé** | Le fond suit le temps qu'il fait : soleil, nuages qui dérivent, pluie, neige, brume, orage, étoiles la nuit, lumière dorée au lever et au coucher du soleil. |
| 📍 **Ma position** | La météo de l'endroit où tu es, affichée tout de suite (dernière position connue) puis affinée par le GPS. Une position approximative suffit. |
| 🚗 **En déplacement** | En option, le widget et les alertes suivent ta position même appli fermée : dès que le téléphone a bougé d'environ 1,5 km (sans réveiller le GPS), et au plus tard toutes les 15, 30 ou 60 min. |
| 🏙️ **Villes** | Enregistre autant de villes que tu veux, dans l'ordre de ton choix, avec leur heure locale ; glisse d'une page à l'autre. |
| 🌡️ **Maintenant** | Température, ressenti, temps, min et max du jour. |
| ☔ **Pluie dans les 2 heures** | Au quart d'heure près : « Pluie vers 15:30 », avec un graphique. |
| 🕐 **Heure par heure** | 24 heures : temps, température et risque de pluie. |
| 📅 **10 jours** | Temps, risque de pluie, et écart min–max sur l'échelle de toute la période. |
| 📋 **Détails** | Indice UV, lever et coucher du soleil, vent (boussole), précipitations, ressenti, humidité et point de rosée, pression, visibilité. |
| ⚠️ **Alertes** | Orages, fortes pluies, vent violent, neige, verglas, grand froid, forte chaleur, UV très forts, et « pluie dans l'heure ». Tirées des prévisions, elles ne remplacent pas les vigilances officielles. |
| 🧩 **Widget** | Avec le ciel du moment en fond, il s'adapte à toutes les tailles : 1×1 (temps, température), étroit et haut (+ heures en colonne), large et court (+ 4 à 5 prochaines heures à côté), grand (+ 5 à 6 heures et jusqu'à 8 jours selon la hauteur). La pluie qui arrive dans l'heure passe en premier. |
| 🔄 **Mises à jour intégrées** | Nuage prévient quand une nouvelle version sort et l'installe. |

<div align="center">
<img src="docs/screenshots/4-villes.png" width="200" alt="Villes" />
<img src="docs/screenshots/5-reglages.png" width="200" alt="Réglages" />
<img src="docs/screenshots/6-widget.png" width="200" alt="Widget" />
</div>

## 🔒 Vie privée (et GrapheneOS)

- **Aucun compte, aucune publicité, aucun pistage.** Tes villes et réglages restent sur le téléphone.
- **Aucun service Google** : la position vient directement du GPS d'Android, le nom des lieux d'**OpenStreetMap**. Nuage marche donc tel quel sur GrapheneOS, sans Google Play.
- **Prévisions [Open-Meteo](https://open-meteo.com)** : service gratuit, sans clé ni compte, qui utilise les meilleurs modèles de chaque pays (Météo-France AROME en France…).
- Seules les coordonnées du lieu demandé sont envoyées à Open-Meteo et à OpenStreetMap (sans identifiant).

## 📥 Installer

Télécharge `Nuage-x.y.z.apk` dans la [dernière version](../../releases/latest) et ouvre-le sur le téléphone. Ensuite, Nuage se met à jour tout seul (Réglages › Mises à jour de Nuage).

## 🛠️ Compiler

```bash
./gradlew assembleDebug
```

JDK 21, Android SDK 37. Publication : `scripts/release.sh <version> "notes"` (APK signé localement).

## Licence

[GPL-3.0](LICENSE). Données météo : Open-Meteo (CC BY 4.0). Noms des lieux : © les contributeurs d'OpenStreetMap (ODbL).
