// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.hilt.android) apply false
    alias(libs.plugins.ksp) apply false
    // Applied by :app only when app/google-services.json exists, so FAKE and CI builds need no cloud config.
    alias(libs.plugins.google.services) apply false
}
