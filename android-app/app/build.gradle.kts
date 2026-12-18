import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.services)
    alias(libs.plugins.firebase.crashlytics)
}

// Release signing lives in keystore/keystore.properties (gitignored, not committed -
// see keystore/README.md). Falls back to unsigned release builds when absent (e.g. CI
// or a fresh checkout without the keystore) instead of failing the whole build.
val keystorePropertiesFile = rootProject.file("keystore/keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.cynorra.loadly"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.yukbul.android"
        minSdk = 24
        targetSdk = 36
        versionCode = 27
        versionName = "5.0"
    }

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            ndk {
                // Bundles a native-debug-symbols.zip in the AAB so Play Console can
                // symbolicate crashes/ANRs in native code (Play Services / Firebase .so libs).
                debugSymbolLevel = "SYMBOL_TABLE"
            }
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        viewBinding = true
    }
}

dependencies {
    // Core Android dependencies
    implementation(libs.androidx.core)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.material)

    // Jetpack Compose + Material 3
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)

    // User Requested Libraries
    implementation(libs.shimmer)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.recyclerview)
    // Premium motion: staggered card entrance + spring press feedback
    implementation("jp.wasabeef:recyclerview-animators:4.0.2")
    implementation("androidx.dynamicanimation:dynamicanimation:1.0.0")
    implementation(libs.play.services.ads)
    // GDPR/UK consent (Google's User Messaging Platform) - required before
    // requesting ads for EEA/UK users, see MainActivity.requestConsentThenLoadAds
    implementation(libs.user.messaging.platform)
    implementation("com.google.android.play:review:2.0.2")

    // Firebase Cloud Messaging (push notifications, incl. while the app is closed)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    // Crash reporting - without this, a release-build crash on a real user's device
    // was invisible until they complained or left a bad review, with no report at all.
    implementation(libs.firebase.crashlytics)

    // Test
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
}
