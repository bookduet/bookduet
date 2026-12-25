// BookDuet's part of the build, applied from ../settings.gradle.kts so that Lirelle's file keeps one added line.
includeBuild(settingsDir.resolve("bookduet/build-logic"))

dependencyResolutionManagement {
    versionCatalogs {
        create("duet") { from(files(settingsDir.resolve("bookduet/duet.versions.toml"))) }
    }
}

include(":bookduet:app")
include(":bookduet:screen:settings")
include(":bookduet:store")
include(":bookduet:testing")
include(":bookduet:ui")
