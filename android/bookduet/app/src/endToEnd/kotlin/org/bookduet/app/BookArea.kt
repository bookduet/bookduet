package org.bookduet.app

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.DraculaToHear
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.DrawnNarrators
import org.bookduet.app.world.DrawnVoices
import org.bookduet.app.world.EnglishVoices
import org.bookduet.app.world.GuardFetched
import org.bookduet.app.world.GuardInShops
import org.bookduet.app.world.HomeServer
import org.bookduet.app.world.HyperionToRead
import org.bookduet.app.world.NoVoicesYet
import org.bookduet.app.world.OtherReaders
import org.bookduet.app.world.PiHeard
import org.bookduet.app.world.ReadLately
import org.bookduet.app.world.UnratedAcademy
import org.bookduet.app.world.textOnPhone
import org.bookduet.app.world.work
import org.bookduet.nav.To
import org.bookduet.store.isAudio

object BookArea : Area('D') {

    init {
        walkFrom("B2", "D1", ReadLately) { tap("B2", "Белая гвардия") }
        walkFrom("B2", "D5", ReadLately, PiHeard) {
            tap("B2", "Жизнь Пи")
            expect("D1")
            tap("D1", "[more menu]")
            expect("D6")
            tap("D6", "Mark as finished")
        }
        from("D1", "D6", "[more menu]", parts = listOf(GuardFetched))
        from("D1", "D7", "About this book")
        from("D1", "D11", "Book", parts = listOf(GuardInShops))

        elsewhere()
        unrated()
        audiobooks()

        tapping("D6", "Not my taste", "keep it out of suggestions") { reading("Белая гвардия")?.notMyTaste == true }
        tapping("D6", "Remove from this phone", "take the server's file from the phone") {
            runBlocking { world.database.books().copies(world.work("Белая гвардия")) }
                .none { it.source == HomeServer.Id && it.saved != null }
        }
        listOf("Length", "First published", "Language").forEach { label ->
            tapping("D7", label, "copy it") { soon { exists("Copied") } }
        }

        at("D4", DrawnLibrary, DrawnVoices, DrawnNarrators) {
            open(To.Narrators(runBlocking { world.work("Белая гвардия") }))
            // The shops answer last, and what they have moves the rest down.
            val _ = sees("D4", "Buy")
        }

        at("D8", DrawnLibrary, DrawnVoices, textOnPhone("Белая гвардия")) {
            open(To.AiVoice(runBlocking { world.work("Белая гвардия") }))
            // The first chapter is made at once, the second one takes its time.
            tap("D8", "Save")
            sees("D8", "On this phone, 31 min")
            tap("D8", "Save")
            sees("D8", "Being made, 40%")
        }
        listOf("Глава 1", "Глава 2", "Глава 3").forEach { chapter ->
            tapping("D8", chapter, "read it aloud") { sees("D8", "Playing") }
        }
        tapping("D8", "Stop", "end the making") { !exists("Being made, 40%") }
        tapping("D8", "Save", "ask for the chapter") { sees("D8", "Waiting for its turn") }
        tapping("D8", "Remove from this phone", "take the sound from it") {
            !sees("D8", "Remove from this phone")
        }
        from("D8", "D18", "Make the whole book")
        over("D18", under = "D8")
        tapping("D18", "Make it", "have the server begin") { "D18" !in shown() && sees("D8", "Stop making the book") }
    }

    private fun audiobooks() {
        walkFrom("B2", "D14", OtherReaders, EnglishVoices, HyperionToRead) { tap("B2", "Hyperion") }
        // The shops answer last, and what they have moves the rest down.
        walkFrom("D14", "D15") {
            tap("D14", "Listen")
            val _ = sees("D15", "2 more shops")
        }
        at("D16", DrawnLibrary, EnglishVoices, DraculaToHear) {
            open(To.Narrators(runBlocking { world.work("Dracula") }))
            // The readings come between the voices and the shops, whichever answers first.
            see("D16", "4 shops", "LibriVox, another")
        }
        at("D17", DrawnLibrary, NoVoicesYet, HyperionToRead) {
            open(To.Narrators(runBlocking { world.work("Hyperion") }))
            val _ = sees("D17", "2 more shops")
        }
        listOf("D15", "D17").forEach { code ->
            tapping(code, "2 more shops", "show them") { sees(code, "Kobo") && !exists("2 more shops") }
        }
        tapping("D16", "4 shops", "show them") { sees("D16", "Audible") && sees("D16", "£9.99") }
        // The reading is the reader's own from then on, and read by it is what "Listen now" does.
        listOf("LibriVox" to "15 h 28 min", "Get" to "15 h 28 min", "LibriVox, another" to "17 h 5 min")
            .forEach { (label, length) ->
                tapping("D16", label, "get it, and choose it") {
                    val isChosen = isOnSoon("D4", length, true) == true
                    val copies = runBlocking { world.database.books().copies(world.work("Dracula")) }
                    isChosen && copies.count { it.isAudio } == 1
                }
            }
    }

    private fun unrated() {
        walkFrom("B2", "D12", OtherReaders, UnratedAcademy) { tap("B2", "The Academy") }
        from("D12", "D13", "No ratings yet")
        tapping("D13", "Ask again", "have the server ask those that had no rating") {
            soon { world.serverTold.any { (about, said) -> about == "sites" && """"again":true""" in said } }
        }
    }

    private fun elsewhere() {
        from("C2", "D2", "Get")
        differs(
            "D2",
            "Roger Zelazny, Amber 5",
            "Roger Zelazny, Chronicles of Amber 5",
            "the whole name of the series, as everywhere else in the app"
        )
        tapping("D2", "Add to my list", "put it there") {
            runBlocking { world.database.lists().run { othersOn(wanted()!!).first() } }.any { it.key == "w7" }
        }

        walkFrom("D1", "D3", OtherReaders) { tap("D1", "48K") }
        differs(
            "D3",
            "48,000 ratings from 4 sourcesA typical book gets 4.0",
            "48,100 ratings from 4 sources\nA typical book gets 4.0",
            "the four add up to 48,100, and the list of texts has lost the new line that is in the drawing"
        )

        from("C7", "D9", "Alice in Wonderland")
        differs(
            "D9",
            "Alice's Adventures in Wonderland",
            "Alice in Wonderland",
            "the cover beside it has the short title, and one book has one title"
        )
        tapping("D9", "Project Gutenberg", "take it from there") { isOn("D9", "Project Gutenberg") == true }

        from("D2", "D10", "Kobo")
        tapping("D10", "Not yet", "go back to the book") { "D2" in shown() }
        tapping("D10", "I read it in their app", "count it as read") {
            runBlocking { world.database.pastBooks().pastSignals() }
                .any { it.title == "The Courts of Chaos" && it.finished }
        }
    }
}
