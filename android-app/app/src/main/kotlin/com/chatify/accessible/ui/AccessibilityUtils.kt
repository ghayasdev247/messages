package com.chatify.accessible.ui

import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.widget.Toast

object AccessibilityUtils {
    fun announce(context: Context, message: String, showToast: Boolean = true) {
        if (showToast) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
        runCatching {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            if (am?.isEnabled == true) {
                @Suppress("DEPRECATION")
                val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_ANNOUNCEMENT).apply {
                    className = context.javaClass.name
                    packageName = context.packageName
                    text.add(message)
                }
                am.sendAccessibilityEvent(event)
            }
        }
    }

    fun formatDuration(seconds: Int): String {
        val m = seconds / 60
        val s = seconds % 60
        return "%02d:%02d".format(m, s)
    }

    fun formatMs(ms: Int): String {
        return formatDuration((ms / 1000).coerceAtLeast(0))
    }
}
