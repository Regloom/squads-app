package com.squads.app.ui.mail

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.squads.app.data.MailRecipientSuggestion
import com.squads.app.viewmodel.MailViewModel

private enum class ActiveRecipientField { TO, CC, BCC }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MailComposeScreen(
    viewModel: MailViewModel,
    mode: String,
    referenceMailId: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.composeState.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(mode, referenceMailId) {
        viewModel.startCompose(mode, referenceMailId)
    }

    var toInput by remember { mutableStateOf("") }
    var ccInput by remember { mutableStateOf("") }
    var bccInput by remember { mutableStateOf("") }
    var showCcBcc by remember(state.cc, state.bcc) { mutableStateOf(state.cc.isNotEmpty() || state.bcc.isNotEmpty()) }
    var activeField by remember { mutableStateOf(ActiveRecipientField.TO) }
    var showQuote by remember { mutableStateOf(false) }

    val attachLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            val picked = uris.mapNotNull { MailAttachmentHelper.inspectUri(context, it) }
            viewModel.addPendingAttachments(picked)
        }

    fun commitPendingInputs() {
        val toAdd = parseAddresses(toInput)
        if (toAdd.isNotEmpty()) {
            viewModel.updateComposeTo((state.to + toAdd).distinct())
            toInput = ""
        }
        val ccAdd = parseAddresses(ccInput)
        if (ccAdd.isNotEmpty()) {
            viewModel.updateComposeCc((state.cc + ccAdd).distinct())
            ccInput = ""
        }
        val bccAdd = parseAddresses(bccInput)
        if (bccAdd.isNotEmpty()) {
            viewModel.updateComposeBcc((state.bcc + bccAdd).distinct())
            bccInput = ""
        }
        viewModel.clearSuggestions()
    }

    val title =
        when (mode) {
            "reply" -> "Reply"
            "replyAll" -> "Reply all"
            "forward" -> "Forward"
            "draft" -> "Edit draft"
            else -> "New email"
        }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.clearCompose()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { attachLauncher.launch(arrayOf("*/*")) },
                        enabled = !state.isSending && !state.isPreparing,
                    ) {
                        Icon(Icons.Default.AttachFile, contentDescription = "Attach file")
                    }
                    IconButton(
                        onClick = {
                            commitPendingInputs()
                            viewModel.saveDraft(context)
                        },
                        enabled = !state.isSending && !state.isSavingDraft && !state.isPreparing,
                    ) {
                        if (state.isSavingDraft) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Save, contentDescription = "Save draft")
                        }
                    }
                    IconButton(
                        onClick = {
                            commitPendingInputs()
                            viewModel.sendCompose(context) { onBack() }
                        },
                        enabled = !state.isSending && !state.isSavingDraft && !state.isPreparing,
                    ) {
                        if (state.isSending) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (state.isPreparing) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
        ) {
            if (state.error != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = state.error!!,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }

            RecipientFieldRow(
                label = "To",
                recipients = state.to,
                input = toInput,
                onInputChange = { value ->
                    activeField = ActiveRecipientField.TO
                    val parsed = extractCompletedAddresses(value)
                    if (parsed.completed.isNotEmpty()) {
                        viewModel.updateComposeTo((state.to + parsed.completed).distinct())
                        toInput = parsed.remainder
                        viewModel.clearSuggestions()
                    } else {
                        toInput = value
                        viewModel.searchRecipients(value)
                    }
                },
                onAdd = {
                    val add = parseAddresses(toInput)
                    if (add.isNotEmpty()) {
                        viewModel.updateComposeTo((state.to + add).distinct())
                        toInput = ""
                        viewModel.clearSuggestions()
                    }
                },
                onRemove = { addr -> viewModel.updateComposeTo(state.to - addr) },
                trailing = {
                    IconButton(onClick = { showCcBcc = !showCcBcc }) {
                        Icon(
                            if (showCcBcc) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Toggle Cc and Bcc",
                        )
                    }
                },
            )
            HorizontalDivider()

            if (showCcBcc) {
                RecipientFieldRow(
                    label = "Cc",
                    recipients = state.cc,
                    input = ccInput,
                    onInputChange = { value ->
                        activeField = ActiveRecipientField.CC
                        val parsed = extractCompletedAddresses(value)
                        if (parsed.completed.isNotEmpty()) {
                            viewModel.updateComposeCc((state.cc + parsed.completed).distinct())
                            ccInput = parsed.remainder
                            viewModel.clearSuggestions()
                        } else {
                            ccInput = value
                            viewModel.searchRecipients(value)
                        }
                    },
                    onAdd = {
                        val add = parseAddresses(ccInput)
                        if (add.isNotEmpty()) {
                            viewModel.updateComposeCc((state.cc + add).distinct())
                            ccInput = ""
                            viewModel.clearSuggestions()
                        }
                    },
                    onRemove = { addr -> viewModel.updateComposeCc(state.cc - addr) },
                )
                HorizontalDivider()

                RecipientFieldRow(
                    label = "Bcc",
                    recipients = state.bcc,
                    input = bccInput,
                    onInputChange = { value ->
                        activeField = ActiveRecipientField.BCC
                        val parsed = extractCompletedAddresses(value)
                        if (parsed.completed.isNotEmpty()) {
                            viewModel.updateComposeBcc((state.bcc + parsed.completed).distinct())
                            bccInput = parsed.remainder
                            viewModel.clearSuggestions()
                        } else {
                            bccInput = value
                            viewModel.searchRecipients(value)
                        }
                    },
                    onAdd = {
                        val add = parseAddresses(bccInput)
                        if (add.isNotEmpty()) {
                            viewModel.updateComposeBcc((state.bcc + add).distinct())
                            bccInput = ""
                            viewModel.clearSuggestions()
                        }
                    },
                    onRemove = { addr -> viewModel.updateComposeBcc(state.bcc - addr) },
                )
                HorizontalDivider()
            }

            if (state.suggestions.isNotEmpty()) {
                RecipientSuggestionsList(
                    suggestions = state.suggestions,
                    onSelect = { suggestion ->
                        when (activeField) {
                            ActiveRecipientField.TO -> {
                                viewModel.updateComposeTo((state.to + suggestion.address).distinct())
                                toInput = ""
                            }
                            ActiveRecipientField.CC -> {
                                viewModel.updateComposeCc((state.cc + suggestion.address).distinct())
                                ccInput = ""
                            }
                            ActiveRecipientField.BCC -> {
                                viewModel.updateComposeBcc((state.bcc + suggestion.address).distinct())
                                bccInput = ""
                            }
                        }
                        viewModel.clearSuggestions()
                    },
                )
                HorizontalDivider()
            }

            // Subject field
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Subject",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(64.dp),
                )
                BasicTextField(
                    value = state.subject,
                    onValueChange = { viewModel.updateComposeSubject(it) },
                    singleLine = true,
                    textStyle =
                        MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (state.subject.isEmpty()) {
                            Text(
                                "Subject",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                        inner()
                    },
                )
            }
            HorizontalDivider()

            // Pending attachments
            if (state.attachments.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    state.attachments.forEach { att ->
                        val sizeText = MailAttachmentHelper.formatSize(att.size)
                        val label = if (sizeText.isNotEmpty()) "${att.name} ($sizeText)" else att.name
                        InputChip(
                            selected = false,
                            onClick = {},
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            trailingIcon = {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Remove attachment",
                                    modifier = Modifier.size(16.dp).clickable { viewModel.removePendingAttachment(att) },
                                )
                            },
                        )
                    }
                }
                HorizontalDivider()
            }

            // Body field
            BasicTextField(
                value = state.bodyText,
                onValueChange = { viewModel.updateComposeBody(it) },
                textStyle =
                    MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .height(220.dp),
                decorationBox = { inner ->
                    if (state.bodyText.isEmpty()) {
                        Text(
                            "Compose email",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                    }
                    inner()
                },
            )

            // Quoted text preview toggle for replies/forwards
            if (state.quotedHtml.isNotBlank()) {
                TextButton(
                    onClick = { showQuote = !showQuote },
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    Text(if (showQuote) "Hide quoted message" else "Show quoted message")
                }
                if (showQuote) {
                    val plainQuote =
                        remember(state.quotedHtml) {
                            state.quotedHtml
                                .replace(Regex("<[^>]+>"), " ")
                                .replace(Regex("\\s+"), " ")
                                .trim()
                        }
                    Text(
                        text = plainQuote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipientFieldRow(
    label: String,
    recipients: List<String>,
    input: String,
    onInputChange: (String) -> Unit,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(44.dp),
        )
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            recipients.forEach { addr ->
                InputChip(
                    selected = false,
                    onClick = {},
                    label = { Text(addr, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Remove $addr",
                            modifier = Modifier.size(16.dp).clickable { onRemove(addr) },
                        )
                    },
                )
            }
            BasicTextField(
                value = input,
                onValueChange = onInputChange,
                singleLine = true,
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Done,
                    ),
                keyboardActions = KeyboardActions(onDone = { onAdd() }),
                textStyle =
                    MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.padding(vertical = 8.dp).fillMaxWidth(),
                decorationBox = { inner ->
                    if (input.isEmpty() && recipients.isEmpty()) {
                        Text(
                            "Add recipients",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                    }
                    inner()
                },
            )
        }
        trailing?.invoke()
    }
}

@Composable
private fun RecipientSuggestionsList(
    suggestions: List<MailRecipientSuggestion>,
    onSelect: (MailRecipientSuggestion) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            suggestions.forEach { item ->
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(item) }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        item.address,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private data class ParsedInput(
    val completed: List<String>,
    val remainder: String,
)

private fun extractCompletedAddresses(raw: String): ParsedInput {
    if (!raw.contains(',') && !raw.contains(';') && !raw.contains('\n')) {
        return ParsedInput(emptyList(), raw)
    }
    val parts = raw.split(',', ';', '\n')
    val completed = parts.dropLast(1).map { it.trim() }.filter { it.contains('@') }
    return ParsedInput(completed, parts.last())
}

private fun parseAddresses(raw: String): List<String> =
    raw
        .split(',', ';', '\n', ' ')
        .map { it.trim() }
        .filter { it.contains('@') && it.length >= 3 }
