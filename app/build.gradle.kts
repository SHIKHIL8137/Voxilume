import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// The signing key lives outside the project; without it only debug builds are possible.
val signing = file("D:/tools/keys/voice.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use(::load) } }

android {
    namespace = "app.voxilume"
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "app.voxilume"
        minSdk = 33
        targetSdk = 36
        versionCode = 3
        versionName = "1.2.0"
        ndk { abiFilters += "arm64-v8a" }
        // The public address of docs/play/privacy-policy.html. The settings page shows the link once this is filled in.
        buildConfigField("String", "PRIVACY_POLICY", "\"\"")
    }
    signingConfigs {
        if (signing != null) create("release") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }
    buildTypes {
        // The same key, so a release installs over a test build and keeps the settings and permissions.
        if (signing != null) debug { signingConfig = signingConfigs.getByName("release") }
        release {
            isMinifyEnabled = false // the engine is started by class name from another process
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures {
        aidl = true
        buildConfig = true
        compose = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.preview)
    implementation(libs.activity.compose)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    debugImplementation(libs.compose.tooling)
    testImplementation(libs.junit)
}
