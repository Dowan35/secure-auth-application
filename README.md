# secure-auth-application

# Secure QR — démo d'accès protégé par Play Integrity

Projet personnel/éducatif explorant comment sécuriser un QR code d'accès
affiché sur mobile contre la capture d'écran, le cast vers un autre appareil,
et l'usage sur un émulateur ou un appareil rooté — le genre de protections
qu'on trouve dans des applis de contrôle d'accès physique.

## Pourquoi ce projet

Après m'être demandé si une application de ce type pouvait être diffusée à
distance (cast d'écran vers un autre téléphone), j'ai voulu comprendre
concrètement comment une telle protection fonctionne et jusqu'où elle va :
quels mécanismes Android/Google empêchent ça, et quelles sont leurs limites
réelles. J'ai donc construit mon propre système complet (client + serveur) pour étudier
les deux côtés — attaque et défense — sur du code que je maîtrise entièrement.

## Fonctionnalités

- **QR code rotatif** : régénéré côté serveur toutes les 20 secondes, signé
  (HMAC) et à usage unique — même intercepté, un code expire vite et ne peut
  être scanné qu'une fois.
- **`FLAG_SECURE`** sur l'activité Android : bloque les captures d'écran,
  l'enregistrement vidéo et l'aperçu dans les tâches récentes — coupe la
  plupart des méthodes de cast standards.
- **Vérification Play Integrity (Google)** : avant d'afficher le moindre
  code, l'app demande un jeton d'intégrité signé par Google, vérifié côté
  serveur (nonce, intégrité de l'appareil `MEETS_DEVICE_INTEGRITY` /
  `MEETS_STRONG_INTEGRITY`, reconnaissance de l'app) — jamais le client qui
  décide lui-même s'il est "propre".
- **Détection d'émulateur en complément** (best-effort, signal indicatif
  seulement, pas une preuve).
- **Secrets externalisés** : IP de test, numéro de projet Google Cloud, etc.
  dans `local.properties` (jamais committé), injectés au build via
  `BuildConfig` et une ressource `network_security_config.xml` générée.

## Setup WSL rapide :

### Dans WSL (Ubuntu)
curl -fsSL https://deb.nodesource.com/setup_20.x | sudo -E bash -
sudo apt-get install -y nodejs

cd secure-qr-demo/backend
npm install

### Variables d'environnement pour cette session

Remplir ces 2 fichiers (enlever .example si besoin):
    android-app\local.properties
    backend\.env

Puis dans wsl faire :

npm start