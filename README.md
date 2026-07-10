# Aureo

Lecteur de musique audiophile pour Android. Objectif à terme : lecture **bit-perfect /
bitstream** en contournant le rééchantillonnage 48 kHz d'Android, avec support DSD via DAC USB.

Ce dépôt contient la **Phase 1 (MVP)** ; les phases bit-perfect et DSD sont décrites plus bas.

## Fonctionnalités (MVP)

- 📂 **Parcours de dossiers** — via le Storage Access Framework (aucune permission de stockage
  requise) ou en **accès complet aux fichiers** (`MANAGE_EXTERNAL_STORAGE`, pour les grosses
  bibliothèques locales).
- ▶️ **Lecture** des formats `mp3`, `flac`, `wav`, `ogg` (décodage natif Media3/ExoPlayer).
- 🖼️ **Pochette d'album** — extraite des métadonnées embarquées, avec repli sur
  `cover.jpg` / `folder.jpg` du dossier.
- 🔒 **Lecture en arrière-plan** — `MediaSessionService`, contrôles notification / écran
  verrouillé, gestion du focus audio et du débranchement du casque.
- 🎚️ **Badge de format** — extension / fréquence d'échantillonnage / profondeur de bits du
  morceau en cours (utile pour vérifier plus tard la sortie bit-perfect).
- 🎵 Les fichiers **DSD** (`.dsf`, `.dff`) sont listés ; leur lecture arrive avec la phase
  bit-perfect (un chemin DoP / DSD natif est nécessaire).

## Architecture

```
app/src/main/java/com/aureo/player/
├── data/         # Formats, navigation de dossiers (SAF + fichier direct), préférences
├── playback/     # MediaSessionService (ExoPlayer), MediaController, infos de format
└── ui/           # Compose : setup, navigateur, lecture en cours, mini-lecteur, thème
```

Le moteur audio est volontairement isolé derrière la `MediaSession` : les moteurs
**bit-perfect** (Phase 2) et **USB/DSD** (Phase 3) viendront s'y brancher sans toucher à l'UI.

## Prérequis de build

- Android Studio (Ladybug ou plus récent) **ou** le SDK Android en ligne de commande
- JDK 17
- `compileSdk = 35`, `minSdk = 26`

```bash
./gradlew assembleDebug     # génère app/build/outputs/apk/debug/app-debug.apk
```

> Le projet a été échafaudé hors ligne : la première synchronisation Gradle téléchargera les
> dépendances AndroidX/Media3 (dépôt Google Maven). Ouvrez-le dans Android Studio pour lancer
> l'app sur un appareil/émulateur.

## Feuille de route bit-perfect

L'audio Android impose par défaut un rééchantillonnage à 48 kHz (AudioFlinger). Deux chemins
pour le contourner, prévus en phases :

- **Phase 2 — API native Android 14+** : `AudioManager.setPreferredMixerAttributes()` en
  `MIXER_BEHAVIOR_BIT_PERFECT` pour sortir à la fréquence native du fichier vers un DAC USB,
  sans root. Dépend du HAL constructeur (repli automatique sur le moteur MVP sinon).
- **Phase 3 — Driver USB UAC 2.0 (NDK)** : transferts isochrones via `usbdevfs`, contournant
  AudioFlinger et le driver noyau. Bit-perfect universel + **DSD natif / DoP**.

Le vrai bit-perfect et le DSD natif nécessitent un **DAC USB externe** et un **appareil
physique** — non testables en émulateur.

## Statut

Phase 1 (MVP) — échafaudage complet. À valider sur appareil : navigation, lecture des 4 formats,
pochette, contrôles notification.
