plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

// The one place to change the version. 0.<stage + 1>.<fix>; stage 12 becomes 1.0.0.
val appVersion = "2.17.1"
/** The name that Android and Google know. Phone, watch and android.yml (APP_ID) must have the same one: AppIdTest checks it. See docs/DEVELOPER_VERIFICATION.md before changing it. */
val appId = "app.ultron.voiceassistant"
val (major, minor, patch) = appVersion.split(".").map(String::toInt)

// The permanent signing key is passed in by GitHub Actions. It is never stored in this repo.
val signingKeyFile = providers.environmentVariable("ULTRON_KEYSTORE_FILE").orNull
val signingKeyPassword = providers.environmentVariable("ULTRON_KEYSTORE_PASSWORD").orNull

// Only for an emulator on a computer: -PtestAbi=x86_64. Such a build is never released.
val testAbi = providers.gradleProperty("testAbi").orNull

android {
    namespace = "app.ultron.assistant"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = appId
        minSdk = 31
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 37
        versionCode = major * 10_000 + minor * 100 + patch
        versionName = appVersion
        ndk { abiFilters += testAbi ?: "arm64-v8a" }
        buildConfigField("String", "RELEASES_REPO", "\"eladsprung-cell/ultron-releases\"")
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
            // Shrinking stays off until a build can be checked on a real phone.
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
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

    androidResources {
        localeFilters += listOf("en", "iw")
    }

    // What the phone and the watch say to each other. Both apps are built from the same file.
    sourceSets["main"].kotlin.directories.add("../watchlink")

    lint {
        error += listOf("MissingTranslation", "ExtraTranslation", "HardcodedText")
    }

    // Only arm64 is shipped. The other builds of sherpa-onnx and ONNX Runtime contain a file with the same name.
    packaging.jniLibs.excludes += listOf("lib/x86/**", "lib/x86_64/**", "lib/armeabi-v7a/**").filter { testAbi == null || testAbi !in it }
    if (testAbi != null) packaging.jniLibs.pickFirsts += "**/libonnxruntime.so"

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxParallelForks = 2
            // For LocalSpeechRealTest: a folder with sherpa-onnx's desktop library.
            System.getenv("ULTRON_NATIVE")?.let { folder -> it.jvmArgs("-Djava.library.path=$folder") }
        }
    }
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

tasks.register("printVersion") {
    val version = appVersion
    doLast { println(version) }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.hilt.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.sqlite.framework)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.hilt.android)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work)
    implementation(libs.litertlm)
    implementation(libs.play.location)
    implementation(libs.play.wearable)
    implementation(libs.kotlinx.coroutines.play)
    implementation(libs.play.code.scanner)
    implementation(libs.tink)
    implementation(libs.zxing)
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language)
    implementation(libs.mlkit.text)
    implementation(libs.mlkit.barcode)
    implementation(libs.okhttp)
    implementation(libs.onnxruntime.android)
    // With its own ONNX runtime inside, so it cannot clash with the one of the wake word.
    implementation(variantOf(libs.sherpa.onnx) { artifactType("aar") })
    ksp(libs.androidx.room.compiler)
    ksp(libs.hilt.compiler)

    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.hilt.android.testing)
    testImplementation(libs.junit)
    testImplementation(libs.kosherjava.zmanim)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.onnxruntime.desktop)
    testImplementation(libs.robolectric)
    kspTest(libs.hilt.compiler)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}

// Lint reads files that Hilt is still writing for the tests, and then fails by chance.
tasks.matching { it.name == "lintAnalyzeDebugUnitTest" || it.name == "lintAnalyzeDebugAndroidTest" }.configureEach { mustRunAfter("testDebugUnitTest") }
