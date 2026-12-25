plugins {
    id("bookduet.library")
    alias(libs.plugins.metro)
}

dependencies {
    api(project(":bookduet:store"))
    api(libs.okhttp)
    testImplementation(libs.okhttp.mockwebserver)
}
