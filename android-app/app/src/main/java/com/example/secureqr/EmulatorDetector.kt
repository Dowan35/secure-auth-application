package com.example.secureqr

import android.os.Build

/**
 * Détection best-effort d'émulateur/environnement suspect, basée sur des
 * caractéristiques connues des émulateurs courants (Android Studio AVD,
 * Genymotion, certains cloud-phones).
 *
 * IMPORTANT (limite honnête) : ceci est un signal indicatif, PAS une preuve.
 * Ces vérifications s'appuient sur des chaînes de caractères (fingerprint,
 * modèle, fabricant) que n'importe qui éditant le code source ou patchant
 * l'APK peut faire mentir. Ne jamais baser une décision de sécurité
 * uniquement là-dessus : c'est Play Integrity (vérifié côté serveur) qui
 * doit faire foi. Cette classe sert surtout à filtrer rapidement les cas
 * évidents et à enrichir vos logs serveur pour la détection d'anomalies.
 */
object EmulatorDetector {

    fun looksLikeEmulator(): Boolean {
        return (Build.FINGERPRINT.startsWith("generic")
                || Build.FINGERPRINT.startsWith("unknown")
                || Build.MODEL.contains("google_sdk")
                || Build.MODEL.contains("Emulator")
                || Build.MODEL.contains("Android SDK built for x86")
                || Build.MANUFACTURER.contains("Genymotion")
                || Build.HARDWARE.contains("goldfish")
                || Build.HARDWARE.contains("ranchu")
                || Build.PRODUCT.contains("sdk_google")
                || Build.PRODUCT.contains("google_sdk")
                || Build.PRODUCT.contains("sdk")
                || Build.BOARD == "QC_Reference_Phone" && !"Xiaomi".equals(Build.MANUFACTURER, ignoreCase = true)
                || Build.BOOTLOADER.contains("unknown")
                || Build.HOST.startsWith("Build")
                || (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic"))
                || Build.PRODUCT == "google_sdk")
    }
}
