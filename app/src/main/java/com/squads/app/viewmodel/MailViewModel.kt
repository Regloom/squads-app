package com.squads.app.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.squads.app.auth.AuthManager
import com.squads.app.data.MailApi
import com.squads.app.data.MailAttachment
import com.squads.app.data.MailFolder
import com.squads.app.data.MailMessage
import com.squads.app.data.MailRecipientSuggestion
import com.squads.app.data.repository.MailRepository
import com.squads.app.ui.mail.MailAttachmentHelper
import com.squads.app.ui.mail.PendingAttachment
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import javax.inject.Inject

data class MailComposeState(
    val mode: String = "new",
    val draftId: String? = null,
    val to: List<String> = emptyList(),
    val cc: List<String> = emptyList(),
    val bcc: List<String> = emptyList(),
    val subject: String = "",
    val bodyText: String = "",
    val quotedHtml: String = "",
    val attachments: List<PendingAttachment> = emptyList(),
    val suggestions: List<MailRecipientSuggestion> = emptyList(),
    val isPreparing: Boolean = false,
    val isSending: Boolean = false,
    val isSavingDraft: Boolean = false,
    val error: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MailViewModel
    @Inject
    constructor(
        private val mailApi: MailApi,
        private val mailRepository: MailRepository,
        private val authManager: AuthManager,
        val okHttpClient: OkHttpClient,
    ) : ViewModel() {
        private val _folders = MutableStateFlow<List<MailFolder>>(emptyList())
        val folders: StateFlow<List<MailFolder>> = _folders

        private val _currentFolderId = MutableStateFlow<String?>(null)
        val currentFolderId: StateFlow<String?> = _currentFolderId

        val messages: StateFlow<List<MailMessage>> =
            _currentFolderId
                .flatMapLatest { folderId ->
                    if (folderId != null) {
                        mailRepository.observeMailByFolder(folderId)
                    } else {
                        flowOf(emptyList())
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        private val _selectedMail = MutableStateFlow<MailMessage?>(null)
        val selectedMail: StateFlow<MailMessage?> = _selectedMail

        private val _isLoading = MutableStateFlow(false)
        val isLoading: StateFlow<Boolean> = _isLoading

        private val _isLoadingMore = MutableStateFlow(false)
        val isLoadingMore: StateFlow<Boolean> = _isLoadingMore

        private val _hasMore = MutableStateFlow(false)
        val hasMore: StateFlow<Boolean> = _hasMore

        private val _foldersLoading = MutableStateFlow(true)
        val foldersLoading: StateFlow<Boolean> = _foldersLoading

        private val _isDetailLoading = MutableStateFlow(false)
        val isDetailLoading: StateFlow<Boolean> = _isDetailLoading

        private val _downloadingAttachmentId = MutableStateFlow<String?>(null)
        val downloadingAttachmentId: StateFlow<String?> = _downloadingAttachmentId

        private val _authToken = MutableStateFlow<String?>(null)
        val authToken: StateFlow<String?> = _authToken

        private val _openMailFailed = MutableStateFlow(false)
        val openMailFailed: StateFlow<Boolean> = _openMailFailed

        private val _error = MutableStateFlow<String?>(null)
        val error: StateFlow<String?> = _error

        private val _statusMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
        val statusMessage: SharedFlow<String> = _statusMessage

        private val _composeState = MutableStateFlow(MailComposeState())
        val composeState: StateFlow<MailComposeState> = _composeState

        private var lastLoadTime = 0L
        private var openingMailId: String? = null
        private var nextLinkByFolder = mutableMapOf<String, String?>()
        private var recipientSearchJob: Job? = null
        private val refreshes = LatestLoad(viewModelScope, _isLoading)
        private val pages = LatestLoad(viewModelScope, _isLoadingMore)
        private val _readUpdates = MutableStateFlow<Set<String>>(emptySet())
        val readUpdates: StateFlow<Set<String>> = _readUpdates
        private var deletedItemsId: String? = null
        private val movingIds = mutableSetOf<String>()
        private val folderLoads = LatestLoad(viewModelScope, _foldersLoading)

        init {
            loadFolders()
            viewModelScope.launch {
                authManager.onSessionStart().collect {
                    pages.cancel()
                    refreshes.cancel()
                    lastLoadTime = 0L
                    deletedItemsId = null
                    nextLinkByFolder.clear()
                    _hasMore.value = false
                    _selectedMail.value = null
                    _currentFolderId.value = null
                    _folders.value = emptyList()
                    _composeState.value = MailComposeState()
                    loadFolders()
                }
            }
        }

        private fun loadFolders() {
            folderLoads.launch {
                try {
                    coroutineScope {
                        val foldersDeferred = async { mailRepository.getMailFolders() }
                        val inboxIdDeferred = async { mailRepository.getInboxFolderId() }
                        val folders = foldersDeferred.await()
                        val inboxId = inboxIdDeferred.await()
                        _folders.value = folders
                        if (_currentFolderId.value == null && folders.isNotEmpty()) {
                            _currentFolderId.value = inboxId ?: folders.first().id
                        }
                    }
                    refreshMail(forceRefresh = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to load folders", e)
                }
            }
        }

        private fun refreshFoldersQuietly() {
            viewModelScope.launch {
                try {
                    _folders.value = mailRepository.getMailFolders()
                } catch (_: Exception) {
                }
            }
        }

        fun onAppResumed() {
            // With no folder yet there is nothing to refresh: retry the folders, which refresh the mail.
            if (_currentFolderId.value == null) {
                if (!_foldersLoading.value) loadFolders()
                return
            }
            val now = System.currentTimeMillis()
            if (now - lastLoadTime < 5_000) return
            refreshMail(forceRefresh = true)
        }

        fun switchFolder(folderId: String) {
            if (_currentFolderId.value == folderId) return
            _currentFolderId.value = folderId
            _hasMore.value = nextLinkByFolder[folderId] != null
            lastLoadTime = 0L
            refreshMail(forceRefresh = true)
        }

        fun refreshMail(forceRefresh: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!forceRefresh && now - lastLoadTime < 60_000 && lastLoadTime > 0) return
            val folderId = _currentFolderId.value

            pages.cancel()
            refreshes.launch {
                _error.value = null
                try {
                    val nextLink = mailRepository.refreshMail(folderId = folderId)
                    if (folderId != null) {
                        nextLinkByFolder[folderId] = nextLink
                        if (_currentFolderId.value == folderId) {
                            _hasMore.value = nextLink != null
                        }
                    }
                    lastLoadTime = System.currentTimeMillis()
                    refreshFoldersQuietly()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _error.value = e.message
                }
            }
        }

        fun loadMore() {
            val folderId = _currentFolderId.value ?: return
            val nextLink = nextLinkByFolder[folderId] ?: return
            if (_isLoadingMore.value || _isLoading.value) return

            pages.launch {
                try {
                    val following = mailRepository.loadMoreMail(folderId, nextLink)
                    nextLinkByFolder[folderId] = following
                    if (_currentFolderId.value == folderId) {
                        _hasMore.value = following != null
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to load more mail", e)
                    _hasMore.value = false
                    _statusMessage.tryEmit("Could not load older mail. Refresh to retry.")
                }
            }
        }

        fun selectMail(mail: MailMessage) {
            openingMailId = null
            _selectedMail.value = mail
            _isDetailLoading.value = true
            viewModelScope.launch {
                try {
                    coroutineScope {
                        val detailDeferred = async { mailApi.getMailDetail(mail.id) }
                        val tokenDeferred =
                            async {
                                try {
                                    mailApi.getGraphToken()
                                } catch (_: Exception) {
                                    null
                                }
                            }
                        val detail = detailDeferred.await()
                        val token = tokenDeferred.await()
                        if (_selectedMail.value?.id != mail.id) return@coroutineScope
                        _selectedMail.value = detail.copy(isRead = true)
                        _authToken.value = token
                        if (!detail.isRead) markReadQuietly(detail.id, true)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to load mail detail", e)
                } finally {
                    if (_selectedMail.value?.id == mail.id) _isDetailLoading.value = false
                }
            }
        }

        /** Opens a mail known only by its id, for example from a search result or notification. */
        fun openMail(mailId: String) {
            if (_selectedMail.value?.id == mailId || openingMailId == mailId) return
            openingMailId = mailId
            _openMailFailed.value = false
            _selectedMail.value = null
            _isDetailLoading.value = true
            viewModelScope.launch {
                try {
                    coroutineScope {
                        val detailDeferred = async { mailApi.getMailDetail(mailId) }
                        val tokenDeferred =
                            async {
                                try {
                                    mailApi.getGraphToken()
                                } catch (_: Exception) {
                                    null
                                }
                            }
                        val detail = detailDeferred.await()
                        val token = tokenDeferred.await()
                        if (openingMailId != mailId) return@coroutineScope
                        _selectedMail.value = detail.copy(isRead = true)
                        _authToken.value = token
                        if (!detail.isRead) markReadQuietly(detail.id, true)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to open mail", e)
                    if (openingMailId == mailId) _openMailFailed.value = true
                } finally {
                    if (openingMailId == mailId) {
                        openingMailId = null
                        _isDetailLoading.value = false
                    }
                }
            }
        }

        fun clearSelection() {
            openingMailId = null
            _isDetailLoading.value = false
            _openMailFailed.value = false
            _selectedMail.value = null
            _authToken.value = null
        }

        // ─── Mail actions ────────────────────────────────────────────

        private fun markReadQuietly(
            messageId: String,
            isRead: Boolean,
        ) {
            if (messageId in _readUpdates.value) return
            _readUpdates.value += messageId
            viewModelScope.launch {
                try {
                    mailRepository.setRead(messageId, isRead)
                    refreshFoldersQuietly()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to mark read", e)
                    if (_selectedMail.value?.id == messageId) _selectedMail.value = _selectedMail.value?.copy(isRead = !isRead)
                    _statusMessage.tryEmit("Could not update read status.")
                } finally {
                    _readUpdates.value -= messageId
                }
            }
        }

        fun toggleRead(mail: MailMessage) {
            val current = _selectedMail.value?.takeIf { it.id == mail.id } ?: mail
            if (_isDetailLoading.value || mail.id in _readUpdates.value) return
            val next = !current.isRead
            _readUpdates.value += current.id
            if (_selectedMail.value?.id == mail.id) _selectedMail.value = current.copy(isRead = next)
            viewModelScope.launch {
                try {
                    mailRepository.setRead(mail.id, next)
                    _statusMessage.tryEmit(if (next) "Marked as read" else "Marked as unread")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("MailViewModel", "Toggle read failed: ${e.javaClass.simpleName}")
                    if (_selectedMail.value?.id == mail.id) {
                        _selectedMail.value = _selectedMail.value?.copy(isRead = !next)
                    }
                    _statusMessage.tryEmit("Could not update read status.")
                } finally {
                    _readUpdates.value -= mail.id
                }
            }
        }

        fun toggleFlag(mail: MailMessage) {
            val next = !mail.isFlagged
            if (_selectedMail.value?.id == mail.id) {
                _selectedMail.value = _selectedMail.value?.copy(isFlagged = next)
            }
            viewModelScope.launch {
                try {
                    mailRepository.setFlagged(mail.id, next)
                    _statusMessage.tryEmit(if (next) "Flagged" else "Flag removed")
                } catch (e: Exception) {
                    if (_selectedMail.value?.id == mail.id) {
                        _selectedMail.value = _selectedMail.value?.copy(isFlagged = !next)
                    }
                    _statusMessage.tryEmit("Flag failed: ${e.message ?: "error"}")
                }
            }
        }

        suspend fun needsDeleteConfirmation(mail: MailMessage): Boolean? =
            try {
                mail.folderId == deletedItemsFolderId()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _statusMessage.tryEmit("Could not check the Deleted Items folder.")
                null
            }

        fun deleteMail(
            mail: MailMessage,
            archive: Boolean,
            permanentDeleteConfirmed: Boolean = false,
            goBack: () -> Unit,
        ) {
            if (!archive && (deletedItemsId == null || (mail.folderId == deletedItemsId) != permanentDeleteConfirmed)) return
            if (_selectedMail.value?.id != mail.id || !movingIds.add(mail.id)) return
            goBack()
            viewModelScope.launch {
                try {
                    if (archive) {
                        mailRepository.moveMail(mail.id, "archive")
                        _statusMessage.tryEmit("Archived")
                    } else if (permanentDeleteConfirmed) {
                        mailRepository.deleteMail(mail.id)
                        _statusMessage.tryEmit("Deleted permanently")
                    } else {
                        mailRepository.moveMail(mail.id, "deleteditems")
                        _statusMessage.tryEmit("Moved to Deleted Items")
                    }
                    // Graph's nextLink uses $skip. Removing a row shifts every later page.
                    nextLinkByFolder.clear()
                    _hasMore.value = false
                    refreshMail(forceRefresh = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("MailViewModel", "Mail action failed: ${e.javaClass.simpleName}")
                    refreshMail(forceRefresh = true)
                    _statusMessage.tryEmit(if (archive) "Could not archive email." else "Could not delete email.")
                } finally {
                    movingIds.remove(mail.id)
                }
            }
        }

        private suspend fun deletedItemsFolderId(): String =
            deletedItemsId ?: mailApi.wellKnownFolderId("deleteditems").also { deletedItemsId = it }

        fun archiveMail(
            mail: MailMessage,
            onDone: () -> Unit = {},
        ) {
            moveMail(mail, destinationFolderId = "archive", label = "Archived", onDone = onDone)
        }

        fun moveMail(
            mail: MailMessage,
            destinationFolderId: String,
            label: String = "Moved",
            onDone: () -> Unit = {},
        ) {
            if (!movingIds.add(mail.id)) return
            onDone()
            viewModelScope.launch {
                try {
                    mailRepository.moveMail(mail.id, destinationFolderId)
                    nextLinkByFolder.clear()
                    _hasMore.value = false
                    refreshMail(forceRefresh = true)
                    refreshFoldersQuietly()
                    _statusMessage.tryEmit(label)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    refreshMail(forceRefresh = true)
                    _statusMessage.tryEmit("Move failed: ${e.message ?: "error"}")
                } finally {
                    movingIds.remove(mail.id)
                }
            }
        }

        fun downloadAndOpenAttachment(
            context: Context,
            mailId: String,
            attachment: MailAttachment,
        ) {
            if (_downloadingAttachmentId.value != null) return
            val appContext = context.applicationContext
            val generation = MailAttachmentHelper.generation
            viewModelScope.launch {
                _downloadingAttachmentId.value = attachment.id
                try {
                    val file =
                        withContext(Dispatchers.IO) {
                            MailAttachmentHelper.downloadToCache(appContext.cacheDir, generation, attachment.name) { output ->
                                mailApi.downloadAttachment(mailId, attachment.id, output)
                            }
                        } ?: return@launch
                    if (_selectedMail.value?.id != mailId) return@launch
                    val opened = MailAttachmentHelper.open(appContext, generation, file, attachment.contentType)
                    if (!opened && generation == MailAttachmentHelper.generation) {
                        _statusMessage.tryEmit("No app found to open ${attachment.name}")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("MailViewModel", "Attachment download failed", e)
                    _statusMessage.tryEmit("Could not download attachment.")
                } finally {
                    _downloadingAttachmentId.value = null
                }
            }
        }

        fun startCompose(
            mode: String,
            referenceMailId: String?,
        ) {
            _composeState.value = MailComposeState(mode = mode, isPreparing = referenceMailId != null)
            if (referenceMailId == null || mode == "new") return

            viewModelScope.launch {
                try {
                    val draft =
                        when (mode) {
                            "reply" -> mailApi.createReplyDraft(referenceMailId, replyAll = false)
                            "replyAll" -> mailApi.createReplyDraft(referenceMailId, replyAll = true)
                            "forward" -> mailApi.createForwardDraft(referenceMailId)
                            "draft" -> mailApi.getMailDetail(referenceMailId)
                            else -> null
                        }
                    if (draft != null) {
                        val initialBody =
                            if (mode == "draft") {
                                draft.body.replace(Regex("<[^>]+>"), "").trim()
                            } else {
                                ""
                            }
                        val quoted = if (mode == "draft") "" else draft.body
                        _composeState.value =
                            MailComposeState(
                                mode = mode,
                                draftId = draft.id,
                                to = draft.toRecipients,
                                cc = draft.ccRecipients,
                                bcc = draft.bccRecipients,
                                subject = draft.subject,
                                bodyText = initialBody,
                                quotedHtml = quoted,
                                isPreparing = false,
                            )
                    } else {
                        _composeState.update { it.copy(isPreparing = false) }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to prepare compose draft", e)
                    _composeState.update { it.copy(isPreparing = false, error = "Failed to prepare draft: ${e.message}") }
                }
            }
        }

        fun updateComposeTo(recipients: List<String>) = _composeState.update { it.copy(to = recipients, error = null) }

        fun updateComposeCc(recipients: List<String>) = _composeState.update { it.copy(cc = recipients) }

        fun updateComposeBcc(recipients: List<String>) = _composeState.update { it.copy(bcc = recipients) }

        fun updateComposeSubject(subject: String) = _composeState.update { it.copy(subject = subject) }

        fun updateComposeBody(body: String) = _composeState.update { it.copy(bodyText = body) }

        fun addPendingAttachments(items: List<PendingAttachment>) {
            if (items.isEmpty()) return
            _composeState.update { state ->
                val existing = state.attachments.map { it.uri }.toSet()
                state.copy(attachments = state.attachments + items.filterNot { it.uri in existing })
            }
        }

        fun removePendingAttachment(item: PendingAttachment) {
            _composeState.update { state ->
                state.copy(attachments = state.attachments.filterNot { it.uri == item.uri })
            }
        }

        fun searchRecipients(query: String) {
            recipientSearchJob?.cancel()
            if (query.trim().length < 2) {
                _composeState.update { it.copy(suggestions = emptyList()) }
                return
            }
            recipientSearchJob =
                viewModelScope.launch {
                    delay(200)
                    try {
                        val results = mailApi.searchRecipients(query)
                        _composeState.update { it.copy(suggestions = results) }
                    } catch (_: Exception) {
                        _composeState.update { it.copy(suggestions = emptyList()) }
                    }
                }
        }

        fun clearSuggestions() = _composeState.update { it.copy(suggestions = emptyList()) }

        fun saveDraft(
            context: Context,
            onSaved: () -> Unit = {},
        ) {
            val state = _composeState.value
            if (state.isSavingDraft || state.isSending) return
            viewModelScope.launch {
                _composeState.update { it.copy(isSavingDraft = true, error = null) }
                try {
                    val draftId = persistDraftAndAttachments(context, state)
                    _composeState.update { it.copy(draftId = draftId, attachments = emptyList(), isSavingDraft = false) }
                    _statusMessage.tryEmit("Draft saved")
                    refreshFoldersQuietly()
                    onSaved()
                } catch (e: Exception) {
                    Log.w(TAG, "Save draft failed", e)
                    _composeState.update { it.copy(isSavingDraft = false, error = "Save failed: ${e.message}") }
                }
            }
        }

        fun sendCompose(
            context: Context,
            onSent: () -> Unit,
        ) {
            val state = _composeState.value
            if (state.isSending || state.isSavingDraft || state.isPreparing) return
            if (state.to.isEmpty() && state.cc.isEmpty() && state.bcc.isEmpty()) {
                _composeState.update { it.copy(error = "Add at least one recipient") }
                return
            }
            viewModelScope.launch {
                _composeState.update { it.copy(isSending = true, error = null) }
                try {
                    val draftId = persistDraftAndAttachments(context, state)
                    mailApi.sendDraft(draftId)
                    _composeState.value = MailComposeState()
                    _statusMessage.tryEmit("Email sent")
                    refreshMail(forceRefresh = true)
                    onSent()
                } catch (e: Exception) {
                    Log.w(TAG, "Send email failed", e)
                    _composeState.update { it.copy(isSending = false, error = "Send failed: ${e.message}") }
                }
            }
        }

        private suspend fun persistDraftAndAttachments(
            context: Context,
            state: MailComposeState,
        ): String {
            val bodyHtml = MailApi.combineBodyWithQuote(state.bodyText, state.quotedHtml)
            val draft =
                if (state.draftId != null) {
                    mailApi.updateDraft(
                        draftId = state.draftId,
                        to = state.to,
                        cc = state.cc,
                        bcc = state.bcc,
                        subject = state.subject,
                        bodyHtml = bodyHtml,
                    )
                } else {
                    mailApi.createDraft(
                        to = state.to,
                        cc = state.cc,
                        bcc = state.bcc,
                        subject = state.subject,
                        bodyHtml = bodyHtml,
                    )
                }

            for (att in state.attachments) {
                val bytes =
                    withContext(Dispatchers.IO) { MailAttachmentHelper.readBytes(context, att.uri) }
                        ?: continue
                mailApi.addAttachment(
                    messageId = draft.id,
                    name = att.name,
                    contentType = att.contentType,
                    bytes = bytes,
                )
            }
            return draft.id
        }

        fun clearCompose() {
            recipientSearchJob?.cancel()
            _composeState.value = MailComposeState()
        }

        companion object {
            private const val TAG = "MailViewModel"
        }
    }
