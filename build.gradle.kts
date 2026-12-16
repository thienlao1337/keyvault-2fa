// Top-level build file. Plugins are declared once (apply false) and applied per module.
plugins {
    alias(libs.plugins.android.application) apply false
    // Also lifts AGP's built-in Kotlin compiler to the catalog's Kotlin version.
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.roborazzi) apply false
}
