plugins {
    id("bookduet.screens")
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(project(":bookduet:suggestions"))
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    testImplementation(libs.androidx.paging.testing)
}
