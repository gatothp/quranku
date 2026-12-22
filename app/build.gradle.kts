plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.services)
}

// ── Custom task to copy Mushaf assets ──────────────────────────────────────────
tasks.register("copyMushaAssets") {
    doLast {
        val srcDir = File("${projectDir}/../files/mushaf")
        val destDir = File("${projectDir}/src/main/assets/files/mushaf")
        if (srcDir.exists()) {
            println("Copying Mushaf assets from $srcDir to $destDir")
            destDir.parentFile?.mkdirs()
            srcDir.copyRecursively(destDir, overwrite = true)
            println("Mushaf assets copied successfully")
        } else {
            println("WARNING: Mushaf source directory not found: $srcDir")
        }
    }
}

tasks.whenTaskAdded {
    if (name == "preBuild") {
        dependsOn("copyMushaAssets")
    }
}

// ── Release signing ───────────────────────────────────────────────────────────
// Copy keystore.properties.template → keystore.properties and fill in values.
// keystore.properties and *.jks are git-ignored; never commit them.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps: Map<String, String> = if (keystorePropsFile.exists()) {
    keystorePropsFile.readLines()
        .filter { "=" in it && !it.trimStart().startsWith("#") }
        .associate { line ->
            val (k, v) = line.split("=", limit = 2)
            k.trim() to v.trim()
        }
} else emptyMap()

android {
    if (keystoreProps.isNotEmpty()) {
        signingConfigs {
            create("release") {
                storeFile     = file(keystoreProps["storeFile"]!!)
                storePassword = keystoreProps["storePassword"]!!
                keyAlias      = keystoreProps["keyAlias"]!!
                keyPassword   = keystoreProps["keyPassword"]!!
            }
        }
    }

    namespace = "com.quranku.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.quranku.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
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

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // minSdk = 26 includes java.time natively; no desugaring needed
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
            excludes += "/META-INF/LICENSE*"
        }
    }

    // Assets directory: app-generated assets (quran_index.json, etc.) and copied Mushaf images
    sourceSets {
        getByName("main") {
            assets.srcDirs(
                "src/main/assets"              // app-generated assets + copied mushaf images
            )
        }
    }

    testOptions {
        unitTests.all {
            it.useJUnitPlatform() // enables Kotest JUnit 5 runner
            // Make both main and debug assets directories available to JVM unit tests.
            // quran_index.json lives in src/debug/assets (debug-only source set) so both
            // directories are needed to make all test resources accessible.
            it.classpath += files("src/main/assets", "src/debug/assets")
        }
    }

    // ── Play Asset Delivery packs ─────────────────────────────────────────────
    // quran_assets  : fast-follow   – page images + bbox.json + quran_index.json
    // translation_en: on-demand     – English (Sahih International) translation
    // translation_id: on-demand     – Indonesian (Kemenag) translation
    assetPacks += setOf(":quran_assets", ":translation_en", ":translation_id")
}

// ── Asset pack sync ───────────────────────────────────────────────────────────
// Before every bundle (AAB), assemble (APK), or asset-pack packaging task,
// populate the quran_assets module by syncing files from the development asset
// source directory. The Sync task is incremental — only changed files are copied.
tasks.configureEach {
    if (name.startsWith("bundle") || name.startsWith("assemble") || name.startsWith("assetPack")) {
        dependsOn(":quran_assets:syncAssets")
    }
}

dependencies {
    // AndroidX core
    implementation(libs.androidx.core.ktx)
    // AppCompat: required for per-app language switching (AppCompatDelegate.setApplicationLocales)
    // to work correctly below API 33 — it needs an AppCompatActivity context.
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.activity.compose)

    // Compose BOM — all compose artifacts share one consistent version
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)

    // Coil for image loading (page images + dark-mode colour matrix)
    implementation(libs.coil.compose)

    // Room (bookmarks + reading events)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // DataStore Preferences (last page, dark mode, active edition)
    implementation(libs.androidx.datastore.preferences)

    // Kotlin coroutines / Flow
    implementation(libs.kotlinx.coroutines.android)

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)

    // Credential Manager (Google Sign-In)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)
    // Play Asset Delivery
    implementation(libs.play.asset.delivery)

    // ── Unit tests ──────────────────────────────────────────────────────────
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Kotest property-based testing
    testImplementation(libs.kotest.property)
    testImplementation(libs.kotest.runner.junit5)
    // JUnit Jupiter for @Test annotation-based tests (run on JUnit Platform alongside Kotest)
    testImplementation(libs.junit.jupiter)
    // org.json standalone (org.json is part of Android SDK but not the JVM test classpath)
    testImplementation(libs.org.json)

    // ── Android instrumented tests ──────────────────────────────────────────
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.ktx)
    androidTestImplementation(libs.kotlinx.coroutines.test)

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
