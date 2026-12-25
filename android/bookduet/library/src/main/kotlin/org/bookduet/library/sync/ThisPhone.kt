package org.bookduet.library.sync

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import java.util.UUID

/** What this phone is called among the reader's devices. */
interface ThisPhone {
    /** The same on every server and after every update, and of no other phone. */
    val id: String
    val name: String
}

@ContributesBinding(AppScope::class)
@Inject
class AndroidPhone(private val context: Context) : ThisPhone {
    /**
     * Android gives each app a number of its own for the phone. It isn't among the settings, where a copy would bring
     * it to another phone. It only ever goes to the reader's own servers.
     */
    @get:SuppressLint("HardwareIds")
    override val id: String by lazy {
        val number = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        UUID.nameUUIDFromBytes("bookduet $number".toByteArray()).toString()
    }

    /** As the reader named the phone, or else its make. */
    override val name: String
        get() = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL
}
