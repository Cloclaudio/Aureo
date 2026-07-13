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
- 🎚️ **Badge de format** — extension / fréquence / profondeur de bits du morceau en cours ;
  pour le DSD, lecture directe de l'en-tête (`DSF · DSD64 · DoP · 176.4 kHz · 24 bit`).
- 🔁 **Répétition** (off / all / one) et **aléatoire** depuis l'écran de lecture.
- 🎛️ **Égaliseur 10 bandes** (31 Hz → 16 kHz, octaves ISO, ±15 dB) sur l'effet système
  `DynamicsProcessing` (Android 9+), avec préréglages ; appliqué à la sortie Android standard.
- 🗂️ **Tri** du navigateur (nom A→Z / Z→A, plus récents / plus anciens), persisté.
- 📜 **File d'attente** : voir la file, sauter à un morceau, réordonner (monter/descendre),
  retirer un élément, vider la file.
- 🎵 **DSD** (`.dsf`, `.dff`) : lecture via **DoP** (DSD-over-PCM) à travers le chemin
  bit-perfect (voir Phase 3 ci-dessous).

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

Deux **flavors** de distribution :

- **`full`** (défaut) — usage sideload : garde `MANAGE_EXTERNAL_STORAGE` pour le parcours
  direct du système de fichiers.
- **`play`** — conforme Google Play : retire cette permission (parcours via SAF uniquement,
  l'option « Accès complet aux fichiers » disparaît de l'UI).

```bash
./gradlew assembleFullDebug   # APK sideload : app/build/outputs/apk/full/debug/
./gradlew assemblePlayDebug   # APK conforme Play Store
./gradlew test                # tests unitaires (toutes variantes)
```

### Build release signé

1. Créez une keystore (une fois) :
   ```bash
   keytool -genkey -v -keystore aureo-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias aureo
   ```
2. Copiez `keystore.properties.example` en `keystore.properties` (git-ignoré) et renseignez les
   chemins/mots de passe.
3. Générez l'APK signé :
   ```bash
   ./gradlew assembleFullRelease   # ou assemblePlayRelease
   ```
   Sans `keystore.properties`, le build release retombe sur la signature debug.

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
- **Phase 3 — DSD via DoP ✅ implémentée (étape 1)** : lecture des `.dsf`/`.dff` en encapsulant
  le flux DSD dans du PCM 24-bit (DoP) envoyé au DAC via le chemin bit-perfect de la Phase 2.
  Voir [`dsd/`](app/src/main/java/com/aureo/player/dsd/) :
  - `DsdHeader` — parsing des en-têtes DSF (little-endian) et DFF/DSDIFF (big-endian).
  - `DsdData` — dé-entrelacement par canal (blocs DSF / octets DFF) et remise en ordre de bits
    (DSF est LSB-first, DoP exige MSB-first).
  - `DopPacker` — empaquetage DSD → PCM 24-bit avec marqueurs DoP alternés `0x05`/`0xFA`.
  - `DsdExtractor` (+ `DsdExtractorsFactory`) — extracteur Media3 qui sort le DoP au débit
    natif (DSD/16, ex. DSD64 → 176.4 kHz), branché dans ExoPlayer.
  - Couvert par des tests unitaires (`app/src/test/.../dsd/`).
