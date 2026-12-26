plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Release signing comes from CI secrets or local environment variables. Never
// commit a keystore. Without these variables assembleRelease produces an
// unsigned APK.
val releaseStoreFile: String? = System.getenv("LEAKCODE_RELEASE_STORE_FILE")
val releaseStorePassword: String? = System.getenv("LEAKCODE_RELEASE_STORE_PASSWORD")
val releaseKeyAlias: String? = System.getenv("LEAKCODE_RELEASE_KEY_ALIAS")
val releaseKeyPassword: String? = System.getenv("LEAKCODE_RELEASE_KEY_PASSWORD")
val hasReleaseSigning: Boolean = releaseStoreFile != null && releaseStoreFile.isNotBlank()

android {
    namespace = "dev.leakcode"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.leakcode"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "2.0.2"
    }

    signingConfigs {
        if (hasReleaseSigning && releaseStoreFile != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        aidl = true
    }

    sourceSets.getByName("main").assets.srcDir(
        layout.buildDirectory.dir("generated/laneAssets"),
    )

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions { jvmTarget = "17" }
}

// Package the signed companion lane APK generated from :lane-companion.
val syncCompanionLaneApk = tasks.register<Copy>("syncCompanionLaneApk") {
    dependsOn(":lane-companion:assembleRelease")
    from(project(":lane-companion").layout.buildDirectory.file("outputs/apk/release/lane-companion-release.apk"))
    into(layout.buildDirectory.dir("generated/laneAssets/companion"))
    rename { "lane.apk" }
}

tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }.configureEach {
    dependsOn(syncCompanionLaneApk)
}
tasks.named("preBuild") {
    dependsOn(syncCompanionLaneApk)
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    // Glass blur panels (Apache-2.0); falls back to a solid surface on older APIs.
    implementation("dev.chrisbanes.haze:haze:1.5.4")

    // Embedded WARP/WireGuard tunnel and Shizuku privileged shell bridge.
    implementation("com.wireguard.android:tunnel:1.0.20230706")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Local QR generation and camera scanning for keyless provider setup sharing.
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlin:kotlin-test")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
