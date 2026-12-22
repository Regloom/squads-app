package com.squads.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ChatMessageComposerTest {
    @Test
    fun `buildTextAndMentions replaces mentions with Teams spans and JSON entries`() {
        val targets =
            listOf(
                MentionTarget("8:orgid:u1", "Alex"),
                MentionTarget("8:orgid:u2", "Alex Smith"),
            )
        val (html, mentions) = ChatMessageComposer.buildTextAndMentions("Hi @Alex Smith & @Alex!", targets)
        assertEquals(
            "Hi <span itemtype=\"http://schema.skype.com/Mention\" id=\"0\">Alex Smith</span> &amp; " +
                "<span itemtype=\"http://schema.skype.com/Mention\" id=\"1\">Alex</span>!",
            html,
        )
        assertEquals(2, mentions.length())
        assertEquals("8:orgid:u2", mentions.getJSONObject(0).getString("mri"))
        assertEquals(0, mentions.getJSONObject(0).getInt("id"))
        assertEquals("8:orgid:u1", mentions.getJSONObject(1).getString("mri"))
        assertEquals(1, mentions.getJSONObject(1).getInt("id"))
    }

    @Test
    fun `compose builds inline AMS image HTML and amsReferences`() {
        val img =
            AmsUploadedImage(
                objectId = "0-weu-d1-abc123",
                url = "https://eu-prod.asyncgw.teams.microsoft.com/v1/objects/0-weu-d1-abc123/views/imgpsh_fullsize",
                filename = "screenshot.png",
                width = 1920,
                height = 1080,
            )
        val composed = ChatMessageComposer.compose(text = "Check this", images = listOf(img))
        assertEquals(listOf("0-weu-d1-abc123"), composed.amsReferences)
        assertEquals(listOf(img.url), composed.imageUrls)
        assertTrue(composed.html.contains("<p>Check this</p>"))
        assertTrue(composed.html.contains("itemtype=\"http://schema.skype.com/AMSImage\""))
        assertTrue(composed.html.contains("itemid=\"0-weu-d1-abc123\""))
        assertEquals("Check this [Image]", composed.plainText)
        assertTrue(composed.html.contains("width=\"1920\" height=\"1080\""))
    }

    @Test
    fun `compose builds OneDrive file JSON and link HTML`() {
        val file =
            UploadedChatFile(
                itemId = "ITEM-42",
                filename = "report.pdf",
                fileType = "pdf",
                webUrl = "https://tenant-my.sharepoint.com/personal/user/Documents/report.pdf",
                shareUrl = "https://tenant-my.sharepoint.com/:b:/g/personal/share-link",
                sizeBytes = 2048,
            )
        val composed = ChatMessageComposer.compose(text = "", files = listOf(file))
        val filesArr = JSONArray(composed.filesJson)
        assertEquals(1, filesArr.length())
        val entry = filesArr.getJSONObject(0)
        assertEquals("ITEM-42", entry.getString("id"))
        assertEquals("report.pdf", entry.getString("fileName"))
        assertEquals("pdf", entry.getString("fileType"))
        assertEquals("https://tenant-my.sharepoint.com", entry.getString("baseUrl"))
        assertEquals(file.shareUrl, entry.getString("objectUrl"))
        assertTrue(composed.html.contains("href=\"${file.shareUrl}\""))
        assertEquals("[File: report.pdf]", composed.plainText)
    }

    @Test
    fun `policy flag with multiple files leaves the clean file accessible`() {
        val files =
            JSONArray()
                .put(JSONObject().put("fileName", "good.pdf").put("objectUrl", "https://example.org/good.pdf"))
                .put(JSONObject().put("fileName", "bad.png").put("fileType", "png").put("isMalware", true))
        val props = JSONObject().put("files", files).put("policy_violation", "blocked")
        val (plain, html) = ChatMessageComposer.parseNonImageFiles(props)
        assertTrue(plain.contains("bad.png (blocked by security policy)"))
        assertTrue(html.contains("href=\"https://example.org/good.pdf\""))
    }

    @Test
    fun `escaped SharePoint links are not repeated`() {
        val file = JSONObject().put("objectUrl", "https://example.org/file?a=1&b=2")
        val props = JSONObject().put("files", JSONArray().put(file))
        val html = """<a href="https://example.org/file?a=1&amp;b=2">Report</a>"""
        assertEquals("" to "", ChatMessageComposer.parseNonImageFiles(props, html))
    }

    @Test
    fun `blocked image with a preview gets a warning`() {
        val file = JSONObject("""{"fileType":"png","state":"blocked","filePreview":{"previewUrl":"https://example.org/p"}}""")
        val props = JSONObject().put("files", JSONArray().put(file))
        assertTrue(ChatMessageComposer.isBlockedFile(file, props, 1))
        assertTrue(ChatMessageComposer.parseNonImageFiles(props).first.contains("blocked by security policy"))
    }
}
