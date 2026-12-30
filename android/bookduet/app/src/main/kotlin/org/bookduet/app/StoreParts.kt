package org.bookduet.app

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import org.bookduet.store.Answers
import org.bookduet.store.Books
import org.bookduet.store.Connections
import org.bookduet.store.Copying
import org.bookduet.store.DuetDatabase
import org.bookduet.store.Exchanges
import org.bookduet.store.FolderFiles
import org.bookduet.store.Imports
import org.bookduet.store.Lists
import org.bookduet.store.Marks
import org.bookduet.store.NewsRows
import org.bookduet.store.Nexts
import org.bookduet.store.Others
import org.bookduet.store.PastBooks
import org.bookduet.store.Places
import org.bookduet.store.Readings
import org.bookduet.store.Savings
import org.bookduet.store.SettingRows
import org.bookduet.store.SharedRows
import org.bookduet.store.Sittings
import org.bookduet.store.Stats
import org.bookduet.store.Tastes

/** Each question to the database can be asked for by itself. */
@ContributesTo(AppScope::class)
@Suppress("TooManyFunctions") // One for each table.
interface StoreParts {
    @Provides fun books(database: DuetDatabase): Books = database.books()

    @Provides fun readings(database: DuetDatabase): Readings = database.readings()

    @Provides fun places(database: DuetDatabase): Places = database.places()

    @Provides fun marks(database: DuetDatabase): Marks = database.marks()

    @Provides fun sittings(database: DuetDatabase): Sittings = database.sittings()

    @Provides fun others(database: DuetDatabase): Others = database.others()

    @Provides fun lists(database: DuetDatabase): Lists = database.lists()

    @Provides fun tastes(database: DuetDatabase): Tastes = database.tastes()

    @Provides fun imports(database: DuetDatabase): Imports = database.imports()

    @Provides fun pastBooks(database: DuetDatabase): PastBooks = database.pastBooks()

    @Provides fun copying(database: DuetDatabase): Copying = database.copying()

    @Provides fun connections(database: DuetDatabase): Connections = database.connections()

    @Provides fun savings(database: DuetDatabase): Savings = database.savings()

    @Provides fun answers(database: DuetDatabase): Answers = database.answers()

    @Provides fun nexts(database: DuetDatabase): Nexts = database.nexts()
    @Provides fun folderFiles(database: DuetDatabase): FolderFiles = database.folderFiles()

    @Provides fun settingRows(database: DuetDatabase): SettingRows = database.settings()

    @Provides fun stats(database: DuetDatabase): Stats = database.stats()
    @Provides fun news(database: DuetDatabase): NewsRows = database.news()

    @Provides fun exchanges(database: DuetDatabase): Exchanges = database.exchanges()

    @Provides fun shared(database: DuetDatabase): SharedRows = database.shared()
}
