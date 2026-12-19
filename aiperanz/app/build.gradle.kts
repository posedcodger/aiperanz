plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.aiperanz"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.aiperanz"
        minSdk = 28
        targetSdk = 34
        // ad ogni compilazione su GitHub il numero sale: l'APK nuovo si installa sopra il vecchio senza perdere le impostazioni
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1)
        versionName = "1.0"
    }
    signingConfigs {
        create("aiperanz") {
            storeFile = file("aiperanz.jks")
            storePassword = "aiperanz2026"
            keyAlias = "aiperanz"
            keyPassword = "aiperanz2026"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("aiperanz")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // riconoscimento vocale offline per la parola d'attivazione (gratuito, open source)
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("com.alphacephei:vosk-android:0.3.47")
}
