// Added to a module with screens or parts of them: Compose, and pictures of the screens in src/test/screens.
import com.android.build.api.dsl.CommonExtension

plugins {
    id("org.jetbrains.kotlin.plugin.compose")
    id("io.github.takahirom.roborazzi")
}

extensions.configure<CommonExtension>("android") { buildFeatures.compose = true }

roborazzi { outputDir.set(layout.projectDirectory.dir("src/test/screens")) }

dependencies {
    listOf("implementation", "testImplementation").forEach { add(it, platform(libs.library("compose-bom"))) }
    listOf("compose-ui", "compose-material3", "compose-ui-tooling-preview")
        .forEach { add("implementation", libs.library(it)) }
    listOf("compose-ui-test-junit4", "compose-ui-test-manifest")
        .forEach { add("testImplementation", libs.library(it)) }
    add("testImplementation", project(":bookduet:testing"))
}
