plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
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

// ── Custom task to copy Translation (terjemahan) assets ────────────────────────
tasks.register("copyTerjemahanAssets") {
    doLast {
        val srcDir = File("${projectDir}/../files/terjemahan")
        val destDir = File("${projectDir}/src/main/assets/terjemahan")
        if (srcDir.exists()) {
            println("Copying Terjemahan assets from $srcDir to $destDir")
            destDir.parentFile?.mkdirs()
            srcDir.copyRecursively(destDir, overwrite = true)
            println("Terjemahan assets copied successfully")
        } else {
            println("WARNING: Terjemahan source directory not found: $srcDir")
        }
    }
}

tasks.whenTaskAdded {
    if (name == "preBuild") {
        dependsOn("copyMushaAssets")
        dependsOn("copyTerjemahanAssets")
    }
}

android {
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
            // Make the main assets directory available to JVM unit tests via getResourceAsStream.
            // This allows tests to load quran_index.json without Android instrumentation.
            it.classpath += files("src/main/assets")
        }
    }
}

dependencies {
    // AndroidX core
    implementation(libs.androidx.core.ktx)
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

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
