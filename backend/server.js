/**
 * Backend demo — serveur de vérification pour l'appli "Secure QR" (projet pédagogique).
 *
 * Principe central : le client ne décide jamais s'il est "intègre".
 * Il transmet un jeton opaque signé par Google ; seul ce serveur,
 * en interrogeant l'API Play Integrity avec ses propres identifiants,
 * décide si la session a le droit de recevoir des codes d'accès.
 *
 * Voir README.md pour le flux complet et les instructions d'installation.
 */

require('dotenv').config();

const express = require('express');
const crypto = require('crypto');
const { v4: uuidv4 } = require('uuid');
const { google } = require('googleapis');
const { GoogleAuth } = require('google-auth-library');

const app = express();
app.use(express.json());

const PORT = process.env.PORT || 3000;
const ANDROID_PACKAGE_NAME = process.env.ANDROID_PACKAGE_NAME || 'com.example.secureqr';
const CODE_SIGNING_SECRET = process.env.CODE_SIGNING_SECRET;
const ALLOW_UNEVALUATED_APP_RECOGNITION =
  process.env.ALLOW_UNEVALUATED_APP_RECOGNITION === 'true';

if (!CODE_SIGNING_SECRET) {
  console.error('ERREUR: la variable d\'environnement CODE_SIGNING_SECRET est obligatoire.');
  process.exit(1);
}

// --- Seuil d'intégrité minimum accepté ---
// STRONG = le plus strict (clé matérielle). Un appareil rooté/émulé échoue
// généralement ce niveau, mais voir la discussion sur les limites dans la conversation :
// aucune vérification côté client n'est garantie à 100%, c'est pourquoi on la combine
// avec la rotation courte des codes et la détection d'anomalies côté serveur.
//const REQUIRED_DEVICE_INTEGRITY = 'MEETS_STRONG_INTEGRITY';
const REQUIRED_DEVICE_INTEGRITY = 'MEETS_DEVICE_INTEGRITY';

// --- Stockage en mémoire (À REMPLACER par Redis/DB avec TTL en production) ---
/** @type {Map<string, {nonce: string, verified: boolean, createdAt: number, lastCode: string|null}>} */
const sessions = new Map();

/** @type {Set<string>} codes déjà consommés, pour empêcher le rejeu */
const consumedCodes = new Set();

const SESSION_TTL_MS = 5 * 60 * 1000; // 5 minutes
const CODE_TTL_SECONDS = 20;

function cleanupExpiredSessions() {
  const now = Date.now();
  for (const [sessionId, session] of sessions.entries()) {
    if (now - session.createdAt > SESSION_TTL_MS) {
      sessions.delete(sessionId);
    }
  }
}
setInterval(cleanupExpiredSessions, 60 * 1000);

// ------------------------------------------------------------------
// 1) Démarrage de session : le serveur génère le nonce
// ------------------------------------------------------------------
app.post('/session/start', (req, res) => {
  const sessionId = uuidv4();
  const nonce = crypto.randomBytes(16).toString('base64url');

  sessions.set(sessionId, {
    nonce,
    verified: false,
    createdAt: Date.now(),
    lastCode: null,
  });

  res.json({ sessionId, nonce });
});

// ------------------------------------------------------------------
// 2) Vérification du jeton d'intégrité auprès de Google
// ------------------------------------------------------------------
//fonction de normalisation
function toBase64Url(str = '') {
  return Buffer.from(str, 'utf8')
    .toString('utf8')
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/, '');
}
app.post('/session/verify-integrity', async (req, res) => {
  const { sessionId, integrityToken } = req.body || {};

  if (!sessionId || !integrityToken) {
    return res.status(400).json({ error: 'sessionId et integrityToken requis' });
  }

  const session = sessions.get(sessionId);
  if (!session) {
    return res.status(404).json({ error: 'Session inconnue ou expirée' });
    }

  try {
    const auth = new GoogleAuth({
      scopes: ['https://www.googleapis.com/auth/playintegrity'],
    });
    const authClient = await auth.getClient();
    const playintegrity = google.playintegrity({ version: 'v1', auth: authClient });

    const response = await playintegrity.v1.decodeIntegrityToken({
      packageName: ANDROID_PACKAGE_NAME,
      requestBody: {
        integrityToken,
      },
    });

    const payload = response.data.tokenPayloadExternal;
    console.log('[verify-integrity] verdict complet reçu de Google:', JSON.stringify(payload, null, 2));

    // --- Vérifications obligatoires, toutes côté serveur ---

    // a) Le nonce renvoyé par Google doit correspondre exactement à celui émis pour CETTE session
    const returnedNonce = payload?.requestDetails?.nonce;
    if (toBase64Url(returnedNonce) !== toBase64Url(session.nonce)) {
      return res.status(403).json({ error: 'Nonce invalide — jeton rejoué ou falsifié' });
    }

    // b) Le nom de package doit correspondre à votre vraie app
    const returnedPackage = payload?.requestDetails?.requestPackageName;
    if (toBase64Url(returnedPackage) !== toBase64Url(ANDROID_PACKAGE_NAME)) {
      return res.status(403).json({ error: 'Package name inattendu' });
    }

    // c) L'app doit être signée par votre certificat officiel (pas un APK modifié/reconditionné)
    const appRecognitionVerdict = payload?.appIntegrity?.appRecognitionVerdict;
    console.log('[verify-integrity] appRecognitionVerdict:', appRecognitionVerdict);
    if (appRecognitionVerdict !== 'PLAY_RECOGNIZED') {
      if (!ALLOW_UNEVALUATED_APP_RECOGNITION) {
        return res.status(403).json({
          error: 'App non reconnue par Play (APK modifié, installé hors Play Store, ou signature différente)',
          verdict: appRecognitionVerdict,
        });
      }
      console.warn(
        `[verify-integrity] appRecognitionVerdict=${appRecognitionVerdict} accepté quand même ` +
        '(ALLOW_UNEVALUATED_APP_RECOGNITION=true — MODE TEST uniquement, jamais en situation réelle)'
      );
    }

    // d) Le niveau d'intégrité de l'appareil doit atteindre le seuil requis
    const deviceRecognitionVerdict = payload?.deviceIntegrity?.deviceRecognitionVerdict || [];
    console.log('[verify-integrity] deviceRecognitionVerdict:', deviceRecognitionVerdict);
    if (!deviceRecognitionVerdict.includes(REQUIRED_DEVICE_INTEGRITY)) {
      return res.status(403).json({
        error: 'Intégrité de l\'appareil insuffisante',
        verdict: deviceRecognitionVerdict,
      });
    }

    // Toutes les vérifications passent : la session est marquée comme vérifiée
    session.verified = true;
    session.verifiedAt = Date.now();
    sessions.set(sessionId, session);

    return res.json({ status: 'verified' });
  } catch (err) {
    console.error('Erreur de vérification Play Integrity:', err.message);
    return res.status(502).json({ error: 'Échec de la vérification auprès de Google' });
  }
});

