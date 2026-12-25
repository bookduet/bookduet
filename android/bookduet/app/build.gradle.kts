import com.mikepenz.aboutlibraries.plugin.StrictMode

plugins {
    id("bookduet.app")
    id("bookduet.compose")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.aboutLibraries.android)
}

// One more for each merged change, so that every build installs over the one before it.
val changes = providers.exec {
    commandLine("git", "rev-list", "--count", "--first-parent", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim().toIntOrNull() ?: 1 }

android {
    defaultConfig {
        applicationId = "org.bookduet"
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = changes.get()
        versionName = "0.1.0"
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    buildFeatures { buildConfig = true }
    // F-Droid refuses an app that carries this list, which only Google can read.
    dependenciesInfo { includeInApk = false }
    lint { checkDependencies = true }
}

// What the app contains and under which licences, written into R.raw.aboutlibraries. The licence texts are Lirelle's
// (../../config) and ours (../config). The change that ships a font or another part Gradle doesn't know adds its entry
// to ../config and its licence here.
val licenceFiles by tasks.registering(Sync::class) {
    from("../../config/aboutlibraries") { include("licenses/Apache-2.0.json") }
    from("../config/aboutlibraries")
    into(layout.buildDirectory.dir("licences"))
}
tasks.matching { it.name.startsWith("prepareLibraryDefinitions") }.configureEach { inputs.files(licenceFiles) }

aboutLibraries {
    offlineMode = true
    collect { configPath = layout.buildDirectory.dir("licences") }
    export { excludeFields.addAll("funding") }
    library { requireLicense = true }
    license {
        // Only licences that may be combined with the GPL. Check one before adding it.
        strictMode = StrictMode.FAIL
        allowedLicenses.addAll("Apache-2.0", "GPL-3.0-or-later")
    }
}

dependencies {
    implementation(project(":bookduet:ui"))
    implementation(project(":bookduet:screen:settings"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.compose.material3.adaptive.navigation.suite)
    implementation(libs.kotlinx.serialization.json)
}
