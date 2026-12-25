plugins {
    id("bookduet.library")
    alias(libs.plugins.metro)
}

dependencies {
    api(project(":bookduet:sources"))
    api(project(":bookduet:store"))
    testImplementation(libs.androidx.paging.testing)
}
