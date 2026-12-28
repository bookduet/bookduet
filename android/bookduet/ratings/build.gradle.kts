plugins {
    id("bookduet.library")
    alias(libs.plugins.metro)
}

dependencies {
    api(project(":bookduet:library"))
    api(project(":bookduet:server"))
}
