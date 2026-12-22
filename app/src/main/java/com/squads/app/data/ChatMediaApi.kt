package com.squads.app.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.core.graphics.scale
import coil3.ImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Handles uploading chat images to Teams AMS (`pish/image`), uploading files to OneDrive
 * (`Microsoft Teams Chat Files`) with sharing links, and searching `@mention` targets.
 */
@Singleton
class ChatMediaApi
    @Inject
    constructor(
        private val api: TeamsApiClient,
        private val imageLoader: ImageLoader,
    ) {
        suspend fun uploadImage(
            conversationId: String,
            filename: String,
            context: Context,
            uri: Uri,
        ): AmsUploadedImage {
            val request =
                ImageRequest
                    .Builder(context)
                    .data(uri)
                    .size(MAX_EDGE, MAX_EDGE)
                    .scale(Scale.FIT)
                    .precision(Precision.INEXACT)
                    .allowHardware(false)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .build()
            val result = imageLoader.execute(request) as? SuccessResult ?: error("Could not decode image")
            val bitmap =
                withContext(Dispatchers.Default) {
                    val decoded = result.image.toBitmap()
                    val edge = maxOf(decoded.width, decoded.height)
                    if (edge <= MAX_EDGE) {
                        decoded
                    } else {
                        decoded.scale(
                            (decoded.width * MAX_EDGE / edge).coerceAtLeast(1),
                            (decoded.height * MAX_EDGE / edge).coerceAtLeast(1),
                        )
                    }
                }
            val safeName = filename.substringBeforeLast('.').ifBlank { "image" } + ".jpg"
            if (api.isDemoMode) {
                return AmsUploadedImage(
                    objectId = "demo-img-${System.currentTimeMillis()}",
                    url = uri.toString(),
                    filename = safeName,
                    width = bitmap.width,
                    height = bitmap.height,
                )
            }
            val bytes =
                withContext(Dispatchers.Default) {
                    val output = ByteArrayOutputStream()
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output))
                    check(output.size() <= 5 * 1024 * 1024) { "Image too large" }
                    output.toByteArray()
                }
            val createBody =
                JSONObject()
                    .put("type", "pish/image")
                    .put("permissions", JSONObject().put(conversationId, JSONArray().put("read")))
                    .put("sharingMode", "Inline")
                    .put("filename", safeName)
                    .toString()

            val (amsBase, objectId) = createAmsObject(createBody)
            val putUrl = "$amsBase/v1/objects/$objectId/content/imgpsh"
            putAmsBytes(putUrl, bytes)

            return AmsUploadedImage(
                objectId = objectId,
                url = "$amsBase/v1/objects/$objectId/views/imgpsh_fullsize",
                filename = safeName,
                width = bitmap.width,
                height = bitmap.height,
            )
        }

        private suspend fun createAmsObject(createBody: String): Pair<String, String> {
            repeat(2) { attempt ->
                val skypeToken = api.getSkypeToken(forceRefresh = attempt > 0)
                val amsBase = api.resolvedAmsBase()
                val (code, raw) = api.amsPostJson("$amsBase/v1/objects/", createBody, skypeToken)
                if (code == 401 && attempt == 0) {
                    api.invalidateSkypeToken()
                    return@repeat
                }
                if (code !in 200..299) {
                    throw HttpException.fromResponse(code, raw)
                }
                val id =
                    JSONObject(raw).optString("id", "").ifBlank { null }
                        ?: throw IllegalStateException("AMS upload response missing object id")
                return amsBase to id
            }
            throw IllegalStateException("AMS create object failed after token refresh")
        }

        private suspend fun putAmsBytes(
            putUrl: String,
            bytes: ByteArray,
        ) {
            repeat(2) { attempt ->
                val skypeToken = api.getSkypeToken(forceRefresh = attempt > 0)
                val (code, raw) = api.amsPutBytes(putUrl, bytes, skypeToken)
                if (code == 401 && attempt == 0) {
                    api.invalidateSkypeToken()
                    return@repeat
                }
                if (code !in 200..299) {
                    throw HttpException.fromResponse(code, raw)
                }
                return
            }
            throw IllegalStateException("AMS content upload failed after token refresh")
        }

        suspend fun uploadFile(
            filename: String,
            bytes: ByteArray,
        ): UploadedChatFile {
            val safeName = sanitizeFilename(filename)
            val fileType = safeName.substringAfterLast('.', "").ifBlank { "bin" }
            if (api.isDemoMode) {
                return UploadedChatFile(
                    itemId = "demo-file-${System.currentTimeMillis()}",
                    filename = safeName,
                    fileType = fileType,
                    webUrl = "https://example.invalid/$safeName",
                    shareUrl = "https://example.invalid/$safeName",
                    sizeBytes = bytes.size.toLong(),
                )
            }

            val encodedName = Uri.encode(safeName)
            val itemJson =
                if (bytes.size <= SIMPLE_UPLOAD_LIMIT) {
                    val url =
                        "https://graph.microsoft.com/v1.0/me/drive/root:/Microsoft%20Teams%20Chat%20Files/$encodedName:/content"
                    JSONObject(api.graphPutBytes(url, bytes))
                } else {
                    uploadFileChunked(encodedName, bytes)
                }

            val itemId = itemJson.optString("id", "").ifBlank { throw IllegalStateException("OneDrive upload missing item id") }
            val webUrl = itemJson.optString("webUrl", "")
            val shareUrl =
                try {
                    val linkResp =
                        api.graphPost(
                            url = "https://graph.microsoft.com/v1.0/me/drive/items/${Uri.encode(itemId)}/createLink",
                            bodyJson = JSONObject().put("type", "view").put("scope", "organization").toString(),
                        )
                    JSONObject(linkResp).optJSONObject("link")?.optString("webUrl", "")?.ifBlank { null } ?: webUrl
                } catch (e: Exception) {
                    Log.w(TAG, "createLink failed, using webUrl fallback: ${e.message}")
                    webUrl
                }

            return UploadedChatFile(
                itemId = itemId,
                filename = itemJson.optString("name", safeName).ifBlank { safeName },
                fileType = fileType,
                webUrl = webUrl,
                shareUrl = shareUrl,
                sizeBytes = bytes.size.toLong(),
            )
        }

        private suspend fun uploadFileChunked(
            encodedName: String,
            bytes: ByteArray,
        ): JSONObject {
            val sessionUrl =
                "https://graph.microsoft.com/v1.0/me/drive/root:/Microsoft%20Teams%20Chat%20Files/$encodedName:/createUploadSession"
            val sessionBody =
                JSONObject()
                    .put("item", JSONObject().put("@microsoft.graph.conflictBehavior", "rename"))
                    .toString()
            val uploadUrl =
                JSONObject(api.graphPost(sessionUrl, sessionBody))
                    .optString("uploadUrl", "")
                    .ifBlank { throw IllegalStateException("OneDrive upload session missing uploadUrl") }

            var offset = 0
            var lastResponse = "{}"
            while (offset < bytes.size) {
                val end = minOf(offset + CHUNK_SIZE, bytes.size)
                val chunk = bytes.copyOfRange(offset, end)
                val range = "bytes $offset-${end - 1}/${bytes.size}"
                lastResponse = api.putBytes(uploadUrl, chunk, range)
                offset = end
            }
            return if (lastResponse.isBlank()) JSONObject() else JSONObject(lastResponse)
        }

        suspend fun searchMentionCandidates(query: String): List<MentionTarget> {
            val q = query.trim()
            if (api.isDemoMode) {
                return listOf(
                    MentionTarget("8:orgid:demo-1", "Alice Johnson"),
                    MentionTarget("8:orgid:demo-2", "Bob Smith"),
                ).filter { q.isEmpty() || it.displayName.contains(q, ignoreCase = true) }
            }
            val people =
                runCatching {
                    val url =
                        if (q.isEmpty()) {
                            "https://graph.microsoft.com/v1.0/me/people?\$top=8&\$select=id,displayName"
                        } else {
                            "https://graph.microsoft.com/v1.0/me/people?\$search=${Uri.encode("\"$q\"")}&\$top=8&\$select=id,displayName"
                        }
                    parsePeopleMentions(api.activeGraphGet(url))
                }.getOrDefault(emptyList())
            if (people.isNotEmpty() || q.isEmpty()) return people

            return runCatching {
                val escaped = q.replace("'", "''")
                val url =
                    "https://graph.microsoft.com/v1.0/users?\$filter=${Uri.encode(
                        "startswith(displayName,'$escaped')",
                    )}&\$top=8&\$select=id,displayName"
                parsePeopleMentions(api.activeGraphGet(url))
            }.getOrDefault(emptyList())
        }

        private fun parsePeopleMentions(raw: String): List<MentionTarget> {
            val arr = JSONObject(raw).optJSONArray("value") ?: return emptyList()
            val out = mutableListOf<MentionTarget>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").ifBlank { continue }
                val name = obj.optString("displayName", "").ifBlank { continue }
                val mri = if (id.startsWith("8:")) id else "8:orgid:$id"
                out += MentionTarget(mri = mri, displayName = name)
            }
            return out.distinctBy { it.mri }
        }

        private fun sanitizeFilename(name: String): String =
            name
                .trim()
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .ifBlank { "attachment_${System.currentTimeMillis()}" }

        private companion object {
            const val MAX_EDGE = 1920
            const val TAG = "ChatMediaApi"
            const val SIMPLE_UPLOAD_LIMIT = 4 * 1024 * 1024
            const val CHUNK_SIZE = 3_276_800 // multiple of 320 KiB required by Graph
        }
    }
