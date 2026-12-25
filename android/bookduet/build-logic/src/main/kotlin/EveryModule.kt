import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType

internal val Project.libs: VersionCatalog get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun VersionCatalog.version(name: String) = findVersion(name).get().requiredVersion.toInt()

internal fun VersionCatalog.library(name: String) = findLibrary(name).get()

/** What every BookDuet module shares, the app included: Android versions, lint, and unit tests on this machine. */
internal fun Project.everyModule(android: CommonExtension) {
    android.apply {
        // :bookduet:source:calibre is org.bookduet.source.calibre
        namespace = "org" + path.replace(':', '.')
        compileSdk {
            version = release(libs.version("compileSdk")) { minorApiLevel = libs.version("compileSdkMinor") }
        }
        defaultConfig.minSdk = libs.version("minSdk")
        lint.error += setOf("MissingTranslation", "ExtraTranslation", "HardcodedText")
        sourceSets.getByName("test").resources.directories += "$rootDir/bookduet/test-resources"
        testOptions.unitTests {
            isIncludeAndroidResources = true
            all {
                // Robolectric reaches into FileDescriptor internals, which JDK 25 no longer exports.
                it.jvmArgs(
                    "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED",
                    "--enable-native-access=ALL-UNNAMED",
                )
            }
        }
    }
    dependencies {
        listOf("junit", "truth", "kotlinx-coroutines-test", "robolectric", "androidx-test-core", "androidx-test-junit")
            .forEach { add("testImplementation", libs.library(it)) }
    }
}
