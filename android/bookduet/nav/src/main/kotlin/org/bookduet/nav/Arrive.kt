package org.bookduet.nav

import android.content.Context
import android.content.Intent
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private const val PlaceName = "org.bookduet.place"

/** Starts the app at [place], for what lies outside its screens, such as a notification. */
fun Context.arrivingAt(place: To): Intent =
    checkNotNull(packageManager.getLaunchIntentForPackage(packageName)).setPackage(packageName)
        .putExtra(PlaceName, Json.encodeToString(To.serializer(), place))

/** Where [arrivingAt] leads. Null for an ordinary start, or for a place this version doesn't have. */
fun Intent.place(): To? = getStringExtra(PlaceName)?.let {
    try {
        Json.decodeFromString(To.serializer(), it)
    } catch (_: SerializationException) {
        null
    }
}
