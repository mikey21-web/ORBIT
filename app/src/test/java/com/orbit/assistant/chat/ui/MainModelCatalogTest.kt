package com.orbit.assistant.chat.ui

import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.GroupMember
import com.orbit.assistant.core.model.ListedModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelGroup
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.model.Usage
import com.orbit.assistant.settings.AesGcmKeyCipher
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.RoleChoice
import com.orbit.assistant.settings.choose
import com.orbit.assistant.settings.connect
import com.orbit.assistant.settings.deleteGroup
import com.orbit.assistant.settings.ensureConfig
import com.orbit.assistant.settings.removeProvider
import com.orbit.assistant.settings.saveGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class MainModelCatalogTest {
    @get:Rule val tmp = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun store() = ProviderStore(tmp.root, AesGcmKeyCipher { key }, userAgent = "Orbit/test") { cfg, _, _, _ ->
        FakeModel(cfg.model, cfg.capabilities)
    }

    private fun ProviderStore.connectOne(name: String, vararg models: String): Provider =
        connect(name, ProviderConfig.Kind.OpenAiCompat, "https://${name.lowercase()}.test/v1", "k", models.map { ListedModel(it) })

    private fun cap(tools: Boolean = true) = Capabilities(toolCalls = tools, vision = false, contextTokens = 64_000, reasoning = false)

    @Test fun optionsPutUsableGroupsBeforeModels() {
        val s = store()
        val p = s.connectOne("P", "m1", "m2")
        val a = s.ensureConfig(p.id, "m1", cap())!!
        val b = s.ensureConfig(p.id, "m2", cap())!!
        s.saveGroup(ModelGroup("g", "\u4e3b\u529b\u515c\u5e95", members = listOf(GroupMember(a), GroupMember(b))))

        val options = ProviderMainModelCatalog(s).options()
        assertEquals(listOf(ModelChoice.Group("g"), ModelChoice.Model(a), ModelChoice.Model(b)), options.map { it.choice })
        assertEquals("\u4e3b\u529b\u515c\u5e95", options[0].title)
        assertEquals(2, options[0].memberCount)
        assertTrue(options[0].group)
        assertEquals("P", options[1].subtitle)
        assertFalse(options[1].group)
    }

    @Test fun optionsOfferOnlyModelsThatSelectionAccepts() {
        val s = store()
        val p = s.connectOne("P", "zz-tool", "aa-plain")
        s.ensureConfig(p.id, "zz-tool", cap(tools = true))
        s.ensureConfig(p.id, "aa-plain", cap(tools = false))
        assertEquals(listOf("zz-tool"), ProviderMainModelCatalog(s).options().map { it.title })
    }

    @Test fun unusableGroupIsNotOffered() {
        val s = store()
        val p = s.connectOne("P", "plain")
        val a = s.ensureConfig(p.id, "plain", cap(tools = false))!!
        s.saveGroup(ModelGroup("g", "g", members = listOf(GroupMember(a))))
        assertTrue(ProviderMainModelCatalog(s).options().none { it.group })
    }

    @Test fun labelsCoverModelGroupAndFollowingSettings() {
        val s = store()
        val p = s.connectOne("P", "m1", "m2")
        val a = s.ensureConfig(p.id, "m1", cap())!!
        val b = s.ensureConfig(p.id, "m2", cap())!!
        s.saveGroup(ModelGroup("g", "\u4e3b\u529b\u515c\u5e95", members = listOf(GroupMember(a), GroupMember(b))))
        s.choose(ModelRole.Main, RoleChoice.Group("g"))
        val catalog = ProviderMainModelCatalog(s)

        assertEquals("\u4e3b\u529b\u515c\u5e95", catalog.globalLabel())
        assertEquals("\u4e3b\u529b\u515c\u5e95", catalog.label(ModelChoice.Group("g")))
        assertEquals("m2", catalog.label(ModelChoice.Model(b)))
        assertTrue(catalog.isGroup(ModelChoice.Group("g")))
        assertFalse(catalog.isGroup(ModelChoice.Model(b)))
        assertNull(catalog.label(ModelChoice.Model("gone")))
        assertNull(catalog.usable(ModelChoice.Model("gone")))
    }

    @Test fun followingASpecificMainModelUsesItsModelName() {
        val s = store()
        val p = s.connectOne("P", "m1")
        val a = s.ensureConfig(p.id, "m1", cap())!!
        s.choose(ModelRole.Main, RoleChoice.Model(a))
        assertEquals("m1", ProviderMainModelCatalog(s).globalLabel())
    }

    @Test fun catalogReflectsProviderAndGroupChangesWithoutRecreatingIt() {
        val s = store()
        val p = s.connectOne("P", "m1", "m2")
        val a = s.ensureConfig(p.id, "m1", cap())!!
        val b = s.ensureConfig(p.id, "m2", cap())!!
        s.saveGroup(ModelGroup("g", "\u4e3b\u529b\u515c\u5e95", members = listOf(GroupMember(a), GroupMember(b))))
        val catalog = ProviderMainModelCatalog(s)
        assertEquals(3, catalog.options().size)
        s.deleteGroup("g")
        assertTrue(catalog.options().none { it.group })
        // \u5220\u7ec4\u4f1a prune \u4e0d\u518d\u88ab\u5f15\u7528\u7684\u6210\u5458\u914d\u7f6e\uff1b\u91cd\u65b0\u52a0\u56de\u540e\u540c\u4e00\u76ee\u5f55\u5b9e\u4f8b\u4e5f\u8981\u7acb\u523b\u770b\u5230\u3002
        s.ensureConfig(p.id, "m1", cap())
        s.ensureConfig(p.id, "m2", cap())
        assertEquals(listOf("m1", "m2"), catalog.options().map { it.title })
        s.removeProvider(p.id)
        assertTrue(catalog.options().isEmpty())
        assertNull(catalog.globalLabel())
    }

    private class FakeModel(override val name: String, override val capabilities: Capabilities) : ChatModel {
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply =
            ModelReply(emptyList(), StopReason.EndTurn, Usage(1, 1))
    }
}
