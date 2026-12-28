plugins {
    id("bookduet.library")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

dependencies {
    implementation(project(":bookduet:library"))
    implementation(project(":bookduet:ratings"))
    implementation(libs.kotlinx.serialization.json)
    testImplementation(project(":bookduet:testing"))
    testImplementation(libs.okhttp.mockwebserver)
}
