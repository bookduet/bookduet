plugins {
    id("bookduet.library")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

// The samples in docs/bookduet/api are what the server's own tests answer with too: they hold both sides together.
android.sourceSets.getByName("test").resources.directories += "$rootDir/../docs/bookduet/api"

dependencies {
    api(project(":bookduet:sources"))
    api(libs.kotlinx.serialization.json)
    testImplementation(libs.okhttp.mockwebserver)
}
