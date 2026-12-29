// The tests are named by the codes of the drawings, and there are many.
@file:Suppress("FunctionNaming", "TooManyFunctions")

package org.bookduet.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

// One test for each drawing, named by its code: `./gradlew :bookduet:app:testDebugUnitTest --tests '*.B1'`. A class
// for each letter, so that they run side by side.

/** A */
@RunWith(AndroidJUnit4::class)
class StartDrawingsTest : Checks() {
    @Test fun A1() = drawing("A1")
    @Test fun A2() = drawing("A2")
    @Test fun A3() = drawing("A3")
    @Test fun A4() = drawing("A4")
}

/** B */
@RunWith(AndroidJUnit4::class)
class LibraryDrawingsTest : Checks() {
    @Test fun B1() = drawing("B1")
    @Test fun B2() = drawing("B2")
    @Test fun B3() = drawing("B3")
    @Test fun B4() = drawing("B4")
    @Test fun B5() = drawing("B5")
    @Test fun B6() = drawing("B6")
    @Test fun B7() = drawing("B7")
    @Test fun B8() = drawing("B8")
    @Test fun B9() = drawing("B9")
    @Test fun B10() = drawing("B10")
    @Test fun B11() = drawing("B11")
    @Test fun B12() = drawing("B12")
    @Test fun B13() = drawing("B13")
    @Test fun B14() = drawing("B14")
    @Test fun B15() = drawing("B15")
    @Test fun B16() = drawing("B16")
}

/** C */
@RunWith(AndroidJUnit4::class)
class DiscoverDrawingsTest : Checks() {
    @Test fun C1() = drawing("C1")
    @Test fun C2() = drawing("C2")
    @Test fun C3() = drawing("C3")
    @Test fun C4() = drawing("C4")
    @Test fun C5() = drawing("C5")
    @Test fun C6() = drawing("C6")
    @Test fun C7() = drawing("C7")
    @Test fun C8() = drawing("C8")
    @Test fun C9() = drawing("C9")
    @Test fun C10() = drawing("C10")
    @Test fun C11() = drawing("C11")
    @Test fun C12() = drawing("C12")
    @Test fun C13() = drawing("C13")
    @Test fun C14() = drawing("C14")
}

/** D */
@RunWith(AndroidJUnit4::class)
class BookDrawingsTest : Checks() {
    @Test fun D1() = drawing("D1")
    @Test fun D2() = drawing("D2")
    @Test fun D3() = drawing("D3")
    @Test fun D4() = drawing("D4")
    @Test fun D5() = drawing("D5")
    @Test fun D6() = drawing("D6")
    @Test fun D7() = drawing("D7")
    @Test fun D8() = drawing("D8")
    @Test fun D9() = drawing("D9")
    @Test fun D10() = drawing("D10")
    @Test fun D11() = drawing("D11")
    @Test fun D12() = drawing("D12")
    @Test fun D13() = drawing("D13")
    @Test fun D14() = drawing("D14")
    @Test fun D15() = drawing("D15")
    @Test fun D16() = drawing("D16")
    @Test fun D17() = drawing("D17")
    @Test fun D18() = drawing("D18")
}

/** E */
@RunWith(AndroidJUnit4::class)
class ReadingDrawingsTest : Checks() {
    @Test fun E1() = drawing("E1")
    @Test fun E2() = drawing("E2")
    @Test fun E3() = drawing("E3")
    @Test fun E4() = drawing("E4")
    @Test fun E5() = drawing("E5")
    @Test fun E6() = drawing("E6")
    @Test fun E7() = drawing("E7")
    @Test fun E8() = drawing("E8")
    @Test fun E9() = drawing("E9")
    @Test fun E10() = drawing("E10")
    @Test fun E11() = drawing("E11")
    @Test fun E12() = drawing("E12")
    @Test fun E13() = drawing("E13")
    @Test fun E14() = drawing("E14")
    @Test fun E15() = drawing("E15")
    @Test fun E16() = drawing("E16")
    @Test fun E17() = drawing("E17")
    @Test fun E18() = drawing("E18")
}

