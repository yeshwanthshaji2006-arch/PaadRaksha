// Top-level build file. AGP 9 compiles Kotlin itself ("built-in Kotlin"); the kotlin-android
// plugin is declared here only to pin the Kotlin Gradle plugin version, and is never applied.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
