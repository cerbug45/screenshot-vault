plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room3)
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.baris.screenshotvault"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.baris.screenshotvault"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "0.3.0"
        // Google's test ids unless real ones are given in gradle.properties.
        manifestPlaceholders["admobAppId"] = providers.gradleProperty("admobAppId").getOrElse("ca-app-pub-3940256099942544~3347511713")
        // Empty without ids of one's own: a release build then has no ads rather than Google's test ads, see debug.
        buildConfigField("String", "ADMOB_BANNER_ID", "\"${providers.gradleProperty("admobBannerId").getOrElse("")}\"")
        buildConfigField("String", "ADMOB_REWARDED_ID", "\"${providers.gradleProperty("admobRewardedId").getOrElse("")}\"")
        // The licence key from the Play Console. With it, a purchase only counts if Google has signed it.
        buildConfigField("String", "PLAY_LICENSE_KEY", "\"${providers.gradleProperty("playLicenseKey").getOrElse("")}\"")
        // Address of the premium Worker, without a trailing slash.
        buildConfigField("String", "PREMIUM_API_URL", "\"${providers.gradleProperty("premiumApiUrl").getOrElse("")}\"")
        // The public half of the key the Worker signs premium time with. With it, unsigned time does not count.
        buildConfigField("String", "PREMIUM_PUBLIC_KEY", "\"${providers.gradleProperty("premiumPublicKey").getOrElse("")}\"")
        // For backing up to the user's own accounts, see docs/CLOUD.md. Not secrets. Without one, that provider is reached through its app.
        buildConfigField("String", "DROPBOX_APP_KEY", "\"${providers.gradleProperty("dropboxAppKey").getOrElse("")}\"")
        buildConfigField("String", "ONEDRIVE_CLIENT_ID", "\"${providers.gradleProperty("oneDriveClientId").getOrElse("")}\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            // Google's test ads, so that a build for trying things out never shows or counts real ones by mistake.
            buildConfigField("String", "ADMOB_BANNER_ID", "\"${providers.gradleProperty("admobBannerId").getOrElse("ca-app-pub-3940256099942544/9214589741")}\"")
            buildConfigField("String", "ADMOB_REWARDED_ID", "\"${providers.gradleProperty("admobRewardedId").getOrElse("ca-app-pub-3940256099942544/5224354917")}\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

room3 { schemaDirectory("$projectDir/schemas") }

dependencies {
    val bom = platform(libs.compose.bom)
    implementation(bom)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.hilt.android)
    implementation(libs.hilt.viewmodel.compose)
    implementation(libs.room.runtime)
    implementation(libs.sqlite.bundled)
    implementation(libs.coil.compose)
    implementation(libs.work.runtime)
    implementation(libs.exifinterface)
    implementation(libs.biometric)
    // BiometricPrompt needs a FragmentActivity; old fragment versions break activity results.
    implementation(libs.fragment)
    // On API 26 and 27 the fingerprint dialog is drawn by the library and needs an AppCompat theme.
    implementation(libs.appcompat)
    // Bundled models: they ship inside the APK, so nothing is downloaded at run time.
    implementation(libs.mlkit.text.latin)
    implementation(libs.mlkit.text.chinese)
    implementation(libs.mlkit.text.devanagari)
    implementation(libs.mlkit.text.japanese)
    implementation(libs.mlkit.text.korean)
    // Says what is visible in an image; also bundled.
    implementation(libs.mlkit.image.labeling)
    // Premium codes: Google sign-in, then the Worker checks the Firebase token.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.credentials)
    implementation(libs.credentials.play)
    implementation(libs.googleid)
    // Backing up to the user's own cloud: Google's account chooser, and plain HTTP for the rest.
    implementation(libs.play.auth)
    implementation(libs.okhttp)
    implementation(libs.billing)
    implementation(libs.ads)
    implementation(libs.ump)
    ksp(libs.hilt.compiler)
    ksp(libs.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    // The JVM tests have no Android, and with it no org.json.
    testImplementation(libs.json)

    androidTestImplementation(libs.work.testing)

    androidTestImplementation(bom)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.ext.junit)
}
