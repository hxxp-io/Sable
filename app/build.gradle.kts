import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    // No kotlin-android plugin: AGP 9.0+ has built-in Kotlin compilation (see libs.versions.toml).
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

android {
    // Code namespace = the Kotlin package (com.hxxp.sable). Kept equal to applicationId now that the
    // full package rename off the old com.example.sable placeholder is done.
    namespace = "com.hxxp.sable"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        // applicationId per CLAUDE.md §B.8's `com.<developer>.sable` template (developer "hxxp":
        // GitHub account hxxp-rhys, domain hxxp.io), confirmed by the human. PERMANENT ONCE PUBLISHED —
        // nothing is published yet, so it stays changeable until the first store upload; re-confirm before that.
        applicationId = "com.hxxp.sable"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // Part E (MASVS-CODE/RESILIENCE): shrink + obfuscate release; not debuggable.
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // No signingConfig yet — release signing is set up with the developer identity (§B.8).
        }
        debug {
            isMinifyEnabled = false
            // NOTE (Part F.3): destructive migration fallback is NOT enabled even in debug. The
            // migration framework + MigrationTestHelper tests are the mechanism, never data wiping.
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // Make the committed Room schema JSONs available to instrumentation tests so MigrationTestHelper
    // can validate migrations against them (Part F.6).
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// Room Gradle plugin: export versioned schema JSONs to app/schemas and COMMIT them (Part F.3).
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    // --- Dependency version reconciliation (see docs/BUILD_SETUP.md §3) ---
    // Room 2.8.4's room-migration (pulled in by room-testing → MigrationTestHelper) requires
    // kotlinx-serialization 1.8.1 to deserialize schema-bundle JSON. AGP 9's built-in Kotlin (KGP
    // 2.2.10) injects a STRICT 1.7.3 pin on kotlinx-serialization-core and, via AGP "consistent
    // resolution", forces the androidTest classpath to match — downgrading core to 1.7.3 while json
    // stays 1.8.1. That split throws AbstractMethodError in FieldBundle$$serializer at test time.
    // Align serialization-core UP to 1.8.1 (a direct strict override beats the BOM-derived pin;
    // 1.8.1 is backward compatible with 1.7.3). [VERIFIED 2026-07-02 by running the migration test.]
    constraints {
        implementation("org.jetbrains.kotlinx:kotlinx-serialization-core") {
            version { strictly("1.8.1") }
            because(
                "Room 2.8.4 room-migration/room-testing needs kotlinx-serialization 1.8.1; overrides " +
                    "the strict 1.7.3 AGP built-in Kotlin injects via consistent resolution.",
            )
        }
    }

    // Core / UI
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)

    // Room (encrypted via SQLCipher factory)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // SQLCipher + AndroidX SQLite support layer
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.sqlite)

    // Health Connect — optional, opt-in, READ-ONLY, foreground-only biometric ingest (Tasks 6/7, §B.1).
    // Talks to the on-device Health Connect provider over local IPC only; adds NO network path.
    implementation(libs.androidx.health.connect.client)

    // Unit tests (JVM) — pure Kotlin clinical/cycle logic
    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)

    // Instrumentation tests — encrypted DB open + MigrationTestHelper + Compose UI test (theme apply)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
}
