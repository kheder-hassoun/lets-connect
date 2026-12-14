import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Optional build-time secrets, read from local.properties (git-ignored) or the environment.
// netbird.setupKey: a NetBird setup key built into the app, so users never have to paste one.
// netbird.managementUrl: only for self-hosted NetBird; empty = NetBird Cloud.
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun secret(name: String, env: String): String =
    (localProps.getProperty(name) ?: System.getenv(env) ?: "").trim().replace("\"", "")

android {
    namespace = "pro.devapp.walkietalkiek"
    compileSdk = 35

    defaultConfig {
        applicationId = "pro.devapp.walkietalkiek"
        minSdk = 26 // NetBird's embedded client is built for API 26+
        targetSdk = 35
        // The embedded NetBird library is built for arm64 only (see netbird-bridge/build.sh).
        ndk { abiFilters += "arm64-v8a" }
        versionCode = 6
        versionName = "2.0.0-alpha01"

        buildConfigField("String", "NETBIRD_SETUP_KEY", "\"${secret("netbird.setupKey", "NETBIRD_SETUP_KEY")}\"")
        buildConfigField("String", "NETBIRD_MANAGEMENT_URL", "\"${secret("netbird.managementUrl", "NETBIRD_MANAGEMENT_URL")}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

buildTypes {
    release {
        isMinifyEnabled = true
        isShrinkResources = true
        signingConfig = signingConfigs.getByName("debug")
        proguardFiles(
            getDefaultProguardFile("proguard-android-optimize.txt"),
            "proguard-rules.pro"
        )
    }
}

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests {
            // Screenshot tests render real Compose UI on the JVM with the app's resources.
            isIncludeAndroidResources = true
        }
    }
    packaging {
        // Store native libraries compressed inside the APK (the 39 MB NetBird library shrinks to ~13 MB).
        // Android unpacks them at install time, so the installed app is as big as before, the download is not.
        jniLibs { useLegacyPackaging = true }
        resources {
            // Multi-release jar metadata (BouncyCastle, JSpecify) that Android never reads.
            excludes += setOf("META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/versions/**/module-info.class")
            // BouncyCastle post-quantum tables and certificate-path messages: we use neither.
            excludes += setOf("org/bouncycastle/pqc/crypto/picnic/**", "org/bouncycastle/x509/CertPathReviewerMessages*.properties")
        }
    }
}

dependencies {
    // Built by netbird-bridge/build.sh. Spike: see docs/NETBIRD_EMBED_SPIKE.md
    implementation(files("libs/nbbridge.aar"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.material3.adaptive.navigation.suite.android)
    implementation(libs.koin.core)
    implementation(libs.koin.android)
    implementation(libs.koin.android.compose)
    implementation(libs.timber)
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.barcode.scanning)

    implementation(project(":core"))
    implementation(project(":core-ui"))
    implementation(project(":link-android"))
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
