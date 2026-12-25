package org.bookduet.app

import org.bookduet.testing.TestFolders
import org.robolectric.Robolectric

private var made: Pair<World, TestFolders>? = null

/** Gives the app folders as Android does. A new world gets new ones. */
fun foldersOf(world: World): TestFolders = made?.takeIf { it.first === world }?.second
    ?: Robolectric.buildContentProvider(TestFolders::class.java).create(TestFolders.Info).get()
        .also { made = world to it }
