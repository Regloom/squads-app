package com.squads.app.ui.chats

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.squads.app.data.ChatMessage
import com.squads.app.data.MentionTarget
import com.squads.app.data.NOTES_CHAT_ID
import com.squads.app.data.PresenceAvailability
import com.squads.app.data.graphProfilePhotoUrl
import com.squads.app.ui.components.ChatAvatar
import com.squads.app.ui.components.EmptyScreen
import com.squads.app.ui.components.GlassBackdrop
import com.squads.app.ui.components.animateScrollToCenter
import com.squads.app.ui.components.animateScrollToStart
import com.squads.app.viewmodel.ChatsViewModel
import com.squads.app.viewmodel.PendingChatAttachment
import com.squads.app.viewmodel.canEdit
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.blur.materials.CupertinoMaterials
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Duration

private const val MESSAGE_GROUP_GAP_MINUTES = 5L
private const val JUMP_HIGHLIGHT_MS = 3_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    viewModel: ChatsViewModel,
    onBack: () -> Unit,
    jumpToFoundMessage: Boolean = false,
    onAudioCall: ((peerObjectId: String, title: String, chatId: String) -> Unit)? = null,
    onVideoCall: ((peerObjectId: String, title: String, chatId: String) -> Unit)? = null,
) {
    val chat by viewModel.selectedChat.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val messagesLoading by viewModel.messagesLoading.collectAsState()
    val presenceMap by viewModel.presenceMap.collectAsState()
    val typingSenders by viewModel.typingSenders.collectAsState()
    val loadingOlder by viewModel.loadingOlder.collectAsState()
    val hasOlder by viewModel.hasOlder.collectAsState()
    val uploadingChatIds by viewModel.uploadingChatIds.collectAsState()
    val isUploadingMedia = chat?.id in uploadingChatIds
    val mentionSuggestions by viewModel.mentionSuggestions.collectAsState()
    val chatError by viewModel.error.collectAsState()
    val context = LocalContext.current
    var inputText by remember { mutableStateOf("") }
    var fullscreenImageUrl by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val hazeState = remember { HazeState() }
    val scope = rememberCoroutineScope()
    var replyingTo by remember { mutableStateOf<ChatMessage?>(null) }
    var lastReplyTarget by remember { mutableStateOf<ChatMessage?>(null) }
    if (replyingTo != null) lastReplyTarget = replyingTo
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var actionTargetMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var deletingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var pendingAttachments by remember { mutableStateOf<List<PendingChatAttachment>>(emptyList()) }
    var selectedMentions by remember { mutableStateOf<List<MentionTarget>>(emptyList()) }
    val failedDrafts by viewModel.failedDrafts.collectAsState()
    val composerEmpty = editingMessage == null && inputText.isEmpty() && pendingAttachments.isEmpty() && replyingTo == null
    LaunchedEffect(chat?.id, failedDrafts[chat?.id], composerEmpty) {
        if (!composerEmpty) return@LaunchedEffect
        val draft = viewModel.takeFailedDraft(chat?.id ?: return@LaunchedEffect) ?: return@LaunchedEffect
        inputText = draft.content
        selectedMentions = draft.mentions
        pendingAttachments = draft.attachments
        replyingTo = draft.reply
    }

    val imagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                val (name, size) = queryDisplayNameAndSize(context, uri, fallback = "photo.jpg")
                pendingAttachments = pendingAttachments + PendingChatAttachment(uri, name, isImage = true, sizeBytes = size)
            }
        }
    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                val (name, size) = queryDisplayNameAndSize(context, uri, fallback = "document")
                val mime = context.contentResolver.getType(uri).orEmpty()
                pendingAttachments =
                    pendingAttachments + PendingChatAttachment(uri, name, isImage = mime.startsWith("image/"), sizeBytes = size)
            }
        }

    LaunchedEffect(chatError) {
        val msg = chatError ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.clearError()
    }

    LaunchedEffect(inputText) {
        val match = MENTION_TRIGGER_REGEX.find(inputText)
        if (match != null) {
            viewModel.searchMentions(match.groupValues[1])
        } else {
            viewModel.clearMentionSuggestions()
        }
    }

    val showScrollToBottom by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 3 }
    }

    val reversedMessages = remember(messages) { messages.reversed() }
    val itemIndexes = remember(reversedMessages) { messageItemIndexes(reversedMessages) }
    val search = rememberChatSearch(viewModel, messages)

    // Keyed on the newest message: older pages arrive at the top and must not move the list.
    LaunchedEffect(messages.lastOrNull()?.id) {
        // While searching, the list stays on the match.
        if (!search.isOpen && messages.isNotEmpty() && listState.firstVisibleItemIndex <= 3) {
            listState.animateScrollToItem(0)
        }
    }

    // Keyed on the row count, not on loadingOlder: that state can end before the new rows are laid out, and
    // would load a page too many. Each load adds or removes rows, so a list still near its top asks again.
    LaunchedEffect(listState, viewModel) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val near = isNearOldest(layout.visibleItemsInfo.lastOrNull()?.index, layout.totalItemsCount)
            layout.totalItemsCount.takeIf { near && hasOlder && !messagesLoading }
        }.distinctUntilChanged()
            .filterNotNull()
            .collect { viewModel.loadOlderMessages() }
    }

    // Building the first rows during the open transition makes it stutter,
    // so the messages wait until the page has finished sliding in.
    val navTransition = LocalNavAnimatedContentScope.current.transition
    val entered by remember { derivedStateOf { navTransition.currentState == EnterExitState.Visible } }

    val currentChat = chat

    val currentItemIndexes by rememberUpdatedState(itemIndexes)
    LaunchedEffect(search.currentMatchId, entered) {
        val index = search.currentMatchId?.let { currentItemIndexes[it] } ?: return@LaunchedEffect
        if (entered) listState.animateScrollToCenter(index)
    }

    // A message opened from the Search tab: scroll to it once its page is loaded, then tint it for a moment.
    val foundMessageId by viewModel.foundMessageId.collectAsState()
    var jumpPending by rememberSaveable { mutableStateOf(jumpToFoundMessage) }
    var jumpHighlightId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(search.isOpen) { if (search.isOpen) jumpPending = false }
    // Once the user scrolls, a message that is found late must not pull the list away.
    LaunchedEffect(listState) {
        listState.interactionSource.interactions
            .filterIsInstance<DragInteraction.Start>()
            .first()
        jumpPending = false
    }
    // Waits for the server page: it replaces the cached page, and the message may not be in it.
    LaunchedEffect(jumpPending, foundMessageId, entered, itemIndexes, messagesLoading) {
        if (!jumpPending) return@LaunchedEffect
        val id = foundMessageId ?: return@LaunchedEffect
        val index = itemIndexes[id] ?: return@LaunchedEffect
        if (!entered || messagesLoading) return@LaunchedEffect
        listState.animateScrollToCenter(index)
        jumpHighlightId = id
        jumpPending = false
    }
    LaunchedEffect(jumpHighlightId) {
        if (jumpHighlightId != null) {
            delay(JUMP_HIGHLIGHT_MS)
            jumpHighlightId = null
        }
    }

    Scaffold(
        topBar = {
            // Always on: a chat opens on its newest messages, so older ones almost always sit under the bar.
            // Thick, so photos that load under the bar do not flash through it.
            Box {
                GlassBackdrop(
                    hazeState,
                    visible = true,
                    modifier = Modifier.matchParentSize(),
                    style = CupertinoMaterials.thick(),
                )
                TopAppBar(
                    colors =
                        TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            scrolledContainerColor = Color.Transparent,
                        ),
                    title = {
                        if (search.isOpen) {
                            ChatSearchField(search)
                        } else if (currentChat != null) {
                            val isNotes = currentChat.id == NOTES_CHAT_ID
                            // Notes is your own chat: your presence there is noise, and two sources disagree on it.
                            val memberPresence =
                                if (currentChat.isOneOnOne && !isNotes) {
                                    currentChat.memberId?.let { presenceMap[it] }
                                } else {
                                    null
                                }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ChatAvatar(
                                    chat = currentChat,
                                    size = 36.dp,
                                    presence = memberPresence,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        currentChat.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    // Teams rarely sends the name: in a 1:1 the person is
                                    // obvious, in a group they are not.
                                    val typingLabel =
                                        typingSenders[currentChat.id]?.let { sender ->
                                            when {
                                                sender.isNotEmpty() -> "$sender is typing…"
                                                currentChat.isOneOnOne -> "Typing…"
                                                else -> "Someone is typing…"
                                            }
                                        }
                                    val subtitle =
                                        typingLabel
                                            ?: if (isNotes) {
                                                "Only you"
                                            } else if (currentChat.isOneOnOne) {
                                                memberPresence?.takeIf { it != PresenceAvailability.Unknown }?.displayName
                                            } else {
                                                "${currentChat.memberCount} members"
                                            }
                                    if (subtitle != null) {
                                        Text(
                                            subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = if (search.isOpen) search::close else onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = if (search.isOpen) "Close search" else "Back",
                            )
                        }
                    },
                    actions = {
                        if (search.isOpen) {
                            ChatSearchActions(search)
                        } else {
                            val memberId = currentChat?.memberId
                            val canCall =
                                currentChat != null &&
                                    currentChat.isOneOnOne &&
                                    currentChat.id != NOTES_CHAT_ID &&
                                    !memberId.isNullOrBlank()
                            if (canCall && onAudioCall != null) {
                                IconButton(onClick = { onAudioCall(memberId, currentChat.title, currentChat.id) }) {
                                    Icon(Icons.Default.Call, contentDescription = "Audio call")
                                }
                            }
                            if (canCall && onVideoCall != null) {
                                IconButton(onClick = { onVideoCall(memberId, currentChat.title, currentChat.id) }) {
                                    Icon(Icons.Default.Videocam, contentDescription = "Video call")
                                }
                            }
                            IconButton(onClick = search::open) {
                                Icon(Icons.Default.Search, contentDescription = "Search in chat")
                            }
                        }
                    },
                )
            }
        },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.exclude(WindowInsets.ime),
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
                    .imePadding()
                    .hazeSource(state = hazeState),
        ) {
            val showMessages = entered && messages.isNotEmpty()
            if (entered && !messagesLoading && messages.isEmpty()) {
                EmptyScreen(
                    title = "No messages yet",
                    subtitle = "Start the conversation!",
                    modifier = Modifier.weight(1f).padding(top = innerPadding.calculateTopPadding()),
                )
            } else {
                Box(modifier = Modifier.weight(1f)) {
                    if (showMessages) {
                        val matchHighlight = MaterialTheme.colorScheme.primaryContainer

                        // Fade the messages in: appearing at once, they changed the glass bar's tone in one step.
                        val listAlpha = remember { Animatable(0f) }
                        LaunchedEffect(Unit) { listAlpha.animateTo(1f, tween(durationMillis = 250)) }
                        Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = listAlpha.value }) {
                            LazyColumn(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 12.dp),
                                state = listState,
                                reverseLayout = true,
                                contentPadding = PaddingValues(top = innerPadding.calculateTopPadding()),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                item { Spacer(Modifier.height(16.dp)) }

                                reversedMessages.forEachIndexed { index, msg ->
                                    val prevMsg = reversedMessages.getOrNull(index + 1)
                                    val msgDate = msg.timestamp.toLocalDate()
                                    val prevMsgDate = prevMsg?.timestamp?.toLocalDate()

                                    val sameSender =
                                        if (msg.isFromMe || prevMsg?.isFromMe == true) {
                                            msg.isFromMe == prevMsg?.isFromMe
                                        } else {
                                            msg.senderId == prevMsg?.senderId
                                        }
                                    val tooFarApart =
                                        prevMsg != null &&
                                            Duration.between(msg.timestamp, prevMsg.timestamp).abs().toMinutes() >=
                                            MESSAGE_GROUP_GAP_MINUTES
                                    val isFirstInGroup =
                                        prevMsg == null || !sameSender || prevMsgDate != msgDate || tooFarApart

                                    item(key = msg.id, contentType = "message") {
                                        val highlight =
                                            when (msg.id) {
                                                search.currentMatchId, jumpHighlightId -> matchHighlight
                                                in search.matchIds -> matchHighlight.copy(alpha = 0.35f)
                                                else -> null
                                            }
                                        Box(
                                            modifier =
                                                if (highlight != null) {
                                                    Modifier.matchTint(highlight, isFirstInGroup)
                                                } else {
                                                    Modifier
                                                },
                                        ) {
                                            SwipeToReply(onReply = {
                                                editingMessage = null
                                                replyingTo = msg
                                            }) {
                                                MessageRow(
                                                    msg = msg,
                                                    senderPhotoUrl = graphProfilePhotoUrl(msg.senderObjectId),
                                                    isFirstInGroup = isFirstInGroup,
                                                    onImageClick = { url -> fullscreenImageUrl = url },
                                                    onLongClick = { actionTargetMessage = msg },
                                                    onReactionClick = { viewModel.toggleReaction(currentChat?.id ?: "", msg, it) },
                                                )
                                            }
                                        }
                                    }

                                    if (prevMsgDate != msgDate) {
                                        item(key = "date-$msgDate", contentType = "dateSeparator") {
                                            DateSeparator(msgDate)
                                        }
                                    }
                                }

                                item { Spacer(Modifier.height(8.dp)) }

                                // Last in a reversed list, so it sits above the oldest message. Rows added
                                // here do not move the ones on screen: the list keeps its place from the bottom.
                                if (loadingOlder || !hasOlder) {
                                    item(key = "older-header", contentType = "olderHeader") {
                                        OlderMessagesHeader(loading = loadingOlder)
                                    }
                                }
                            }

                            androidx.compose.animation.AnimatedVisibility(
                                visible = showScrollToBottom,
                                modifier =
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(16.dp),
                                enter = fadeIn() + scaleIn(),
                                exit = fadeOut() + scaleOut(),
                            ) {
                                SmallFloatingActionButton(
                                    onClick = { scope.launch { listState.animateScrollToStart() } },
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    elevation =
                                        FloatingActionButtonDefaults.elevation(
                                            defaultElevation = 3.dp,
                                        ),
                                ) {
                                    Icon(
                                        Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Scroll to bottom",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                    // Rows are costly to build, so they wait for the slide to end. A skeleton is cheap,
                    // and stands in for them meanwhile, and on a first opening while the server answers.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !showMessages,
                        enter = fadeIn(),
                        exit = fadeOut(tween(durationMillis = 250)),
                    ) {
                        ChatSkeleton(Modifier.padding(top = innerPadding.calculateTopPadding()))
                    }
                }
            }

            AnimatedVisibility(
                visible = mentionSuggestions.isNotEmpty(),
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            ) {
                MentionSuggestionsPopup(
                    suggestions = mentionSuggestions,
                    onSelect = { target ->
                        val match = MENTION_TRIGGER_REGEX.find(inputText)
                        if (match != null) {
                            val prefixEnd = match.range.first + (if (inputText[match.range.first] == '@') 0 else 1)
                            inputText = inputText.substring(0, prefixEnd) + "@${target.displayName} "
                        } else {
                            inputText = "$inputText@${target.displayName} "
                        }
                        selectedMentions = (selectedMentions + target).distinctBy { it.mri }
                        viewModel.clearMentionSuggestions()
                    },
                )
            }

            AnimatedVisibility(
                visible = pendingAttachments.isNotEmpty(),
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            ) {
                PendingAttachmentsStrip(
                    attachments = pendingAttachments,
                    isUploading = isUploadingMedia,
                    onRemove = { att -> pendingAttachments = pendingAttachments.filterNot { it.uri == att.uri } },
                )
            }

            AnimatedVisibility(
                visible = editingMessage != null,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            ) {
                editingMessage?.let { msg ->
                    EditBanner(
                        message = msg,
                        onDismiss = {
                            editingMessage = null
                            inputText = ""
                            selectedMentions = emptyList()
                        },
                    )
                }
            }

            AnimatedVisibility(
                visible = replyingTo != null && editingMessage == null,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            ) {
                lastReplyTarget?.let { msg ->
                    ReplyBanner(
                        message = msg,
                        onDismiss = { replyingTo = null },
                    )
                }
            }

            MessageInput(
                value = inputText,
                onValueChange = { inputText = it },
                canSend = (inputText.isNotBlank() || pendingAttachments.isNotEmpty()) && !isUploadingMedia,
                isEditing = editingMessage != null,
                isUploading = isUploadingMedia,
                onPickImage = { imagePicker.launch("image/*") },
                onPickFile = { filePicker.launch(arrayOf("*/*")) },
                onSend = {
                    val chatId = chat?.id ?: return@MessageInput
                    val editing = editingMessage
                    if (editing != null) {
                        if (inputText.isNotBlank()) {
                            viewModel.editMessage(chatId, editing, inputText)
                            editingMessage = null
                            inputText = ""
                            selectedMentions = emptyList()
                        }
                    } else if (inputText.isNotBlank() || pendingAttachments.isNotEmpty()) {
                        viewModel.sendMessage(
                            chatId = chatId,
                            content = inputText,
                            replyTo = replyingTo,
                            mentions = selectedMentions,
                            attachments = pendingAttachments,
                        )
                        inputText = ""
                        replyingTo = null
                        pendingAttachments = emptyList()
                        selectedMentions = emptyList()
                    }
                },
                hazeState = hazeState,
            )
        }
    }

    LaunchedEffect(viewModel) { viewModel.actionError.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }
    actionTargetMessage?.let { target ->
        val canModify = target.isFromMe && !target.id.startsWith("local-")
        MessageActionsSheet(
            message = target,
            onReact = {
                viewModel.toggleReaction(chat?.id ?: "", target, it)
                actionTargetMessage = null
            },
            onReply = {
                editingMessage = null
                replyingTo = target
                actionTargetMessage = null
            },
            onCopy = {
                val clip = ClipData.newPlainText("message", target.content)
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(clip)
                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                actionTargetMessage = null
            },
            onEdit =
                if (target.canEdit()) {
                    {
                        replyingTo = null
                        pendingAttachments = emptyList()
                        editingMessage = target
                        inputText = target.content
                        actionTargetMessage = null
                    }
                } else {
                    null
                },
            onDelete =
                if (canModify) {
                    {
                        deletingMessage = target
                        actionTargetMessage = null
                    }
                } else {
                    null
                },
            onDismiss = { actionTargetMessage = null },
        )
    }

    deletingMessage?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingMessage = null },
            title = { Text("Delete message?") },
            text = { Text("This message will be deleted for everyone in this chat.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteMessage(chat?.id ?: "", target)
                        deletingMessage = null
                    },
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingMessage = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    // Fullscreen image viewer
    if (fullscreenImageUrl != null) {
        ImageViewer(
            imageUrl = fullscreenImageUrl!!,
            onDismiss = { fullscreenImageUrl = null },
        )
    }
}

