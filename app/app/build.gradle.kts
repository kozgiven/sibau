import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.sibau"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.sibau"
        minSdk = 26
        targetSdk = 35
        versionCode = 14
        versionName = "3.0.2"
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    // Release signing comes from keystore.properties (not in git). Without it, release builds are unsigned.
    val ksFile = rootProject.file("keystore.properties")
    val ks = Properties().apply { if (ksFile.exists()) ksFile.inputStream().use { load(it) } }
    signingConfigs {
        if (ksFile.exists()) create("release") {
            storeFile = rootProject.file(ks.getProperty("storeFile"))
            storePassword = ks.getProperty("storePassword")
            keyAlias = ks.getProperty("keyAlias")
            keyPassword = ks.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            if (ksFile.exists()) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    androidResources { noCompress += listOf("tzfz", "onnxz") }
}

// sherpa-onnx runs the Parakeet and Whisper models. It isn't on Maven Central, so it comes from its GitHub release.
val sherpa = layout.projectDirectory.file("libs/sherpa-onnx-2.0.4.aar").asFile
if (!sherpa.exists()) {
    sherpa.parentFile.mkdirs()
    val tmp = File(sherpa.path + ".tmp")
    uri("https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-static-link-onnxruntime-2.0.4.aar").toURL()
        .openStream().use { i -> tmp.outputStream().use { i.copyTo(it) } }
    val sum = MessageDigest.getInstance("SHA-256").digest(tmp.readBytes()).joinToString("") { "%02x".format(it) }
    check(sum == "0a8a733aeec4da28f0a22375606ee1c7d8b9c7125babd707a9a0d4e3a3975087") { "sherpa-onnx download is damaged" }
    check(tmp.renameTo(sherpa))
}

dependencies {
    implementation(files(sherpa))
    implementation("org.apache.commons:commons-compress:1.27.1")
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
