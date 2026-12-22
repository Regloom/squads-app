package com.squads.app.data

import com.squads.app.data.calendar.CalendarChange
import com.squads.app.data.calendar.parseCalendarItems
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CalendarApi
    @Inject
    constructor(
        private val api: TeamsApiClient,
    ) {
        suspend fun getEvents(
            days: Int,
            startDate: LocalDate = LocalDate.now(),
        ): List<CalendarEvent> {
            if (api.isDemoMode) return if (days <= 1) api.mockRepository.getTodayEvents() else api.mockRepository.getWeekEvents()
            val zone = ZoneId.of("UTC")
            val start = startDate.atStartOfDay(zone).format(DateTimeFormatter.ISO_INSTANT)
            val end = startDate.plusDays(days.toLong()).atStartOfDay(zone).format(DateTimeFormatter.ISO_INSTANT)

            val url =
                "${GRAPH_PREFIX}v1.0/me/calendarView" +
                    "?startDateTime=$start&endDateTime=$end&\$orderby=start/dateTime&\$top=50"
            val arr = JSONObject(api.graphGet(url)).optJSONArray("value") ?: return emptyList()

            return arr.objects().map { parseCalendarEvent(it) }
        }

        suspend fun respondToEvent(
            eventId: String,
            response: EventResponse,
            comment: String = "",
        ) {
            if (api.isDemoMode) return
            val url = "${GRAPH_PREFIX}v1.0/me/events/$eventId/${response.graphAction}"
            api.graphPost(url, buildRespondPayload(comment))
        }

        suspend fun createEvent(
            subject: String,
            start: LocalDateTime,
            end: LocalDateTime,
            isAllDay: Boolean = false,
            location: String? = null,
            attendeeEmails: List<String> = emptyList(),
            isOnlineMeeting: Boolean = true,
            body: String = "",
        ): CalendarEvent {
            if (api.isDemoMode) {
                return CalendarEvent(
                    id = "ev-${System.currentTimeMillis()}",
                    subject = subject,
                    startTime = start,
                    endTime = end,
                    location = location?.ifBlank { null },
                    organizerName = "You",
                    isOnlineMeeting = isOnlineMeeting,
                    meetingUrl = if (isOnlineMeeting) "https://teams.microsoft.com/l/meetup-join/demo" else null,
                    isAllDay = isAllDay,
                    responseStatus = "organizer",
                    attendees = attendeeEmails.map { EventAttendee(name = it, email = it, response = "none") },
                )
            }
            val payload =
                buildCreateEventPayload(
                    subject = subject,
                    start = start,
                    end = end,
                    isAllDay = isAllDay,
                    location = location,
                    attendeeEmails = attendeeEmails,
                    isOnlineMeeting = isOnlineMeeting,
                    body = body,
                    zone = ZoneId.systemDefault(),
                )
            val response = api.graphPost("${GRAPH_PREFIX}v1.0/me/events", payload)
            return parseCalendarEvent(JSONObject(response))
        }

        suspend fun deleteEvent(eventId: String) {
            if (api.isDemoMode) return
            api.graphRequest("DELETE", "${GRAPH_PREFIX}v1.0/me/events/$eventId")
        }

        /**
         * Changes to the calendar since [deltaLink], or every event in [from]..[to] when it is null.
         * Throws [HttpException] with code 410 when Graph has dropped the delta state.
         */
        suspend fun getEventChanges(
            deltaLink: String?,
            from: Instant,
            to: Instant,
        ): EventChanges {
            check(!api.isDemoMode) { "No calendar sync in demo mode" }
            var url =
                deltaLink ?: (
                    "${GRAPH_PREFIX}v1.0/me/calendarView/delta" +
                        "?startDateTime=${DateTimeFormatter.ISO_INSTANT.format(from)}" +
                        "&endDateTime=${DateTimeFormatter.ISO_INSTANT.format(to)}"
                )
            val items = mutableListOf<JSONObject>()
            repeat(MAX_DELTA_PAGES) {
                // The next link comes from the response, so never send our token anywhere else.
                require(url.startsWith(GRAPH_PREFIX)) { "Unexpected delta link host" }
                val page = JSONObject(api.graphGet(url, DELTA_HEADERS))
                items += (page.optJSONArray("value") ?: JSONArray()).objects()
                val next = page.str("@odata.nextLink")
                if (next.isEmpty()) {
                    val newDeltaLink = page.str("@odata.deltaLink")
                    check(newDeltaLink.isNotEmpty()) { "Graph sent no delta link" }
                    val parsed = parseCalendarItems(items)
                    return EventChanges(parsed.changes, newDeltaLink, parsed.needsFullSync)
                }
                url = next
            }
            error("Too many delta pages")
        }

        companion object {
            private const val GRAPH_PREFIX = "https://graph.microsoft.com/"
            private const val MAX_DELTA_PAGES = 100
            private val DELTA_HEADERS = mapOf("Prefer" to "outlook.timezone=\"UTC\", odata.maxpagesize=100")
            private val GRAPH_DATETIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

            internal fun parseCalendarEvent(e: JSONObject): CalendarEvent {
                val organizer = e.optJSONObject("organizer")?.optJSONObject("emailAddress")
                val attendees =
                    (e.optJSONArray("attendees") ?: JSONArray()).objects().map { a ->
                        val email = a.optJSONObject("emailAddress")
                        EventAttendee(
                            name = email?.optString("name", "") ?: "",
                            email = email?.optString("address", "") ?: "",
                            response = a.optJSONObject("status")?.optString("response", "none") ?: "none",
                        )
                    }

                return CalendarEvent(
                    id = e.optString("id"),
                    subject = e.optString("subject", "(No subject)"),
                    startTime = parseTimestamp(e.optJSONObject("start")?.optString("dateTime", "") ?: ""),
                    endTime = parseTimestamp(e.optJSONObject("end")?.optString("dateTime", "") ?: ""),
                    location = e.optJSONObject("location")?.optString("displayName", "")?.ifEmpty { null },
                    organizerName = organizer?.optString("name", "Unknown") ?: "Unknown",
                    isOnlineMeeting = e.optBoolean("isOnlineMeeting", false),
                    meetingUrl = e.optJSONObject("onlineMeeting")?.optString("joinUrl", "")?.ifEmpty { null },
                    isAllDay = e.optBoolean("isAllDay", false),
                    isCancelled = e.optBoolean("isCancelled", false),
                    responseStatus = e.optJSONObject("responseStatus")?.optString("response", "none") ?: "none",
                    attendees = attendees,
                )
            }

            internal fun buildRespondPayload(comment: String = ""): String =
                JSONObject()
                    .apply {
                        put("sendResponse", true)
                        if (comment.isNotBlank()) put("comment", comment)
                    }.toString()

            internal fun buildCreateEventPayload(
                subject: String,
                start: LocalDateTime,
                end: LocalDateTime,
                isAllDay: Boolean,
                location: String?,
                attendeeEmails: List<String>,
                isOnlineMeeting: Boolean,
                body: String,
                zone: ZoneId = ZoneOffset.UTC,
            ): String {
                val startUtc = start.atZone(zone).withZoneSameInstant(ZoneOffset.UTC).format(GRAPH_DATETIME_FORMATTER)
                val endUtc = end.atZone(zone).withZoneSameInstant(ZoneOffset.UTC).format(GRAPH_DATETIME_FORMATTER)

                return JSONObject()
                    .apply {
                        put("subject", subject)
                        put("isAllDay", isAllDay)
                        put("start", JSONObject().put("dateTime", startUtc).put("timeZone", "UTC"))
                        put("end", JSONObject().put("dateTime", endUtc).put("timeZone", "UTC"))
                        if (!location.isNullOrBlank()) {
                            put("location", JSONObject().put("displayName", location.trim()))
                        }
                        if (body.isNotBlank()) {
                            put(
                                "body",
                                JSONObject()
                                    .put("contentType", "Text")
                                    .put("content", body),
                            )
                        }
                        if (attendeeEmails.isNotEmpty()) {
                            put(
                                "attendees",
                                JSONArray().apply {
                                    attendeeEmails
                                        .map { it.trim() }
                                        .filter { it.isNotEmpty() }
                                        .forEach { email ->
                                            put(
                                                JSONObject()
                                                    .put("type", "required")
                                                    .put("emailAddress", JSONObject().put("address", email)),
                                            )
                                        }
                                },
                            )
                        }
                        if (isOnlineMeeting) {
                            put("isOnlineMeeting", true)
                            put("onlineMeetingProvider", "teamsForBusiness")
                        }
                    }.toString()
            }
        }
    }

data class EventChanges(
    val changes: List<CalendarChange>,
    val deltaLink: String,
    val needsFullSync: Boolean = false,
)
