package com.squads.app.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.squads.app.auth.AuthManager
import com.squads.app.data.CalendarApi
import com.squads.app.data.CalendarEvent
import com.squads.app.data.EventResponse
import com.squads.app.data.MailApi
import com.squads.app.data.MailRecipientSuggestion
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject

@HiltViewModel
class CalendarViewModel
    @Inject
    constructor(
        private val calendarApi: CalendarApi,
        private val mailApi: MailApi,
        private val authManager: AuthManager,
    ) : ViewModel() {
        private val _showWeek = MutableStateFlow(false)
        val showWeek: StateFlow<Boolean> = _showWeek

        private val _weekOffset = MutableStateFlow(0)
        val weekOffset: StateFlow<Int> = _weekOffset

        private val _weekStartDate = MutableStateFlow(currentWeekStart(0))
        val weekStartDate: StateFlow<LocalDate> = _weekStartDate

        private val _events = MutableStateFlow<List<CalendarEvent>>(emptyList())
        val events: StateFlow<List<CalendarEvent>> = _events

        private val _selectedEvent = MutableStateFlow<CalendarEvent?>(null)
        val selectedEvent: StateFlow<CalendarEvent?> = _selectedEvent

        private val _isLoading = MutableStateFlow(false)
        val isLoading: StateFlow<Boolean> = _isLoading

        private val _isResponding = MutableStateFlow(false)
        val isResponding: StateFlow<Boolean> = _isResponding

        private val _isCreating = MutableStateFlow(false)
        val isCreating: StateFlow<Boolean> = _isCreating

        private val _attendeeSuggestions = MutableStateFlow<List<MailRecipientSuggestion>>(emptyList())
        val attendeeSuggestions: StateFlow<List<MailRecipientSuggestion>> = _attendeeSuggestions

        private val _error = MutableStateFlow<String?>(null)
        val error: StateFlow<String?> = _error

        private val _statusMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
        val statusMessage: SharedFlow<String> = _statusMessage

        private var lastLoadTime = 0L
        private val loads = LatestLoad(viewModelScope, _isLoading)
        private var lastLoadedForWeek: Boolean? = null
        private var lastLoadedWeekOffset: Int? = null
        private var attendeeSearchJob: Job? = null

        init {
            loadEvents()
            viewModelScope.launch {
                authManager.onSessionStart().collect {
                    lastLoadTime = 0L
                    lastLoadedForWeek = null
                    lastLoadedWeekOffset = null
                    _weekOffset.value = 0
                    _events.value = emptyList()
                    loadEvents(forceRefresh = true)
                }
            }
        }

        fun onAppResumed() {
            val now = System.currentTimeMillis()
            if (now - lastLoadTime < 5_000) return
            loadEvents(forceRefresh = true)
        }

        fun loadEvents(forceRefresh: Boolean = false) {
            val now = System.currentTimeMillis()
            val showWeekNow = _showWeek.value
            val offset = _weekOffset.value
            if (!forceRefresh &&
                _events.value.isNotEmpty() &&
                lastLoadedForWeek == showWeekNow &&
                lastLoadedWeekOffset == offset &&
                now - lastLoadTime < 60_000
            ) {
                return
            }

            // A newer load replaces the older one, so a slow Today load cannot overwrite the week.
            loads.launch {
                _error.value = null
                try {
                    val startDate =
                        if (showWeekNow) {
                            currentWeekStart(offset)
                        } else {
                            LocalDate.now()
                        }
                    _weekStartDate.value = currentWeekStart(offset)
                    _events.value = calendarApi.getEvents(if (showWeekNow) 7 else 1, startDate)
                    lastLoadTime = System.currentTimeMillis()
                    lastLoadedForWeek = showWeekNow
                    lastLoadedWeekOffset = offset
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _error.value = e.message
                }
            }
        }

        fun respondToEvent(
            event: CalendarEvent,
            response: EventResponse,
        ) {
            if (_isResponding.value) return
            viewModelScope.launch {
                _isResponding.value = true
                try {
                    calendarApi.respondToEvent(event.id, response)
                    val updated = event.copy(responseStatus = response.statusValue)
                    _events.value = _events.value.map { if (it.id == event.id) updated else it }
                    if (_selectedEvent.value?.id == event.id) _selectedEvent.value = updated
                    _statusMessage.tryEmit(
                        when (response) {
                            EventResponse.ACCEPT -> "Meeting accepted"
                            EventResponse.TENTATIVE -> "Marked as tentative"
                            EventResponse.DECLINE -> "Meeting declined"
                        },
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "RSVP failed", e)
                    _statusMessage.tryEmit("RSVP failed: ${e.message ?: "error"}")
                } finally {
                    _isResponding.value = false
                }
            }
        }

        fun createEvent(
            subject: String,
            start: LocalDateTime,
            end: LocalDateTime,
            location: String?,
            attendeeEmails: List<String>,
            isOnlineMeeting: Boolean,
            body: String,
            onCreated: () -> Unit,
        ) {
            if (_isCreating.value) return
            viewModelScope.launch {
                _isCreating.value = true
                try {
                    val created =
                        calendarApi.createEvent(
                            subject = subject.trim(),
                            start = start,
                            end = end,
                            location = location,
                            attendeeEmails = attendeeEmails,
                            isOnlineMeeting = isOnlineMeeting,
                            body = body,
                        )
                    _events.value = (_events.value + created).sortedBy { it.startTime }
                    _statusMessage.tryEmit("Event created")
                    loadEvents(forceRefresh = true)
                    onCreated()
                } catch (e: Exception) {
                    Log.w(TAG, "Create event failed", e)
                    _statusMessage.tryEmit("Could not create event: ${e.message ?: "error"}")
                } finally {
                    _isCreating.value = false
                }
            }
        }

        fun deleteEvent(event: CalendarEvent) {
            if (_isResponding.value) return
            viewModelScope.launch {
                _isResponding.value = true
                try {
                    calendarApi.deleteEvent(event.id)
                    _events.value = _events.value.filterNot { it.id == event.id }
                    if (_selectedEvent.value?.id == event.id) _selectedEvent.value = null
                    _statusMessage.tryEmit("Event deleted")
                } catch (e: Exception) {
                    Log.w(TAG, "Delete event failed", e)
                    _statusMessage.tryEmit("Delete failed: ${e.message ?: "error"}")
                } finally {
                    _isResponding.value = false
                }
            }
        }

        fun searchAttendees(query: String) {
            attendeeSearchJob?.cancel()
            if (query.trim().length < 2) {
                _attendeeSuggestions.value = emptyList()
                return
            }
            attendeeSearchJob =
                viewModelScope.launch {
                    delay(200)
                    try {
                        _attendeeSuggestions.value = mailApi.searchRecipients(query)
                    } catch (_: Exception) {
                        _attendeeSuggestions.value = emptyList()
                    }
                }
        }

        fun clearAttendeeSuggestions() {
            _attendeeSuggestions.value = emptyList()
        }

        fun toggleWeekView() {
            _showWeek.value = !_showWeek.value
            _weekOffset.value = 0
            _events.value = emptyList()
            loadEvents()
        }

        fun nextWeek() {
            _weekOffset.value++
            _events.value = emptyList()
            loadEvents()
        }

        fun previousWeek() {
            _weekOffset.value--
            _events.value = emptyList()
            loadEvents()
        }

        fun selectEvent(event: CalendarEvent) {
            _selectedEvent.value = event
        }

        fun dismissEvent() {
            _selectedEvent.value = null
        }

        companion object {
            private const val TAG = "CalendarViewModel"

            private fun currentWeekStart(offset: Int): LocalDate = LocalDate.now().with(DayOfWeek.MONDAY).plusWeeks(offset.toLong())
        }
    }
