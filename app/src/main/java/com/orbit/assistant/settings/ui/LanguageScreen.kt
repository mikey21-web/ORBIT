package com.orbit.assistant.settings.ui

import com.orbit.assistant.R
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.ThemeAccent
import com.orbit.assistant.settings.ThemeMode
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import com.orbit.assistant.ui.theme.accentTone
import com.orbit.assistant.ui.theme.SkinImage
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import com.orbit.assistant.i18n.AppLanguage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.material3.Icon
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u8bbe\u7f6e › \u8bed\u8a00:\u8ddf\u968f\u7cfb\u7edf\u3001\u7b80\u4f53\u4e2d\u6587\u3001\u7e41\u9ad4\u4e2d\u6587\u3001English;\u9009\u4e86\u9a6c\u4e0a\u6362,\u754c\u9762\u8ddf\u7740\u91cd\u5efa\u3002 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LanguageScreen(language: AppLanguage, onLanguage: (AppLanguage) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val flags = remember { FeatureFlags.get(context) }
    // \u8ddf\u7740\u8bbe\u7f6e\u8d70:\u4efb\u52a1\u91cc\u6539\u4e86\u5916\u89c2,\u8fd9\u9875\u4e5f\u5bf9\u5f97\u4e0a
    val themeMode by remember(flags) { flags.themeModeChanges() }.collectAsState(flags.themeMode())
    val themeAccent by remember(flags) { flags.themeAccentChanges() }.collectAsState(flags.themeAccent())
    val skin by remember(flags) { flags.skinChanges() }.collectAsState(flags.skin())
    val scope = rememberCoroutineScope()
    val pickSkin = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            if (!SkinImage.import(context, uri)) Toast.makeText(context, R.string.skin_failed, Toast.LENGTH_SHORT).show()
        }
    }
    val focusManager = LocalFocusManager.current
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    PageScaffold(stringResource(R.string.appearance_title), onBack, modifier = Modifier.imePadding()) {
        // \u8bed\u8a00\u548c\u5916\u89c2\u653e\u5728\u540c\u4e00\u9875:\u90fd\u662f\u300c\u754c\u9762\u957f\u4ec0\u4e48\u6837\u300d
        GroupLabel(stringResource(R.string.appearance_group))
        GroupCard {
            ThemeMode.entries.forEachIndexed { idx, m ->
                RadioRow(
                    appearanceLabel(m), selected = m == themeMode, first = idx == 0,
                    note = if (m == ThemeMode.System) stringResource(R.string.appearance_system_detail) else null,
                    onClick = {
                        // \u754c\u9762\u8ddf\u7740\u8bbe\u7f6e\u5f53\u573a\u6362\u989c\u8272,\u4e0d\u91cd\u5efa,\u9875\u9762\u548c\u6eda\u52a8\u4f4d\u7f6e\u90fd\u4e0d\u4e22
                        if (m != themeMode) flags.setThemeMode(m)
                    },
                )
            }
        }
        GroupLabel(stringResource(R.string.accent_group))
        GroupCard {
            val dark = OrbitTheme.colors.isDark
            // \u80cc\u666f\u56fe\u7247\u7684\u989c\u8272\u5728\u5f53\u5f3a\u8c03\u8272\u65f6,\u8fd9\u91cc\u9009\u7684\u6682\u65f6\u4e0d\u7528,\u884c\u53d8\u7070
            val followingImage = skin.accentHue != null
            ThemeAccent.entries.forEachIndexed { idx, a ->
                RadioRow(
                    accentLabel(a), selected = a == themeAccent, first = idx == 0, enabled = !followingImage,
                    subtitle = if (a == ThemeAccent.Blue) stringResource(R.string.accent_default) else null,
                    onClick = { if (a != themeAccent) flags.setThemeAccent(a) },
                ) {
                    // \u8272\u5757\u6309\u6b64\u523b\u7684\u6df1\u6d45\u8272\u753b,\u548c\u9009\u4e0a\u4ee5\u540e\u770b\u5230\u7684\u4e00\u6837
                    Box(Modifier.size(18.dp).background(accentTone(a, dark).first, CircleShape))
                }
            }
        }
        GroupLabel(stringResource(R.string.skin_group))
        GroupCard {
            ListRow(
                null, stringResource(if (skin.active) R.string.skin_change else R.string.skin_pick), first = true,
                onClick = { pickSkin.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            )
            if (skin.active) SkinControls(skin, flags::setSkin, onClear = { SkinImage.clear(context) })
        }
        GroupLabel(stringResource(R.string.language_title))
        var langQuery by remember { mutableStateOf("") }
        var langSearchFocused by remember { mutableStateOf(false) }
        val c = OrbitTheme.colors
        val filteredLanguages = remember(langQuery) { filterLanguages(langQuery) }

        LaunchedEffect(langSearchFocused, langQuery) {
            if (langSearchFocused || langQuery.isNotEmpty()) {
                bringIntoViewRequester.bringIntoView()
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .height(36.dp)
                .clip(OrbitShapes.Pill)
                .background(c.fill)
                .then(if (langSearchFocused) Modifier.border(1.dp, c.accent, OrbitShapes.Pill) else Modifier)
                .padding(horizontal = 10.dp)
                .bringIntoViewRequester(bringIntoViewRequester),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(OrbitIcons.Search, null, Modifier.size(16.dp), tint = c.ink3)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (langQuery.isEmpty()) {
                    Text(stringResource(R.string.language_search_hint), style = OrbitType.Caption, color = c.ink3, maxLines = 1)
                }
                BasicTextField(
                    value = langQuery,
                    onValueChange = { langQuery = it },
                    modifier = Modifier.fillMaxWidth().onFocusChanged { langSearchFocused = it.isFocused },
                    singleLine = true,
                    textStyle = OrbitType.Caption.copy(color = c.ink),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                )
            }
            if (langQuery.isNotEmpty()) {
                Box(
                    Modifier.size(22.dp).clip(CircleShape).clickable {
                        langQuery = ""
                        focusManager.clearFocus()
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(OrbitIcons.Close, null, Modifier.size(12.dp), tint = c.ink3)
                }
            }
        }
        GroupCard(Modifier.animateContentSize()) {
            if (filteredLanguages.isEmpty()) {
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.file_library_empty),
                        style = OrbitType.Caption,
                        color = c.ink3,
                    )
                }
            } else {
                filteredLanguages.forEachIndexed { i, l ->
                    RadioRow(
                        languageLabel(l), selected = l == language, onClick = {
                            if (l != language) onLanguage(l)
                            focusManager.clearFocus()
                        },
                        first = i == 0,
                    )
                }
            }
        }
    }
}

