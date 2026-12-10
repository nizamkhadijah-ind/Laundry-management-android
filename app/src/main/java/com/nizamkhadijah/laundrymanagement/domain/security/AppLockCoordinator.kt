package com.nizamkhadijah.laundrymanagement.domain.security

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class AutoLockTriggerReason {
    IDLE_TIMEOUT,
    BACKGROUND_TIMEOUT
}

/**
 * Coordinates foreground idle tracking and background-duration auto-lock without relying
 * on timer threads surviving in the background. Uses monotonic clock by default so system
 * wall-clock adjustments cannot trivially bypass timeout thresholds.
 */
class AppLockCoordinator(
    private val monotonicClockMillis: () -> Long = { SystemClock.elapsedRealtime() }
) {
    private val lock = Any()
    private var lastForegroundActivityMillis: Long? = null
    private var movedToBackgroundAtMillis: Long? = null
    private var isInForeground: Boolean = true
    private var activeSettings: AutoLockSettings = AutoLockSettings()

    private val _lockTriggers = MutableSharedFlow<AutoLockTriggerReason>(extraBufferCapacity = 8)
    val lockTriggers: SharedFlow<AutoLockTriggerReason> = _lockTriggers.asSharedFlow()

    fun updateSettings(settings: AutoLockSettings) {
        synchronized(lock) {
            activeSettings = settings
        }
    }

    fun onSessionActivated() {
        synchronized(lock) {
            val now = monotonicClockMillis()
            lastForegroundActivityMillis = now
            movedToBackgroundAtMillis = null
            isInForeground = true
        }
    }

    fun onSessionCleared() {
        synchronized(lock) {
            lastForegroundActivityMillis = null
            movedToBackgroundAtMillis = null
        }
    }

    fun onUserActivity() {
        synchronized(lock) {
            if (isInForeground) {
                lastForegroundActivityMillis = monotonicClockMillis()
            }
        }
    }

    fun onAppMovedToBackground() {
        synchronized(lock) {
            isInForeground = false
            movedToBackgroundAtMillis = monotonicClockMillis()
        }
    }

    fun onAppReturnedToForeground(): AutoLockTriggerReason? {
        val trigger: AutoLockTriggerReason?
        synchronized(lock) {
            isInForeground = true
            val now = monotonicClockMillis()
            val bgStart = movedToBackgroundAtMillis
            movedToBackgroundAtMillis = null
            val thresholdMillis = activeSettings.backgroundTimeout.durationMillis

            trigger = if (bgStart != null && thresholdMillis != null && (now - bgStart) >= thresholdMillis) {
                AutoLockTriggerReason.BACKGROUND_TIMEOUT
            } else {
                // Returning from background within threshold (or NEVER) counts as active foreground entry;
                // reset foreground idle baseline so the two auto-lock policies remain strictly independent.
                lastForegroundActivityMillis = now
                null
            }
        }
        if (trigger != null) {
            _lockTriggers.tryEmit(trigger)
        }
        return trigger
    }

    fun evaluateIdleTimeout(): AutoLockTriggerReason? {
        val trigger: AutoLockTriggerReason?
        synchronized(lock) {
            if (!isInForeground) {
                return null
            }
            val lastActivity = lastForegroundActivityMillis ?: return null
            val thresholdMillis = activeSettings.idleTimeout.durationMillis ?: return null
            val now = monotonicClockMillis()
            trigger = if ((now - lastActivity) >= thresholdMillis) {
                AutoLockTriggerReason.IDLE_TIMEOUT
            } else {
                null
            }
        }
        if (trigger != null) {
            _lockTriggers.tryEmit(trigger)
        }
        return trigger
    }

    fun remainingIdleMillis(): Long? {
        synchronized(lock) {
            if (!isInForeground) return null
            val lastActivity = lastForegroundActivityMillis ?: return null
            val thresholdMillis = activeSettings.idleTimeout.durationMillis ?: return null
            val elapsed = (monotonicClockMillis() - lastActivity).coerceAtLeast(0L)
            return (thresholdMillis - elapsed).coerceAtLeast(0L)
        }
    }

    fun registerWithApplication(application: Application) {
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                private var startedActivityCount = 0
                private var isChangingConfigurations = false

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

                override fun onActivityStarted(activity: Activity) {
                    val wasInBackground = startedActivityCount == 0 && !isChangingConfigurations
                    isChangingConfigurations = false
                    startedActivityCount++
                    if (wasInBackground) {
                        onAppReturnedToForeground()
                    }
                }

                override fun onActivityResumed(activity: Activity) = Unit

                override fun onActivityPaused(activity: Activity) = Unit

                override fun onActivityStopped(activity: Activity) {
                    startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
                    isChangingConfigurations = activity.isChangingConfigurations
                    if (!isChangingConfigurations && startedActivityCount == 0) {
                        onAppMovedToBackground()
                    }
                }

                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

                override fun onActivityDestroyed(activity: Activity) = Unit
            }
        )
    }
}
