plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Signed with the same release key as LeakCode so the signature-level
// DRIVE permission can be granted without user prompts.
val releaseStoreFile: String? = System.getenv("LEAKCODE_RELEASE_STORE_FILE")
val releaseStorePassword: String? = System.getenv("LEAKCODE_RELEASE_STORE_PASSWORD")
val releaseKeyAlias: String? = System.getenv("LEAKCODE_RELEASE_KEY_ALIAS")
val releaseKeyPassword: String? = System.getenv("LEAKCODE_RELEASE_KEY_PASSWORD")
val hasReleaseSigning: Boolean = releaseStoreFile != null && releaseStoreFile.isNotBlank()

android {
    namespace = "dev.leakcode.lane"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.leakcode.lane"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "2.0.0"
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
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions { jvmTarget = "17" }

    // Extract libzapplane.so into nativeLibraryDir so the service can exec it.
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}
