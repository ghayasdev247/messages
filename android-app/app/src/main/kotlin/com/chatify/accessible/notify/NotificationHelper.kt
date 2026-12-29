package com.chatify.accessible.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.chatify.accessible.MainActivity
import com.chatify.accessible.R

object NotificationHelper {
    const val CHANNEL_MESSAGES = "am_messages_v1"
    const val CHANNEL_CALLS = "am_calls_v1"
    const val CHANNEL_SERVICE = "am_service_v1"
    const val CHANNEL_ACTIVE_CALL = "am_active_call_v1"

    const val ID_SERVICE = 1001
    const val ID_INCOMING_CALL = 2001
    const val ID_ACTIVE_CALL = 2002
    const val ID_APP_UPDATE = 3001

    const val EXTRA_OPEN_PEER = "extra_open_peer"
    const val EXTRA_OPEN_PUBLIC = "extra_open_public"
    const val EXTRA_OPEN_UPDATE = "extra_open_update"
    const val EXTRA_CALL_ACTION = "extra_call_action"
    const val EXTRA_CALL_CALLER = "extra_call_caller"
    const val EXTRA_CALL_ROOM = "extra_call_room"

    const val ACTION_ACCEPT = "accept"
    const val ACTION_DECLINE = "decline"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val msgSoundUri = Uri.parse("android.resource://${context.packageName}/${R.raw.msg_notify}")
        val msgAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val msgChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            "Messages",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifications for new private and public messages"
            setSound(msgSoundUri, msgAttrs)
            enableVibration(true)
        }

        val callChannel = NotificationChannel(
            CHANNEL_CALLS,
            "Incoming Voice Calls",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Full-screen notifications for incoming WebRTC voice calls"
            // Looping ringtone is controlled by CallRingtonePlayer so it stops immediately on accept/decline
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val serviceChannel = NotificationChannel(
            CHANNEL_SERVICE,
            "Background Connection",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps real-time messages and calls active in the background"
            setSound(null, null)
            enableVibration(false)
        }

        val activeCallChannel = NotificationChannel(
            CHANNEL_ACTIVE_CALL,
            "Ongoing Voice Call",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps your microphone and voice call active when the screen is off"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        nm.createNotificationChannel(msgChannel)
        nm.createNotificationChannel(callChannel)
        nm.createNotificationChannel(serviceChannel)
        nm.createNotificationChannel(activeCallChannel)
    }

    fun buildServiceNotification(context: Context): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_SERVICE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Accessible Messenger")
            .setContentText("Connected for real-time messages and calls")
            .setOngoing(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun showMessageNotification(
        context: Context,
        sender: String,
        bodyText: String,
        isPublic: Boolean,
        playSound: Boolean,
        vibrate: Boolean
    ) {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (isPublic) {
                putExtra(EXTRA_OPEN_PUBLIC, true)
            } else {
                putExtra(EXTRA_OPEN_PEER, sender)
            }
        }
        val notifId = (if (isPublic) "public" else sender.lowercase()).hashCode()
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val msgSoundUri = Uri.parse("android.resource://${context.packageName}/${R.raw.msg_notify}")
        val builder = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(if (isPublic) "Public Lobby • $sender" else sender)
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)

        if (!playSound) {
            builder.setSilent(true)
        } else {
            builder.setSound(msgSoundUri)
        }
        if (vibrate && playSound) {
            builder.setVibrate(longArrayOf(0L, 180L, 100L, 180L))
        }

        nm.notify(notifId, builder.build())
    }

    fun showIncomingCallNotification(
        context: Context,
        caller: String,
        roomId: String
    ) {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val fullScreenIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_CALLER, caller)
            putExtra(EXTRA_CALL_ROOM, roomId)
        }
        val fullScreenPi = PendingIntent.getActivity(
            context,
            2100,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val acceptIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_CALL_ACTION, ACTION_ACCEPT)
            putExtra(EXTRA_CALL_CALLER, caller)
            putExtra(EXTRA_CALL_ROOM, roomId)
        }
        val acceptPi = PendingIntent.getActivity(
            context,
            2101,
            acceptIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(context, MessengerNotificationService::class.java).apply {
            action = MessengerNotificationService.ACTION_DECLINE_CALL
            putExtra(EXTRA_CALL_CALLER, caller)
            putExtra(EXTRA_CALL_ROOM, roomId)
        }
        val declinePi = PendingIntent.getService(
            context,
            2102,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Incoming Voice Call")
            .setContentText("$caller is calling you...")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPi, true)
            .setContentIntent(fullScreenPi)
            .addAction(android.R.drawable.ic_menu_call, "Accept", acceptPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Decline", declinePi)
            .build()

        nm.notify(ID_INCOMING_CALL, notif)
    }

    fun buildActiveCallNotification(
        context: Context,
        peerName: String,
        statusText: String
    ): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            ID_ACTIVE_CALL,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_ACTIVE_CALL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Voice Call: $peerName")
            .setContentText(statusText)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setUsesChronometer(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun cancelIncomingCallNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(ID_INCOMING_CALL)
    }

    fun showUpdateNotification(
        context: Context,
        version: String,
        changelog: String,
        playSound: Boolean,
        vibrate: Boolean
    ) {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATE, true)
        }
        val pi = PendingIntent.getActivity(
            context,
            ID_APP_UPDATE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = changelog.ifBlank { "Tap to download and install the latest version." }
        val builder = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Update Available: v$version")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)

        if (!playSound) {
            builder.setSilent(true)
        }
        if (vibrate && playSound) {
            builder.setVibrate(longArrayOf(0L, 180L, 100L, 180L))
        }

        nm.notify(ID_APP_UPDATE, builder.build())
    }
}
