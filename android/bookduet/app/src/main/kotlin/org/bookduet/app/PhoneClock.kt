package org.bookduet.app

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** The phone's clock. Unlike `Clock.systemDefaultZone()` it follows the reader to another time zone. */
internal object PhoneClock : Clock() {
    override fun instant(): Instant = Instant.now()

    override fun getZone(): ZoneId = ZoneId.systemDefault()

    override fun withZone(zone: ZoneId): Clock = system(zone)
}
