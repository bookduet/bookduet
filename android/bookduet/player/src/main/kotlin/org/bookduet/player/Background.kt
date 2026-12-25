package org.bookduet.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder

/** Keeps the service there while a book is open. It goes to the foreground by itself when the book is heard. */
internal class Background(private val context: Context) {
    private var bound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) = Unit

        override fun onServiceDisconnected(name: ComponentName?) = Unit
    }

    fun start() {
        if (!bound) bound =
            context.bindService(Intent(context, PlayerService::class.java), connection, Context.BIND_AUTO_CREATE)
    }

    fun stop() {
        if (bound) context.unbindService(connection)
        bound = false
    }
}
