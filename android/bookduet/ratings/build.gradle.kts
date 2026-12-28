plugins {
    id("bookduet.library")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

dependencies {
    api(project(":bookduet:library"))
    api(project(":bookduet:server"))
    implementation(libs.kotlinx.serialization.json)
}

android.sourceSets.getByName("test").resources.directories += "$rootDir/../docs/bookduet/rules"
