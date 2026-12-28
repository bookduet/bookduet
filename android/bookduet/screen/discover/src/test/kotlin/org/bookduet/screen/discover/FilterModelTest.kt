package org.bookduet.screen.discover

import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class FilterModelTest {
    private val phone = DiscoverPhone()

    @Before
    fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun close() {
        Dispatchers.resetMain()
        phone.database.close()
    }

    private suspend fun kept(isIt: (BestFilter) -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(5.seconds) { phone.filter.now.first(isIt) } }

    @Test
    fun `what is chosen just before the sheet closes counts`() = runTest {
        val sheet = ViewModelStore()
        val model = FilterModel(phone.lists, phone.server, phone.ways, phone.filter, genre = null)
        sheet.put("sheet", model)
        model.change { it.copy(free = true) }
        sheet.clear()
        kept { it.free }
    }

    @Test
    fun `two choices made at once both count`() = runTest {
        listOf(
            launch { phone.filter.change { it.copy(free = true) } },
            launch { phone.filter.change { it.copy(audio = true) } }
        ).joinAll()
        val now = phone.filter.now.first()
        assertThat(listOf(now.free, now.audio)).containsExactly(true, true)
    }
}
