import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("app.cash.paparazzi")
}

/**
 * Release signing is deliberately kept out of source control and CI - whoever builds a
 * signed release APK does it locally. These four keys go in the gitignored
 * `local.properties` Android Studio already uses for `sdk.dir`. If absent, the `release`
 * build type is simply left unsigned rather than failing the build.
 */
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun localProperty(key: String): String? = localProperties.getProperty(key)?.takeIf { it.isNotBlank() }

/**
 * Total commit count on the current branch, used as versionCode. This app is distributed
 * as CI-built debug APKs rather than through a store, so a hand-maintained version number
 * would inevitably get forgotten - deriving it from git history guarantees every build is
 * a strictly higher versionCode than the last. CI's checkout needs `fetch-depth: 0` for
 * this to see the real count rather than a shallow clone's `1`.
 */
fun gitCommitCount(): Int = try {
    val process = ProcessBuilder("git", "rev-list", "--count", "HEAD")
        .directory(rootDir)
        .redirectErrorStream(true)
        .start()
    process.waitFor()
    process.inputStream.bufferedReader().readText().trim().toIntOrNull() ?: 1
} catch (e: Exception) {
    1
}

val appVersionCode = gitCommitCount()

android {
    namespace = "dev.x3n0n10.carambientlight"
    compileSdk = 34

    defaultConfig {
        applicationId = "dev.x3n0n10.carambientlight"
        minSdk = 33
        targetSdk = 34
        versionCode = appVersionCode
        versionName = "0.1.0+$appVersionCode"
    }

    signingConfigs {
        getByName("debug") {
            // Fixed, checked-in debug keystore (app/debug.keystore) instead of AGP's
            // implicit per-machine default: CI runs on fresh, ephemeral VMs with no
            // pre-existing ~/.android/debug.keystore, so without this every CI build
            // would get a different random signing certificate, forcing an uninstall
            // before every update. Carries none of the risk a real release keystore
            // would; never used for anything trusted.
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            localProperty("release.storeFile")?.let { storeFile = file(it) }
            storePassword = localProperty("release.storePassword")
            keyAlias = localProperty("release.keyAlias")
            keyPassword = localProperty("release.keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (localProperty("release.storeFile") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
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
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

configurations.all {
    resolutionStrategy {
        // Without this, the Guava version Paparazzi's dependencies pull in transitively
        // conflicts with another copy on the classpath and throws IllegalAccessError/
        // NoClassDefFoundError at test-run time. Forcing a single resolved version fixes
        // it; re-check this pin if Paparazzi is ever upgraded.
        force("com.google.guava:guava:31.1-jre")
    }
}

dependencies {
    implementation(project(":protocol"))

    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.activity:activity-compose:1.9.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
}
