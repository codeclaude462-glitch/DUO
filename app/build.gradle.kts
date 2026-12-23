
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Firebase is wired in only when you've added your own google-services.json.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val duoKeystoreFile = System.getenv("DUO_KEYSTORE_FILE")
val duoStorePassword = System.getenv("DUO_STORE_PASSWORD")
val duoKeyAlias = System.getenv("DUO_KEY_ALIAS")
val duoKeyPassword = System.getenv("DUO_KEY_PASSWORD")
val hasDuoSigningCredentials = listOf(
    duoKeystoreFile,
    duoStorePassword,
    duoKeyAlias,
    duoKeyPassword
).all { !it.isNullOrBlank() }

android {
    namespace = "app.duo.couple"
    compileSdk = 35

    signingConfigs {
        if (hasDuoSigningCredentials) {
            create("duo") {
                storeFile = file(duoKeystoreFile!!)
                storePassword = duoStorePassword
                keyAlias = duoKeyAlias
                keyPassword = duoKeyPassword
            }
        }
    }

    defaultConfig {
        applicationId = "app.duo.couple"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1.0"
    }

    buildTypes {
        debug {
            signingConfig = if (hasDuoSigningCredentials) {
                signingConfigs.getByName("duo")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasDuoSigningCredentials) {
                signingConfigs.getByName("duo")
            } else {
                signingConfigs.getByName("debug")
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

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    // AndroidX
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)

    // Jetpack Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Kotlin Coroutines
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)

    // Filament 3D Engine
    implementation("com.google.android.filament:filament-android:1.75.1")

    // Unit Tests
    testImplementation(libs.junit)
}
