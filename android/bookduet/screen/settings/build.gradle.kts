plugins {
    id("bookduet.screens")
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(libs.aboutlibraries.core)
    implementation(duet.work.runtime)
    testImplementation(duet.work.testing)
}
