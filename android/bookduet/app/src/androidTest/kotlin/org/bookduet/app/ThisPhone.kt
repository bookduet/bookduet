package org.bookduet.app

import org.bookduet.testing.TestFolders
import org.junit.AssumptionViolatedException

/** Only Android's own folder picker can give an app a folder on a real phone. */
fun foldersOf(@Suppress("UNUSED_PARAMETER") world: World): TestFolders =
    throw AssumptionViolatedException("Needs the reader to pick a folder")
