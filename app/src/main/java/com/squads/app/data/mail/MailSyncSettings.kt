package com.squads.app.data.mail

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MailSyncSettings
    @Inject
    constructor(
        @param:ApplicationContext context: Context,
    ) {
        private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))
        val enabled: StateFlow<Boolean> = _enabled

        private val _lastSyncAt = MutableStateFlow(prefs.getLong(KEY_LAST_SYNC, 0L).takeIf { it > 0L })
        val lastSyncAt: StateFlow<Long?> = _lastSyncAt

        private val _lastError = MutableStateFlow(prefs.getString(KEY_LAST_ERROR, null))
        val lastError: StateFlow<String?> = _lastError

        var lastSeenEpoch: Long
            get() = prefs.getLong(KEY_LAST_SEEN_EPOCH, 0L)
            set(value) = prefs.edit { putLong(KEY_LAST_SEEN_EPOCH, value) }

        fun getNotifiedIds(): Set<String> = prefs.getStringSet(KEY_NOTIFIED_IDS, emptySet()) ?: emptySet()

        fun addNotifiedIds(ids: Collection<String>) {
            val merged = (getNotifiedIds() + ids).toList().takeLast(MAX_NOTIFIED_IDS).toSet()
            prefs.edit { putStringSet(KEY_NOTIFIED_IDS, merged) }
        }

        fun setEnabled(value: Boolean) {
            prefs.edit { putBoolean(KEY_ENABLED, value) }
            _enabled.value = value
            if (!value) {
                _lastError.value = null
                prefs.edit { remove(KEY_LAST_ERROR) }
            }
        }

        fun onSynced() {
            val now = System.currentTimeMillis()
            prefs.edit {
                putLong(KEY_LAST_SYNC, now)
                remove(KEY_LAST_ERROR)
            }
            _lastSyncAt.value = now
            _lastError.value = null
        }

        fun onError(message: String) {
            prefs.edit { putString(KEY_LAST_ERROR, message) }
            _lastError.value = message
        }

        fun clear() {
            prefs.edit { clear() }
            _enabled.value = false
            _lastSyncAt.value = null
            _lastError.value = null
        }

        private companion object {
            const val PREFS_NAME = "squads_mail_sync"
            const val KEY_ENABLED = "enabled"
            const val KEY_LAST_SYNC = "last_sync_at"
            const val KEY_LAST_ERROR = "last_error"
            const val KEY_LAST_SEEN_EPOCH = "last_seen_epoch"
            const val KEY_NOTIFIED_IDS = "notified_ids"
            const val MAX_NOTIFIED_IDS = 100
        }
    }
