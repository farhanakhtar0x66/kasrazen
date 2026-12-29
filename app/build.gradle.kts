import java.util.Properties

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
        versionCode = 15
        versionName = "0.5.1"
        // Test APKs: 64-bit ARM only (every phone from the last ~8 years, and Apple-silicon emulators).
        // ML Kit's OCR and barcode libraries are ~16 MB per ABI; a Play bundle splits per device anyway.
        ndk { abiFilters += listOf("arm64-v8a") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The developer's own Gemini key for debug builds only, from local.properties (git-ignored): GEMINI_API_KEY=...
    // Release builds always get an empty key; users paste their own in You → Precise photo reading.
    val local = rootProject.file("local.properties").takeIf { it.exists() }
        ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } } ?: Properties()
    val devKey = local.getProperty("GEMINI_API_KEY").orEmpty()
    // Opt-in beta sharing goes to the developer's Supabase project. The publishable (anon) key is public by design:
    // the database only lets it add rows and photos, never read them (see supabase/schema.sql). Empty = sharing off.
    defaultConfig {
        // From local.properties, or -PsupabaseUrl=… -PsupabaseKey=… on the command line (CI, screen tests).
        val shareUrl = local.getProperty("SUPABASE_URL") ?: (project.findProperty("supabaseUrl") as String?).orEmpty()
        val shareKey = local.getProperty("SUPABASE_KEY") ?: (project.findProperty("supabaseKey") as String?).orEmpty()
        buildConfigField("String", "SHARE_URL", "\"${shareUrl.trimEnd('/')}\"")
        buildConfigField("String", "SHARE_KEY", "\"$shareKey\"")
    }

    // Release signing from keystore.properties (git-ignored) when it exists; test builds fall back to the debug key.
    val release = rootProject.file("keystore.properties").takeIf { it.exists() }
        ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }
    signingConfigs {
        if (release != null) create("release") {
            storeFile = rootProject.file(release.getProperty("storeFile"))
            storePassword = release.getProperty("storePassword")
            keyAlias = release.getProperty("keyAlias")
            keyPassword = release.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "DEV_GEMINI_KEY", "\"${devKey.replace("\"", "")}\"")
        }
        release {
            buildConfigField("String", "DEV_GEMINI_KEY", "\"\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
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
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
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
    implementation(libs.litert)
    testImplementation(libs.junit4)
    testImplementation(libs.kotlin.test)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.junit4)
    implementation(libs.mlkit.label)
    // WorkManager arrives transitively (Play services / ML Kit), as an old 2.9 whose reflection-based Room breaks
    // under R8 (release crashed at startup in v0.3 testing): pin a current one.
    implementation(libs.work.runtime)
}
