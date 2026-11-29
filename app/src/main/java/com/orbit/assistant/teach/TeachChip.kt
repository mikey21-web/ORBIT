package com.orbit.assistant.teach

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.cap.phone.a11y.OverlayPlacement
import com.orbit.assistant.cap.phone.a11y.OverlayWindow
import com.orbit.assistant.cap.phone.a11y.ScreenAccessibility
import com.orbit.assistant.core.learn.teach.TeachPhase
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * \u91c7\u96c6\u548c\u6682\u505c\u65f6\u8d34\u5728\u5c4f\u5e55\u4e0a\u65b9\u7684\u4e00\u6761\u3002\u7528\u7684\u662f\u65e0\u969c\u788d\u6d6e\u5c42\uff0c\u548c\u60ac\u6d6e\u80f6\u56ca\u540c\u4e00\u7c7b\u7a97\u53e3\uff0c\u4e0d\u7533\u8bf7\u901a\u77e5\u6743\u9650\uff0c\u4e5f\u4e0d\u7533\u8bf7\u300c\u663e\u793a\u5728\u5176\u4ed6\u5e94\u7528\u4e0a\u5c42\u300d\u3002
 * \u52a0\u4e0d\u4e0a\u5c31\u8fd4\u56de false\u3002\u8fd9\u6761\u5c5e\u4e8e Orbit \u81ea\u5df1\u7684\u754c\u9762\uff0c\u8f68\u8ff9\u91cc\u4f1a\u4e22\u6389\u3002
 */
class TeachChip(
    private val onPause: () -> Unit,
    private val onResume: () -> Unit,
    private val onEnd: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val phase = MutableStateFlow(TeachPhase.Paused)
    private var window: OverlayWindow? = null

    fun visible(): Boolean = window?.isOpen == true

    /** \u5fc5\u987b\u5728\u4e3b\u7ebf\u7a0b\u8c03\u7528\u3002\u5df2\u7ecf\u663e\u793a\u65f6\u53ea\u6362\u6587\u6848\u3002 */
    fun show(target: TeachPhase): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) return false
        if (target != TeachPhase.Recording && target != TeachPhase.Paused) {
            hideOnMain()
            return false
        }
        phase.value = target
        if (window?.isOpen == true) return true
        val service = ScreenAccessibility.instance.value ?: return false
        val top = service.overlays().area().insetTop + (8 * service.resources.displayMetrics.density).toInt()
        val opened = service.overlays().open(OverlayPlacement(Gravity.TOP or Gravity.CENTER_HORIZONTAL, y = top)) {
            TeachChipBar(phase, onPause, onResume, onEnd)
        } ?: return false
        window = opened
        return opened.isOpen
    }

    fun hide() {
        if (Looper.myLooper() == Looper.getMainLooper()) hideOnMain() else main.post { hideOnMain() }
    }

    private fun hideOnMain() {
        window?.close()
        window = null
    }
}

@Composable
private fun TeachChipBar(
    phase: MutableStateFlow<TeachPhase>,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onEnd: () -> Unit,
) {
    val current by phase.collectAsState()
    val recording = current == TeachPhase.Recording
    OrbitTheme {
        val c = OrbitTheme.colors
        Row(
            Modifier.testTag("teach-chip").clip(RoundedCornerShape(OrbitRadius.Bubble)).background(c.ink).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(if (recording) R.string.teach_learning else R.string.teach_paused),
                style = OrbitType.Body,
                color = c.bg,
            )
            ChipAction(stringResource(if (recording) R.string.teach_pause else R.string.teach_resume)) {
                if (recording) onPause() else onResume()
            }
            ChipAction(stringResource(R.string.teach_end), onEnd)
        }
    }
}

@Composable
private fun ChipAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        Modifier.clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
        style = OrbitType.Body,
        color = OrbitTheme.colors.bg,
    )
}
