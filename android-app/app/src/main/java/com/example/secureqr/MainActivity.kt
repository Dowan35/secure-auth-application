package com.example.secureqr

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var qrImageView: ImageView
    private lateinit var countdownText: TextView
    private lateinit var integrityRepository: IntegrityRepository

    private var sessionId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // --- FLAG_SECURE ---
        // Empêche les captures d'écran, l'enregistrement vidéo, et bloque
        // l'aperçu de cette fenêtre dans le sélecteur de tâches récentes.
        // Ceci coupe aussi la plupart des chemins de cast/mirroring standards
        // (ils s'appuient sur le même pipeline de composition que la capture).
        // Doit être posé AVANT setContentView.
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )

        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        qrImageView = findViewById(R.id.qrImageView)
        countdownText = findViewById(R.id.countdownText)
        integrityRepository = IntegrityRepository(applicationContext)

        if (EmulatorDetector.looksLikeEmulator()) {
            // Signal indicatif seulement — voir la note de limites dans EmulatorDetector.kt.
            // On continue quand même vers Play Integrity, qui est la vérification qui compte,
            // mais on pourrait choisir de bloquer immédiatement ici selon votre politique.
            statusText.text = "Environnement suspect détecté — vérification renforcée en cours…"
        }

        startIntegrityFlow()
    }

    private fun startIntegrityFlow() {
        lifecycleScope.launch {
            try {
                statusText.text = "Vérification de l'intégrité de l'appareil…"

                // 1) Le serveur émet un nonce lié à une nouvelle session
                val session = ApiClient.startSession()
                sessionId = session.sessionId

                // 2) On demande à Play Integrity un jeton signé par Google pour ce nonce
                val integrityToken = integrityRepository.requestIntegrityToken(session.nonce)

                // 3) Le serveur vérifie le jeton auprès de Google (voir server.js)
                val verified = ApiClient.verifyIntegrity(session.sessionId, integrityToken)

                if (!verified) {
                    statusText.text =
                        "Appareil non éligible à l'affichage du code d'accès.\n" +
                        "(intégrité insuffisante, app modifiée, ou environnement non reconnu)"
                    return@launch
                }

                statusText.text = "Vérifié. Affichage du code d'accès :"
                qrImageView.visibility = android.view.View.VISIBLE
                countdownText.visibility = android.view.View.VISIBLE

                refreshCodeLoop(session.sessionId)

            } catch (e: Exception) {
                statusText.text = "Erreur lors de la vérification : ${e.message}"
            }
        }
    }

    /**
     * Boucle de rafraîchissement : récupère un nouveau code auprès du serveur
     * avant l'expiration du précédent, et met à jour le QR affiché.
     * Le code n'est jamais généré localement — toujours récupéré du serveur,
     * qui seul connaît le secret de signature (CODE_SIGNING_SECRET).
     */
    private suspend fun refreshCodeLoop(sessionId: String) {
        while (true) {
            try {
                val rotatingCode = ApiClient.fetchCode(sessionId)
                displayQrCode(rotatingCode.code)

                // Compte à rebours affiché à l'utilisateur, par tranches d'une seconde
                for (remaining in rotatingCode.ttlSeconds downTo 1) {
                    countdownText.text = "Renouvellement dans ${remaining}s"
                    delay(1000)
                }
            } catch (e: Exception) {
                statusText.text = "Session expirée ou invalide : ${e.message}"
                return
            }
        }
    }

    private fun displayQrCode(content: String) {
        val size = 512
        val writer = QRCodeWriter()
        val bitMatrix = writer.encode(content, BarcodeFormat.QR_CODE, size, size)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)

        for (x in 0 until size) {
            for (y in 0 until size) {
                bitmap.setPixel(x, y, if (bitMatrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }

        qrImageView.setImageBitmap(bitmap)
    }
}
