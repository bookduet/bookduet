plugins {
    id("bookduet.library")
    alias(libs.plugins.metro)
}

dependencies {
    implementation(project(":bookduet:library"))
}
