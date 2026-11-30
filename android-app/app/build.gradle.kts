import java.util.Properties
import java.io.FileInputStream

val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localProperties.load(FileInputStream(localPropertiesFile))
}

val backendBaseUrl: String = localProperties.getProperty("backend.base.url", "http://10.0.2.2:3000")
val cloudProjectNumber: String = localProperties.getProperty("cloud.project.number", "0")
val tailscaleDomain: String = localProperties.getProperty("tailscale.domain", "10.0.2.2")

val generatedResDir = file("$buildDir/generated/res/networkSecurityConfig")

tasks.register("generateNetworkSecurityConfig") {
    val resolvedDomain = tailscaleDomain   // copie locale, nécessaire pour le configuration cache
    val outputFile = file("$generatedResDir/xml/network_security_config.xml")
    outputs.file(outputFile)
    doLast {
        outputFile.parentFile.mkdirs()
        outputFile.writeText("""<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
    <domain-config cleartextTrafficPermitted="true">
        <domain includeSubdomains="true">10.0.2.2</domain>
        <domain includeSubdomains="true">$resolvedDomain</domain>
    </domain-config>
</network-security-config>
""")
    }
}

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.secureqr"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.secureqr"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "BACKEND_BASE_URL", "\"$backendBaseUrl\"")
        buildConfigField("long", "CLOUD_PROJECT_NUMBER", "${cloudProjectNumber}L")
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        buildConfig = true
    }

    sourceSets {
        getByName("main") {
            res.srcDirs(generatedResDir)
        }
    }
}

tasks.named("preBuild") {
    dependsOn("generateNetworkSecurityConfig")
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)

    // Play Integrity API — remplacez cloudProjectNumber par le NUMERO (pas l'ID) de
    // votre projet Google Cloud, visible dans la console GCP > Paramètres du projet.
    implementation(libs.integrity)
    // Génération du QR code à partir du texte du code rotatif
    implementation(libs.core)
    // Client HTTP simple pour parler au backend
    implementation(libs.okhttp)
    // Coroutines pour le polling asynchrone
    implementation(libs.kotlinx.coroutines.android)
}