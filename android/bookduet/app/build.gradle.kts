import com.mikepenz.aboutlibraries.plugin.StrictMode
import java.util.regex.Pattern

plugins {
    id("bookduet.app")
    id("bookduet.compose")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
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
        versionCode = 1changes.get()
        versionName = "0.1.12"
        testInstrumentationRunner = "org.bookduet.app.EndToEndRunner"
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
    // The end-to-end tests: the same ones on this machine and on a phone. They read what is drawn.
    listOf("test", "androidTest").forEach {
        sourceSets.getByName(it).kotlin.directories += "src/endToEnd/kotlin"
        sourceSets.getByName(it).resources.directories +=
            listOf("$rootDir/../docs/bookduet/screens", "$rootDir/../docs/bookduet/api")
    }
    sourceSets.getByName("androidTest").kotlin.directories += "../testing/src/documents/kotlin"
    sourceSets.getByName("androidTest").resources.directories += "../test-resources"
    // `-Plight` also runs LightTest, which takes long.
    testOptions.unitTests.all { if (hasProperty("light")) it.systemProperty("light", "true") }
    // Lists the languages there are texts in, which Android offers in its own settings for the app.
    androidResources { generateLocaleConfig = true }
    // F-Droid refuses an app that carries this list, which only Google can read.
    dependenciesInfo { includeInApk = false }
    lint { checkDependencies = true }
}

val Joined = Regex("^:bookduet:(screen|source|rating|history):[^:]+$")

// What the app contains and under which licences, written into R.raw.aboutlibraries. The licence texts are Lirelle's
// (../../config) and ours (../config). The change that ships a font or another part Gradle doesn't know adds its entry
// to ../config and its licence here.
val licenceFiles by tasks.registering(Sync::class) {
    from("../../config/aboutlibraries") {
        include("licenses/Apache-2.0.json", "licenses/MIT.json", "licenses/BSD-3-Clause-protobuf.json")
        include("libraries/datastore-preferences-external-protobuf.json")
        // The engine of the reader's page.
        include("*/*foliate-js.json", "*/*fflate.json")
    }
    from("../config/aboutlibraries")
    into(layout.buildDirectory.dir("licences"))
}
tasks.matching { it.name.startsWith("prepareLibraryDefinitions") }.configureEach { inputs.files(licenceFiles) }

aboutLibraries {
    offlineMode = true
    collect { configPath = layout.buildDirectory.dir("licences") }
    export { excludeFields.addAll("funding") }
    library {
        requireLicense = true
        // Its own entry, from Lirelle, has the copyright line that its licence asks for.
        exclusionPatterns.add(Pattern.compile("androidx\\.datastore:datastore-preferences-external-protobuf"))
    }
    license {
        // Only licences that may be combined with the GPL. Check one before adding it.
        strictMode = StrictMode.FAIL
        allowedLicenses.addAll("Apache-2.0", "BSD-3-Clause", "GPL-3.0-or-later", "MIT", "OFL-1.1")
    }
}

dependencies {
    listOf("file", "library", "nav", "player", "ratings", "server", "sharing", "shops", "sources",
        "store", "suggestions", "ui")
        .forEach { implementation(project(":bookduet:$it")) }
    // Each area of screens, source, site with ratings and history format joins by being there.
    rootProject.subprojects.map { it.path }.filter { Joined.containsMatchIn(it) }
        .forEach { implementation(project(it)) }

    implementation(libs.androidx.activity.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.compose.material3.adaptive.navigation.suite)
    implementation(libs.kotlinx.serialization.json)
    implementation(duet.adaptive.navigation3)
    implementation(duet.lifecycle.viewmodel.navigation3)
    implementation(duet.navigation3.ui)

    listOf("testImplementation", "androidTestImplementation").forEach {
        add(it, platform(libs.compose.bom))
        add(it, libs.compose.ui.test.junit4)
        add(it, libs.okhttp.mockwebserver)
        add(it, libs.truth)
        add(it, libs.androidx.test.core)
        add(it, libs.androidx.test.junit)
        add(it, duet.work.runtime)
    }
    androidTestImplementation(duet.okhttp.tls)
    androidTestImplementation(duet.test.runner)
}
