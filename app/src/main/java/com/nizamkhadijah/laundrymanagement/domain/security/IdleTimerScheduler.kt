package com.nizamkhadijah.laundrymanagement.domain.security

import android.os.Handler
import android.os.Looper

interface IdleTimerScheduler {
    fun schedule(delayMillis: Long, action: () -> Unit)
    fun cancel()
}

class MainLooperIdleTimerScheduler : IdleTimerScheduler {
    private val handler = Handler(Looper.getMainLooper())
    private var pendingRunnable: Runnable? = null

    override fun schedule(delayMillis: Long, action: () -> Unit) {
        cancel()
        val runnable = Runnable {
            pendingRunnable = null
            action()
        }
        pendingRunnable = runnable
        handler.postDelayed(runnable, delayMillis.coerceAtLeast(50L))
    }

    override fun cancel() {
        pendingRunnable?.let { handler.removeCallbacks(it) }
        pendingRunnable = null
    }
}
