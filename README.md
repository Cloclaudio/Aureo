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
pour le contourner :

- **Phase 2 — API native Android 14+ ✅ implémentée** : `AudioManager.setPreferredMixerAttributes()`
  en `MIXER_BEHAVIOR_BIT_PERFECT`. Quand un DAC USB est branché, la lecture est sortie à la
  **fréquence native du fichier** (pas de SRC), sans root. Voir
  [`playback/bitperfect/`](app/src/main/java/com/aureo/player/playback/bitperfect/) :
  - `BitPerfectController` — détection du DAC USB, requête des attributs bit-perfect supportés,
    application/retrait des `setPreferredMixerAttributes`, état exposé à l'UI (`StateFlow`).
  - `BitPerfectAudioSink` (`ForwardingAudioSink`) — pose les attributs au moment exact du
    `configure()`, juste avant la création de l'`AudioTrack`.
  - Routage de la sortie vers le DAC via `ExoPlayer.setPreferredAudioDevice`.
  - Repli silencieux sur la sortie standard si indisponible (OS < 14, pas de DAC, ou pas de
    mode bit-perfect pour la fréquence). Badge d'état dans l'écran « lecture en cours ».
- **Phase 3 — Driver USB UAC 2.0 (NDK)** : transferts isochrones via `usbdevfs`, contournant
  AudioFlinger et le driver noyau. Bit-perfect universel + **DSD natif / DoP**.

> ⚠️ Le mode bit-perfect natif dépend du HAL constructeur (surtout Pixels/flagships récents) et
> nécessite un **DAC USB externe** + un **appareil physique** — non testable en émulateur. À
> valider sur votre matériel via le badge « BIT-PERFECT · X kHz / Y bit » de l'écran de lecture.

## Statut

- **Phase 1 (MVP)** — navigation dossiers, lecture mp3/flac/wav/ogg, pochette, contrôles. ✅
- **Phase 2 (bit-perfect natif Android 14+)** — implémentée ; à valider sur appareil + DAC USB.
- **Phase 3 (driver USB / DSD)** — à venir.
