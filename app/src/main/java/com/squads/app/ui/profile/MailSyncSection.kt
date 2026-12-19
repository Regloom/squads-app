package com.squads.app.ui.profile

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.squads.app.data.toDateTimeString
import com.squads.app.viewmodel.MailSyncViewModel
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

@Composable
fun MailSyncSection(viewModel: MailSyncViewModel = hiltViewModel()) {
    val enabled by viewModel.enabled.collectAsState()
    val lastSyncAt by viewModel.lastSyncAt.collectAsState()
    val lastError by viewModel.lastError.collectAsState()
    var permissionRefused by remember { mutableStateOf(false) }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            permissionRefused = !granted
            if (granted) viewModel.enable()
        }

    Column(modifier = Modifier.padding(horizontal = 24.dp)) {
        Text(
            "Mail",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Background mail notifications", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text =
                        when {
                            !enabled -> "Checks your inbox every 15 minutes and alerts you when new emails arrive."
                            lastSyncAt == null -> "Waiting for the first check."
                            else -> "Last checked: ${lastSyncAt?.toEpochLocalDateTime()?.toDateTimeString()}"
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(16.dp))
            Switch(
                checked = enabled,
                onCheckedChange = { checked ->
                    when {
                        !checked -> viewModel.disable()
                        viewModel.hasPermission() -> viewModel.enable()
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else -> viewModel.enable()
                    }
                },
            )
        }
        val error =
            when {
                permissionRefused && !enabled -> "Notification permission was refused. Allow it in Android settings."
                enabled -> lastError
                else -> null
            }
        if (error != null) {
            Spacer(Modifier.height(4.dp))
            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

private fun Long.toEpochLocalDateTime(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())
