package org.bookduet.app

import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppPicturesTest {

    @Test
    fun home() = checkPictures("home_empty") { DuetApp(version = "1.0") }
}
