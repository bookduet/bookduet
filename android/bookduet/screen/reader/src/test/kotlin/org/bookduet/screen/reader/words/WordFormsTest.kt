package org.bookduet.screen.reader.words

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WordFormsTest {

    @Test
    fun `the word as it stands goes first, then its likely origins`() {
        assertThat(formsOf("«Звёзды»,").first()).isEqualTo("Звёзды")
        assertThat(formsOf("Звёзды")).containsAtLeast("звёзды", "звезды", "звёзда")
        assertThat(formsOf("stories")).contains("story")
        assertThat(formsOf("making")).contains("make")
    }

    @Test
    fun `several words stay together, and signs alone are no word`() {
        assertThat(formsOf("New  York")).containsExactly("New York", "new york", "New york").inOrder()
        assertThat(formsOf("—")).isEmpty()
    }
}
