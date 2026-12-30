// BookDuet's part of the build, applied from ../settings.gradle.kts so that Lirelle's file keeps one added line.
includeBuild(settingsDir.resolve("bookduet/build-logic"))

dependencyResolutionManagement {
    versionCatalogs {
        create("duet") { from(files(settingsDir.resolve("bookduet/duet.versions.toml"))) }
    }
}

include(":bookduet:app")
include(":bookduet:file")
include(":bookduet:library")
include(":bookduet:nav")
include(":bookduet:player")
include(":bookduet:ratings")
include(":bookduet:screen:book")
include(":bookduet:screen:connect")
include(":bookduet:screen:discover")
include(":bookduet:screen:home")
include(":bookduet:screen:library")
include(":bookduet:screen:listen")
include(":bookduet:screen:reader")
include(":bookduet:screen:settings")
include(":bookduet:screen:start")
include(":bookduet:screen:stats")
include(":bookduet:screen:taste")
include(":bookduet:server")
include(":bookduet:sharing")
include(":bookduet:shops")
include(":bookduet:sources")
include(":bookduet:store")
include(":bookduet:suggestions")
include(":bookduet:testing")
include(":bookduet:ui")

// A new source, site with ratings or history format needs nothing here: its folder is enough.
listOf("source", "rating", "history").forEach { kind ->
    settingsDir.resolve("bookduet/$kind").listFiles().orEmpty().filter { it.resolve("build.gradle.kts").exists() }
        .sorted().forEach { include(":bookduet:$kind:${it.name}") }
}