- **Phase 3 — étape 2 (fondations posées 🚧)** : driver USB UAC 2.0 (NDK), transferts isochrones
  via `usbdevfs`, pour le bit-perfect universel + **DSD natif** (au-delà du DoP). Voir
  [`usb/`](app/src/main/java/com/aureo/player/usb/) et [`cpp/`](app/src/main/cpp/) :
  - `UsbAudioClass` — parsing des descripteurs UAC (interfaces, alt settings, formats, débits,
    endpoints isochrones). Couvert par tests unitaires.
  - `UsbAudioManager` — découverte du DAC via `UsbManager`, flux de permission, réclamation
    d'interface, exposition des capacités (`StateFlow`). Câblé dans l'app : détection à chaud
    (attach/détach) et **dialogue « Sortie USB »** (icône USB de la barre) qui affiche le DAC,
    ses capacités (classe, débit/profondeur max, DoP), la demande de permission et un bouton
    **« Tester la sortie native »** (bring-up du chemin isochrone).
  - `UsbAudioEngine` — enveloppe cycle de vie (`UsbAudioManager` + `NativeUsbAudio`) : `probe()`
    (bring-up) et `openStream()` (flux isochrone pour la lecture).
  - `UsbAudioSink` (`ForwardingAudioSink`) — **commutation du moteur derrière la `MediaSession`** :
    quand la route « USB natif » est choisie et qu'un flux s'ouvre, le PCM/DoP décodé est redirigé
    vers le driver natif au lieu de l'`AudioTrack` ; sinon repli transparent sur le chemin
    bit-perfect/standard. Chaîne : `UsbAudioSink → BitPerfectAudioSink → DefaultAudioSink`.
  - **Sélecteur de route** (dialogue « Sortie USB ») : *Auto (Android / bit-perfect)* ou
    *USB natif*, persisté (`DataStore`). « USB natif » n'est activable que si la lib native est
    compilée.
  - `NativeUsbAudio` — pont JNI chargé en sécurité (`isAvailable` faux si la lib n'est pas
    compilée → repli automatique).
  - `UsbControl` — requête `SET_CUR` de fréquence d'échantillonnage (endpoint UAC1 / clock UAC2)
    pour faire cadencer le DAC à la fréquence native. `UsbAudioManager.openForOutput` sélectionne
    l'alt setting exact (format/débit) et applique la fréquence avant le streaming.
  - `cpp/usb_uac.cpp` + `CMakeLists.txt` — **driver isochrone** : anneau de URBs (`URB_TYPE_ISO`,
    `ISO_ASAP`) maintenu soumis, **thread de reaping** (`REAPURB`) qui recharge/resoumet, tampon en
    anneau alimenté par `nativeWrite` qui **bloque quand plein** (régulation temps réel, sans
    horloge murale), **paquétisation fractionnaire** (ex. 44.1 kHz → 44/45 échantillons/ms), et
    compteur de trames réellement transférées (horloge de position du sink). Reste, selon le DAC :
    l'endpoint de **feedback** (rate-matching des endpoints asynchrones) — non implémenté ; les
    endpoints adaptatifs/synchrones fonctionnent.

  Le module natif est **désactivé par défaut** (build standard sans NDK). Pour l'activer :
  ```bash
  ./gradlew assembleDebug -PenableNativeUsb
  ```

> ⚠️ **À valider sur matériel.** Le bit-perfect natif dépend du HAL constructeur (Pixels/flagships
> récents) et nécessite un **DAC USB + appareil physique**. Pour le DSD/DoP, le DAC doit être
> compatible DoP **et** recevoir le PCM 24-bit **sans altération** (chemin bit-perfect 24-bit) —
> sinon les marqueurs DoP sont corrompus. Vérifiez via le badge de l'écran de lecture.

## Statut

- **Phase 1 (MVP)** — navigation, lecture mp3/flac/wav/ogg, pochette, contrôles. ✅
- **Phase 2 (bit-perfect natif Android 14+)** — implémentée ; à valider sur appareil + DAC USB.
- **Phase 3 (DSD → DoP)** — cœur DSD + extracteur Media3 + tests. ✅ ; sortie audible à valider
  sur DAC DoP.
- **Phase 3 étape 2 (driver USB natif)** — couche UAC (parsing/découverte/permission/fréquence),
  commutation de moteur (`UsbAudioSink`), driver isochrone complet (anneau URB + reaping + back-
  pressure temps réel + horloge de position). 🎧 À valider sur DAC (flag `-PenableNativeUsb` ;
  feedback endpoint asynchrone restant).
