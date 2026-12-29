package com.chatify.accessible.notify

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Dedicated microphone foreground service that runs ONLY while a voice call is active.
 * Holds a PARTIAL_WAKE_LOCK and WifiLock so Android does not mute/suspend the microphone
 * or drop the WebRTC connection when the screen turns off.
 */
class ActiveCallService : Service() {
    private val tag = "ActiveCallService"
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        if (action == ACTION_STOP) {
            releaseLocks()
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            stopSelf()
            return START_NOT_STICKY
        }

        val peerName = intent?.getStringExtra(EXTRA_PEER_NAME).orEmpty().ifBlank { "Voice Call" }
        val statusText = intent?.getStringExtra(EXTRA_STATUS_TEXT).orEmpty().ifBlank { "Call active" }
        val notif = NotificationHelper.buildActiveCallNotification(this, peerName, statusText)

        if (action == ACTION_START) {
            val hasMicPerm = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMicPerm) {
                    startForeground(
                        NotificationHelper.ID_ACTIVE_CALL,
                        notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                } else {
                    startForeground(NotificationHelper.ID_ACTIVE_CALL, notif)
                }
            } catch (e: Exception) {
                Log.w(tag, "startForeground(microphone) failed, falling back", e)
                runCatching { startForeground(NotificationHelper.ID_ACTIVE_CALL, notif) }
            }
            acquireLocks()
        } else if (action == ACTION_UPDATE) {
            runCatching {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                nm.notify(NotificationHelper.ID_ACTIVE_CALL, notif)
            }
        }

        return START_STICKY
    }

    private fun acquireLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "AccessibleMessenger::ActiveCallWakeLock"
                ).apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld != true) {
                // Safety timeout: 4 hours max per active call
                wakeLock?.acquire(4L * 60L * 60L * 1000L)
            }
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "AccessibleMessenger::ActiveCallWifiLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld != true) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releaseLocks()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.chatify.accessible.ACTION_ACTIVE_CALL_START"
        const val ACTION_UPDATE = "com.chatify.accessible.ACTION_ACTIVE_CALL_UPDATE"
        const val ACTION_STOP = "com.chatify.accessible.ACTION_ACTIVE_CALL_STOP"
        const val EXTRA_PEER_NAME = "extra_peer_name"
        const val EXTRA_STATUS_TEXT = "extra_status_text"

        fun start(context: Context, peerName: String, statusText: String) {
            runCatching {
                val intent = Intent(context, ActiveCallService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_PEER_NAME, peerName)
                    putExtra(EXTRA_STATUS_TEXT, statusText)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun update(context: Context, peerName: String, statusText: String) {
            runCatching {
                val intent = Intent(context, ActiveCallService::class.java).apply {
                    action = ACTION_UPDATE
                    putExtra(EXTRA_PEER_NAME, peerName)
                    putExtra(EXTRA_STATUS_TEXT, statusText)
                }
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context, ActiveCallService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            }
        }
    }
}
