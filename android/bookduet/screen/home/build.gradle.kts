plugins { id("bookduet.screens") }

dependencies {
    implementation(project(":bookduet:suggestions"))
    implementation(libs.androidx.lifecycle.viewmodel.compose)
}
