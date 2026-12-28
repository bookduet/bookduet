package org.bookduet.screen.taste

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.bookduet.library.history.Columns
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.HistoryProblem
import org.bookduet.library.history.ProfileSite
import org.bookduet.library.history.TableLook
import org.bookduet.store.Import
import org.bookduet.store.ImportRow
import org.bookduet.store.KeptOutRow
import org.bookduet.store.Past
import org.bookduet.store.PastAuthorRow
import org.bookduet.store.PastGiven
import org.bookduet.store.PastGroup
import org.bookduet.store.PastOutcome
import org.bookduet.store.PastPartRow
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private val DrawnGift = PastGiven(186, 251 * 3_600_000L, firstRead = 1_720_000_000_000)

/** Pictures are only looked at. */
private inline fun <reified T : Any> still(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T

@Composable
private fun <T : Any> paged(vararg all: T): LazyPagingItems<T> {
    val done = LoadState.NotLoading(true)
    return remember { MutableStateFlow(PagingData.from(all.toList(), LoadStates(done, done, done))) }
        .collectAsLazyPagingItems()
}

/** The names of the real sites are in their own modules, so these borrow others. */
private class Site(override val open: Boolean, override val name: Int) : HistoryFormat, ProfileSite {
    override val id = "site"
    override val site = this
    override val about = if (open) R.string.taste_only else R.string.profile_public
    override suspend fun find(name: String) = null
    override suspend fun read(profile: ProfileSite.Profile, soFar: (Int) -> Unit) = error("unused")
}

@RunWith(RobolectricTestRunner::class)
class TastePicturesTest {

    private val kindle = ImportRow(Import(1, "kindle", "Kindle", 1, done = true), 412, 251)
    private val guard = BookToPick("Белая гвардия", "Михаил Булгаков", null, work = 1)

    private fun past(id: Long, title: String, author: String, counts: Boolean = true) =
        Past(id = id, import = 1, title = title, author = author, finished = true, counts = counts)

    @Test
    fun taste() = checkPictures("taste") {
        TasteScreen(
            TasteShown(
                "Умная проза с юмором, без ужасов.",
                listOf(
                    Taste(kind = TasteKind.Genre, name = "Fantasy", liked = true),
                    Taste(kind = TasteKind.Author, name = "Зелазны", liked = true),
                    Taste(kind = TasteKind.Genre, name = "Horror", liked = false)
                ),
                history = 412 to listOf("Kindle"),
                keptOut = 161
            ),
            still()
        )
    }

    @Test
    fun bring() = checkPictures("bring") {
        BringScreen(
            BringShown(listOf(kindle), listOf("Calibre", "Audiobookshelf")),
            Work(problem = HistoryProblem.NotAHistory()),
            still()
        )
    }

    @Test
    fun groups() = checkPictures("groups") {
        GroupsScreen(
            CountsShown(
                "Kindle",
                listOf(
                    PastPartRow(PastGroup.Read, 186, 186),
                    PastPartRow(PastGroup.Started, 65, 40),
                    PastPartRow(PastGroup.Children, 64, 0),
                    PastPartRow(PastGroup.Unopened, 97, 0)
                ),
                bought = true,
                asksServer = true
            ),
            Work(),
            still()
        )
    }

    @Test
    fun authors() = checkPictures("authors") {
        AuthorsScreen(
            paged(
                PastAuthorRow("Roger Zelazny", 11, 11, false),
                PastAuthorRow("Julia Donaldson", 14, 0, true),
                PastAuthorRow("Agatha Christie", 9, 3, false),
                PastAuthorRow("Виктор Пелевин", 6, 6, false)
            ),
            "Agatha Christie" to listOf(
                past(1, "And Then There Were None", "Agatha Christie"),
                past(2, "Nemesis", "Agatha Christie", counts = false)
            ),
            ListShown("", 251, Work()),
            still()
        )
    }

    @Test
    fun unsure() = checkPictures("unsure") {
        UnsureScreen(UnsureShown(past(1, "The White Guard", "Bulgakov"), guard, 7), { emptyFlow() }, {}, {})
    }

    @Test
    fun keptOut() = checkPictures("kept_out") {
        KeptOutScreen(
            KeptOutShown(161, 97, bought = true),
            paged(
                KeptOutRow("Julia Donaldson", 14, "", null, null, null, "a"),
                KeptOutRow("Agatha Christie", 1, "Nemesis", 2, null, null, "b")
            ),
            "",
            null to emptyList(),
            paged(),
            still()
        )
    }

    @Test
    fun hiddenRowsOnly() = checkPictures("kept_out_rows") {
        val shown = KeptOutShown(0, 0, bought = false, hiddenRows = 2)
        KeptOutScreen(shown, paged(), "", null to emptyList(), paged(), still())
    }

    @Test
    fun amazon() = checkPictures("amazon") { AmazonScreen("amazon.co.uk", true, Work(), still()) }

    @Test
    fun profile() = checkPictures("profile") {
        val site = Site(true, R.string.taste_like)
        ProfileScreen(
            ProfileShown(
                listOf(site, Site(false, R.string.taste_never)),
                site,
                "reader",
                Looked.Found(ProfileSite.Profile("1", "reader", 248))
            ),
            Work(),
            still()
        )
    }

    @Test
    fun columns() = checkPictures("columns") {
        val columns = Columns(0, author = 1, stars = 2, outOf = 10, finished = 3)
        ColumnsScreen(
            ColumnsShown(
                "books.csv",
                TableLook(
                    listOf("Name", "Writer", "Stars", "Date"),
                    312,
                    listOf("Dracula", "Bram Stoker", "8", "2025-05-03"),
                    columns,
                    mapOf(2 to listOf(10, 5)),
                    emptySet()
                ),
                columns
            ),
            Work(),
            {},
            {},
            {}
        )
    }

    @Test
    fun liked() = checkPictures("liked") {
        LikedScreen(
            LikedShown(
                picked = listOf(past(1, guard.title, guard.author).copy(work = 1)),
                found = listOf(
                    guard,
                    BookToPick("Жизнь Пи", "Янн Мартел", null),
                    BookToPick("The Guns of Avalon", "Roger Zelazny", null),
                    BookToPick("Nemesis", "Agatha Christie", null)
                )
            ),
            still()
        )
    }

    private fun genres(vararg names: String) = names.map { Choosable(TasteKind.Genre, it) }

    @Test
    fun add() = checkPictures("add") {
        AddTasteScreen(
            AddTasteShown(
                true,
                groups = mapOf(
                    Group.ReadMost to genres("Science fiction", "Fantasy", "Humour"),
                    Group.AllGenres to
                        genres("Adventure", "Biography", "Business", "Children's books", "Crime", "Dystopia"),
                    Group.AuthorsReadMost to
                        listOf("Terry Pratchett", "Andy Weir").map { Choosable(TasteKind.Author, it) }
                ),
                chosen = genres("Fantasy", "Dystopia").map { it.plain }.toSet()
            ),
            still()
        )
    }

    @Test
    fun find() = checkPictures("find") {
        AddTasteScreen(
            AddTasteShown(
                true,
                "дет",
                mapOf(
                    Group.Genres to genres("Детектив", "Детская литература"),
                    Group.Authors to listOf(Choosable(TasteKind.Author, "Dette Example")),
                    Group.Themes to listOf(Choosable(TasteKind.Theme, "Detectives in space"))
                ),
                genres("Детектив").map { it.plain }.toSet()
            ),
            still()
        )
    }

    @Test
    fun done() = checkPictures("done") {
        DoneScreen(DoneShown("Kindle", PastOutcome(238, 7, 6, 161), given = DrawnGift), paged(), paged(), still())
    }
}
