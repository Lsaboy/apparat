import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.baselineprofile)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        load(FileInputStream(keystorePropertiesFile))
    }
}

base {
    archivesName.set("Apparat")
}

android {
    // Library translations count as "languages the app has" when Android walks the phone's language
    // list, so a phone set to Urdu then Hindi would pick Urdu and show English. Keep in step with
    // res/xml/locales_config.xml.
    androidResources {
        localeFilters += listOf("en", "hi", "bn", "ta", "te", "mr", "gu", "kn", "ml", "pa")
    }

    namespace = "com.omniforge.apparat"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.omniforge.apparat"
        minSdk = 29
        targetSdk = 36
        versionCode = 11
        versionName = "1.6.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        ndk {
            abiFilters.addAll(listOf("arm64-v8a", "armeabi-v7a"))
        }
    }

    signingConfigs {
        create("release") {
            val storeFilePath = System.getenv("KEYSTORE_FILE")
                ?: keystoreProperties.getProperty("storeFile")
            val storePass = System.getenv("KEYSTORE_PASSWORD")
                ?: keystoreProperties.getProperty("storePassword")
            val kAlias = System.getenv("KEY_ALIAS")
                ?: keystoreProperties.getProperty("keyAlias")
            val kPass = System.getenv("KEY_PASSWORD")
                ?: keystoreProperties.getProperty("keyPassword")

            if (storeFilePath != null && rootProject.file(storeFilePath).exists()) {
                storeFile = rootProject.file(storeFilePath) // relative paths are from the project root
                storePassword = storePass
                keyAlias = kAlias
                keyPassword = kPass
            }
        }
    }

    buildTypes {
        // Debug keeps the x86 ABIs so the emulator still works; release and preview ship ARM only.
        debug {
            ndk {
                abiFilters.addAll(listOf("x86_64", "x86"))
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
        // Release-speed build for testing on a phone: not debuggable, signed with the debug key so
        // it installs over a debug build. Never upload this one to Play.
        create("preview") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
        // The Baseline Profile plugin adds release-like build types (nonMinifiedRelease,
        // benchmarkRelease, ...) for generating the profile; give them x86 too so they run on the emulator.
        configureEach {
            if (name.startsWith("nonMinified") || name.startsWith("benchmark")) {
                ndk { abiFilters.addAll(listOf("x86_64", "x86")) }
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1,INDEX.LIST,DEPENDENCIES}"
        }
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    // AndroidX & Kotlin Core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    // Jetpack Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    // Coil for modern Compose Image loading
    implementation(libs.coil.compose)

    // PDFBox Android (Pure OSS PDF manipulation: password removal, merge, split, render)
    implementation(libs.pdfbox.android)

    // Media3 Transformer (Google's official hardware-accelerated transcoding engine)
    implementation(libs.androidx.media3.transformer)
    implementation(libs.androidx.media3.effect)
    implementation(libs.androidx.media3.common)
    // Media3 ExoPlayer + PlayerView for the trim preview
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)

    // EXIF metadata tools
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.heifwriter)

    // QR & Barcode generation/processing
    implementation(libs.zxing.core)

    // Offline ZIP & AES-256 encrypted archive support
    implementation(libs.zip4j)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)

    // Installs the Baseline Profile (src/main/generated/baselineProfiles) on devices that don't get it from Play
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    testImplementation(libs.junit)

    // Smoke tests on a device: ./gradlew :app:connectedDebugAndroidTest
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.junit)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Regenerate with ./gradlew :app:generateBaselineProfile (needs a device or emulator on API 33+).
baselineProfile {
    mergeIntoMain = true
    automaticGenerationDuringBuild = false
}
