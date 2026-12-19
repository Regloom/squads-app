package com.squads.app.viewmodel

import androidx.lifecycle.ViewModel
import com.squads.app.data.mail.MailNotifier
import com.squads.app.data.mail.MailSyncScheduler
import com.squads.app.data.mail.MailSyncSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class MailSyncViewModel
    @Inject
    constructor(
        settings: MailSyncSettings,
        private val scheduler: MailSyncScheduler,
        private val notifier: MailNotifier,
    ) : ViewModel() {
        val enabled: StateFlow<Boolean> = settings.enabled
        val lastSyncAt: StateFlow<Long?> = settings.lastSyncAt
        val lastError: StateFlow<String?> = settings.lastError

        fun hasPermission(): Boolean = notifier.hasPermission()

        fun enable() = scheduler.enable()

        fun disable() = scheduler.disable()
    }
