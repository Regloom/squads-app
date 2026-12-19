package com.squads.app.calling.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.squads.app.MainActivity
import com.squads.app.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CallNotificationManager
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        fun ensureChannels() {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val incoming =
                NotificationChannel(
                    CHANNEL_INCOMING,
                    "Incoming calls",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "Incoming Microsoft Teams calls"
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            val ongoing =
                NotificationChannel(
                    CHANNEL_ONGOING,
                    "Ongoing calls",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Active Microsoft Teams call status"
                }
            manager.createNotificationChannel(incoming)
            manager.createNotificationChannel(ongoing)
        }

        fun buildIncomingNotification(
            callerName: String,
            subtitle: String,
        ): Notification {
            ensureChannels()
            val openIntent =
                PendingIntent.getActivity(
                    context,
                    REQ_OPEN,
                    Intent(context, MainActivity::class.java).apply {
                        action = ACTION_OPEN_CALL
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val answerIntent =
                PendingIntent.getBroadcast(
                    context,
                    REQ_ANSWER,
                    Intent(context, CallActionReceiver::class.java).setAction(ACTION_ANSWER),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val declineIntent =
                PendingIntent.getBroadcast(
                    context,
                    REQ_DECLINE,
                    Intent(context, CallActionReceiver::class.java).setAction(ACTION_DECLINE),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val caller =
                Person
                    .Builder()
                    .setName(callerName)
                    .setImportant(true)
                    .build()
            return NotificationCompat
                .Builder(context, CHANNEL_INCOMING)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(callerName)
                .setContentText(subtitle)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setOngoing(true)
                .setContentIntent(openIntent)
                .setFullScreenIntent(openIntent, true)
                .setStyle(NotificationCompat.CallStyle.forIncomingCall(caller, declineIntent, answerIntent))
                .build()
        }

        fun buildOngoingNotification(
            title: String,
            statusText: String,
            connectedAtMs: Long? = null,
        ): Notification {
            ensureChannels()
            val openIntent =
                PendingIntent.getActivity(
                    context,
                    REQ_OPEN,
                    Intent(context, MainActivity::class.java).apply {
                        action = ACTION_OPEN_CALL
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val hangupIntent =
                PendingIntent.getBroadcast(
                    context,
                    REQ_HANGUP,
                    Intent(context, CallActionReceiver::class.java).setAction(ACTION_HANGUP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            val peer =
                Person
                    .Builder()
                    .setName(title)
                    .setImportant(true)
                    .build()
            return NotificationCompat
                .Builder(context, CHANNEL_ONGOING)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(statusText)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setOngoing(true)
                .setContentIntent(openIntent)
                .apply {
                    if (connectedAtMs != null) {
                        setWhen(connectedAtMs)
                        setUsesChronometer(true)
                    }
                }.setStyle(NotificationCompat.CallStyle.forOngoingCall(peer, hangupIntent))
                .build()
        }

        companion object {
            const val NOTIFICATION_ID = 4201
            const val CHANNEL_INCOMING = "calls_incoming"
            const val CHANNEL_ONGOING = "calls_ongoing"
            const val ACTION_OPEN_CALL = "com.squads.app.ACTION_OPEN_CALL"
            const val ACTION_ANSWER = "com.squads.app.ACTION_CALL_ANSWER"
            const val ACTION_DECLINE = "com.squads.app.ACTION_CALL_DECLINE"
            const val ACTION_HANGUP = "com.squads.app.ACTION_CALL_HANGUP"
            private const val REQ_OPEN = 100
            private const val REQ_ANSWER = 101
            private const val REQ_DECLINE = 102
            private const val REQ_HANGUP = 103
        }
    }
