plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.youssef.floatingworkspace"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.youssef.floatingworkspace"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "1.0.1"
    }

    // Kotlin sources live in src/main/kotlin
    sourceSets["main"].java.srcDirs("src/main/kotlin")

    // Release signing comes from the CI keystore restored from repository secrets.
    val ksPath = System.getenv("FW_KEYSTORE_PATH")
    if (ksPath != null) {
        signingConfigs {
            create("release") {
                storeFile = file(ksPath)
                storePassword = System.getenv("FW_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("FW_KEY_ALIAS")
                keyPassword = System.getenv("FW_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (ksPath != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
}
