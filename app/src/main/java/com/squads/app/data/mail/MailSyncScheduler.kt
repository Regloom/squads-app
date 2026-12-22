package com.squads.app.data.mail

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MailSyncScheduler
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val settings: MailSyncSettings,
        private val notifier: MailNotifier,
    ) {
        private val workManager get() = WorkManager.getInstance(context)

        @Volatile
        private var lastSyncRequest = 0L

        fun enable() {
            notifier.ensureChannel()
            settings.setEnabled(true)
            lastSyncRequest = 0L
            onAppStart()
        }

        fun onAppStart() {
            if (!settings.enabled.value) return
            val now = System.currentTimeMillis()
            if (now - lastSyncRequest < MIN_FOREGROUND_GAP_MS) return
            lastSyncRequest = now

            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            workManager.enqueueUniquePeriodicWork(
                PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<MailSyncWorker>(15, TimeUnit.MINUTES)
                    .setInitialDelay(15, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build(),
            )
            workManager.enqueueUniqueWork(
                ONE_TIME_WORK,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<MailSyncWorker>().setConstraints(constraints).build(),
            )
        }

        fun disable() {
            workManager.cancelUniqueWork(PERIODIC_WORK)
            workManager.cancelUniqueWork(ONE_TIME_WORK)
            notifier.cancelAll()
            settings.clear()
        }

        private companion object {
            const val PERIODIC_WORK = "mail-sync"
            const val ONE_TIME_WORK = "mail-sync-now"
            const val MIN_FOREGROUND_GAP_MS = 60_000L
        }
    }
