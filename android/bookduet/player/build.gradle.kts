plugins {
    id("bookduet.library")
    alias(libs.plugins.metro)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(project(":bookduet:file"))
    implementation(project(":bookduet:library"))
    // Lirelle's sleep timer and step back after a pause.
    implementation(project(":core:audio"))
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(duet.jsoup)
    implementation(libs.okio)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.session)
    implementation(duet.coroutines.guava)
    implementation(duet.media3.inspector)
    implementation(duet.work.runtime)
    testImplementation(project(":bookduet:testing"))
    testImplementation(duet.work.testing)
    testImplementation(libs.okhttp.mockwebserver)
}
