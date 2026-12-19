package com.squads.app.calling.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class CallForegroundService : Service() {
    @Inject lateinit var notifications: CallNotificationManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val action = intent?.action ?: ACTION_UPDATE_ONGOING
        if (action == ACTION_STOP) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Teams call"
        val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE) ?: "In call"
        val connectedAt = intent?.getLongExtra(EXTRA_CONNECTED_AT, 0L)?.takeIf { it > 0L }

        val notification =
            if (action == ACTION_SHOW_INCOMING) {
                notifications.buildIncomingNotification(title, subtitle)
            } else {
                notifications.buildOngoingNotification(title, subtitle, connectedAt)
            }

        val serviceType =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (action == ACTION_SHOW_INCOMING) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
            } else {
                0
            }

        try {
            ServiceCompat.startForeground(this, CallNotificationManager.NOTIFICATION_ID, notification, serviceType)
        } catch (_: Exception) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val ACTION_SHOW_INCOMING = "show_incoming"
        private const val ACTION_UPDATE_ONGOING = "update_ongoing"
        private const val ACTION_STOP = "stop"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_SUBTITLE = "subtitle"
        private const val EXTRA_CONNECTED_AT = "connected_at"

        fun showIncoming(
            context: Context,
            callerName: String,
            subtitle: String,
        ) {
            val intent =
                Intent(context, CallForegroundService::class.java).apply {
                    action = ACTION_SHOW_INCOMING
                    putExtra(EXTRA_TITLE, callerName)
                    putExtra(EXTRA_SUBTITLE, subtitle)
                }
            ContextCompat.startForegroundService(context, intent)
        }

        fun updateOngoing(
            context: Context,
            title: String,
            subtitle: String,
            connectedAtMs: Long? = null,
        ) {
            val intent =
                Intent(context, CallForegroundService::class.java).apply {
                    action = ACTION_UPDATE_ONGOING
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_SUBTITLE, subtitle)
                    if (connectedAtMs != null) putExtra(EXTRA_CONNECTED_AT, connectedAtMs)
                }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, CallForegroundService::class.java).setAction(ACTION_STOP)
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }
}
