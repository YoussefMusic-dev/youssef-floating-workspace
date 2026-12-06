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
        versionCode = 4
        versionName = "1.1.0"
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

// Reject the build if the manifest declares components the app does not document. The expected
// set lives in ci/manifest_guard.py, so a new exported service or provider cannot slip through.
val manifestGuard = tasks.register<Exec>("manifestGuard") {
    workingDir = project.projectDir
    commandLine("python3", "${rootProject.projectDir}/ci/manifest_guard.py", "src/main/AndroidManifest.xml")
}
tasks.named("preBuild").configure { dependsOn(manifestGuard) }
