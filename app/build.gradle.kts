plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.kasrazen"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.kasrazen"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        // Test APKs: 64-bit ARM only (every phone from the last ~8 years, and Apple-silicon emulators).
        // ML Kit's OCR and barcode libraries are ~16 MB per ABI; a Play bundle splits per device anyway.
        ndk { abiFilters += listOf("arm64-v8a") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Gemma 4 E2B can also listen. Off: the audio tower is never loaded, so photo logging keeps ~230 MB more RAM free.
        buildConfigField("boolean", "ENABLE_AUDIO_NOTES", "false")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Local builds only; a real release key comes in phase 8.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "DebugProbesKt.bin") }
}

dependencies {
    implementation(project(":engine"))
    implementation(project(":figure"))
    implementation(project(":fuel"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.core.ktx)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.profileinstaller)
    implementation(libs.youtube.player)
    // Fuel: SQLite with FTS5 compiled in (the platform's has none), camera, on-device barcode + text models.
    implementation(libs.sqlite.bundled)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.mlkit.barcode)
    implementation(libs.mlkit.text)
    implementation(libs.litertlm)
    implementation(libs.litert)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.junit4)
    implementation(libs.mlkit.label)
    // LiteRT-LM → Play Asset Delivery brings WorkManager 2.9 (Room 2.5, reflection-based) that breaks under R8; pin a current one.
    implementation(libs.work.runtime)
}
