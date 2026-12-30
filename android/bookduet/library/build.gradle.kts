plugins {
    id("bookduet.library")
    alias(libs.plugins.metro)
}

// How a history is read, which our server's tests read too.
android.sourceSets.getByName("test").resources.directories += "$rootDir/../docs/bookduet/rules"

dependencies {
    api(project(":bookduet:sources"))
    api(project(":bookduet:store"))
    implementation(duet.work.runtime)
    testImplementation(duet.work.testing)
    testImplementation(libs.androidx.paging.testing)
    testImplementation(libs.okhttp.mockwebserver)
}
