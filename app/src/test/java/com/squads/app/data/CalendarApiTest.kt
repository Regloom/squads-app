package com.squads.app.data

import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class CalendarApiTest {
    @Test
    fun `tentative action and refreshed response use different Graph values`() {
        assertEquals("tentativelyAccept", EventResponse.TENTATIVE.graphAction)
        assertEquals("tentativelyAccepted", EventResponse.TENTATIVE.statusValue)
    }

    @Test
    fun `buildRespondPayload sets sendResponse and optional comment`() {
        val noComment = JSONObject(CalendarApi.buildRespondPayload())
        assertTrue(noComment.getBoolean("sendResponse"))
        assertFalse(noComment.has("comment"))

        val withComment = JSONObject(CalendarApi.buildRespondPayload("See you there"))
        assertTrue(withComment.getBoolean("sendResponse"))
        assertEquals("See you there", withComment.getString("comment"))
    }

    @Test
    fun `buildCreateEventPayload formats UTC times attendees and Teams meeting provider`() {
        val raw =
            CalendarApi.buildCreateEventPayload(
                subject = "Architecture Sync",
                start = LocalDateTime.of(2026, 12, 20, 10, 0),
                end = LocalDateTime.of(2026, 12, 20, 10, 30),
                isAllDay = false,
                location = "Room 3B",
                attendeeEmails = listOf("alice@contoso.com", "bob@contoso.com"),
                isOnlineMeeting = true,
                body = "Discuss calling protocol",
                zone = ZoneOffset.UTC,
            )
        val json = JSONObject(raw)
        assertEquals("Architecture Sync", json.getString("subject"))
        assertEquals("2026-12-20T10:00:00", json.getJSONObject("start").getString("dateTime"))
        assertEquals("UTC", json.getJSONObject("start").getString("timeZone"))
        assertEquals("2026-12-20T10:30:00", json.getJSONObject("end").getString("dateTime"))
        assertEquals("Room 3B", json.getJSONObject("location").getString("displayName"))
        assertEquals("Discuss calling protocol", json.getJSONObject("body").getString("content"))
        assertEquals(2, json.getJSONArray("attendees").length())
        assertTrue(json.getBoolean("isOnlineMeeting"))
        assertEquals("teamsForBusiness", json.getString("onlineMeetingProvider"))
    }
}
