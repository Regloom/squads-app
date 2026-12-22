package com.squads.app.ui.mail

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.util.Locale

data class PendingAttachment(
    val uri: Uri,
    val name: String,
    val contentType: String,
    val size: Long,
)

object MailAttachmentHelper {
    private const val MAX_ATTACHMENT_BYTES = 25 * 1024 * 1024L // 25 MB practical limit

    @Volatile
    var generation = 0L
        private set

    @Synchronized
    fun clearCache(cacheDir: File) {
        generation++
        File(cacheDir, "mail_attachments").deleteRecursively()
    }

    @Synchronized
    fun saveToCacheAndOpen(
        context: Context,
        downloadGeneration: Long,
        fileName: String,
        contentType: String,
        bytes: ByteArray,
    ): Boolean {
        // A download started before logout or a tenant switch must not recreate the cache.
        if (generation != downloadGeneration) return false
        val dir = File(context.cacheDir, "mail_attachments").apply { mkdirs() }
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").trimStart('.').ifBlank { "attachment" }
        val outFile = File(dir, safeName)
        outFile.writeBytes(bytes)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        val mime = contentType.ifBlank { "*/*" }
        val viewIntent =
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        return try {
            context.startActivity(Intent.createChooser(viewIntent, fileName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun inspectUri(
        context: Context,
        uri: Uri,
    ): PendingAttachment? {
        val resolver = context.contentResolver
        var name = "attachment"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        val contentType = resolver.getType(uri) ?: "application/octet-stream"
        if (size > MAX_ATTACHMENT_BYTES) return null
        return PendingAttachment(
            uri = uri,
            name = name,
            contentType = contentType,
            size = size.coerceAtLeast(0L),
        )
    }

    fun readBytes(
        context: Context,
        uri: Uri,
    ): ByteArray? =
        context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.readBytes()
        }

    fun formatSize(bytes: Long): String =
        when {
            bytes <= 0L -> ""
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        }
}
