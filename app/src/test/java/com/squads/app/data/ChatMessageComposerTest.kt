package com.squads.app.data

import org.json.JSONArray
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
            )
        val composed = ChatMessageComposer.compose(text = "Check this", images = listOf(img))
        assertEquals(listOf("0-weu-d1-abc123"), composed.amsReferences)
        assertEquals(listOf(img.url), composed.imageUrls)
        assertTrue(composed.html.contains("<p>Check this</p>"))
        assertTrue(composed.html.contains("itemtype=\"http://schema.skype.com/AMSImage\""))
        assertTrue(composed.html.contains("itemid=\"0-weu-d1-abc123\""))
        assertEquals("Check this [Image]", composed.plainText)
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
}
