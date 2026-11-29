package com.orbit.assistant.task.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.TransactionTooLargeException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.orbit.assistant.R
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import com.orbit.assistant.settings.ui.models.use

@Composable
internal fun ReportExportMenu(runId: String, report: TaskReport?) {
    val context = LocalContext.current
    val scope = LocalLifecycleOwner.current.lifecycleScope
    var open by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var choosingShare by remember { mutableStateOf(false) }
    fun save(uri: Uri?, format: TaskReportExport.Format) {
        if (uri == null || report == null) return
        saving = true
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    (context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No destination")).use {
                        TaskReportExport.write(report, format, it)
                    }
                    true
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { false }
            }
            saving = false
            Toast.makeText(context, if (ok) R.string.report_saved else R.string.report_save_failed, Toast.LENGTH_LONG).show()
        }
    }
    // \u590d\u5236\u548c\u5206\u4eab\u90fd\u76f4\u63a5\u7528\u62a5\u544a\u6b63\u6587\uff0c\u7701\u53bb\u5148\u843d\u76d8\u518d\u6253\u5f00\u590d\u5236\u7684\u6b65\u9aa4\u3002
    fun copy(text: String) {
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.report_title), text))
        Toast.makeText(context, R.string.report_copied, Toast.LENGTH_SHORT).show()
    }
    // \u7eaf\u6587\u672c\u5206\u4eab\u8d70 EXTRA_TEXT\uff1b\u592a\u957f\u4f1a\u649e Binder \u9650\u5236\uff0c\u660e\u786e\u63d0\u793a\u6539\u7528\u6587\u4ef6\u5206\u4eab\u3002
    fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        try {
            context.startActivity(Intent.createChooser(send, context.getString(R.string.report_title)))
        } catch (_: TransactionTooLargeException) {
            Toast.makeText(context, R.string.report_share_too_long, Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            Toast.makeText(context, R.string.report_share_failed, Toast.LENGTH_LONG).show()
        }
    }
    // TXT / Markdown / Word \u5148\u5199\u8fdb\u7f13\u5b58\u518d\u4ee5\u53ea\u8bfb content:// \u5730\u5740\u4ea4\u7ed9\u5206\u4eab\u9762\u677f\uff0c\u4e0d\u53d7\u6587\u672c\u957f\u5ea6\u9650\u5236\u3002
    fun shareFile(format: TaskReportExport.Format) {
        val r = report ?: return
        sharing = true
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                try {
                    val dir = File(context.cacheDir, "report-share").apply { mkdirs() }
                    var file = File(dir, "Orbit-$runId.${format.extension}")
                    if (file.exists()) file = File(dir, "Orbit-$runId-${System.currentTimeMillis()}.${format.extension}")
                    file.outputStream().use { TaskReportExport.write(r, format, it) }
                    FileProvider.getUriForFile(context, "${context.packageName}.reportfiles", file)
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            }
            sharing = false
            if (uri == null) {
                Toast.makeText(context, R.string.report_share_failed, Toast.LENGTH_LONG).show()
                return@launch
            }
            val send = Intent(Intent.ACTION_SEND).setType(format.mime).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // \u90e8\u5206\u63a5\u6536\u65b9\u9760 ClipData \u62ff\u6587\u4ef6\u540d\u548c\u7c7b\u578b\uff0c\u4e5f\u9760\u5b83\u62ff\u5230\u8bfb\u6388\u6743\u3002
            send.clipData = ClipData.newUri(context.contentResolver, "", uri)
            try {
                context.startActivity(Intent.createChooser(send, context.getString(R.string.report_title)))
            } catch (_: Exception) {
                Toast.makeText(context, R.string.report_share_failed, Toast.LENGTH_LONG).show()
            }
        }
    }
    val md = rememberLauncherForActivityResult(CreateDocument(TaskReportExport.Format.Markdown.mime)) { save(it, TaskReportExport.Format.Markdown) }
    val word = rememberLauncherForActivityResult(CreateDocument(TaskReportExport.Format.Word.mime)) { save(it, TaskReportExport.Format.Word) }
    val txt = rememberLauncherForActivityResult(CreateDocument(TaskReportExport.Format.Text.mime)) { save(it, TaskReportExport.Format.Text) }
    Box {
        TextButton({ open = true }, enabled = report != null && !saving && !sharing) { Text(stringResource(R.string.report_export), style = OrbitType.Caption) }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.report_copy_markdown)) }, onClick = {
                open = false
                report?.let { copy(TaskReportExport.markdown(it)) }
            }, modifier = Modifier.testTag("report-copy-markdown"))
            DropdownMenuItem(text = { Text(stringResource(R.string.report_copy_text)) }, onClick = {
                open = false
                report?.let { copy(TaskReportExport.text(it)) }
            }, modifier = Modifier.testTag("report-copy-text"))
            DropdownMenuItem(text = { Text(stringResource(R.string.report_share)) }, onClick = {
                open = false
                choosingShare = true
            }, modifier = Modifier.testTag("report-share"))
            HorizontalDivider()
            listOf("Markdown (.md)", "Word (.docx)", "TXT (.txt)").forEachIndexed { index, label ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    open = false
                    val format = TaskReportExport.Format.entries[index]
                    val name = "Orbit-${runId}.${format.extension}"
                    when (index) { 0 -> md.launch(name); 1 -> word.launch(name); else -> txt.launch(name) }
                })
            }
        }
    }
    if (choosingShare) AlertDialog(
        onDismissRequest = { choosingShare = false },
        title = { Text(stringResource(R.string.report_share)) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                ShareChoice(R.string.report_share_text, "report-share-text") {
                    choosingShare = false
                    report?.let { shareText(TaskReportExport.text(it)) }
                }
                ShareChoice(R.string.report_share_txt, "report-share-txt") {
                    choosingShare = false
                    shareFile(TaskReportExport.Format.Text)
                }
                ShareChoice(R.string.report_share_md, "report-share-md") {
                    choosingShare = false
                    shareFile(TaskReportExport.Format.Markdown)
                }
                ShareChoice(R.string.report_share_docx, "report-share-docx") {
                    choosingShare = false
                    shareFile(TaskReportExport.Format.Word)
                }
            }
        },
        confirmButton = { TextButton({ choosingShare = false }) { Text(stringResource(R.string.report_close)) } },
    )
}

@Composable
private fun ShareChoice(label: Int, tag: String, onClick: () -> Unit) {
    Text(
        stringResource(label),
        Modifier.fillMaxWidth().testTag(tag).clip(OrbitShapes.Chip)
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 14.dp),
        style = OrbitType.Body, color = OrbitTheme.colors.ink,
    )
}
