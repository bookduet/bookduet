plugins {
    id("bookduet.library")
    alias(libs.plugins.metro)
}

dependencies {
    implementation(project(":bookduet:library"))
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.session)
}
