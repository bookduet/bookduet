plugins {
    id("bookduet.library")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

dependencies {
    api(project(":bookduet:library"))
    api(project(":bookduet:server"))
    testImplementation(project(":bookduet:testing"))
}
