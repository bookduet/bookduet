plugins {
    id("bookduet.library")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

dependencies {
    implementation(project(":bookduet:sources"))
    implementation(libs.kotlinx.serialization.json)
    implementation(duet.media3.extractor)
    implementation(libs.okio)
    testImplementation(project(":bookduet:testing"))
}
