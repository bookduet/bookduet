// Test support only: nothing here is shipped.
plugins {
    id("bookduet.library")
    alias(libs.plugins.kotlin.compose)
}

android { buildFeatures { compose = true } }

dependencies {
    api(project(":bookduet:sources"))
    api(project(":bookduet:ratings"))
    api(project(":bookduet:library"))
    api(project(":bookduet:server"))
    api(project(":bookduet:store"))
    api(project(":bookduet:suggestions"))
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

// The scales that our server has for the same sites.
android.sourceSets.getByName("main").resources.directories += "$rootDir/../docs/bookduet/rules"
