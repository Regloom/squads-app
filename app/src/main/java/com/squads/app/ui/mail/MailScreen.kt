package com.squads.app.ui.mail

import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.ReplyAll
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OutlinedFlag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.squads.app.R
import com.squads.app.data.MailAttachment
import com.squads.app.data.MailFolder
import com.squads.app.data.MailImportance
import com.squads.app.data.MailMessage
import com.squads.app.data.graphProfilePhotoUrl
import com.squads.app.data.toRelativeTime
import com.squads.app.ui.components.Avatar
import com.squads.app.ui.components.GlassHeaderScaffold
import com.squads.app.ui.components.ImportanceBadge
import com.squads.app.ui.components.KeepAtTopOnPrepend
import com.squads.app.ui.components.ListSkeleton
import com.squads.app.ui.components.ScreenHeader
import com.squads.app.ui.components.ScrollToTopOnTabReselect
import com.squads.app.ui.components.UnreadBadge
import com.squads.app.ui.components.rememberShowSkeleton
import com.squads.app.ui.navigation.MailList
import com.squads.app.ui.theme.BottomNavHeight
import com.squads.app.viewmodel.MailViewModel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun MailScreen(
    viewModel: MailViewModel = hiltViewModel(),
    onMailClick: () -> Unit = {},
    onComposeClick: (mode: String, referenceMailId: String?) -> Unit = { _, _ -> },
) {
    val messages by viewModel.messages.collectAsState()
    val folders by viewModel.folders.collectAsState()
    val currentFolderId by viewModel.currentFolderId.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val isLoadingMore by viewModel.isLoadingMore.collectAsState()
    val hasMore by viewModel.hasMore.collectAsState()
    val foldersLoading by viewModel.foldersLoading.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.statusMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        viewModel.onAppResumed()
    }

    MailListScreen(
        messages = messages,
        folders = folders,
        foldersLoading = foldersLoading,
        isLoading = isLoading || foldersLoading,
        isLoadingMore = isLoadingMore,
        hasMore = hasMore,
        currentFolderId = currentFolderId,
        snackbarHostState = snackbarHostState,
        onFolderClick = { viewModel.switchFolder(it) },
        onRefresh = { viewModel.refreshMail(forceRefresh = true) },
        onLoadMore = { viewModel.loadMore() },
        onToggleRead = { viewModel.toggleRead(it) },
        onArchive = { viewModel.archiveMail(it) },
        onComposeClick = { onComposeClick("new", null) },
        onMailClick = { mail ->
            if (mail.isDraft) {
                onComposeClick("draft", mail.id)
            } else {
                viewModel.selectMail(mail)
                onMailClick()
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MailListScreen(
    messages: List<MailMessage>,
    folders: List<MailFolder>,
    foldersLoading: Boolean,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    currentFolderId: String?,
    snackbarHostState: SnackbarHostState,
    onFolderClick: (String) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onToggleRead: (MailMessage) -> Unit,
    onArchive: (MailMessage) -> Unit,
    onComposeClick: () -> Unit,
    onMailClick: (MailMessage) -> Unit,
) {
    val systemNavInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val listState = rememberLazyListState()
    ScrollToTopOnTabReselect(MailList, listState)
    val showSkeleton = rememberShowSkeleton(isEmpty = messages.isEmpty(), isLoading = isLoading)
    KeepAtTopOnPrepend(listState, messages.firstOrNull()?.id)

    // Infinite scroll trigger when nearing the end of loaded messages
    val shouldLoadMore by remember(hasMore, isLoadingMore, isLoading) {
        derivedStateOf {
            if (!hasMore || isLoadingMore || isLoading) return@derivedStateOf false
            val lastVisible =
                listState.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 5
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        GlassHeaderScaffold(
            scrolled = listState.canScrollBackward,
            header = {
                ScreenHeader("Mail")
                // Keep the chip row while folders load and once any folder exists, so the header height stays the same.
                if (folders.isNotEmpty() || foldersLoading) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (folders.isEmpty()) {
                            item {
                                // The hidden chip gives the row the exact height of real chips.
                                Box(contentAlignment = Alignment.CenterStart) {
                                    FilterChip(
                                        selected = false,
                                        onClick = {},
                                        enabled = false,
                                        label = { Text("Inbox") },
                                        modifier = Modifier.alpha(0f).clearAndSetSemantics {},
                                    )
                                    FolderChipsSkeleton()
                                }
                            }
                        }
                        items(folders, key = { it.id }) { folder ->
                            val chipLabel =
                                if (folder.unreadItemCount > 0) {
                                    "${folder.displayName} (${folder.unreadItemCount})"
                                } else {
                                    folder.displayName
                                }
                            FilterChip(
                                selected = folder.id == currentFolderId,
                                onClick = { onFolderClick(folder.id) },
                                label = { Text(chipLabel) },
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            },
        ) { padding ->
            if (showSkeleton) {
                ListSkeleton(PaddingValues(top = padding.calculateTopPadding()))
                return@GlassHeaderScaffold
            }
            PullToRefreshBox(
                isRefreshing = isLoading && messages.isNotEmpty(),
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding =
                        PaddingValues(
                            top = padding.calculateTopPadding(),
                            bottom = BottomNavHeight + systemNavInset + 80.dp,
                        ),
                ) {
                    items(messages, key = { it.id }, contentType = { "mail" }) { mail ->
                        SwipeableMailRow(
                            mail = mail,
                            onClick = { onMailClick(mail) },
                            onToggleRead = { onToggleRead(mail) },
                            onArchive = { onArchive(mail) },
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 76.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                    if (isLoadingMore) {
                        item(key = "loading-more") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onComposeClick,
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = BottomNavHeight + systemNavInset + 16.dp),
        ) {
            Icon(Icons.Default.Edit, contentDescription = "Compose email")
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = BottomNavHeight + systemNavInset + 8.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableMailRow(
    mail: MailMessage,
    onClick: () -> Unit,
    onToggleRead: () -> Unit,
    onArchive: () -> Unit,
) {
    val currentMail by rememberUpdatedState(mail)
    val dismissState =
        rememberSwipeToDismissBoxState(
            confirmValueChange = { value ->
                when (value) {
                    SwipeToDismissBoxValue.StartToEnd -> {
                        onToggleRead()
                        false
                    }
                    SwipeToDismissBoxValue.EndToStart -> {
                        onArchive()
                        true
                    }
                    SwipeToDismissBoxValue.Settled -> false
                }
            },
        )

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val bgColor =
                when (direction) {
                    SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.primaryContainer
                    SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.tertiaryContainer
                    SwipeToDismissBoxValue.Settled -> Color.Transparent
                }
            val alignment =
                if (direction == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd
            Box(
                modifier = Modifier.fillMaxSize().background(bgColor).padding(horizontal = 24.dp),
                contentAlignment = alignment,
            ) {
                when (direction) {
                    SwipeToDismissBoxValue.StartToEnd -> {
                        Icon(
                            if (currentMail.isRead) Icons.Default.MarkEmailUnread else Icons.Default.MarkEmailRead,
                            contentDescription = "Toggle read",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    SwipeToDismissBoxValue.EndToStart -> {
                        Icon(
                            Icons.Default.Archive,
                            contentDescription = "Archive",
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                    SwipeToDismissBoxValue.Settled -> Unit
                }
            }
        },
    ) {
        Surface(color = MaterialTheme.colorScheme.background) {
            MailRow(mail = mail, onClick = onClick)
        }
    }
}

@Composable
private fun MailRow(
    mail: MailMessage,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Avatar(name = mail.fromName, photoUrl = graphProfilePhotoUrl(mail.fromAddress))

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    if (mail.isDraft) {
                        Text(
                            text = "[Draft] ",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = mail.fromName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (!mail.isRead) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (mail.hasAttachments) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            painterResource(R.drawable.ic_paperclip),
                            contentDescription = null,
                            modifier = Modifier.height(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (mail.isFlagged) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.Default.Flag,
                            contentDescription = "Flagged",
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = mail.receivedDateTime.toRelativeTime(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                ImportanceBadge(mail.importance)
                if (mail.importance == MailImportance.HIGH) Spacer(Modifier.width(6.dp))
                Text(
                    text = mail.subject,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (!mail.isRead) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = mail.bodyPreview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!mail.isRead) {
                    Spacer(Modifier.width(8.dp))
                    UnreadBadge()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MailDetailScreen(
    mail: MailMessage,
    onBack: () -> Unit,
    isBodyLoading: Boolean = false,
    httpClient: OkHttpClient? = null,
    authToken: String? = null,
    folders: List<MailFolder> = emptyList(),
    downloadingAttachmentId: String? = null,
    onReply: () -> Unit = {},
    onReplyAll: () -> Unit = {},
    onForward: () -> Unit = {},
    onToggleRead: () -> Unit = {},
    onToggleFlag: () -> Unit = {},
    onArchive: () -> Unit = {},
    needsDeleteConfirmation: suspend () -> Boolean?,
    onDelete: (Boolean) -> Unit,
    onMoveToFolder: (String) -> Unit = {},
    onAttachmentClick: (MailAttachment) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var checkingDelete by remember(mail.id) { mutableStateOf(false) }
    var confirmDelete by remember(mail.id) { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete permanently?") },
            text = { Text("This email will be permanently deleted. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(true)
                }) { Text("Delete permanently") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    var menuExpanded by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showRecipients by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(mail.subject, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_left), contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onToggleFlag) {
                        Icon(
                            if (mail.isFlagged) Icons.Default.Flag else Icons.Default.OutlinedFlag,
                            contentDescription = if (mail.isFlagged) "Remove flag" else "Flag",
                            tint = if (mail.isFlagged) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(onClick = onArchive) {
                        Icon(painterResource(R.drawable.ic_archive), contentDescription = "Archive")
                    }
                    IconButton(
                        enabled = !checkingDelete,
                        onClick = {
                            if (!checkingDelete) {
                                checkingDelete = true
                                scope.launch {
                                    when (needsDeleteConfirmation()) {
                                        true -> confirmDelete = true
                                        false -> onDelete(false)
                                        null -> Unit
                                    }
                                    checkingDelete = false
                                }
                            }
                        },
                    ) {
                        Icon(painterResource(R.drawable.ic_trash), contentDescription = "Delete")
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More actions")
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text(if (mail.isRead) "Mark as unread" else "Mark as read") },
                                leadingIcon = {
                                    Icon(
                                        if (mail.isRead) Icons.Default.MarkEmailUnread else Icons.Default.MarkEmailRead,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onToggleRead()
                                },
                            )
                            if (folders.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Move to folder") },
                                    leadingIcon = { Icon(Icons.Default.DriveFileMove, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        showMoveDialog = true
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 2.dp) {
                Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        TextButton(onClick = onReply) {
                            Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reply")
                        }
                        TextButton(onClick = onReplyAll) {
                            Icon(Icons.AutoMirrored.Filled.ReplyAll, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reply all")
                        }
                        TextButton(onClick = onForward) {
                            Icon(Icons.AutoMirrored.Filled.Forward, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Forward")
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable { showRecipients = !showRecipients }
                        .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(name = mail.fromName, size = 40.dp, photoUrl = graphProfilePhotoUrl(mail.fromAddress))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(mail.fromName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            mail.fromAddress,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        mail.receivedDateTime.toRelativeTime(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (showRecipients && (mail.toRecipients.isNotEmpty() || mail.ccRecipients.isNotEmpty())) {
                    Spacer(Modifier.height(8.dp))
                    if (mail.toRecipients.isNotEmpty()) {
                        Text(
                            text = "To: ${mail.toRecipients.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (mail.ccRecipients.isNotEmpty()) {
                        Text(
                            text = "Cc: ${mail.ccRecipients.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (mail.attachments.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(mail.attachments, key = { it.id }) { att ->
                            val isDownloading = downloadingAttachmentId == att.id
                            val sizeLabel = MailAttachmentHelper.formatSize(att.size)
                            val text = if (sizeLabel.isNotEmpty()) "${att.name} · $sizeLabel" else att.name
                            AssistChip(
                                onClick = { onAttachmentClick(att) },
                                label = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = {
                                    if (isDownloading) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(
                                            painterResource(R.drawable.ic_paperclip),
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
            }

            when {
                isBodyLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        LoadingIndicator()
                    }
                }
                mail.body.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "No content",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    // Keyed on the mail id so every mail, or the same one reopened, starts blocked.
                    var allowRemote by remember(mail.id) { mutableStateOf(false) }
                    // The scan shows the bar on the first frame. The WebView report only adds it
                    // later for a resource the scan missed.
                    val scanFoundRemote = remember(mail.body) { hasBlockableRemoteContent(mailBodyContent(mail.body)) }
                    var webViewBlockedRemote by remember(mail.id, mail.body) { mutableStateOf(false) }
                    if (!allowRemote && (scanFoundRemote || webViewBlockedRemote)) {
                        RemoteImagesBar(onShow = { allowRemote = true })
                    }
                    MailBodyWebView(
                        html = mail.body,
                        allowRemote = allowRemote,
                        onRemoteBlocked = { webViewBlockedRemote = true },
                        httpClient = httpClient,
                        authToken = authToken,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    if (showMoveDialog) {
        AlertDialog(
            onDismissRequest = { showMoveDialog = false },
            title = { Text("Move to folder") },
            text = {
                Column {
                    folders.forEach { folder ->
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showMoveDialog = false
                                        onMoveToFolder(folder.id)
                                    }.padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(folder.displayName, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMoveDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun MailBodyWebView(
    html: String,
    allowRemote: Boolean,
    onRemoteBlocked: () -> Unit,
    modifier: Modifier = Modifier,
    httpClient: OkHttpClient? = null,
    authToken: String? = null,
) {
    // The WebView client lives as long as the view and reads these from its own thread.
    val remoteAllowed = remember { AtomicBoolean(allowRemote) }
    val currentOnRemoteBlocked by rememberUpdatedState(onRemoteBlocked)
    val currentHttpClient by rememberUpdatedState(httpClient)
    val currentAuthToken by rememberUpdatedState(authToken)
    val textColor = MaterialTheme.colorScheme.onBackground
    val bgColor = MaterialTheme.colorScheme.background
    val linkColor = MaterialTheme.colorScheme.primary
    val textHex = remember(textColor) { textColor.toHex() }
    val bgHex = remember(bgColor) { bgColor.toHex() }
    val linkHex = remember(linkColor) { linkColor.toHex() }
    val bgArgb = remember(bgColor) { bgColor.toArgb() }

    val bodyContent = remember(html) { stripResourceHints(mailBodyContent(html)) }

    val styledHtml =
        remember(bodyContent, textHex, bgHex, linkHex) {
            """
            <html><head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0">
            <meta http-equiv="x-dns-prefetch-control" content="off">
            <style>
                body { color: $textHex !important; background: $bgHex !important; font-family: sans-serif; font-size: 15px; line-height: 1.5; padding: 16px; padding-bottom: 64px; margin: 0; word-wrap: break-word; }
                * { color: inherit !important; background-color: transparent !important; }
                a { color: $linkHex !important; }
                img { max-width: 100% !important; height: auto !important; }
                table { max-width: 100%; overflow-x: auto; }
                pre, code { white-space: pre-wrap; max-width: 100%; }
            </style>
            </head><body>$bodyContent</body></html>
            """.trimIndent()
        }

    // Android can crash when it draws a new WebView while the page slides, so it is built after the slide in
    // and hidden as soon as the page leaves.
    val navTransition = LocalNavAnimatedContentScope.current.transition
    val settled = navTransition.currentState == EnterExitState.Visible && navTransition.targetState == EnterExitState.Visible
    var built by remember { mutableStateOf(false) }
    if (settled) built = true
    if (!built) return

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(bgArgb)
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                webViewClient =
                    object : WebViewClient() {
                        override fun onPageFinished(
                            view: WebView?,
                            url: String?,
                        ) {
                            view?.clearHistory()
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean {
                            if (request == null) return true
                            val uri = request.url ?: return true
                            // Without a tap, the mail itself started it (a meta refresh, for example).
                            if (request.hasGesture()) openExternalLink(ctx, uri)
                            return true
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): WebResourceResponse? {
                            val url = request?.url?.toString() ?: return null
                            when (mailResourceAction(url, remoteAllowed.get())) {
                                MailResourceAction.ALLOW -> return null
                                MailResourceAction.BLOCK -> {
                                    view?.post { currentOnRemoteBlocked() }
                                    return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                                }
                                MailResourceAction.DENY -> {
                                    return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                                }
                                MailResourceAction.LOAD_WITH_GRAPH_TOKEN -> Unit
                            }
                            val client = currentHttpClient ?: return null
                            val token = currentAuthToken ?: return null
                            return try {
                                val okhttpRequest =
                                    okhttp3.Request
                                        .Builder()
                                        .url(url)
                                        .header("Authorization", "Bearer $token")
                                        .build()
                                val response = client.newCall(okhttpRequest).execute()
                                if (!response.isSuccessful) {
                                    response.close()
                                    return null
                                }
                                val contentType = response.header("Content-Type")?.substringBefore(";") ?: "image/png"
                                WebResourceResponse(contentType, "UTF-8", response.body.byteStream())
                            } catch (_: Exception) {
                                null
                            }
                        }
                    }
                // The first load happens in update, which always runs after factory.
            }
        },
        update = { webView ->
            webView.visibility = if (settled) View.VISIBLE else View.INVISIBLE
            webView.setBackgroundColor(bgArgb)
            val loadKey = styledHtml to allowRemote
            if (webView.tag != loadKey) {
                webView.tag = loadKey
                remoteAllowed.set(allowRemote)
                webView.loadDataWithBaseURL(null, styledHtml, "text/html", "UTF-8", null)
            }
        },
        onRelease = { it.destroy() },
        modifier = modifier,
    )
}

@Composable
private fun RemoteImagesBar(onShow: () -> Unit) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Images are hidden",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onShow) {
            Text("Show images")
        }
    }
    HorizontalDivider()
}

private fun Color.toHex(): String = String.format("#%06X", toArgb() and 0xFFFFFF)

private val BODY_TAG_REGEX = Regex("""<body[^>]*>([\s\S]*)</body>""", RegexOption.IGNORE_CASE)

// The WebView shows only what is inside <body>, so the <head> of the mail never loads.
private fun mailBodyContent(html: String): String =
    BODY_TAG_REGEX
        .find(html)
        ?.groupValues
        ?.get(1)
        ?.trim() ?: html

// Grey chip shapes that hold the folder row's place while the folders load.
@Composable
private fun FolderChipsSkeleton(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.surfaceContainerHigh
    Row(modifier) {
        listOf(64.dp, 92.dp, 72.dp, 108.dp).forEach { width ->
            Box(
                Modifier
                    .width(width)
                    .height(32.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(color),
            )
            Spacer(Modifier.width(8.dp))
        }
    }
}
