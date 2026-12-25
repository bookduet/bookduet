plugins {
    id("bookduet.library")
    alias(duet.plugins.ksp)
    alias(duet.plugins.room)
}

// Each version's tables, in git, so that an upgrade can be tested from every one of them.
room { schemaDirectory("$projectDir/schemas") }

dependencies {
    api(duet.room.runtime)
    implementation(duet.room.paging)
    api(libs.androidx.paging.runtime)
    ksp(duet.room.compiler)
}
