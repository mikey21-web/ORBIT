package com.orbit.assistant.chat

import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.GroupMember
import com.orbit.assistant.core.model.ListedModel
import com.orbit.assistant.core.model.ModelGroup
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.settings.AesGcmKeyCipher
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.RoleChoices
import com.orbit.assistant.settings.connect
import com.orbit.assistant.settings.ensureConfig
import com.orbit.assistant.settings.saveGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

/** \u7528\u91cf\u9762\u677f\u300c\u5f53\u524d\u6a21\u578b\u300d\u533a\u7684\u89e3\u6790:\u5177\u4f53\u6a21\u578b\u3001\u6a21\u578b\u7ec4\u4e0e\u6ca1\u9009\u4e3b\u6a21\u578b\u5404\u8d70\u54ea\u6761\u8def;\u672c\u5bf9\u8bdd\u5355\u72ec\u6307\u5b9a\u4e3b\u6a21\u578b\u65f6\u8ddf\u7740\u5bf9\u8bdd\u8d70\u3002 */
class CurrentModelAllowanceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun caps(tools: Boolean = true) = Capabilities(toolCalls = tools, vision = false, contextTokens = 64_000, reasoning = false)
    private fun provider(id: String, name: String = id) = Provider(id = id, name = name, kind = ProviderConfig.Kind.OpenAiCompat, baseUrl = "https://$id.example.com")
    private fun config(id: String, providerId: String, name: String = "", model: String = "$id-model") =
        ProviderConfig(id = id, kind = ProviderConfig.Kind.OpenAiCompat, baseUrl = "https://$providerId.example.com", model = model, capabilities = caps(), name = name, providerId = providerId)

    private val providers = listOf(provider("p1", "DeepSeek"), provider("p2", "Kimi"), provider("p3", "\u667a\u8c31"))

    @Test fun concreteModelShowsItsModelIdAndOnlyItsProvider() {
        // \u663e\u793a\u53e3\u5f84\u8ddf\u8bbe\u7f6e\u91cc\u6a21\u578b\u884c\u4e00\u81f4:\u7528\u6a21\u578b\u6807\u8bc6;name \u4e0d\u770b(use() \u5efa\u7684\u914d\u7f6e name \u5c31\u662f\u670d\u52a1\u5546\u540d)
        val info = currentModelAllowance(
            RoleChoices(main = "c1"), listOf(config("c1", "p1", name = "\u670d\u52a1\u5546\u8d77\u7684\u540d\u5b57")), emptyList(), providers,
        )
        assertEquals(CurrentModelAllowance("c1-model", listOf(providers[0])), info)
    }

    @Test fun groupShowsItsNameAndDistinctProvidersOfEnabledMembers() {
        val group = ModelGroup(
            id = "g1", name = "\u5907\u4efd\u7ec4", strategy = com.orbit.assistant.core.model.GroupStrategy.Failover,
            members = listOf(
                GroupMember("c1", enabled = true),
                GroupMember("c2", enabled = true),
                GroupMember("c3", enabled = true),
                GroupMember("c4", enabled = false),
                GroupMember("missing", enabled = true),
            ),
        )
        // c1\u3001c2 \u540c\u5c5e p1,\u53bb\u91cd\u6210\u4e00\u5bb6;c3 \u662f p2;\u7981\u7528\u7684 c4(p3)\u4e0e\u627e\u4e0d\u5230\u914d\u7f6e\u7684\u6210\u5458\u4e0d\u7b97
        val info = currentModelAllowance(
            RoleChoices(mainGroup = "g1"),
            listOf(config("c1", "p1"), config("c2", "p1"), config("c3", "p2"), config("c4", "p3")),
            listOf(group), providers,
        )
        assertEquals(CurrentModelAllowance("\u5907\u4efd\u7ec4", listOf(providers[0], providers[1])), info)
    }

    @Test fun noMainModelHidesTheSection() {
        assertNull(currentModelAllowance(RoleChoices(), emptyList(), emptyList(), providers))
        assertNull(currentModelAllowance(RoleChoices(), listOf(config("c1", "p1")), emptyList(), providers))
    }

    @Test fun staleReferencesFallBackToNothing() {
        // \u914d\u7f6e\u5df2\u88ab\u5220(\u4e0d\u5728 configs)\u6216\u670d\u52a1\u5546\u5df2\u4e0d\u5b58\u5728(prune)\u90fd\u4e0d\u663e\u793a,\u4e0d\u62ff\u65e7\u4f59\u989d\u8bef\u5bfc
        assertNull(currentModelAllowance(RoleChoices(main = "gone"), emptyList(), emptyList(), providers))
        val info = currentModelAllowance(
            RoleChoices(main = "c1"), listOf(config("c1", "gone-provider")), emptyList(), providers,
        )
        assertNull(info)
        assertNull(currentModelAllowance(RoleChoices(mainGroup = "gone"), emptyList(), emptyList(), providers))
    }

    // ---- \u672c\u5bf9\u8bdd\u7684\u4e3b\u6a21\u578b\u9009\u62e9(\u8f93\u5165\u6846\u4e0a\u65b9\u7684\u4e3b\u6a21\u578b\u5165\u53e3) ----

    private fun store() = ProviderStore(tmp.root, AesGcmKeyCipher { key })

    /** \u8fde\u4e0a\u4e00\u5bb6\u670d\u52a1\u5546\u5e76\u5217\u51fa\u5b83\u7684\u6a21\u578b,\u4e0d\u9009\u4efb\u4f55\u7528\u9014\u3002 */
    private fun connected(s: ProviderStore, name: String, host: String, vararg models: String): Provider =
        s.connect(name, ProviderConfig.Kind.OpenAiCompat, "https://$host.test/v1", "key", models.map { ListedModel(it) })

    /** \u4e00\u5bb6\u53ea\u6302\u4e00\u4e2a\u6a21\u578b\u7684\u670d\u52a1\u5546,\u987a\u624b\u628a\u6a21\u578b\u914d\u7f6e\u5efa\u597d;\u8fd4\u56de (\u670d\u52a1\u5546, \u914d\u7f6e id)\u3002 */
    private fun ownModel(s: ProviderStore, name: String, host: String, model: String, tools: Boolean = true): Pair<Provider, String> {
        val p = connected(s, name, host, model)
        return p to s.ensureConfig(p.id, model, caps(tools))!!
    }

    @Test fun conversationOverrideReplacesTheGlobalMainModel() {
        val s = store()
        val global = connected(s, "\u5168\u5c40\u670d\u52a1\u5546", "global", "m-a")
        assertTrue(s.use(ModelRole.Main, global.id, "m-a", caps()))
        val (own, ownConfig) = ownModel(s, "\u672c\u5bf9\u8bdd\u670d\u52a1\u5546", "own", "m-b")

        // \u8ddf\u968f\u5168\u5c40:\u7167\u65e7\u663e\u793a\u5168\u5c40\u4e3b\u6a21\u578b\u548c\u5b83\u7684\u670d\u52a1\u5546
        assertEquals(CurrentModelAllowance("m-a", listOf(global)), currentModelAllowance(s))
        assertEquals(CurrentModelAllowance("m-a", listOf(global)), currentModelAllowance(s, null))
        // \u672c\u5bf9\u8bdd\u5355\u72ec\u6307\u5b9a\u4e86\u522b\u7684\u6a21\u578b:\u663e\u793a\u5b83\u548c\u5b83\u7684\u670d\u52a1\u5546,\u5168\u5c40\u90a3\u5bb6\u4e0d\u51fa\u73b0
        assertEquals(CurrentModelAllowance("m-b", listOf(own)), currentModelAllowance(s, ModelChoice.Model(ownConfig)))
    }

    @Test fun conversationGroupOverrideShowsTheGroupAndItsProviders() {
        val s = store()
        val global = connected(s, "\u5168\u5c40\u670d\u52a1\u5546", "global", "m-a")
        assertTrue(s.use(ModelRole.Main, global.id, "m-a", caps()))
        val kimi = connected(s, "Kimi", "kimi", "k1", "k2")
        val deepseek = connected(s, "DeepSeek", "deepseek", "d1")
        val k1 = s.ensureConfig(kimi.id, "k1", caps())!!
        val k2 = s.ensureConfig(kimi.id, "k2", caps())!!
        val d1 = s.ensureConfig(deepseek.id, "d1", caps())!!
        assertTrue(s.saveGroup(ModelGroup("g", "\u672c\u5bf9\u8bdd\u7684\u7ec4", members = listOf(GroupMember(k1), GroupMember(k2), GroupMember(d1)))))

        // \u7ec4\u540d + \u542f\u7528\u6210\u5458\u7684\u670d\u52a1\u5546\u53bb\u91cd:Kimi \u7684\u4e24\u4e2a\u6210\u5458\u7b97\u4e00\u5bb6
        assertEquals(CurrentModelAllowance("\u672c\u5bf9\u8bdd\u7684\u7ec4", listOf(kimi, deepseek)), currentModelAllowance(s, ModelChoice.Group("g")))
    }

    @Test fun invalidConversationOverrideFallsBackToTheGlobalMainModel() {
        val s = store()
        val global = connected(s, "\u5168\u5c40\u670d\u52a1\u5546", "global", "m-a")
        assertTrue(s.use(ModelRole.Main, global.id, "m-a", caps()))
        val (_, noTools) = ownModel(s, "\u4e0d\u652f\u6301\u5de5\u5177\u7684", "notools", "m-c", tools = false)

        // \u6307\u5411\u7684\u914d\u7f6e\u5df2\u7ecf\u4e0d\u5728\u4e86(\u5220\u4e86 Key\u3001\u6e05\u6389\u4e86\u914d\u7f6e)\u3001\u7ec4\u5df2\u4e0d\u5b58\u5728\u3001\u6216\u90a3\u4e2a\u6a21\u578b\u5f53\u4e0d\u4e86\u4e3b\u6a21\u578b:
        // \u8fd9\u4e2a\u5bf9\u8bdd\u4e0b\u4e00\u6b21\u4efb\u52a1\u5b9e\u9645\u4f1a\u7528\u5168\u5c40\u4e3b\u6a21\u578b,\u9762\u677f\u663e\u793a\u7684\u4e5f\u5fc5\u987b\u662f\u5b83
        val expected = CurrentModelAllowance("m-a", listOf(global))
        assertEquals(expected, currentModelAllowance(s, ModelChoice.Model("gone")))
        assertEquals(expected, currentModelAllowance(s, ModelChoice.Group("gone")))
        assertEquals(expected, currentModelAllowance(s, ModelChoice.Model(noTools)))
    }

    @Test fun conversationOverrideCountsEvenWithoutAGlobalMainModel() {
        val s = store()
        val (own, ownConfig) = ownModel(s, "\u672c\u5bf9\u8bdd\u670d\u52a1\u5546", "own", "m-b")

        // \u5168\u5c40\u6ca1\u9009\u4e3b\u6a21\u578b\u65f6\u672c\u6765\u4e0d\u663e\u793a\u8fd9\u4e2a\u533a;\u672c\u5bf9\u8bdd\u6307\u5b9a\u4e86\u4e00\u4e2a\u80fd\u7528\u7684,\u5b83\u5c31\u662f\u8fd9\u4e2a\u5bf9\u8bdd\u8981\u7528\u7684\u6a21\u578b
        assertNull(currentModelAllowance(s))
        assertEquals(CurrentModelAllowance("m-b", listOf(own)), currentModelAllowance(s, ModelChoice.Model(ownConfig)))
    }
}
