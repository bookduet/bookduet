package org.bookduet.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.bookduet.ratings.AppIsOpen

/** Counts the app's screens that can be seen. Made while the app starts, so it sees the first of them. */
@ContributesBinding(AppScope::class, binding = binding<AppIsOpen>())
@SingleIn(AppScope::class)
@Inject
class OpenScreens(app: Application) : AppIsOpen, Application.ActivityLifecycleCallbacks {
    private val open = MutableStateFlow(0)
    override val now: Flow<Boolean> = open.map { it > 0 }

    init {
        app.registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityStarted(activity: Activity) = open.update { it + 1 }
    override fun onActivityStopped(activity: Activity) = open.update { it - 1 }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
