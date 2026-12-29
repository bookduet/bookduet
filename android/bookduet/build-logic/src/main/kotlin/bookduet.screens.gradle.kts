// An area of screens, with what every one of them uses.
plugins {
    id("bookduet.library")
    id("bookduet.compose")
    id("dev.zacsweers.metro")
}

dependencies {
    listOf("library", "nav", "ratings", "server", "shops", "sources", "store", "ui")
        .forEach { add("implementation", project(":bookduet:$it")) }
    listOf("androidx-lifecycle-runtime-compose", "androidx-paging-compose", "coil-compose")
        .forEach { add("implementation", libs.library(it)) }
}
