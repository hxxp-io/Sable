import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    // No kotlin-android plugin: AGP 9.0+ has built-in Kotlin compilation (see libs.versions.toml).
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// ─────────────────────────────────────────────────────────────────────────────
// Release signing credentials (Part E: NO key material in version control).
//
// Resolution order, first hit wins:
//   1. keystore.properties at the repo root  — GITIGNORED; the local-developer path.
//   2. SABLE_* environment variables         — the CI path (GitHub Actions secrets).
// If neither supplies a complete set, no release signingConfig is created and
// `assembleRelease`/`bundleRelease` produce an UNSIGNED artifact rather than failing the
// whole build — so debug work and CI without secrets still function. `verifyReleaseSigning`
// (below) is the gate that turns a missing config into a loud error when it actually matters.
// ─────────────────────────────────────────────────────────────────────────────
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}

fun signingValue(propertyName: String, envName: String): String? =
    (keystoreProps.getProperty(propertyName) ?: System.getenv(envName))?.takeIf { it.isNotBlank() }

val releaseStoreFilePath = signingValue("storeFile", "SABLE_KEYSTORE_FILE")
val releaseStorePassword = signingValue("storePassword", "SABLE_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingValue("keyAlias", "SABLE_KEY_ALIAS")
val releaseKeyPassword = signingValue("keyPassword", "SABLE_KEY_PASSWORD")

val releaseSigningAvailable = releaseStoreFilePath != null &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null &&
    rootProject.file(releaseStoreFilePath).exists()


// Set by .github/workflows/release.yml: the number of commits on main, so each release can update the last.
val releaseVersionCode = providers.gradleProperty("sableVersionCode").orNull?.toInt()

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
        versionCode = releaseVersionCode ?: 1
        versionName = "0.1.0" + (releaseVersionCode?.let { "-beta.$it" } ?: "")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // Created only when a complete credential set was resolved above. Never hardcode or commit
        // these values — keystore.properties is gitignored and `keystore/` is excluded wholesale.
        if (releaseSigningAvailable) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                // Both signature schemes: v1 for API 26-27, v2+ for 28+ (minSdk is 26).
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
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
            // Resolves to null when no credentials were supplied (see the note above the android
            // block) — the build still succeeds, it just emits an unsigned artifact.
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            isMinifyEnabled = false
            // A DISTINCT package id so a debug build and a release build coexist on one device.
            // Without this, smoke-testing the R8-minified release build means uninstalling the debug
            // app and destroying its data first — which is why the release variant had never been
            // run. Keep the suffix: it is what makes release verification cheap.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // NOTE (Part F.3): destructive migration fallback is NOT enabled even in debug. The
            // migration framework + MigrationTestHelper tests are the mechanism, never data wiping.
        }
        // What testers get (.github/workflows/release.yml): the debug build's package id and signing key, so it
        // updates the app they already have, but not debuggable, because their data is real (Part E).
        create("beta") {
            initWith(getByName("debug"))
            isDebuggable = false
            versionNameSuffix = null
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

/**
 * Release gate (Part F.6): fails loudly when a release artifact would be produced UNSIGNED.
 *
 * The signingConfig above degrades silently on purpose so that debug work and CI-without-secrets
 * keep working. That silence is only safe if something else shouts before a build is shipped —
 * this is that something. Run it before `bundleRelease` when you intend to upload:
 *
 *     gradle :app:verifyReleaseSigning :app:bundleRelease
 */
tasks.register("verifyReleaseSigning") {
    group = "verification"
    description = "Fails unless release signing credentials are configured (Part E / Part F.6)."
    val available = releaseSigningAvailable
    val propsPath = keystorePropsFile.absolutePath
    doLast {
        check(available) {
            "Release signing is NOT configured - bundleRelease would emit an UNSIGNED artifact " +
                "that Google Play rejects.\n" +
                "Supply credentials one of two ways:\n" +
                "  1. Create $propsPath (gitignored) with " +
                "storeFile / storePassword / keyAlias / keyPassword.\n" +
                "  2. Set SABLE_KEYSTORE_FILE / SABLE_KEYSTORE_PASSWORD / " +
                "SABLE_KEY_ALIAS / SABLE_KEY_PASSWORD.\n" +
                "See docs/BUILD_SETUP.md section 7. Do NOT commit the keystore or the properties file."
        }
    }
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
