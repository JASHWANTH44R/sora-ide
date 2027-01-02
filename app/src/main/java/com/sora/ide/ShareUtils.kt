package com.sora.ide

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

object ShareUtils {
    fun copyText(context: Context, label: String, text: String) {
        val redacted = NativeCore.redact(text)
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(label, redacted))
        Toast.makeText(context, context.getString(R.string.copied), Toast.LENGTH_SHORT).show()
    }

    fun shareLog(context: Context, fileName: String, content: String) {
        runCatching {
            val safe = NativeCore.redact(content)
            val dir = File(context.cacheDir, "logs").apply { mkdirs() }
            val file = File(dir, fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
            file.writeText(safe)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, context.getString(R.string.share)))
        }.onFailure {
            Toast.makeText(context, context.getString(R.string.share_failed), Toast.LENGTH_LONG).show()
        }
    }

    fun shareText(context: Context, subject: String, text: String) {
        runCatching {
            val safe = NativeCore.redact(text)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, safe)
            }
            context.startActivity(Intent.createChooser(intent, context.getString(R.string.share)))
        }.onFailure {
            Toast.makeText(context, context.getString(R.string.share_failed), Toast.LENGTH_LONG).show()
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
        return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
    }
}
