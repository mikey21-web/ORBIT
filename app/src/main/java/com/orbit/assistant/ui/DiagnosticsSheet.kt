package com.orbit.assistant.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.about.Diagnostics
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.orbit.assistant.about.ui.AboutCopy

/**
 * \u8bca\u65ad\u4fe1\u606f\u7684\u9884\u89c8:\u6574\u6bb5\u6587\u5b57\u5148\u7ed9\u7528\u6237\u770b,\u70b9\u300c\u590d\u5236\u300d\u624d\u8fdb\u526a\u8d34\u677f,\u70b9\u300c\u5206\u4eab\u300d\u624d\u4ea4\u7ed9\u7cfb\u7edf\u7684\u5206\u4eab\u9762\u677f;\u4ec0\u4e48\u90fd\u4e0d\u4f1a\u81ea\u5df1\u53d1\u51fa\u53bb\u3002
 * [load] \u6536\u96c6\u5e76\u5199\u51fa\u90a3\u6bb5\u6587\u5b57(\u8981\u8bfb\u76d8,\u653e\u5728\u540e\u53f0\u7ebf\u7a0b\u8dd1);\u51fa\u9519\u65f6\u53ea\u663e\u793a\u6807\u9898\u548c\u5f02\u5e38\u7c7b\u522b\u3002
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsSheet(load: () -> String, onDismiss: () -> Unit) {
    val c = OrbitTheme.colors
    val context = LocalContext.current
    // \u6253\u5f00\u90a3\u4e00\u523b\u6536\u4e00\u6b21;\u4e4b\u540e\u72b6\u6001\u518d\u53d8\u4e5f\u4e0d\u6362,\u7528\u6237\u770b\u5230\u7684\u5c31\u662f\u8981\u590d\u5236\u7684
    val text by produceState<String?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching(load).getOrElse { Diagnostics.sanitize("${Diagnostics.HEADER}\n(failed to collect: ${it.javaClass.simpleName})\n") }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surface, shape = OrbitShapes.SheetTop) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp).testTag("diagnostics-sheet")) {
            Text(AboutCopy.DIAGNOSTICS_TITLE, style = OrbitType.Title, color = c.ink)
            Text(AboutCopy.DIAGNOSTICS_NOTE, Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = c.ink3)
            Box(
                Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 120.dp, max = 360.dp)
                    .background(c.fill, OrbitShapes.Chip).verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState()).padding(12.dp),
            ) {
                Text(
                    text ?: AboutCopy.DIAGNOSTICS_LOADING, Modifier.testTag("diagnostics-text"),
                    fontFamily = FontFamily.Monospace, style = OrbitType.Hint, color = if (text == null) c.ink3 else c.ink2,
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val ready = text != null
                OrbitButton(
                    AboutCopy.DIAGNOSTICS_COPY, { text?.let { copyDiagnostics(context, it) } },
                    Modifier.weight(1f).testTag("diagnostics-copy"), enabled = ready,
                )
                OrbitButton(
                    AboutCopy.DIAGNOSTICS_SHARE, { text?.let { shareDiagnostics(context, it) } },
                    Modifier.weight(1f).testTag("diagnostics-share"), kind = ButtonKind.Tonal, enabled = ready,
                )
            }
        }
    }
}

private fun copyDiagnostics(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(Diagnostics.HEADER, text))
    Toast.makeText(context, AboutCopy.DIAGNOSTICS_COPIED, Toast.LENGTH_SHORT).show()
}

private fun shareDiagnostics(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, AboutCopy.DIAGNOSTICS_TITLE)) }
}
