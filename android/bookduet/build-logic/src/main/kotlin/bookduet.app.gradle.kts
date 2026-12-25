// The one module that is installed.
plugins { id("com.android.application") }

android { everyModule(this) }

kotlin { jvmToolchain(libs.version("jdk")) }
