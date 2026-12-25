plugins {
    id("bookduet.screens")
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    testImplementation(libs.androidx.paging.testing)
}
