package org.bookduet.screen.reader.look

/** Everything H3 shows. */
data class PageSettings(
    val look: PageLook,
    val font: PageFont,
    val zones: Zones,
    val volume: VolumeKeys,
    val twoPages: Boolean,
    val bottom: BottomLine,
    val brightness: Double,
    /** How many languages the dictionaries on the phone are of. */
    val languages: Int
)
