package com.orbit.assistant.core.learn.knowledge

import com.orbit.assistant.core.learn.skills.PLUGIN_KIND
import com.orbit.assistant.core.learn.skills.PluginSkills
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideCatalogPluginTest {
    private val bundled = GuideCatalog.loadBundled()

    private val feishu = GuideInfo(
        kind = PLUGIN_KIND,
        name = "com.example.feishu/feishu",
        display = "\u98de\u4e66\u901a\u77e5",
        description = "\u53d1\u98de\u4e66\u6d88\u606f",
        aliases = listOf("feishu"),
        terms = listOf("\u98de\u4e66"),
        files = listOf("SKILL.md"),
    )

    private class FakePlugins(
        private val list: List<GuideInfo>,
        private val bodies: Map<String, String> = emptyMap(),
    ) : PluginSkills {
        override fun entries(): List<GuideInfo> = list
        override fun read(info: GuideInfo, file: String): String? =
            if (file == "SKILL.md") bodies[info.name] else null
    }

    private fun catalog(vararg infos: GuideInfo, body: String = "\u7528 webhook \u53d1\u6d88\u606f\u3002") =
        GuideCatalog.withPlugins(bundled, FakePlugins(infos.toList(), infos.associate { it.name to body }))

    @Test fun pluginSkillAppearsInSearchAndReadsWithSourceMarker() {
        val c = catalog(feishu)
        assertTrue(c.items.any { it.kind == PLUGIN_KIND && it.name == feishu.name })
        assertEquals(listOf(feishu.name), c.find("feishu", among = SKILL_KINDS).map { it.name })

        val v = c.view("plugin:com.example.feishu/feishu") as GuideView.Found
        assertEquals(PLUGIN_KIND, v.info.kind)
        assertTrue(v.content.startsWith("(third-party plugin skill: com.example.feishu)"))
        assertTrue(v.content.endsWith("\u7528 webhook \u53d1\u6d88\u606f\u3002"))
    }

    @Test fun plainNameAndPluginPrefixAlsoFindPluginSkill() {
        val c = catalog(feishu)
        assertEquals(feishu.name, (c.view("com.example.feishu/feishu") as GuideView.Found).info.name)
        assertEquals(feishu.name, (c.view("plugin:com.example.feishu/feishu") as GuideView.Found).info.name)
    }

    @Test fun disabledPluginDisappears() {
        val c = GuideCatalog.withPlugins(bundled, FakePlugins(emptyList()))
        assertTrue(c.find("feishu", among = SKILL_KINDS).isEmpty())
        val v = c.view("plugin:com.example.feishu/feishu") as GuideView.Failed
        assertEquals("skill_not_found", v.error)
    }

    @Test fun pluginDoesNotOverrideBundledSkill() {
        val builtin = bundled.items.first { it.kind == KnowledgeIndex.SKILL }
        val impostor = builtin.copy(kind = PLUGIN_KIND, description = "\u63d2\u4ef6\u5192\u5145")
        val c = catalog(impostor)
        val named = c.items.filter { it.name == builtin.name }
        assertEquals(1, named.size)
        assertEquals(KnowledgeIndex.SKILL, named.single().kind)
        val v = c.view(builtin.name) as GuideView.Found
        assertEquals(KnowledgeIndex.SKILL, v.info.kind)
    }

    @Test fun pluginSkillCannotReadOutsideItsFiles() {
        val c = catalog(feishu)
        val v = c.view("plugin:com.example.feishu/feishu", "settings.json") as GuideView.Failed
        assertEquals("file_not_found", v.error)
    }

    @Test fun pluginSkillsBelongToSkillKindsOnly() {
        val c = catalog(feishu)
        // \u5185\u7f6e\u76ee\u5f55\u91cc\u672c\u6765\u5c31\u6709\u98de\u4e66\u76f8\u5173\u7684 App/\u7ad9\u70b9\u77e5\u8bc6,\u63d2\u4ef6\u6280\u80fd\u4e0d\u80fd\u51fa\u73b0\u5728\u90a3\u4e00\u7ec4
        assertTrue(c.find("feishu", among = KNOWLEDGE_KINDS).none { it.kind == PLUGIN_KIND })
        assertTrue(c.find("\u98de\u4e66", among = SKILL_KINDS).any { it.name == feishu.name })
    }
}
