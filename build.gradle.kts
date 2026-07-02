// Root build script. Plugins are declared here with `apply false` and applied in module scripts.
plugins {
    alias(libs.plugins.android.application) apply false
    // No kotlin-android plugin: AGP 9.0+ has built-in Kotlin compilation (see libs.versions.toml).
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
}
