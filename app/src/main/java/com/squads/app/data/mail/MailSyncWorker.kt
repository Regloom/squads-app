package com.squads.app.data.mail

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.squads.app.auth.AuthManager
import com.squads.app.data.HttpException
import com.squads.app.data.MailApi
import com.squads.app.data.SessionExpiredException
import com.squads.app.data.repository.MailRepository
import com.squads.app.data.toEpochMillis
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

@HiltWorker
class MailSyncWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val mailApi: MailApi,
        private val mailRepository: MailRepository,
        private val settings: MailSyncSettings,
        private val notifier: MailNotifier,
        private val authManager: AuthManager,
        private val scheduler: MailSyncScheduler,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            if (!settings.enabled.value) return Result.success()
            if (!authManager.isAuthenticated.value || authManager.isDemoMode) return Result.success()
            if (!notifier.hasPermission()) {
                settings.onError("Notification permission is off. Allow it in Android settings.")
                return Result.failure()
            }

            return try {
                syncMutex.withLock { sync() }
                Result.success()
            } catch (_: SessionExpiredException) {
                scheduler.disable()
                Result.failure()
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                Log.w(TAG, "Mail sync failed: ${e.summary}")
                settings.onError("Sync failed (${e.summary})")
                if (e.code == 429 || e.code >= 500) Result.retry() else Result.failure()
            } catch (_: IOException) {
                settings.onError("Sync failed: network error")
                Result.retry()
            } catch (e: Exception) {
                Log.w(TAG, "Mail sync failed: ${e.javaClass.simpleName}")
                settings.onError("Sync failed")
                Result.failure()
            }
        }

        private suspend fun sync() {
            val inboxId = mailRepository.getInboxFolderId() ?: "inbox"
            val page = mailApi.getMailPage(limit = 20, folderId = inboxId)
            val messages = page.messages
            val latestEpoch = messages.maxOfOrNull { it.receivedDateTime.toEpochMillis() } ?: 0L
            val previousBaseline = settings.lastSeenEpoch

            // First sync establishes the baseline without spamming historical unread emails.
            if (previousBaseline == 0L) {
                settings.lastSeenEpoch = latestEpoch.coerceAtLeast(System.currentTimeMillis())
                settings.onSynced()
                return
            }

            val alreadyNotified = settings.getNotifiedIds()
            val newUnread =
                messages.filter { mail ->
                    !mail.isRead &&
                        mail.receivedDateTime.toEpochMillis() > previousBaseline &&
                        mail.id !in alreadyNotified
                }

            if (newUnread.isNotEmpty()) {
                notifier.notifyNewMail(newUnread)
                settings.addNotifiedIds(newUnread.map { it.id })
            }
            if (latestEpoch > previousBaseline) {
                settings.lastSeenEpoch = latestEpoch
            }
            // Refresh Room cache for Inbox so opening the app shows new emails immediately.
            mailRepository.refreshMail(folderId = inboxId)
            settings.onSynced()
        }

        private companion object {
            const val TAG = "MailSync"
            val syncMutex = Mutex()
        }
    }