/** \u8bed\u8a00\u7684\u540d\u5b57:\u6bcf\u79cd\u8bed\u8a00\u603b\u7528\u5b83\u81ea\u5df1\u7684\u5199\u6cd5(\u65e5\u672c\u8a9e\u3001Español…),\u300c\u8ddf\u968f\u7cfb\u7edf\u300d\u6309\u5f53\u524d\u8bed\u8a00\u5199\u3002 */
@Composable
fun languageLabel(l: AppLanguage): String = stringResource(
    when (l) {
        AppLanguage.System -> R.string.language_system
        AppLanguage.SimplifiedChinese -> R.string.language_simplified_chinese
        AppLanguage.TraditionalChinese -> R.string.language_traditional_chinese
        AppLanguage.Arabic -> R.string.language_arabic
        AppLanguage.Persian -> R.string.language_persian
        AppLanguage.English -> R.string.language_english
        AppLanguage.Japanese -> R.string.language_japanese
        AppLanguage.Korean -> R.string.language_korean
        AppLanguage.Spanish -> R.string.language_spanish
        AppLanguage.Portuguese -> R.string.language_portuguese
        AppLanguage.Russian -> R.string.language_russian
        AppLanguage.Indonesian -> R.string.language_indonesian
        AppLanguage.Turkish -> R.string.language_turkish
        AppLanguage.Vietnamese -> R.string.language_vietnamese
    },
)

// ---------- \u9690\u79c1\u4e0e\u6570\u636e ----------
