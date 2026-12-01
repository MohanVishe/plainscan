import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Release signing is read from a properties file kept outside the repository:
// PS_SIGNING=/path/to/keystore.properties (storeFile, storePassword, keyAlias,
// keyPassword). Without it, release builds come out unsigned.
val appVersion = "1.0.0"

val signing: Properties? = System.getenv("PS_SIGNING")?.let { path ->
    Properties().apply { file(path).inputStream().use { load(it) } }
}

android {
    namespace = "io.github.mohanvishe.plainscan"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.mohanvishe.plainscan"
        minSdk = 21
        targetSdk = 36
        versionCode = 1
        versionName = appVersion
    }

    signingConfigs {
        if (signing != null) {
            create("release") {
                storeFile = file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

    // The app is in English for now; drops other languages' resources.
    androidResources { localeFilters += "en" }

    // Kotlin's reflection metadata; the app uses no reflection.
    packaging { resources { excludes += "kotlin/**" } }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // No dependency report signed for Google Play inside the APK. F-Droid and
    // other reproducible-build checks reject it, and it holds nothing users need.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// APKs come out as PlainScan-1.0.0-release.apk.
base.archivesName = "PlainScan-$appVersion"

dependencies {
    implementation(libs.zxing.core)
    testImplementation(libs.junit)
}
