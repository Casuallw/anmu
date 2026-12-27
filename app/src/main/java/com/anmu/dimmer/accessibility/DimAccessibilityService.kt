package com.anmu.dimmer.accessibility

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.anmu.dimmer.service.DimService

/**
 * Hosts the trusted overlay window (TYPE_ACCESSIBILITY_OVERLAY). It does not inspect screen
 * content, react to accessibility events, or request gesture capabilities.
 */
class DimAccessibilityService : AccessibilityService() {

    companion object {
        // Bound to this service's lifetime; cleared in onUnbind()/onDestroy().
        @SuppressLint("StaticFieldLeak")
        @Volatile
        var activeInstance: DimAccessibilityService? = null
            private set

        fun isConnected(): Boolean = activeInstance != null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        DimService.onAccessibilityHostChanged()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally empty: the service only hosts an overlay window.
    }

    override fun onInterrupt() {
        // Intentionally empty.
    }

    override fun onUnbind(intent: Intent?): Boolean {
        notifyHostGone()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        notifyHostGone()
        super.onDestroy()
    }

    private fun notifyHostGone() {
        if (activeInstance === this) {
            activeInstance = null
        }
        DimService.onAccessibilityHostChanged()
    }
}
