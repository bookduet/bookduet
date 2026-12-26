plugins {
    id("bookduet.screens")
    alias(libs.plugins.kotlin.serialization)
}

// The page that draws a book is Lirelle's, as it is. Only the page: its fonts have no Cyrillic, ours are beside it.
abstract class LirellePage : Sync() {
    @get:OutputDirectory abstract val assets: DirectoryProperty
}

val lirellePage = tasks.register<LirellePage>("lirellePage") {
    from("../../../feature/reader/src/main/assets/reader") { into("reader") }
    into(assets)
}

androidComponents.onVariants { it.sources.assets?.addGeneratedSourceDirectory(lirellePage, LirellePage::assets) }

dependencies {
    implementation(project(":bookduet:file"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.webkit)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
}
