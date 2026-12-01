package com.lanline.app.service

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pure state machine tracking started activities while avoiding false background dips
 * during configuration changes (e.g. screen rotation).
 */
class ForegroundStateCounter {
    private var startedCount = 0
    private var pendingConfigRecreations = 0
    private val _isInForeground = MutableStateFlow(false)

    val isInForeground: StateFlow<Boolean> = _isInForeground.asStateFlow()

    fun onActivityStarted() {
        if (pendingConfigRecreations > 0) {
            pendingConfigRecreations--
        } else {
            startedCount++
        }
        _isInForeground.value = startedCount > 0
    }

    fun onActivityStopped(isChangingConfigurations: Boolean) {
        if (isChangingConfigurations) {
            pendingConfigRecreations++
        } else {
            startedCount = (startedCount - 1).coerceAtLeast(0)
        }
        _isInForeground.value = startedCount > 0
    }
}

/**
 * Tracks whether any LANline Activity is currently visible to the user so completion
 * notifications only fire when the user switched away or locked the screen.
 */
class AppForegroundTracker : Application.ActivityLifecycleCallbacks {

    private val counter = ForegroundStateCounter()

    val isInForeground: StateFlow<Boolean>
        get() = counter.isInForeground

    override fun onActivityStarted(activity: Activity) {
        counter.onActivityStarted()
    }

    override fun onActivityStopped(activity: Activity) {
        counter.onActivityStopped(activity.isChangingConfigurations)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