@Composable
private fun MessageInput(
    value: String,
    onValueChange: (String) -> Unit,
    canSend: Boolean,
    isEditing: Boolean,
    isUploading: Boolean,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onSend: () -> Unit,
    hazeState: HazeState,
) {
    var attachMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .hazeBlur(input = HazeInput.Backdrop(hazeState), style = CupertinoMaterials.regular())
                .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isEditing) {
            Box {
                IconButton(
                    onClick = { attachMenuOpen = true },
                    enabled = !isUploading,
                ) {
                    Icon(
                        Icons.Default.AttachFile,
                        contentDescription = "Attach photo or file",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = attachMenuOpen,
                    onDismissRequest = { attachMenuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Photo / Image") },
                        leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                        onClick = {
                            attachMenuOpen = false
                            onPickImage()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("File") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null) },
                        onClick = {
                            attachMenuOpen = false
                            onPickFile()
                        },
                    )
                }
            }
        }
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            placeholder = {
                Text(
                    if (isEditing) "Edit message" else "Type a message",
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            },
            shape = RoundedCornerShape(24.dp),
            colors =
                TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            maxLines = 5,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.None),
            keyboardActions = KeyboardActions.Default,
        )
        Spacer(Modifier.width(6.dp))
        SmallFloatingActionButton(
            onClick = { if (canSend) onSend() },
            containerColor =
                if (canSend) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
            contentColor =
                if (canSend) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                },
            shape = CircleShape,
            elevation =
                FloatingActionButtonDefaults.elevation(
                    defaultElevation = 0.dp,
                    pressedElevation = 0.dp,
                ),
        ) {
            if (isUploading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Icon(
                    if (isEditing) Icons.Default.Check else Icons.AutoMirrored.Filled.Send,
                    contentDescription = if (isEditing) "Save" else "Send",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun queryDisplayNameAndSize(
    context: Context,
    uri: Uri,
    fallback: String,
): Pair<String, Long> {
    var name = fallback
    var size = 0L
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
        }
    }
    return name to size
}

private val MENTION_TRIGGER_REGEX = Regex("(?:^|\\s)@([^\\s@]{0,30})$")

// The row has more space above than below, so the tint is drawn with the same margin on both
// sides of the content. Drawing it, instead of padding the row, keeps the list from moving.
private fun Modifier.matchTint(
    color: Color,
    isFirstInGroup: Boolean,
) = drawBehind {
    val top = (messageRowTopPadding(isFirstInGroup) - MATCH_TINT_MARGIN).toPx()
    val bottom = size.height + (MATCH_TINT_MARGIN - MESSAGE_ROW_BOTTOM_PADDING).toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(0f, top),
        size = Size(size.width, bottom - top),
        cornerRadius = CornerRadius(12.dp.toPx()),
    )
}

private val MATCH_TINT_MARGIN = 6.dp
