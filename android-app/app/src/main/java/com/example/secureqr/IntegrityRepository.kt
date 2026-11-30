package com.example.secureqr

import com.example.secureqr.BuildConfig
import android.content.Context
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityTokenRequest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Enveloppe autour de l'API Play Integrity côté client.
 *
 * Rappel du principe : ce module ne fait QUE récupérer un jeton opaque et
 * signé par Google. Il ne décode jamais ce jeton lui-même et ne décide
 * jamais si l'appareil est "intègre" — cette décision appartient entièrement
 * au backend, qui seul possède les identifiants pour interroger Google et
 * lire le contenu signé (voir backend/server.js, /session/verify-integrity).
 *
 * cloudProjectNumber : remplacez par le NUMERO de projet Google Cloud
 * (pas l'ID texte), visible dans Console GCP > Paramètres du projet.
 */
class IntegrityRepository(private val context: Context) {

    //  numéro de projet GCP
    private val cloudProjectNumber = BuildConfig.CLOUD_PROJECT_NUMBER

    suspend fun requestIntegrityToken(nonce: String): String =
        suspendCancellableCoroutine { continuation ->
            val integrityManager = IntegrityManagerFactory.create(context)

            val request = IntegrityTokenRequest.builder()
                .setNonce(nonce)
                .setCloudProjectNumber(cloudProjectNumber)
                .build()

            integrityManager.requestIntegrityToken(request)
                .addOnSuccessListener { response ->
                    continuation.resume(response.token())
                }
                .addOnFailureListener { exception ->
                    continuation.resumeWithException(exception)
                }
        }
}
