plugins {
    `kotlin-dsl`
}

// The plugins themselves come from the root build; here they are only compiled against.
dependencies {
    compileOnly("com.android.tools.build:gradle:${libs.versions.agp.get()}")
    compileOnly("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
    compileOnly("org.jetbrains.kotlin:compose-compiler-gradle-plugin:${libs.versions.kotlin.get()}")
    compileOnly("dev.zacsweers.metro:gradle-plugin:${libs.versions.metro.get()}")
    compileOnly("io.github.takahirom.roborazzi:roborazzi-gradle-plugin:${duet.versions.roborazzi.get()}")
}
