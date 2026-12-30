plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The watch app always has the version of the phone app. It is changed only in app/build.gradle.kts.
val appVersion = checkNotNull(Regex("val appVersion = \"([0-9.]+)\"").find(rootProject.file("app/build.gradle.kts").readText())).groupValues[1]
val (major, minor, patch) = appVersion.split(".").map(String::toInt)

val signingKeyFile = providers.environmentVariable("ULTRON_KEYSTORE_FILE").orNull
val signingKeyPassword = providers.environmentVariable("ULTRON_KEYSTORE_PASSWORD").orNull

android {
    namespace = "app.ultron.watch"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // The same name and signature as the phone app. Without that Google does not let them talk.
        applicationId = checkNotNull(Regex("val appId = \"([a-z.]+)\"").find(rootProject.file("app/build.gradle.kts").readText())).groupValues[1]
        // Wear OS 4. The Galaxy Watch 7 came with Wear OS 5.
        minSdk = 33
        targetSdk = 37
        // Its own numbers, so that the two apps are never mixed up.
        versionCode = 1_000_000 + major * 10_000 + minor * 100 + patch
        versionName = appVersion
    }

    signingConfigs {
        if (signingKeyFile != null) {
            create("release") {
                storeFile = file(signingKeyFile)
                storeType = "PKCS12"
                storePassword = signingKeyPassword
                keyAlias = "ultron"
                keyPassword = signingKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }
    androidResources { localeFilters += listOf("en", "iw") }
    sourceSets["main"].kotlin.directories.add("../watchlink")
    lint { error += listOf("MissingTranslation", "ExtraTranslation", "HardcodedText") }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // The watch's curved clock is drawn with memory that Java hides from the tests.
        unitTests.all { it.jvmArgs("--add-opens=java.base/java.nio=ALL-UNNAMED") }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play)
    implementation(libs.play.wearable)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.material)
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.protolayout.material)
    implementation(libs.wear.protolayout.expression)
    implementation(libs.wear.complications)
    implementation(libs.wear.input)
    // Google Play services brings a very old one.
    implementation(libs.androidx.fragment)

    debugImplementation(libs.compose.ui.test.manifest)
    // Only for the tests, which draw the tile. A library in the tests alone has no styles.
    debugImplementation(libs.wear.tiles.renderer)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
}
