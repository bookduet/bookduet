plugins {
    id("bookduet.library")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

dependencies {
    implementation(project(":bookduet:server"))
    implementation(project(":bookduet:sources"))
    testImplementation(project(":bookduet:testing"))
}
