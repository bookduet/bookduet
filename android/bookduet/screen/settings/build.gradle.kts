plugins {
    id("bookduet.library")
    id("bookduet.compose")
}

dependencies {
    implementation(project(":bookduet:ui"))
    implementation(libs.aboutlibraries.core)
}
