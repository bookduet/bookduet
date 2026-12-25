plugins {
    id("bookduet.library")
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(duet.navigation3.runtime)
    api(libs.kotlinx.serialization.json)
}
