package com.squads.app.ui.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.squads.app.data.MailRecipientSuggestion
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val CREATE_DATE_FORMAT = DateTimeFormatter.ofPattern("EEE, MMM d")
private val CREATE_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateEventSheet(
    suggestions: List<MailRecipientSuggestion>,
    isCreating: Boolean,
    onSearchAttendees: (String) -> Unit,
    onClearSuggestions: () -> Unit,
    onCreate: (
        subject: String,
        start: LocalDateTime,
        end: LocalDateTime,
        location: String?,
        attendees: List<String>,
        isOnlineMeeting: Boolean,
        body: String,
    ) -> Unit,
) {
    val defaultStart =
        remember {
            val now = LocalTime.now()
            val nextHour = (now.hour + 1).coerceAtMost(22)
            LocalTime.of(nextHour, 0)
        }

    var subject by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var startTime by remember { mutableStateOf(defaultStart) }
    var durationMinutes by remember { mutableIntStateOf(30) }
    var isOnlineMeeting by remember { mutableStateOf(true) }
    var location by remember { mutableStateOf("") }
    var attendees by remember { mutableStateOf<List<String>>(emptyList()) }
    var attendeeInput by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }

    val startDateTime = LocalDateTime.of(date, startTime)
    val endDateTime = startDateTime.plusMinutes(durationMinutes.toLong())

    fun addPendingAttendee() {
        val cleaned = attendeeInput.trim()
        if (cleaned.contains('@') && cleaned.length >= 3) {
            attendees = (attendees + cleaned).distinct()
            attendeeInput = ""
            onClearSuggestions()
        }
    }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        Text(
            "New meeting",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )

        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = subject,
            onValueChange = { subject = it },
            label = { Text("Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(12.dp))

        // Date selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Date", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { date = date.minusDays(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous day")
                }
                Text(date.format(CREATE_DATE_FORMAT), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                IconButton(onClick = { date = date.plusDays(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next day")
                }
            }
        }

        // Start time selector (30-min increments)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Start", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { startTime = startTime.minusMinutes(30) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Earlier")
                }
                Text(
                    "${startDateTime.format(CREATE_TIME_FORMAT)} – ${endDateTime.format(CREATE_TIME_FORMAT)}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                IconButton(onClick = { startTime = startTime.plusMinutes(30) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Later")
                }
            }
        }

        // Duration chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(15, 30, 60, 90).forEach { mins ->
                FilterChip(
                    selected = durationMinutes == mins,
                    onClick = { durationMinutes = mins },
                    label = {
                        Text(
                            if (mins < 60) {
                                "${mins}m"
                            } else if (mins == 60) {
                                "1h"
                            } else {
                                "1.5h"
                            },
                        )
                    },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Online Teams meeting toggle
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Videocam, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text("Teams meeting", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = isOnlineMeeting, onCheckedChange = { isOnlineMeeting = it })
        }

        Spacer(Modifier.height(8.dp))

        // Attendees
        if (attendees.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            ) {
                attendees.forEach { email ->
                    InputChip(
                        selected = false,
                        onClick = {},
                        label = { Text(email) },
                        trailingIcon = {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Remove $email",
                                modifier = Modifier.size(16.dp).clickable { attendees = attendees - email },
                            )
                        },
                    )
                }
            }
        }

        OutlinedTextField(
            value = attendeeInput,
            onValueChange = {
                attendeeInput = it
                onSearchAttendees(it)
            },
            label = { Text("Invite people (email)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { addPendingAttendee() }),
            modifier = Modifier.fillMaxWidth(),
        )

        if (suggestions.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) {
                Column {
                    suggestions.take(4).forEach { item ->
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        attendees = (attendees + item.address).distinct()
                                        attendeeInput = ""
                                        onClearSuggestions()
                                    }.padding(horizontal = 14.dp, vertical = 8.dp),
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

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = location,
            onValueChange = { location = it },
            label = { Text("Location (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = body,
            onValueChange = { body = it },
            label = { Text("Notes (optional)") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(20.dp))

        Button(
            onClick = {
                addPendingAttendee()
                onCreate(
                    subject.ifBlank { "(No title)" },
                    startDateTime,
                    endDateTime,
                    location.ifBlank { null },
                    attendees,
                    isOnlineMeeting,
                    body,
                )
            },
            enabled = subject.isNotBlank() && !isCreating,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (isCreating) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text("Create meeting")
        }

        Spacer(Modifier.height(24.dp))
    }
}
