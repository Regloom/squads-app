package com.squads.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MailApi
    @Inject
    constructor(
        private val api: TeamsApiClient,
    ) {
        suspend fun getMailFolders(): List<MailFolder> {
            if (api.isDemoMode) return api.mockRepository.getMailFolders()
            val url = "$GRAPH_BASE/me/mailFolders?\$top=50"
            val arr = JSONObject(api.graphGet(url)).optJSONArray("value") ?: return emptyList()
            return arr.objects().map { f ->
                MailFolder(
                    id = f.optString("id"),
                    displayName = f.optString("displayName"),
                    unreadItemCount = f.optInt("unreadItemCount", 0),
                )
            }
        }

        suspend fun getMailPage(
            limit: Int = 25,
            folderId: String? = null,
            nextLink: String? = null,
        ): MailPage {
            if (api.isDemoMode) {
                return MailPage(
                    messages = if (nextLink == null) api.mockRepository.getMail(folderId) else emptyList(),
                    nextLink = null,
                )
            }
            val url =
                if (nextLink != null) {
                    require(isAllowedGraphUrl(nextLink)) { "Unexpected mail nextLink host" }
                    nextLink
                } else {
                    val base =
                        if (folderId != null) {
                            "$GRAPH_BASE/me/mailFolders/$folderId/messages"
                        } else {
                            "$GRAPH_BASE/me/messages"
                        }
                    "$base?\$top=$limit&\$orderby=receivedDateTime desc&\$select=$LIST_FIELDS,body"
                }
            val page = JSONObject(api.graphGet(url))
            val arr = page.getJSONArray("value")
            val next = page.optString("@odata.nextLink", "").takeIf { it.isNotEmpty() }
            require(next == null || isAllowedGraphUrl(next)) { "Unexpected mail nextLink host" }
            return MailPage(
                messages = arr.objects().map { parseMailMessage(it, folderId ?: "") },
                nextLink = next,
            )
        }

        /** Searches every folder on the server. Graph sorts the results by date sent, newest first. */
        suspend fun searchMail(
            query: String,
            limit: Int = 25,
        ): List<MailMessage> {
            if (api.isDemoMode) return api.mockRepository.searchMail(query)
            val url = mailSearchUrl(query, limit) ?: return emptyList()
            val arr = JSONObject(api.graphGet(url)).optJSONArray("value") ?: return emptyList()
            return arr.objects().map { parseMailMessage(it) }
        }

        suspend fun getMailDetail(messageId: String): MailMessage {
            if (api.isDemoMode) return api.mockRepository.getMailDetail(messageId)
            // Expanding all contentBytes here would buffer even large downloadable files as Base64.
            val url = "$GRAPH_BASE/me/messages/$messageId"
            val json = JSONObject(api.graphGet("$url?\$expand=attachments(\$select=id,name,size,contentType,isInline)"))
            val mail = parseMailMessage(json)
            val attachmentsArr = json.optJSONArray("attachments") ?: return mail
            return resolveAttachments(mail, attachmentsArr) { id ->
                JSONObject(api.graphGet("$url/attachments/$id"))
            }
        }

        suspend fun downloadAttachment(
            messageId: String,
            attachmentId: String,
            destination: OutputStream,
        ) {
            if (api.isDemoMode) {
                destination.write("Demo attachment content".toByteArray())
                return
            }
            val url = "$GRAPH_BASE/me/messages/$messageId/attachments/$attachmentId/\$value"
            api.graphRequest("GET", url, destination = destination)
        }

        suspend fun setRead(
            messageId: String,
            isRead: Boolean,
        ) {
            if (api.isDemoMode) {
                api.mockRepository.setMailRead(messageId, isRead)
                return
            }
            val payload = JSONObject().put("isRead", isRead).toString()
            api.graphRequest("PATCH", "$GRAPH_BASE/me/messages/$messageId", payload)
        }

        suspend fun setFlagged(
            messageId: String,
            isFlagged: Boolean,
        ) {
            if (api.isDemoMode) {
                api.mockRepository.setMailFlagged(messageId, isFlagged)
                return
            }
            val flagStatus = if (isFlagged) "flagged" else "notFlagged"
            val payload = JSONObject().put("flag", JSONObject().put("flagStatus", flagStatus)).toString()
            api.graphRequest("PATCH", "$GRAPH_BASE/me/messages/$messageId", payload)
        }

        suspend fun deleteMessage(messageId: String) {
            if (api.isDemoMode) {
                api.mockRepository.deleteMail(messageId)
                return
            }
            api.graphRequest("DELETE", "$GRAPH_BASE/me/messages/$messageId")
        }

        suspend fun moveMessage(
            messageId: String,
            destinationFolderId: String,
        ) {
            if (api.isDemoMode) {
                api.mockRepository.moveMail(messageId, destinationFolderId)
                return
            }
            val payload = JSONObject().put("destinationId", destinationFolderId).toString()
            api.graphPost("$GRAPH_BASE/me/messages/$messageId/move", payload)
        }

        suspend fun createDraft(
            to: List<String>,
            cc: List<String>,
            bcc: List<String>,
            subject: String,
            bodyHtml: String,
        ): MailMessage {
            if (api.isDemoMode) {
                return api.mockRepository.createDraft(to, cc, bcc, subject, bodyHtml)
            }
            val payload = buildDraftPayload(to, cc, bcc, subject, bodyHtml)
            val response = api.graphPost("$GRAPH_BASE/me/messages", payload)
            return parseMailMessage(JSONObject(response))
        }

        suspend fun updateDraft(
            draftId: String,
            to: List<String>,
            cc: List<String>,
            bcc: List<String>,
            subject: String,
            bodyHtml: String,
        ): MailMessage {
            if (api.isDemoMode) {
                return api.mockRepository.updateDraft(draftId, to, cc, bcc, subject, bodyHtml)
            }
            val payload = buildDraftPayload(to, cc, bcc, subject, bodyHtml)
            val response = api.graphRequest("PATCH", "$GRAPH_BASE/me/messages/$draftId", payload).decodeToString()
            return parseMailMessage(JSONObject(response))
        }

        suspend fun createReplyDraft(
            messageId: String,
            replyAll: Boolean,
        ): MailMessage {
            if (api.isDemoMode) {
                return api.mockRepository.createReplyOrForwardDraft(messageId, replyAll = replyAll, forward = false)
            }
            val action = if (replyAll) "createReplyAll" else "createReply"
            val response = api.graphPost("$GRAPH_BASE/me/messages/$messageId/$action", "{}")
            return parseMailMessage(JSONObject(response))
        }

        suspend fun createForwardDraft(messageId: String): MailMessage {
            if (api.isDemoMode) {
                return api.mockRepository.createReplyOrForwardDraft(messageId, replyAll = false, forward = true)
            }
            val response = api.graphPost("$GRAPH_BASE/me/messages/$messageId/createForward", "{}")
            return parseMailMessage(JSONObject(response))
        }

        suspend fun addAttachment(
            messageId: String,
            name: String,
            contentType: String,
            bytes: ByteArray,
        ) {
            if (api.isDemoMode) return
            if (bytes.size <= SMALL_ATTACHMENT_MAX_BYTES) {
                val payload = buildSmallAttachmentPayload(name, contentType, bytes)
                api.graphPost("$GRAPH_BASE/me/messages/$messageId/attachments", payload)
            } else {
                uploadLargeAttachment(messageId, name, contentType, bytes)
            }
        }

        private suspend fun uploadLargeAttachment(
            messageId: String,
            name: String,
            contentType: String,
            bytes: ByteArray,
        ) {
            val sessionPayload =
                JSONObject()
                    .put(
                        "AttachmentItem",
                        JSONObject()
                            .put("attachmentType", "file")
                            .put("name", name)
                            .put("size", bytes.size.toLong())
                            .put("contentType", contentType),
                    ).toString()
            val sessionJson =
                JSONObject(api.graphPost("$GRAPH_BASE/me/messages/$messageId/attachments/createUploadSession", sessionPayload))
            val uploadUrl = sessionJson.optString("uploadUrl")
            require(uploadUrl.startsWith("https://")) { "Invalid attachment uploadUrl" }

            var offset = 0
            val total = bytes.size
            while (offset < total) {
                val endExclusive = (offset + UPLOAD_CHUNK_BYTES).coerceAtMost(total)
                val chunk = bytes.copyOfRange(offset, endExclusive)
                val rangeHeader = "bytes $offset-${endExclusive - 1}/$total"
                api.putBytes(
                    url = uploadUrl,
                    bytes = chunk,
                    contentType = "application/octet-stream",
                    headers = mapOf("Content-Range" to rangeHeader),
                )
                offset = endExclusive
            }
        }

        suspend fun sendDraft(draftId: String) {
            if (api.isDemoMode) {
                api.mockRepository.sendDraft(draftId)
                return
            }
            api.graphPost("$GRAPH_BASE/me/messages/$draftId/send", "")
        }

        suspend fun searchRecipients(query: String): List<MailRecipientSuggestion> {
            val term = query.replace(SEARCH_SPECIAL, " ").trim()
            if (term.length < 2) return emptyList()
            if (api.isDemoMode) return api.mockRepository.searchRecipients(term)

            val peopleResults =
                try {
                    val url =
                        "$GRAPH_BASE/me/people"
                            .toHttpUrl()
                            .newBuilder()
                            .addQueryParameter("\$search", "\"$term\"")
                            .addQueryParameter("\$top", "8")
                            .addQueryParameter("\$select", "displayName,scoredEmailAddresses")
                            .build()
                            .toString()
                    val arr = JSONObject(api.graphGet(url)).optJSONArray("value") ?: JSONArray()
                    arr.objects().mapNotNull { person ->
                        val address =
                            person
                                .optJSONArray("scoredEmailAddresses")
                                ?.optJSONObject(0)
                                ?.optString("address", "")
                                ?.takeIf { it.isNotBlank() }
                                ?: return@mapNotNull null
                        val name = person.optString("displayName", "").ifBlank { address }
                        MailRecipientSuggestion(name = name, address = address)
                    }
                } catch (_: Exception) {
                    emptyList()
                }

            if (peopleResults.isNotEmpty()) return peopleResults.distinctBy { it.address.lowercase() }

            return try {
                val escaped = term.replace("'", "''")
                val filter = "startswith(displayName,'$escaped') or startswith(mail,'$escaped')"
                val url =
                    "$GRAPH_BASE/users"
                        .toHttpUrl()
                        .newBuilder()
                        .addQueryParameter("\$filter", filter)
                        .addQueryParameter("\$top", "8")
                        .addQueryParameter("\$select", "displayName,mail")
                        .build()
                        .toString()
                val arr = JSONObject(api.graphGet(url)).optJSONArray("value") ?: JSONArray()
                arr.objects().mapNotNull { user ->
                    val address = user.optString("mail", "").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val name = user.optString("displayName", "").ifBlank { address }
                    MailRecipientSuggestion(name = name, address = address)
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        suspend fun wellKnownFolderId(name: String): String {
            if (api.isDemoMode) return name
            val json = JSONObject(api.graphGet("$GRAPH_BASE/me/mailFolders/$name?\$select=id"))
            return json.getString("id").also { require(it.isNotBlank()) }
        }

        suspend fun getInboxFolderId(): String? =
            try {
                wellKnownFolderId("inbox")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }

        suspend fun getGraphToken(): String? = api.getHomeGraphToken()

        companion object {
            private const val GRAPH_BASE = "https://graph.microsoft.com/v1.0"
            private const val SMALL_ATTACHMENT_MAX_BYTES = 3 * 1024 * 1024
            private const val UPLOAD_CHUNK_BYTES = 3 * 1024 * 1024 + 256 * 1024 // 3.25 MB (multiple of 320 KiB)
            private const val MAX_PARALLEL_INLINE = 4
            private const val BLANK_IMAGE = "data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"

            // Only where an image is loaded: "CID:12345" in the text of an email is not an image.
            private val CID_REGEX =
                Regex(
                    """(\b(?:src|background)\s*=\s*["']?|url\(\s*["']?)cid:([^"'\s)>]+)""",
                    RegexOption.IGNORE_CASE,
                )
            private val SEARCH_SPECIAL = Regex("""["\\]""")
            private const val LIST_FIELDS =
                "id,subject,bodyPreview,from,toRecipients,ccRecipients,receivedDateTime,isRead,isDraft,flag,hasAttachments,importance,parentFolderId,conversationId"
            private const val SEARCH_FIELDS = LIST_FIELDS

            internal fun isAllowedGraphUrl(url: String): Boolean = url.startsWith("https://graph.microsoft.com/")

            internal fun parseMailMessage(
                m: JSONObject,
                folderId: String = "",
            ): MailMessage {
                val from = m.optJSONObject("from")?.optJSONObject("emailAddress")
                val toList = parseRecipients(m.optJSONArray("toRecipients"))
                val ccList = parseRecipients(m.optJSONArray("ccRecipients"))
                val bccList = parseRecipients(m.optJSONArray("bccRecipients"))
                val flagStatus = m.optJSONObject("flag")?.optString("flagStatus", "") ?: ""

                return MailMessage(
                    id = m.optString("id"),
                    subject = m.optString("subject", "(No subject)"),
                    bodyPreview = m.optString("bodyPreview", ""),
                    body = m.optJSONObject("body")?.optString("content", "") ?: "",
                    fromName = from?.optString("name", "Unknown") ?: "Unknown",
                    fromAddress = from?.optString("address", "") ?: "",
                    toRecipients = toList,
                    ccRecipients = ccList,
                    bccRecipients = bccList,
                    receivedDateTime = parseTimestamp(m.optString("receivedDateTime", "")),
                    isRead = m.optBoolean("isRead", true),
                    isDraft = m.optBoolean("isDraft", false),
                    isFlagged = flagStatus.equals("flagged", ignoreCase = true),
                    hasAttachments = m.optBoolean("hasAttachments", false),
                    importance = MailImportance.fromString(m.optString("importance", "normal")),
                    folderId = m.optString("parentFolderId", folderId),
                    conversationId = m.optString("conversationId", ""),
                )
            }

            internal suspend fun resolveAttachments(
                mail: MailMessage,
                attachmentsArr: JSONArray,
                loadInline: suspend (String) -> JSONObject,
            ): MailMessage {
                val referenced = CID_REGEX.findAll(mail.body).map { it.groupValues[2] }.toSet()
                val files =
                    attachmentsArr.objects().filter { isFileAttachment(it) && it.str("id").isNotBlank() }
                // Pick what to fetch first, in mail order, so the size budget does not depend on timing.
                var inlineBudget = 4L * 1024 * 1024
                val toFetch =
                    if (referenced.isEmpty()) {
                        emptySet()
                    } else {
                        files
                            .filter { att ->
                                val size = att.optLong("size", 0L)
                                // Some clients label body images application/octet-stream, so the type is not checked.
                                (att.optBoolean("isInline") && size in 1..inlineBudget).also { if (it) inlineBudget -= size }
                            }.map { it.str("id") }
                            .toSet()
                    }
                val gate = Semaphore(MAX_PARALLEL_INLINE)
                val fetched =
                    coroutineScope {
                        toFetch
                            .map { id ->
                                async {
                                    gate.withPermit {
                                        id to
                                            try {
                                                loadInline(id)
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (_: Exception) {
                                                null
                                            }
                                    }
                                }
                            }.awaitAll()
                            .toMap()
                    }
                val cidMap = mutableMapOf<String, String>()
                val visibleAttachments = mutableListOf<MailAttachment>()
                for (att in files) {
                    val attId = att.str("id")
                    val contentType = att.str("contentType", "application/octet-stream")
                    val inline = fetched[attId]
                    val cid = inline?.str("contentId")?.trim('<', '>')
                    val bytes = inline?.str("contentBytes")
                    if (cid != null && cid in referenced && !bytes.isNullOrEmpty()) {
                        cidMap[cid] = "data:$contentType;base64,$bytes"
                        continue
                    }
                    visibleAttachments +=
                        MailAttachment(
                            id = attId,
                            name = att.optString("name", "Attachment"),
                            contentType = contentType,
                            size = att.optLong("size", 0L),
                            isInline = false,
                        )
                }
                // An image left unresolved (too large, or failed to load) stays a chip; a blank pixel avoids a broken icon.
                val body =
                    if (referenced.isEmpty()) {
                        mail.body
                    } else {
                        CID_REGEX.replace(mail.body) { match ->
                            match.groupValues[1] + (cidMap[match.groupValues[2]] ?: BLANK_IMAGE)
                        }
                    }
                return mail.copy(body = body, attachments = visibleAttachments)
            }

            private fun parseRecipients(arr: JSONArray?): List<String> =
                (arr ?: JSONArray())
                    .objects()
                    .mapNotNull { it.optJSONObject("emailAddress")?.optString("address", "")?.takeIf { addr -> addr.isNotEmpty() } }

            internal fun buildDraftPayload(
                to: List<String>,
                cc: List<String>,
                bcc: List<String>,
                subject: String,
                bodyHtml: String,
            ): String =
                JSONObject()
                    .apply {
                        put("subject", subject)
                        put(
                            "body",
                            JSONObject()
                                .put("contentType", "HTML")
                                .put("content", bodyHtml),
                        )
                        put("toRecipients", recipientsJsonArray(to))
                        put("ccRecipients", recipientsJsonArray(cc))
                        put("bccRecipients", recipientsJsonArray(bcc))
                    }.toString()

            internal fun buildSmallAttachmentPayload(
                name: String,
                contentType: String,
                bytes: ByteArray,
            ): String =
                JSONObject()
                    .apply {
                        put("@odata.type", "#microsoft.graph.fileAttachment")
                        put("name", name)
                        put("contentType", contentType)
                        put("contentBytes", Base64.getEncoder().encodeToString(bytes))
                    }.toString()

            private fun recipientsJsonArray(addresses: List<String>): JSONArray =
                JSONArray().apply {
                    addresses
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .forEach { addr ->
                            put(JSONObject().put("emailAddress", JSONObject().put("address", addr)))
                        }
                }

            internal fun combineBodyWithQuote(
                userText: String,
                quotedHtml: String,
            ): String {
                val escaped =
                    userText
                        .replace("&", "&amp;")
                        .replace("<", "&lt;")
                        .replace(">", "&gt;")
                        .replace("\n", "<br/>")
                return if (quotedHtml.isBlank()) {
                    "<div>$escaped</div>"
                } else {
                    "<div>$escaped</div><br/>$quotedHtml"
                }
            }

            internal fun isFileAttachment(attachment: JSONObject): Boolean =
                attachment.optString("@odata.type") == "#microsoft.graph.fileAttachment"

            // Null when nothing is left to search. Quotes and backslashes are dropped:
            // the whole term sits inside one pair of quotes.
            internal fun mailSearchUrl(
                query: String,
                limit: Int,
            ): String? {
                val term = query.replace(SEARCH_SPECIAL, " ").trim()
                if (term.isEmpty()) return null
                return "$GRAPH_BASE/me/messages"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("\$search", "\"$term\"")
                    .addQueryParameter("\$top", limit.toString())
                    .addQueryParameter("\$select", SEARCH_FIELDS)
                    .build()
                    .toString()
            }
        }
    }
