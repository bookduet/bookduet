package org.bookduet.screen.home

import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NoBooksYetPicturesTest {

    @Test
    fun `no books yet`() = checkPictures("no_books") { NoBooksYet(go = {}) }
}
