package com.orbit.assistant.skills.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.memory.ui.Row
import com.orbit.assistant.ui.MarkdownBlocks
import com.orbit.assistant.ui.MarkdownDocument
import com.orbit.assistant.ui.MdBlock
import com.orbit.assistant.ui.Route

internal data class ReadingSection(val title: MdBlock.Heading?, val blocks: List<MdBlock>)

/** Group only top-level H2s. Keep the preamble, nested lists and fenced examples in their original order. */
internal fun readingSections(blocks: List<MdBlock>): List<ReadingSection> = buildList {
    var title: MdBlock.Heading? = null
    var start = 0
    for ((i, block) in blocks.withIndex()) {
        if (block !is MdBlock.Heading || block.level != 2) continue
        if (title != null || start < i) add(ReadingSection(title, blocks.subList(start, i)))
        title = block
        start = i + 1
    }
    if (title != null || start < blocks.size) add(ReadingSection(title, blocks.subList(start, blocks.size)))
}

@Composable
internal fun SkillReadingView(markdown: String) {
    val c = OrbitTheme.colors
    val body = OrbitType.Body.copy(color = c.ink2)
    MarkdownDocument(markdown) { blocks ->
        Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(c.hair))
            for ((title, contents) in remember(blocks) { readingSections(blocks) }) {
                val label = title?.text?.text.orEmpty()
                val caution = label.startsWith("\u5bb9\u6613\u51fa\u9519\u7684\u5730\u65b9")
                val icon = when {
                    label.startsWith("\u5165\u53e3") -> OrbitIcons.Pin
                    label.startsWith("\u6b65\u9aa4") -> OrbitIcons.Route
                    caution -> OrbitIcons.Info
                    label.startsWith("\u600e\u6837\u7b97\u529e\u6210") -> OrbitIcons.Check
                    label.startsWith("\u4ec0\u4e48\u65f6\u5019\u505c\u4e0b\u4ea4\u7ed9\u7528\u6237") -> OrbitIcons.Hand
                    else -> null
                }
                val panel = if (caution) Modifier.background(c.warnSoft, OrbitShapes.Tile).padding(12.dp) else Modifier
                Column(Modifier.fillMaxWidth().then(panel), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (title != null) Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = if (caution) c.warn else c.accent)
                        Text(title.text, Modifier.semantics { heading() }, style = OrbitType.BodyStrong, color = c.ink)
                    }
                    for (block in contents) {
                        if (block is MdBlock.ListBlock && block.start != null && label.startsWith("\u6b65\u9aa4")) {
                            StepList(block, block.start, body)
                        } else {
                            MarkdownBlocks(listOf(block), body)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepList(list: MdBlock.ListBlock, start: Int, style: TextStyle) {
    val c = OrbitTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        list.items.forEachIndexed { index, item ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Box(Modifier.defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
                    .background(c.accentSoft, CircleShape).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                    Text((start + index).toString(), style = OrbitType.Label.copy(fontWeight = FontWeight.SemiBold), color = c.accent)
                }
                MarkdownBlocks(item, style, Modifier.weight(1f), depth = 1)
            }
        }
    }
}
