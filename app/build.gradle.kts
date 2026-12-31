plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val appVersion = providers.gradleProperty("lifehub.version").get()
val versionParts = appVersion.split(".").map(String::toInt)
require(versionParts.size == 3) { "lifehub.version must be MAJOR.MINOR.PATCH, got $appVersion" }

android {
    namespace = "io.github.sg303.lifehub"
    // API 37.1: required by Compose 1.13 (Compose BOM 2026.11).
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "io.github.sg303.lifehub"
        minSdk = 31
        targetSdk = 36
        versionName = appVersion
        // 0.0.0 (before the first release) still needs a positive versionCode.
        versionCode = (versionParts[0] * 1_000_000 + versionParts[1] * 1_000 + versionParts[2]).coerceAtLeast(1)
    }

    // Release signing comes from CI secrets only (see AGENTS.md). Without them the
    // release build stays unsigned.
    val keystoreFile = providers.environmentVariable("LIFEHUB_KEYSTORE_FILE").orNull
    signingConfigs {
        if (keystoreFile != null) {
            create("release") {
                storeFile = file(keystoreFile)
                storePassword = providers.environmentVariable("LIFEHUB_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("LIFEHUB_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("LIFEHUB_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    androidResources {
        // Libraries would otherwise bring their own texts in languages the app does not speak.
        localeFilters += listOf("en", "de")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint {
        abortOnError = true
        // Dependabot proposes updates (with a 7-day cooldown); lint would only repeat them.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