/** F */
@RunWith(AndroidJUnit4::class)
class StatsDrawingsTest : Checks() {
    @Test fun F1() = drawing("F1")
    @Test fun F2() = drawing("F2")
    @Test fun F3() = drawing("F3")
    @Test fun F4() = drawing("F4")
    @Test fun F5() = drawing("F5")
    @Test fun F6() = drawing("F6")
    @Test fun F7() = drawing("F7")
    @Test fun F8() = drawing("F8")
    @Test fun F9() = drawing("F9")
    @Test fun F10() = drawing("F10")
    @Test fun F11() = drawing("F11")
    @Test fun F12() = drawing("F12")
    @Test fun F13() = drawing("F13")
}

/** G */
@RunWith(AndroidJUnit4::class)
class TasteDrawingsTest : Checks() {
    @Test fun G1() = drawing("G1")
    @Test fun G2() = drawing("G2")
    @Test fun G3() = drawing("G3")
    @Test fun G4() = drawing("G4")
    @Test fun G5() = drawing("G5")
    @Test fun G6() = drawing("G6")
    @Test fun G7() = drawing("G7")
    @Test fun G8() = drawing("G8")
    @Test fun G9() = drawing("G9")
    @Test fun G10() = drawing("G10")
    @Test fun G11() = drawing("G11")
    @Test fun G12() = drawing("G12")
    @Test fun G13() = drawing("G13")
}

/** H */
@RunWith(AndroidJUnit4::class)
class SettingsDrawingsTest : Checks() {
    @Test fun H1() = drawing("H1")
    @Test fun H2() = drawing("H2")
    @Test fun H3() = drawing("H3")
    @Test fun H4() = drawing("H4")
    @Test fun H5() = drawing("H5")
    @Test fun H6() = drawing("H6")
    @Test fun H7() = drawing("H7")
    @Test fun H8() = drawing("H8")
    @Test fun H9() = drawing("H9")
    @Test fun H10() = drawing("H10")
    @Test fun H11() = drawing("H11")
    @Test fun H12() = drawing("H12")
    @Test fun H13() = drawing("H13")
}

/** I */
@RunWith(AndroidJUnit4::class)
class SourcesDrawingsTest : Checks() {
    @Test fun I1() = drawing("I1")
    @Test fun I2() = drawing("I2")
    @Test fun I3() = drawing("I3")
    @Test fun I4() = drawing("I4")
    @Test fun I5() = drawing("I5")
    @Test fun I6() = drawing("I6")
    @Test fun I7() = drawing("I7")
    @Test fun I8() = drawing("I8")
    @Test fun I9() = drawing("I9")
    @Test fun I10() = drawing("I10")
    @Test fun I11() = drawing("I11")
    @Test fun I12() = drawing("I12")
    @Test fun I13() = drawing("I13")
    @Test fun I14() = drawing("I14")
    @Test fun I15() = drawing("I15")
    @Test fun I16() = drawing("I16")
    @Test fun I17() = drawing("I17")
    @Test fun I18() = drawing("I18")
    @Test fun I19() = drawing("I19")
}

class EveryDrawingTest {
    @Test
    fun `every drawing has a test`() {
        val tested = listOf(
            StartDrawingsTest::class.java,
            LibraryDrawingsTest::class.java,
            DiscoverDrawingsTest::class.java,
            BookDrawingsTest::class.java,
            ReadingDrawingsTest::class.java,
            StatsDrawingsTest::class.java,
            TasteDrawingsTest::class.java,
            SettingsDrawingsTest::class.java,
            SourcesDrawingsTest::class.java
        ).flatMap { it.declaredMethods.toList() }.filter { it.isAnnotationPresent(Test::class.java) }.map { it.name }
        assertThat(tested).containsExactlyElementsIn(Drawing.all.keys)
    }
}
