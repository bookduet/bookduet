plugins {
    id("bookduet.library")
    alias(libs.plugins.metro)
}

dependencies {
    api(project(":bookduet:sources"))
    api(project(":bookduet:store"))
    implementation(duet.work.runtime)
    testImplementation(duet.work.testing)
    testImplementation(libs.androidx.paging.testing)
    testImplementation(libs.okhttp.mockwebserver)
}
