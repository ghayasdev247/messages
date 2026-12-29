package com.chatify.accessible.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.chatify.accessible.data.AppConfig
import com.chatify.accessible.data.CallSignal
import com.chatify.accessible.data.FirebaseKeys
import com.chatify.accessible.data.FirebaseRtdbClient
import com.chatify.accessible.data.PreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MessengerNotificationService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val firebase = FirebaseRtdbClient()
    private lateinit var prefs: PreferencesStore

    private var callWatchJob: Job? = null
    private var messageWatchJob: Job? = null
    private var updateWatchJob: Job? = null
    private val lastSeenPrivateTs = mutableMapOf<String, Long>()
    private var lastSeenPublicTs = 0L
    private var lastRingingRoomId = ""

    override fun onCreate() {
        super.onCreate()
        prefs = PreferencesStore(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DECLINE_CALL) {
            val caller = intent.getStringExtra(NotificationHelper.EXTRA_CALL_CALLER) ?: ""
            val roomId = intent.getStringExtra(NotificationHelper.EXTRA_CALL_ROOM) ?: ""
            CallRingtonePlayer.stop()
            NotificationHelper.cancelIncomingCallNotification(this)
            val me = prefs.savedUsername
            if (me.isNotBlank() && caller.isNotBlank()) {
                serviceScope.launch {
                    firebase.clearCallSignal(me)
                    firebase.putCallSignal(
                        caller,
                        CallSignal(
                            type = "declined",
                            caller = me,
                            recipient = caller,
                            roomId = roomId,
                            timestamp = System.currentTimeMillis() / 1000L
                        )
                    )
                }
            }
            return START_STICKY
        }

        if (intent?.action == ACTION_STOP_SERVICE) {
            CallRingtonePlayer.stop()
            NotificationHelper.cancelIncomingCallNotification(this)
            stopSelf()
            return START_NOT_STICKY
        }

        val notif = NotificationHelper.buildServiceNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NotificationHelper.ID_SERVICE,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NotificationHelper.ID_SERVICE, notif)
        }

        val username = intent?.getStringExtra(EXTRA_USERNAME)?.takeIf { it.isNotBlank() }
            ?: prefs.savedUsername
        if (username.isNotBlank()) {
            startWatchers(username)
        }
        startUpdateWatcher()
        return START_STICKY
    }

    private fun startWatchers(username: String) {
        if (callWatchJob?.isActive == true && messageWatchJob?.isActive == true) return
        callWatchJob?.cancel()
        messageWatchJob?.cancel()
        updateWatchJob?.cancel()

        val myKey = FirebaseKeys.cleanKey(username)

        // 1. Real-time SSE listener for incoming calls
        callWatchJob = serviceScope.launch {
            firebase.observeChanges("data/call_signals/$myKey").collect {
                val signal = firebase.getCallSignal(username)
                val nowSec = System.currentTimeMillis() / 1000L
                if (signal == null || (signal.timestamp > 0 && nowSec - signal.timestamp > 60L)) {
                    CallRingtonePlayer.stop()
                    NotificationHelper.cancelIncomingCallNotification(applicationContext)
                    lastRingingRoomId = ""
                    return@collect
                }
                when (signal.type.lowercase()) {
                    "incoming" -> {
                        if (signal.roomId != lastRingingRoomId) {
                            lastRingingRoomId = signal.roomId
                            NotificationHelper.showIncomingCallNotification(
                                context = applicationContext,
                                caller = signal.caller,
                                roomId = signal.roomId
                            )
                            CallRingtonePlayer.startRinging(
                                context = applicationContext,
                                playSound = prefs.notifySoundEnabled,
                                vibrate = prefs.notifyVibrateEnabled
                            )
                        }
                    }
                    "ended", "declined", "accepted" -> {
                        CallRingtonePlayer.stop()
                        NotificationHelper.cancelIncomingCallNotification(applicationContext)
                        lastRingingRoomId = ""
                    }
                }
            }
        }

        // 2. Single lightweight SSE listener on data/inbox/{myKey} (~0 KB idle, NO full-chat polling!)
        messageWatchJob = serviceScope.launch {
            seedBaselines(username)
            launch {
                firebase.observeChanges("data/inbox/$myKey").collect {
                    if (isAppInForeground) return@collect
                    val entries = firebase.fetchInbox(username)
                    for (entry in entries) {
                        val key = FirebaseKeys.cleanKey(entry.peer)
                        val prevTs = lastSeenPrivateTs[key] ?: 0L
                        if (entry.timestamp > prevTs && !entry.sender.equals(username, ignoreCase = true)) {
                            lastSeenPrivateTs[key] = entry.timestamp
                            val preview = if (entry.isVoice) "Voice note (${entry.duration}s)" else entry.preview
                            NotificationHelper.showMessageNotification(
                                context = applicationContext,
                                sender = entry.sender.ifBlank { entry.peer },
                                bodyText = preview,
                                isPublic = false,
                                playSound = prefs.notifySoundEnabled,
                                vibrate = prefs.notifyVibrateEnabled
                            )
                        } else if (entry.timestamp > prevTs) {
                            lastSeenPrivateTs[key] = entry.timestamp
                        }
                    }
                }
            }

            // Optional Public Lobby alerts using limitToLast=1 (tiny single-message fetch)
            while (isActive) {
                delay(30_000L)
                if (isAppInForeground || !prefs.notifyPublicLobbyEnabled) continue
                val last = firebase.fetchLatestPublicMessage() ?: continue
                if (last.timestamp > lastSeenPublicTs && !last.sender.equals(username, ignoreCase = true)) {
                    lastSeenPublicTs = last.timestamp
                    val preview = if (last.isVoice) "Voice note (${last.duration}s)" else last.text
                    NotificationHelper.showMessageNotification(
                        context = applicationContext,
                        sender = last.sender.ifBlank { "User" },
                        bodyText = preview,
                        isPublic = true,
                        playSound = prefs.notifySoundEnabled,
                        vibrate = prefs.notifyVibrateEnabled
                    )
                } else if (last.timestamp > lastSeenPublicTs) {
                    lastSeenPublicTs = last.timestamp
                }
            }
        }
    }

    private suspend fun seedBaselines(username: String) {
        val inbox = firebase.fetchInbox(username)
        val nowSec = System.currentTimeMillis() / 1000L
        for (entry in inbox) {
            lastSeenPrivateTs[FirebaseKeys.cleanKey(entry.peer)] = entry.timestamp
        }
        if (prefs.notifyPublicLobbyEnabled) {
            lastSeenPublicTs = firebase.fetchLatestPublicMessage()?.timestamp ?: nowSec
        } else {
            lastSeenPublicTs = nowSec
        }
    }

    private fun startUpdateWatcher() {
        updateWatchJob?.cancel()
        updateWatchJob = serviceScope.launch {
            firebase.observeChanges("data/android_version").collect {
                val manifest = firebase.fetchAndroidVersionManifest() ?: return@collect
                if (manifest.versionCode > AppConfig.APP_VERSION_CODE &&
                    manifest.versionCode > prefs.lastNotifiedUpdateCode
                ) {
                    prefs.lastNotifiedUpdateCode = manifest.versionCode
                    NotificationHelper.showUpdateNotification(
                        context = applicationContext,
                        version = manifest.version.ifBlank { manifest.versionCode.toString() },
                        changelog = manifest.changelog,
                        playSound = prefs.notifySoundEnabled,
                        vibrate = prefs.notifyVibrateEnabled
                    )
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val user = prefs.savedUsername
        if (user.isNotBlank() && (prefs.isSessionActive || prefs.rememberMe)) {
            runCatching {
                val restartIntent = Intent(applicationContext, MessengerNotificationService::class.java).apply {
                    putExtra(EXTRA_USERNAME, user)
                }
                val pi = PendingIntent.getService(
                    applicationContext,
                    9001,
                    restartIntent,
                    PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
                )
                val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
                am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 1500L, pi)
            }
        }
    }

    override fun onDestroy() {
        CallRingtonePlayer.stop()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_USERNAME = "extra_username"
        const val ACTION_DECLINE_CALL = "com.chatify.accessible.ACTION_DECLINE_CALL"
        const val ACTION_STOP_SERVICE = "com.chatify.accessible.ACTION_STOP_SERVICE"

        @Volatile
        var isAppInForeground: Boolean = false

        fun start(context: Context, username: String) {
            runCatching {
                val intent = Intent(context, MessengerNotificationService::class.java).apply {
                    putExtra(EXTRA_USERNAME, username)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context, MessengerNotificationService::class.java).apply {
                    action = ACTION_STOP_SERVICE
                }
                context.startService(intent)
            }
        }
    }
}