// ------------------------------------------------------------------
// 3) Génération d'un code d'accès rotatif (uniquement si session vérifiée)
// ------------------------------------------------------------------
app.get('/session/code', (req, res) => {
  const { sessionId } = req.query;
  const session = sessions.get(sessionId);

  if (!session) {
    return res.status(404).json({ error: 'Session inconnue ou expirée' });
  }
  if (!session.verified) {
    return res.status(403).json({ error: 'Session non vérifiée — intégrité requise' });
  }

  const code = generateRotatingCode(sessionId);
  session.lastCode = code;
  sessions.set(sessionId, session);

  console.log(
    `[session/code] session=${sessionId} code_envoyé_au_client=${code} ` +
    `valide_jusque=${new Date(Date.now() + CODE_TTL_SECONDS * 1000).toISOString()}`
  );

  res.json({ code, ttlSeconds: CODE_TTL_SECONDS });
});

function generateRotatingCode(sessionId) {
  const windowStart = Math.floor(Date.now() / 1000 / CODE_TTL_SECONDS) * CODE_TTL_SECONDS;
  const payload = `${sessionId}.${windowStart}`;
  const signature = crypto
    .createHmac('sha256', CODE_SIGNING_SECRET)
    .update(payload)
    .digest('base64url');

  // Le code encodé dans le QR : contient la session, la fenêtre temporelle, et la signature
  return Buffer.from(`${payload}.${signature}`).toString('base64url');
}

// ------------------------------------------------------------------
// 4) Validation du code par le "scanner club" (endpoint séparé, à authentifier
//    avec sa propre clé API en production — pas montré ici par souci de concision)
// ------------------------------------------------------------------
app.post('/code/validate', (req, res) => {
  const { code } = req.body || {};
  if (!code) {
    return res.status(400).json({ error: 'code requis' });
  }

  if (consumedCodes.has(code)) {
    return res.status(409).json({ valid: false, reason: 'Code déjà utilisé (rejeu détecté)' });
  }

  let decoded;
  try {
    decoded = Buffer.from(code, 'base64url').toString('utf8');
  } catch {
    return res.status(400).json({ valid: false, reason: 'Format de code invalide' });
  }

  const parts = decoded.split('.');
  if (parts.length !== 3) {
    return res.status(400).json({ valid: false, reason: 'Format de code invalide' });
  }
  const [sessionId, windowStartStr, signature] = parts;
  const windowStart = parseInt(windowStartStr, 10);

  const payload = `${sessionId}.${windowStart}`;
  const expectedSignature = crypto
    .createHmac('sha256', CODE_SIGNING_SECRET)
    .update(payload)
    .digest('base64url');

  if (signature !== expectedSignature) {
    return res.status(403).json({ valid: false, reason: 'Signature invalide' });
  }

  const now = Math.floor(Date.now() / 1000);
  const ageSeconds = now - windowStart;
  if (ageSeconds < 0 || ageSeconds > CODE_TTL_SECONDS) {
    return res.status(403).json({ valid: false, reason: 'Code expiré' });
  }

  const session = sessions.get(sessionId);
  if (!session || !session.verified) {
    return res.status(403).json({ valid: false, reason: 'Session associée non valide' });
  }

  consumedCodes.add(code);
  console.log(
    `[code/validate] session=${sessionId} code_reçu=${code} ` +
    `correspond_au_dernier_code_généré=${session.lastCode === code} -> VALIDE`
  );
  return res.json({ valid: true, sessionId });
});

app.post('/client/log', (req, res) => {
  const { sessionId, step, httpCode, responseBody } = req.body || {};
  console.warn(
    `[client/log] session=${sessionId || '-'} step=${step || '-'} ` +
    `httpCode=${httpCode} body=${responseBody}`
  );
  res.status(204).send();
});

app.listen(PORT, () => {
  console.log(`Serveur de démo lancé sur http://localhost:${PORT}`);
  console.log('ALLOW_UNEVALUATED_APP_RECOGNITION =', ALLOW_UNEVALUATED_APP_RECOGNITION);
});
