import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val configuredServerUrl: String = (
    project.findProperty("duelarena.serverUrl") as String?
        ?: System.getenv("DUELARENA_SERVER_URL")
        ?: ""
).trim().trimEnd('/')

val configuredPrivacyUrl: String = (
    project.findProperty("duelarena.privacyUrl") as String?
        ?: System.getenv("DUELARENA_PRIVACY_URL")
        ?: ""
).trim()

val configuredDeleteUrl: String = (
    project.findProperty("duelarena.deleteAccountUrl") as String?
        ?: System.getenv("DUELARENA_DELETE_ACCOUNT_URL")
        ?: ""
).trim()

// Load optional release upload signing secrets ONLY from outside version control.
// Never prints secrets, never bundles a keystore, never signs release with debug keys.
val localSigningFile = rootProject.file("../local.signing.properties")
val signingProps = Properties().apply {
    if (localSigningFile.exists()) {
        localSigningFile.inputStream().use { load(it) }
    }
}
val releaseStorePath = System.getenv("DUELARENA_KEYSTORE_PATH") ?: signingProps.getProperty("storeFile")
val releaseStorePass = System.getenv("DUELARENA_KEYSTORE_PASSWORD") ?: signingProps.getProperty("storePassword")
val releaseKeyAlias = System.getenv("DUELARENA_KEY_ALIAS") ?: signingProps.getProperty("keyAlias")
val releaseKeyPass = System.getenv("DUELARENA_KEY_PASSWORD") ?: signingProps.getProperty("keyPassword")
val hasReleaseSigning = !releaseStorePath.isNullOrBlank() &&
    !releaseStorePass.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPass.isNullOrBlank() &&
    file(releaseStorePath).exists()

android {
    namespace = "com.duelarena.app"
    // NOTE: Local SDK currently has API 35 installed. Before Google Play upload (2026 requirement: API 36),
    // install platforms;android-36 and bump compileSdk/targetSdk to 36 (see play-store/RELEASE_CHECKLIST.md).
    compileSdk = 35

    defaultConfig {
        // Provisional applicationId for local development — confirm final owner-controlled ID before first Play upload.
        applicationId = "com.duelarena.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "ONLINE_SERVER_URL", "\"${configuredServerUrl.replace("\"", "")}\"")
        buildConfigField("String", "PRIVACY_POLICY_URL", "\"${configuredPrivacyUrl.replace("\"", "")}\"")
        buildConfigField("String", "DELETE_ACCOUNT_URL", "\"${configuredDeleteUrl.replace("\"", "")}\"")
    }

    if (hasReleaseSigning) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseStorePath!!)
                storePassword = releaseStorePass
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPass
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
            isMinifyEnabled = false
        }
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            // When no upload key is configured locally, Gradle produces an UNSIGNED release AAB cleanly.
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
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
        disable += setOf("GradleDependency", "NewerVersionAvailable")
    }
}

dependencies {
    implementation(project(":grid-duel-core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
