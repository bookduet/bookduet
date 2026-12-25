// Every BookDuet module but the app.
plugins { id("com.android.library") }

android { everyModule(this) }

kotlin { jvmToolchain(libs.version("jdk")) }
