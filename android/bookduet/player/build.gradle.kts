plugins {
    id("bookduet.library")
    alias(libs.plugins.metro)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(project(":bookduet:library"))
    // Lirelle's sleep timer and step back after a pause, and its guarded reading of an EPUB.
    implementation(project(":core:audio"))
    implementation(project(":core:reader"))
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okio)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.session)
    implementation(duet.coroutines.guava)
    implementation(duet.media3.inspector)
    testImplementation(libs.okhttp.mockwebserver)
}
