package com.orbit.assistant.setup.ui

import com.orbit.assistant.i18n.tr
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.R
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.Hairline
import com.orbit.assistant.ui.components.IconTile
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.OrbitWordmark
import com.orbit.assistant.ui.components.PageBackground
import com.orbit.assistant.ui.components.ProgressDots
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius

/** \u4e0a\u624b\u7b2c\u4e00\u6b65:\u8bf4\u6e05 Orbit \u662f\u4ec0\u4e48\u3001\u80fd\u505a\u54ea\u51e0\u7c7b\u4e8b,\u5f00\u59cb\u524d\u8981\u505a\u7684\u4e24\u4ef6\u4e8b\u548c\u5927\u6982\u65f6\u95f4\u3002 */
@Composable
fun WelcomeScreen(onStart: () -> Unit) {
    val c = OrbitTheme.colors
    PageBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Column(Modifier.fillMaxWidth().padding(top = 40.dp, start = 8.dp, end = 8.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    OrbitWordmark(width = 240.dp, tint = c.ink)
                    Text(WelcomeCopy.TITLE, Modifier.padding(top = 20.dp), style = OrbitType.LargeTitle, color = c.ink, textAlign = TextAlign.Center)
                    Text(
                        WelcomeCopy.LEAD, Modifier.padding(top = 8.dp),
                        style = OrbitType.Value, color = c.ink2, textAlign = TextAlign.Center,
                    )
                }
                GroupCard(Modifier.padding(top = 28.dp)) {
                    WelcomeCopy.FEATURES.forEachIndexed { i, f -> Feature(f.icon, f.title, f.body, first = i == 0) }
                }
            }
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)) {
                ProgressDots(Onboarding.DOTS, Onboarding.dot(OnboardingStep.Welcome), Modifier.padding(top = 4.dp))
                Text(
                    WelcomeCopy.NOTE, Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp, start = 16.dp, end = 16.dp),
                    style = OrbitType.Hint, color = c.ink3, textAlign = TextAlign.Center,
                )
                OrbitButton(WelcomeCopy.START, onStart, Modifier.fillMaxWidth().testTag("welcome-start"))
            }
        }
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, body: String, first: Boolean) {
    val c = OrbitTheme.colors
    Column {
        if (!first) Hairline(start = 0.dp)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconTile(icon)
            Column(Modifier.weight(1f)) {
                Text(title, style = OrbitType.Value.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
                Text(body, Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = c.ink2)
            }
        }
    }
}

private val LogoShape = RoundedCornerShape(OrbitRadius.Bubble)

/** \u6b22\u8fce\u9875\u7684\u6587\u5b57\u3002 */
object WelcomeCopy {
    val TITLE: String get() = tr(R.string.welcome_title)
    val LEAD: String get() = tr(R.string.welcome_lead)
    val NOTE: String get() = tr(R.string.welcome_note)
    val START: String get() = tr(R.string.welcome_start)

    data class Item(val icon: ImageVector, val title: String, val body: String)

    val FEATURES get() = listOf(
        Item(OrbitIcons.Apps, tr(R.string.welcome_apps), tr(R.string.welcome_apps_body)),
        Item(OrbitIcons.Globe, tr(R.string.welcome_web), tr(R.string.welcome_web_body)),
        Item(OrbitIcons.Doc, tr(R.string.welcome_files), tr(R.string.welcome_files_body)),
        Item(OrbitIcons.Clock, tr(R.string.welcome_schedule), tr(R.string.welcome_schedule_body)),
    )
}
