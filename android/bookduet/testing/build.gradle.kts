// Test support only: nothing here is shipped.
plugins {
    id("bookduet.library")
    alias(libs.plugins.kotlin.compose)
}

android { buildFeatures { compose = true } }

dependencies {
    implementation(project(":bookduet:ui"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.robolectric)
    implementation(duet.roborazzi)
    implementation(duet.roborazzi.compose)
}
