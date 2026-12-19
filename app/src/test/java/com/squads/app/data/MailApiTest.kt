package com.squads.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MailApiTest {
    @Test
    fun `buildDraftPayload serializes recipients subject and HTML body`() {
        val raw =
            MailApi.buildDraftPayload(
                to = listOf("alice@contoso.com", " "),
                cc = listOf("bob@contoso.com"),
                bcc = listOf("hidden@contoso.com"),
                subject = "Q4 Plan",
                bodyHtml = "<div>Hello</div>",
            )
        val json = JSONObject(raw)
        assertEquals("Q4 Plan", json.getString("subject"))
        assertEquals("HTML", json.getJSONObject("body").getString("contentType"))
        assertEquals("<div>Hello</div>", json.getJSONObject("body").getString("content"))
        assertEquals(1, json.getJSONArray("toRecipients").length())
        assertEquals(
            "alice@contoso.com",
            json
                .getJSONArray("toRecipients")
                .getJSONObject(0)
                .getJSONObject("emailAddress")
                .getString("address"),
        )
        assertEquals(
            "bob@contoso.com",
            json
                .getJSONArray("ccRecipients")
                .getJSONObject(0)
                .getJSONObject("emailAddress")
                .getString("address"),
        )
        assertEquals(
            "hidden@contoso.com",
            json
                .getJSONArray("bccRecipients")
                .getJSONObject(0)
                .getJSONObject("emailAddress")
                .getString("address"),
        )
    }

    @Test
    fun `buildSmallAttachmentPayload encodes bytes as base64 fileAttachment`() {
        val raw = MailApi.buildSmallAttachmentPayload("report.txt", "text/plain", "hello".toByteArray())
        val json = JSONObject(raw)
        assertEquals("#microsoft.graph.fileAttachment", json.getString("@odata.type"))
        assertEquals("report.txt", json.getString("name"))
        assertEquals("text/plain", json.getString("contentType"))
        assertEquals("aGVsbG8=", json.getString("contentBytes"))
    }

    @Test
    fun `combineBodyWithQuote escapes user text and appends quoted HTML`() {
        val html = MailApi.combineBodyWithQuote("Hi <Bob> &\nThanks", "<blockquote>Original</blockquote>")
        assertEquals("<div>Hi &lt;Bob&gt; &amp;<br/>Thanks</div><br/><blockquote>Original</blockquote>", html)
    }

    @Test
    fun `parseMailDetail separates inline CID images from downloadable attachments`() {
        val payload =
            JSONObject()
                .put("id", "m1")
                .put("subject", "Test")
                .put("bodyPreview", "Preview")
                .put("body", JSONObject().put("content", "<p><img src=\"cid:logo1\"/></p>"))
                .put("from", JSONObject().put("emailAddress", JSONObject().put("name", "Alice").put("address", "a@b.com")))
                .put("flag", JSONObject().put("flagStatus", "flagged"))
                .put("hasAttachments", true)
                .put(
                    "attachments",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("id", "inline1")
                                .put("name", "logo.png")
                                .put("contentType", "image/png")
                                .put("isInline", true)
                                .put("contentId", "logo1")
                                .put("contentBytes", "AAAA"),
                        ).put(
                            JSONObject()
                                .put("id", "file1")
                                .put("name", "invoice.pdf")
                                .put("contentType", "application/pdf")
                                .put("size", 12345L)
                                .put("isInline", false),
                        ),
                )

        val detail = MailApi.parseMailDetail(payload)
        assertTrue(detail.isFlagged)
        assertTrue(detail.body.contains("data:image/png;base64,AAAA"))
        assertEquals(1, detail.attachments.size)
        assertEquals("invoice.pdf", detail.attachments.first().name)
        assertEquals(12345L, detail.attachments.first().size)
    }

    @Test
    fun `isAllowedGraphUrl rejects non-graph hosts`() {
        assertTrue(MailApi.isAllowedGraphUrl("https://graph.microsoft.com/v1.0/me/messages?\$skip=25"))
        assertFalse(MailApi.isAllowedGraphUrl("https://evil.example.com/v1.0/me/messages"))
        assertFalse(MailApi.isAllowedGraphUrl("http://graph.microsoft.com/v1.0/me/messages"))
    }
}
