# App Android — démo "Secure QR"

Appli pédagogique illustrant un QR code d'accès protégé, dans l'esprit de ce qu'on a discuté : `FLAG_SECURE` + Play Integrity + code rotatif côté serveur.

## Ce qui est implémenté

- **`FLAG_SECURE`** sur la fenêtre : empêche les captures d'écran, l'enregistrement et la plupart des méthodes de cast/mirroring standards (Google Cast, `MediaProjection` d'autres apps), parce qu'elles passent par le même pipeline de composition que les captures.
- **Vérification Play Integrity** avant d'afficher le moindre code : le flux `nonce (serveur) → token (Google) → vérification (serveur)` décrit dans `backend/README.md`.
- **QR code rotatif** : régénéré côté serveur toutes les 20 secondes et récupéré via polling, jamais généré ou "deviné" côté client.
- **Détection d'émulateur best-effort** (voir `EmulatorDetector.kt`) : un signal supplémentaire, PAS une protection suffisante à elle seule — voir la note de limites plus bas.

## Ce qui n'est PAS inclus (et pourquoi)

- Pas de certificate pinning TLS complet, pas d'obscurcissement de code (ProGuard/R8 avancé), pas de détection Frida/Xposed avancée : ce sont des couches supplémentaires réelles mais qui alourdiraient beaucoup cet exemple pédagogique. En production, ajoutez-les (ex: bibliothèque `SafetyNet`/`Play Integrity` + obfuscation + pinning avec OkHttp `CertificatePinner`).
- Aucune protection logicielle ne bloque la photo de l'écran par un second appareil — c'est une limite physique, pas un oubli.

## Build

1. Ouvrez `android-app/` dans Android Studio.
2. Renseignez dans `app/build.gradle` votre `cloudProjectNumber` (numéro de projet Google Cloud, pas l'ID) pour l'intégration Play Integrity — voir les commentaires dans `IntegrityRepository.kt`.
3. Changez `BACKEND_BASE_URL` dans `ApiClient.kt` pour pointer vers votre backend de test (ex: `http://100.104.216.126:3000` si vous testez avec l'émulateur Android Studio officiel contre le backend sur votre machine).

## Limites honnêtes (pour votre apprentissage, pas pour les contourner)

Comme discuté : aucune protection côté client n'est garantie à 100%. L'objectif réaliste est d'augmenter le coût/la détectabilité d'un contournement, pas de l'éliminer. Le véritable verdict de confiance reste toujours la vérification serveur du jeton Play Integrity — tout ce qui est affiché à l'écran côté client (y compris `EmulatorDetector`) n'est qu'un signal indicatif, jamais une preuve.
