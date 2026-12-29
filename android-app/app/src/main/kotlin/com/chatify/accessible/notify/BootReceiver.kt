package com.chatify.accessible.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.chatify.accessible.data.PreferencesStore

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == "android.intent.action.QUICKBOOT_POWERON") {
            val prefs = PreferencesStore(context.applicationContext)
            if (prefs.savedUsername.isNotBlank() && (prefs.isSessionActive || prefs.rememberMe)) {
                MessengerNotificationService.start(context.applicationContext, prefs.savedUsername)
            }
        }
    }
}
