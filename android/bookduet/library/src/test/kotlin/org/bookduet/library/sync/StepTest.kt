package org.bookduet.library.sync

import com.google.common.truth.Truth.assertThat
import org.bookduet.sources.RemoteMark
import org.bookduet.store.Exchanged
import org.bookduet.store.Mark
import org.bookduet.store.MarkKind
import org.junit.Test

class StepTest {
    private val mark = Mark("1", 1, MarkKind.Highlight, at = "x", fraction = 0.1, note = "old", madeAt = 10)

    private fun there(note: String?, at: Long, gone: Boolean = false) =
        RemoteMark("9", mark.copy(note = note, deleted = gone, changedAt = at), at)

    private fun agreed(here: Mark = mark, there: Mark? = mark) =
        Exchanged("s", "1", 1, here.inShort(), there?.inShort())

    @Test
    fun `a server that doesn't keep notes takes none away`() {
        assertThat(stepFor(mark, null, agreed(there = null), 99)).isEqualTo(Step.Agreed)
        assertThat(stepFor(mark, null, null, 99)).isEqualTo(Step.Send)
    }

    @Test
    fun `where the server names those that are gone, one that it doesn't show is still there`() {
        assertThat((stepFor(mark, null, agreed(), 99) as Step.Take).mark.deleted).isTrue()
        assertThat(stepFor(mark, null, agreed(), 99, namesGone = true)).isEqualTo(Step.Agreed)
        val changed = mark.copy(note = "new")
        assertThat(stepFor(changed, null, agreed(), 99, namesGone = true)).isEqualTo(Step.Send)
        val gone = stepFor(mark, there(null, 50, gone = true), agreed(), 99, namesGone = true)
        assertThat((gone as Step.Take).mark.deleted).isTrue()
    }

    @Test
    fun `a new mark where an old one was thrown away is kept`() {
        val gone = mark.copy(deleted = true, note = null)
        val step = stepFor(gone, there(null, 50), agreed(gone, null), 99) as Step.Take
        assertThat(step.mark.deleted).isFalse()
        assertThat(stepFor(gone, there("old", 5), agreed(), 99)).isEqualTo(Step.Send)
    }

    @Test
    fun `a server that writes a note its own way isn't told again and again`() {
        val theirs = mark.copy(note = null)
        assertThat(stepFor(mark, there(null, 50), agreed(there = theirs), 99)).isEqualTo(Step.Agreed)
    }

    @Test
    fun `without a word on what was agreed, the later of a note and its end counts`() {
        val taken = stepFor(mark, there(null, 50, gone = true), null, 99) as Step.Take
        assertThat(taken.mark.deleted).isTrue()
        assertThat(stepFor(mark, there(null, 5, gone = true), null, 99)).isEqualTo(Step.Send)
    }

    @Test
    fun `words that are in the other note already aren't written twice`() {
        val longer = stepFor(mark.copy(note = "old and new", changedAt = 60), there("new", 50), agreed(), 99)
        assertThat((longer as Step.Join).mark.note).isEqualTo("old and new")
        val empty = stepFor(mark.copy(note = null, changedAt = 60), there("new", 50), agreed(), 99)
        assertThat((empty as Step.Join).mark.note).isEqualTo("new")
    }
}
