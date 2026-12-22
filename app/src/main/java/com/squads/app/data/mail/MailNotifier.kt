package com.squads.app.data.mail

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.squads.app.MainActivity
import com.squads.app.R
import com.squads.app.data.MailMessage
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MailNotifier
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        fun hasPermission(): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }

        fun ensureChannel() {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    "New emails",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Notifications for new emails in your inbox"
                }
            manager.createNotificationChannel(channel)
        }

        fun notifyNewMail(messages: List<MailMessage>) {
            if (messages.isEmpty() || !hasPermission()) return
            ensureChannel()
            val nm = NotificationManagerCompat.from(context)
            messages.take(MAX_INDIVIDUAL_NOTIFICATIONS).forEach { mail ->
                val intent =
                    Intent(context, MainActivity::class.java).apply {
                        action = ACTION_OPEN_MAIL
                        putExtra(EXTRA_OPEN_MAIL_ID, mail.id)
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                val pendingIntent =
                    PendingIntent.getActivity(
                        context,
                        mail.id.hashCode(),
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                val notification =
                    NotificationCompat
                        .Builder(context, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_launcher_foreground)
                        .setContentTitle(mail.fromName)
                        .setContentText(mail.subject)
                        .setStyle(
                            NotificationCompat
                                .BigTextStyle()
                                .setBigContentTitle(mail.subject)
                                .bigText(mail.bodyPreview.ifBlank { mail.subject }),
                        ).setAutoCancel(true)
                        .setCategory(NotificationCompat.CATEGORY_EMAIL)
                        .setContentIntent(pendingIntent)
                        .setGroup(GROUP_KEY)
                        .build()

                try {
                    nm.notify(mail.id.hashCode(), notification)
                } catch (_: SecurityException) {
                }
            }
        }

        fun cancelAll() {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.activeNotifications
                .filter { it.notification.channelId == CHANNEL_ID }
                .forEach { manager.cancel(it.tag, it.id) }
        }

        companion object {
            const val CHANNEL_ID = "mail_notifications"
            const val ACTION_OPEN_MAIL = "com.squads.app.ACTION_OPEN_MAIL"
            const val EXTRA_OPEN_MAIL_ID = "open_mail_id"
            private const val GROUP_KEY = "com.squads.app.MAIL_GROUP"
            private const val MAX_INDIVIDUAL_NOTIFICATIONS = 5
        }
    }
