plugins { id("bookduet.screens") }

dependencies {
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(duet.work.runtime)

    testImplementation(duet.room.runtime)
    testImplementation(duet.work.testing)
}
