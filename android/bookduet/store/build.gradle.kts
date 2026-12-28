plugins {
    id("bookduet.library")
    alias(duet.plugins.ksp)
    alias(duet.plugins.room)
}

// Each version's tables, in git, so that an upgrade can be tested from every one of them.
room { schemaDirectory("$projectDir/schemas") }

// Where the test of the upgrades finds them.
android.sourceSets.getByName("test").resources.directories += "$projectDir/schemas"
// How books are known again, which our server's tests read too.
android.sourceSets.getByName("test").resources.directories += "$rootDir/../docs/bookduet/rules"

dependencies {
    api(duet.room.runtime)
    implementation(duet.room.paging)
    api(libs.androidx.paging.runtime)
    ksp(duet.room.compiler)
}
