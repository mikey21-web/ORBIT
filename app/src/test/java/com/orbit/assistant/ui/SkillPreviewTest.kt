package com.orbit.assistant.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import com.orbit.assistant.skills.ui.readingSections
import com.orbit.assistant.skills.ui.skillPreviewBody

class SkillPreviewTest {
    @Test fun railSkillDisplaysItsMarkdownBodyWithoutTheFileHeader() {
        val body = "## \u5165\u53e3\n- \u7528 `phone_launch_app` \u6253\u5f00\u94c1\u8def <\u53c2\u6570>\u3002\n\n## \u6b65\u9aa4\n1. \u9009\u62e9**\u51fa\u53d1\u65e5\u671f**\u3002"
        val document = "\uFEFF---\nname: train-fare\ndisplay: \u67e5\u8f66\u6b21\n---\n$body".replace("\n", "\r\n")
        assertEquals(body, skillPreviewBody(document))
        val blocks = MarkdownModel.parse(skillPreviewBody(document))
        assertEquals(listOf("\u5165\u53e3", "\u6b65\u9aa4"), blocks.filterIsInstance<MdBlock.Heading>().map { it.text.text })
        assertEquals(listOf(null, 1), blocks.filterIsInstance<MdBlock.ListBlock>().map { it.start })
    }

    @Test fun sectionLayoutKeepsPreambleNestedHeadingsAndFencedText() {
        val blocks = MarkdownModel.parse("\u524d\u8a00\n\n## \u6b65\u9aa4\n3. \u4ece\u7b2c\u4e09\u6b65\u5f00\u59cb\n\n### \u8865\u5145\n\n```md\n## \u793a\u4f8b\u6807\u9898\n```\n\n## \u7ed3\u675f")
        val sections = readingSections(blocks)
        assertEquals(listOf(null, "\u6b65\u9aa4", "\u7ed3\u675f"), sections.map { it.title?.text?.text })
        assertEquals(3, (sections[1].blocks.first() as MdBlock.ListBlock).start)
        assertEquals(blocks, sections.flatMap { listOfNotNull(it.title) + it.blocks })
    }

    @Test fun plainMarkdownAndIncompleteFilesDoNotLoseText() {
        for (text in listOf("---\n\u666e\u901a\u6bb5\u843d\n---\n\u7ed3\u5c3e", "---\nname: train-fare", "\u666e\u901a\u6bb5\u843d", "---\nname: train-fare\n---")) {
            assertEquals(text, skillPreviewBody(text))
        }
    }
}
