package com.deanxworld.ui.export

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Phase 5.3: copy, save and share for a clean deliverable. */
class DeliverableActions internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val save: (MarkdownPdf.Doc) -> Unit,
) {
    fun copy(text: String) = copyToClipboard(context, text)
    fun savePdf(doc: MarkdownPdf.Doc) = save(doc)
    fun sharePdf(doc: MarkdownPdf.Doc) {
        scope.launch {
            val file = runCatching {
                withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "pdf").apply { mkdirs() }
                    dir.listFiles()?.forEach { it.delete() } // keep only the file being shared
                    File(dir, MarkdownPdf.fileName(doc.title)).also { f -> f.outputStream().use { MarkdownPdf.write(doc, it) } }
                }
            }.getOrElse { toast(context, "Could not make the PDF"); return@launch }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, doc.title)
                clipData = ClipData.newRawUri(doc.title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Share PDF").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }

    companion object {
        fun copyToClipboard(context: Context, text: String) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Dean x World", text))
            toast(context, "Copied to clipboard")
        }

        fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun rememberDeliverableActions(): DeliverableActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<MarkdownPdf.Doc?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val doc = pending
        pending = null
        if (uri == null || doc == null) return@rememberLauncherForActivityResult
        scope.launch {
            val pages = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { MarkdownPdf.write(doc, it) } ?: error("no stream")
                }
            }.getOrNull()
            DeliverableActions.toast(context, if (pages != null) "PDF saved ($pages page${if (pages == 1) "" else "s"})" else "Could not save the PDF")
        }
    }
    return remember(context) {
        DeliverableActions(context, scope) { doc -> pending = doc; create.launch(MarkdownPdf.fileName(doc.title)) }
    }
}

/** Copy, Save PDF and Share as three small text buttons (no icon library needed). */
@Composable
fun DeliverableButtons(actions: DeliverableActions, copyText: String, doc: MarkdownPdf.Doc, modifier: Modifier = Modifier) {
    val pad = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        TextButton(onClick = { actions.copy(copyText) }, contentPadding = pad, modifier = Modifier.height(34.dp)) { Text("Copy") }
        TextButton(onClick = { actions.savePdf(doc) }, contentPadding = pad, modifier = Modifier.height(34.dp)) { Text("Save PDF") }
        TextButton(onClick = { actions.sharePdf(doc) }, contentPadding = pad, modifier = Modifier.height(34.dp)) {
            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("Share")
        }
    }
}
