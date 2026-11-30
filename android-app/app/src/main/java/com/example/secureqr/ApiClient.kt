package com.example.secureqr

import com.example.secureqr.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CertificatePinner
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Client HTTP minimal pour parler au backend de démo.
 * Remplacez BACKEND_BASE_URL par l'adresse de votre serveur de test.
 *
 * --- Certificate pinning ---
 * Sans pinning, l'app fait confiance à n'importe quel certificat TLS valide
 * selon le magasin de confiance du système. Si quelqu'un installe un
 * certificat custom sur son téléphone (ce que font des outils comme Frida,
 * Burp Suite, Charles Proxy pour intercepter du trafic HTTPS), il peut lire
 * et modifier les requêtes/réponses même chiffrées. Le pinning dit à l'app :
 * "n'accepte QUE ce certificat précis (par son hash de clé publique),
 * ignore le magasin de confiance du système".
 *
 * ATTENTION : ceci est désactivé par défaut (BACKEND_BASE_URL en http://,
 * pour vos tests locaux via l'émulateur). Le pinning ne s'applique qu'en
 * HTTPS — activez-le une fois votre serveur de test exposé avec un vrai
 * certificat (ex: via Caddy/nginx + Let's Encrypt, ou un tunnel ngrok/
 * Cloudflare Tunnel qui fournit déjà un certificat valide).
 *
 * Pour obtenir le hash de votre certificat une fois le serveur en HTTPS :
 *   echo | openssl s_client -connect votre-domaine.com:443 -servername votre-domaine.com 2>/dev/null \
 *     | openssl x509 -pubkey -noout | openssl pkey -pubin -outform der \
 *     | openssl dgst -sha256 -binary | openssl enc -base64
 *
 * Bonne pratique : épinglez AUSSI un certificat de secours (ex: celui de
 * l'autorité intermédiaire, ou un deuxième certificat généré à l'avance),
 * sinon le moindre renouvellement de certificat casse l'app pour tous les
 * utilisateurs tant que vous n'avez pas publié une mise à jour.
 */
object ApiClient {

    // BACKEND_BASE_URL = alias spécial pointant vers "localhost" de la machine hôte,
    // utilisable UNIQUEMENT depuis l'émulateur officiel Android Studio.
    private val BACKEND_BASE_URL = BuildConfig.BACKEND_BASE_URL

    // TODO: une fois en HTTPS, remplacez ces exemples par les vrais hash de
    // votre domaine (commande openssl ci-dessus), et activez le pinner
    // dans le Builder plus bas.
    private val certificatePinner = CertificatePinner.Builder()
        .add(
            "votre-domaine.com",
            "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", // certificat principal
            "sha256/BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB="  // certificat de secours
        )
        .build()

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        // N'activez cette ligne qu'une fois BACKEND_BASE_URL en https:// avec
        // les vrais hash ci-dessus, sinon toutes vos requêtes échoueront.
        // .certificatePinner(certificatePinner)
        .build()

    data class SessionStart(val sessionId: String, val nonce: String)

    suspend fun startSession(): SessionStart = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$BACKEND_BASE_URL/session/start")
            .post("".toRequestBody(null))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string() ?: throw IllegalStateException("Réponse vide")
            val json = JSONObject(body)
            SessionStart(json.getString("sessionId"), json.getString("nonce"))
        }
    }

    private suspend fun reportClientError(
        sessionId: String,
        step: String,
        httpCode: Int,
        responseBody: String?
    ) {
        try {
            val payload = JSONObject()
                .put("sessionId", sessionId)
                .put("step", step)
                .put("httpCode", httpCode)
                .put("responseBody", responseBody ?: "")
                .toString()

            val request = Request.Builder()
                .url("$BACKEND_BASE_URL/client/log")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { /* ignoré */ }
        } catch (_: Exception) {
            // Ne pas masquer l'erreur initiale si l'envoi du log échoue
        }
    }

    suspend fun verifyIntegrity(sessionId: String, integrityToken: String): Boolean =
        withContext(Dispatchers.IO) {
            val payload = JSONObject()
                .put("sessionId", sessionId)
                .put("integrityToken", integrityToken)
                .toString()

            val request = Request.Builder()
                .url("$BACKEND_BASE_URL/session/verify-integrity")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string()
                if (!response.isSuccessful) {
                    reportClientError(
                        sessionId = sessionId,
                        step = "verify-integrity",
                        httpCode = response.code,
                        responseBody = rawBody
                    )
                }
                response.isSuccessful
            }
        }
    data class RotatingCode(val code: String, val ttlSeconds: Int)

    suspend fun fetchCode(sessionId: String): RotatingCode = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$BACKEND_BASE_URL/session/code?sessionId=$sessionId")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Session non vérifiée ou expirée (HTTP ${response.code})")
            }
            val body = response.body?.string() ?: throw IllegalStateException("Réponse vide")
            val json = JSONObject(body)
            RotatingCode(json.getString("code"), json.getInt("ttlSeconds"))
        }
    }
}
