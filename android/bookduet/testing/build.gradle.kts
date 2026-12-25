// Test support only: nothing here is shipped.
plugins {
    id("bookduet.library")
    alias(libs.plugins.kotlin.compose)
}

android { buildFeatures { compose = true } }

dependencies {
    api(project(":bookduet:sources"))
    implementation(project(":bookduet:ui"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.androidx.test.core)
    implementation(libs.robolectric)
    implementation(libs.truth)
    api(libs.junit)
    api(libs.okhttp.mockwebserver)
    implementation(duet.roborazzi)
    implementation(duet.roborazzi.compose)
}

// Apart, because the end-to-end tests on a phone use these too, and nothing else of this module.
android.sourceSets.getByName("main").kotlin.directories += "src/documents/kotlin"
