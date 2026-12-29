package com.chatify.accessible.notify

import android.Manifest
import android.app.NotificationManager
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
        val peerName = intent?.getStringExtra(EXTRA_PEER_NAME).orEmpty().ifBlank { "Voice Call" }
        val statusText = intent?.getStringExtra(EXTRA_STATUS_TEXT).orEmpty().ifBlank { "Call active" }
        val notif = NotificationHelper.buildActiveCallNotification(this, peerName, statusText)

        val hasMicPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val startedForeground = try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                    if (!hasMicPerm) {
                        Log.w(tag, "RECORD_AUDIO not granted; cannot start microphone FGS")
                        false
                    } else {
                        startForeground(
                            NotificationHelper.ID_ACTIVE_CALL,
                            notif,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                        )
                        true
                    }
                }
                else -> {
                    startForeground(NotificationHelper.ID_ACTIVE_CALL, notif)
                    true
                }
            }
        } catch (e: Exception) {
            Log.e(tag, "startForeground failed for ActiveCallService", e)
            false
        }

        if (!startedForeground) {
            isRunning = false
            releaseLocks()
            stopSelf()
            return START_NOT_STICKY
        }

        isRunning = true
        acquireLocks()
        return START_NOT_STICKY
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
        isRunning = false
        releaseLocks()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PEER_NAME = "extra_peer_name"
        const val EXTRA_STATUS_TEXT = "extra_status_text"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context, peerName: String, statusText: String) {
            val hasMicPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMicPerm) return
            if (isRunning) {
                update(context, peerName, statusText)
                return
            }
            runCatching {
                val intent = Intent(context, ActiveCallService::class.java).apply {
                    putExtra(EXTRA_PEER_NAME, peerName)
                    putExtra(EXTRA_STATUS_TEXT, statusText)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun update(context: Context, peerName: String, statusText: String) {
            if (!isRunning) return
            runCatching {
                val notif = NotificationHelper.buildActiveCallNotification(context, peerName, statusText)
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NotificationHelper.ID_ACTIVE_CALL, notif)
            }
        }

        fun stop(context: Context) {
            if (!isRunning) return
            isRunning = false
            runCatching {
                context.stopService(Intent(context, ActiveCallService::class.java))
            }
        }
    }
}
