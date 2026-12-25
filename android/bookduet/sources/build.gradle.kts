plugins {
    id("bookduet.library")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

dependencies {
    api(project(":bookduet:store"))
    api(libs.kotlinx.serialization.json)
    api(libs.okhttp)
    implementation(duet.work.runtime)
    testImplementation(duet.okhttp.tls)
    testImplementation(libs.okhttp.mockwebserver)
}
