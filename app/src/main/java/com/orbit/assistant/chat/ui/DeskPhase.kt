package com.orbit.assistant.chat.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.orbit.assistant.R
import com.orbit.assistant.core.frontdesk.DeskTaskPhase
import com.orbit.assistant.core.frontdesk.DeskTaskView
import com.orbit.assistant.ui.theme.OrbitTheme

/** \u4e00\u4e2a\u9636\u6bb5\u7684\u753b\u6cd5:\u5c0f\u80f6\u56ca\u91cc\u7684\u5b57\u3001\u5b57\u8272\u3001\u80f6\u56ca\u5e95\u8272,\u5217\u8868\u548c\u5c0f\u6807\u7b7e\u91cc\u7684\u5706\u70b9\u989c\u8272\u3002 */
internal data class DeskPhaseStyle(val label: String, val fg: Color, val bg: Color, val dot: Color)

@Composable
internal fun deskPhaseStyle(view: DeskTaskView): DeskPhaseStyle {
    val c = OrbitTheme.colors
    return when (view.state) {
        DeskTaskPhase.Running -> DeskPhaseStyle(stringResource(R.string.desk_phase_running), c.accent, c.accentSoft, c.accent)
        DeskTaskPhase.Queued -> DeskPhaseStyle(
            view.position?.let { stringResource(R.string.desk_phase_queued_at, it) } ?: stringResource(R.string.desk_phase_queued),
            c.ink2, c.fill, c.ink3,
        )
        DeskTaskPhase.NeedsYou -> DeskPhaseStyle(stringResource(R.string.desk_phase_needs_you), c.warn, c.warnSoft, c.warn)
        DeskTaskPhase.Done -> DeskPhaseStyle(stringResource(R.string.desk_phase_done), c.ok, c.okSoft, c.ok)
        DeskTaskPhase.Failed -> DeskPhaseStyle(stringResource(R.string.desk_phase_failed), c.bad, c.badSoft, c.bad)
        DeskTaskPhase.Cancelled -> DeskPhaseStyle(stringResource(R.string.desk_phase_cancelled), c.ink3, c.fill, c.ink3)
    }
}

/** \u8fd8\u7b97\u300c\u5728\u529e\u300d\u7684\u9636\u6bb5:\u5728\u505a\u3001\u6392\u961f\u3001\u8981\u4f60\u5904\u7406\u3002 */
internal val DeskTaskView.inProgress: Boolean
    get() = state == DeskTaskPhase.Running || state == DeskTaskPhase.Queued || state == DeskTaskPhase.NeedsYou
