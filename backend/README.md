# Backend demo — serveur de vérification

Ce serveur illustre le modèle correct : **le client ne décide jamais s'il est "intègre" — il transmet un jeton opaque, et seul le serveur, en interrogeant Google, décide.**

## Flux complet

1. `POST /session/start` → le serveur génère un **nonce** aléatoire (une seule fois, lié à une session en mémoire/DB) et le renvoie au client.
2. Le client Android appelle l'API Play Integrity avec ce nonce, reçoit un jeton **signé par Google** (illisible et non modifiable côté client), et l'envoie à :
3. `POST /session/verify-integrity` avec `{ sessionId, integrityToken }`.
   Le serveur appelle l'API Google `playintegrity.v1.decodeIntegrityToken` avec ses propres identifiants (Service Account), jamais ceux du client. C'est **cette étape qui fait foi**, pas une valeur renvoyée par le téléphone.
4. Si `deviceIntegrity` contient `MEETS_STRONG_INTEGRITY` (ou `MEETS_DEVICE_INTEGRITY` selon le seuil choisi) ET que l'`appIntegrity`/`packageName` correspondent à votre vraie app signée avec votre vraie clé, la session passe en état `verified`.
5. Seule une session `verified` a le droit d'appeler `GET /session/code`, qui renvoie un **code à usage unique valable 20 secondes**, régénéré à chaque appel (jeton signé HMAC avec une clé secrète serveur + horodatage + ID de session).
6. Votre scanner (le "lecteur club") appelle `POST /code/validate` avec le code scanné : le serveur vérifie la signature, l'expiration, et qu'il n'a pas déjà été consommé (marque le code comme "utilisé" en mémoire/DB pour empêcher le rejeu).

## Pourquoi cette architecture et pas autre chose

- **Le verdict d'intégrité ne doit jamais être évalué par le client.** Un client est un terminal que l'attaquant contrôle physiquement ; seule une vérification qui a lieu entièrement sur une machine que vous contrôlez (votre serveur) ne peut pas être patchée par l'utilisateur.
- **Le nonce empêche le rejeu d'un jeton d'intégrité valide capturé ailleurs** : chaque jeton n'est valable que pour la session qui a demandé ce nonce précis.
- **Le code tourne toutes les 20s et se consomme une seule fois** : même si quelqu'un parvenait à filmer/transmettre l'écran en direct (ce que `FLAG_SECURE` empêche côté Android), la fenêtre d'exploitation est minime et un seul scan est possible par code.

## Installation

```bash
npm install
```

Il vous faut :
1. Un projet Google Cloud avec l'API **Play Integrity** activée.
2. Un **Service Account** avec le rôle `playintegrityapi.readonly` (ou équivalent), sa clé JSON téléchargée.
3. Variables d'environnement :

```bash
export GOOGLE_APPLICATION_CREDENTIALS=/chemin/vers/service-account.json
export ANDROID_PACKAGE_NAME=com.example.secureqr
export CODE_SIGNING_SECRET="change-moi-en-production-avec-un-secret-genere-aleatoirement"
export PORT=3000
```

```bash
npm start
```

## Important

Ceci est un **squelette pédagogique**, pas un service de production :
- Le stockage des sessions est en mémoire (`Map`), à remplacer par Redis/une base de données avec expiration (TTL) en production.
- Ajoutez HTTPS (reverse proxy type nginx/Caddy avec certificat), rate-limiting, et journalisation des anomalies (plusieurs sessions `verified` pour le même compte en peu de temps, etc.).
- Le scanner physique ("lecteur club") doit lui aussi être authentifié auprès du serveur (clé API dédiée), pour qu'un faux scanner ne puisse pas valider n'importe quel code.
