package com.orbit.assistant.core.agent

import com.orbit.assistant.core.learn.knowledge.KnowledgeStore
import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.testing.FakeChatModel
import com.orbit.assistant.core.testing.FakeRequest
import com.orbit.assistant.core.testing.Screen
import com.orbit.assistant.core.testing.ScriptedScreen
import com.orbit.assistant.core.testing.button
import com.orbit.assistant.core.testing.fakeModel
import com.orbit.assistant.core.testing.label
import com.orbit.assistant.core.assembly.toolDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * \u5256\u6790\u5de5\u5177:\u7528\u5047\u6a21\u578b\u9a71\u52a8\u771f\u7684 AgentLoop \u8dd1\u4e00\u4e2a\u5178\u578b\u591a\u6b65\u624b\u673a\u4efb\u52a1,\u9010\u8f6e\u6253\u5370\u53d1\u7ed9\u6a21\u578b\u7684
 * \u8f93\u5165 token \u7ed3\u6784(\u56fa\u5b9a\u5f00\u9500 = \u7cfb\u7edf\u63d0\u793a\u8bcd + \u5de5\u5177\u5b9a\u4e49;\u5386\u53f2 = \u6d88\u606f\u5217\u8868;\u56fe\u7247\u6570)\u3002
 * \u53e3\u5f84\u4e0e ModelCaller \u5b8c\u5168\u4e00\u81f4:overhead = TokenEstimate.of(system) + Σ TokenEstimate.of(name+desc+schema),
 * history = TokenEstimate.of(messages)\u3002
 * \u6ce8\u610f:\u5047\u6a21\u578b\u65e0\u89c6\u89c9,history \u91cc\u6ca1\u6709\u622a\u56fe\u56fe\u7247;\u5b9e\u673a\u6bcf\u770b\u4e00\u6b21\u5c4f\u8fd8\u9644\u4e00\u5f20 ~1280px \u622a\u56fe(\u7ea6 983 token),
 * \u62a5\u544a\u672b\u5c3e\u5355\u72ec\u4f30\u4e86\u8fd9\u5757\u3002\u8dd1\u6cd5:./gradlew :core:test --tests '*TokenProfileTest' --info
 */
class TokenProfileTest {

    private fun overheadTokens(system: String, tools: List<ToolSpec>): Int =
        TokenEstimate.of(system) + tools.sumOf { TokenEstimate.of(it.name + it.description + it.parametersJsonSchema) }

    private fun historyTokens(req: FakeRequest): Int = TokenEstimate.of(req.messages)

    private fun imageCount(req: FakeRequest): Int =
        req.messages.sumOf { m -> m.parts.count { it is Part.Image } }

    @Test fun profileTypicalPhoneTask() = runTest {
        // \u4e00\u4e2a\u5e38\u89c1\u7684\u300c\u67e5 WLAN \u8fde\u63a5\u72b6\u6001\u300d\u4efb\u52a1:\u770b\u5c4f → \u70b9 → \u770b\u5c4f → \u70b9 → \u770b\u5c4f → \u56de\u7b54(3 \u6b21\u770b\u5c4f)\u3002
        val screen = ScriptedScreen(listOf(
            Screen(SETTINGS, listOf(label("@e1", "\u8bbe\u7f6e", 80), button("@e2", "WLAN", 300), button("@e3", "\u84dd\u7259", 400))),
            Screen(SETTINGS, listOf(label("@e1", "WLAN", 80), label("@e2", "\u5df2\u5f00\u542f", 200), label("@e3", "home-5G", 320), label("@e4", "\u5df2\u8fde\u63a5", 360))),
            Screen(SETTINGS, listOf(label("@e1", "home-5G", 80), label("@e2", "\u5df2\u8fde\u63a5", 200), label("@e3", "\u4fe1\u53f7\u5f3a", 300))),
        ))
        val main = fakeModel("main") {
            reply { thinking("\u5148\u770b\u8bbe\u7f6e\u9996\u9875"); text("\u770b\u4e00\u4e0b\u8bbe\u7f6e\u9996\u9875"); call("phone_observe") }
            call("phone_tap", "ref" to "@e2", "snapshotId" to "s1")
            call("phone_observe")
            call("phone_tap", "ref" to "@e3", "snapshotId" to "s2")
            call("phone_observe")
            answer("\u624b\u673a\u8fde\u7684\u662f home-5G,\u5df2\u8fde\u63a5,\u4fe1\u53f7\u5f3a\u3002")
        }
        val catalog by lazy { GuideCatalog.loadBundled() }
        val bundled by lazy { KnowledgeStore(KnowledgeStore.loadBundled()) }
        val loop = AgentLoop(
            main, toolDispatcher(screen, skills = catalog), SystemPrompt.identity(), maxSteps = 20,
            knowledge = bundled, skills = catalog,
        )
        val end = loop.run("\u770b\u770b\u624b\u673a\u8fde\u7684\u54ea\u4e2a WLAN")
        assertTrue("$end", end is TaskState.Succeeded)

        val sb = StringBuilder()
        sb.append("=== \u5178\u578b\u4efb\u52a1 token \u5256\u6790(\u5047\u6a21\u578b\u9a71\u52a8, \u53e3\u5f84=ModelCaller) ===\n")
        sb.append("\u4efb\u52a1:\u770b\u770b\u624b\u673a\u8fde\u7684\u54ea\u4e2a WLAN;\u5171 ${main.requests.size} \u8f6e\n\n")
        sb.append("%-3s %8s %8s %8s %5s %8s\n".format("\u8f6e", "\u7cfb\u7edf", "\u5de5\u5177", "\u5386\u53f2", "\u56fe\u7247", "\u5408\u8ba1"))
        var totalInput = 0
        var totalSystem = 0
        var totalTools = 0
        var totalHistory = 0
        main.requests.forEachIndexed { i, req ->
            val sys = TokenEstimate.of(req.system)
            val tools = overheadTokens(req.system, req.tools) - sys
            val hist = historyTokens(req)
            val img = imageCount(req)
            val total = sys + tools + hist
            totalInput += total; totalSystem += sys; totalTools += tools; totalHistory += hist
            sb.append("%-3d %8d %8d %8d %5d %8d\n".format(i + 1, sys, tools, hist, img, total))
        }
        sb.append("\n\u5408\u8ba1\u8f93\u5165 token: $totalInput(\u7cfb\u7edf $totalSystem + \u5de5\u5177 $totalTools + \u5386\u53f2 $totalHistory)\n")
        sb.append("\u56fa\u5b9a\u5f00\u9500(\u6bcf\u8f6e\u90fd\u91cd\u53d1\u7684 \u7cfb\u7edf+\u5de5\u5177): ${totalSystem + totalTools},\u5360 ${"%.1f".format((totalSystem + totalTools) * 100.0 / totalInput)}%%\n")

        // \u5b9e\u673a\u56fe\u7247:\u6bcf\u6b21 phone_observe \u9644\u4e00\u5f20\u622a\u56fe,ModelImage \u7f29\u5230 1280 \u8fb9\u3001JPEG 80,\u7ea6 983 token/\u5f20\u3002
        val observesReal = main.requests.count { "phone_observe" in it.toolNames }
        val imageEstimate = observesReal * 983
        sb.append("\u5b9e\u673a\u770b\u5c4f $observesReal \u6b21 ≈ \u56fe\u7247 $imageEstimate token(\u4f30,\u4e0d\u5728\u4e0a\u9762\u5386\u53f2\u5217\u91cc)\n")
        sb.append("\u5b9e\u673a\u5408\u8ba1(\u542b\u56fe\u7247): ${totalInput + imageEstimate}\n")

        println(sb)
    }

    @Test fun toolCostAudit() {
        // \u7eaf\u624b\u673a\u4efb\u52a1(\u548c simplePhoneTask \u540c\u53e3\u5f84)\u5168\u5c55\u5f00\u540e\u7684\u5de5\u5177\u96c6 = \u7b2c 2 \u8f6e\u8d77\u6bcf\u8f6e\u90fd\u53d1\u7ed9\u6a21\u578b\u7684\u90a3\u4efd\u3002
        val dispatcher = toolDispatcher(FakeScreen())
        val specs = dispatcher.offeredNow(all = true)
        data class Row(val name: String, val nameT: Int, val descT: Int, val schemaT: Int, val total: Int)
        val rows = specs.map { s ->
            val nameT = TokenEstimate.of(s.name)
            val descT = TokenEstimate.of(s.description)
            val schemaT = TokenEstimate.of(s.parametersJsonSchema)
            Row(s.name, nameT, descT, schemaT, nameT + descT + schemaT)
        }.sortedByDescending { it.total }
        val total = rows.sumOf { it.total }
        val nameSum = rows.sumOf { it.nameT }
        val descSum = rows.sumOf { it.descT }
        val schemaSum = rows.sumOf { it.schemaT }

        val sb = StringBuilder()
        sb.append("=== \u5de5\u5177\u5b9a\u4e49\u6210\u672c\u5ba1\u8ba1(\u624b\u673a\u4efb\u52a1\u5168\u5c55\u5f00, ${rows.size} \u4e2a\u5de5\u5177) ===\n")
        sb.append("\u5408\u8ba1 ${total} token = \u540d\u5b57 $nameSum + \u63cf\u8ff0 $descSum + schema $schemaSum\n\n")
        sb.append("\u6700\u80a5\u7684 15 \u4e2a:\n")
        sb.append("%-24s %6s %6s %6s %6s\n".format("\u5de5\u5177", "\u540d\u5b57", "\u63cf\u8ff0", "schema", "\u5408\u8ba1"))
        rows.take(15).forEach { sb.append("%-24s %6d %6d %6d %6d\n".format(it.name, it.nameT, it.descT, it.schemaT, it.total)) }

        // reason \u5b57\u6bb5\u7684\u91cd\u590d\u6210\u672c:\u6bcf\u4e2a\u975e ownReason \u5de5\u5177\u90fd\u5e26\u4e00\u6bb5 ~24 token \u7684\u8bf4\u660e\u3002
        val reasonTokens = TokenEstimate.of(com.orbit.assistant.core.tool.REASON_NOTE)
        val withReason = specs.count { "\"reason\"" in it.parametersJsonSchema }
        sb.append("\n\u6bcf\u4e2a\u5de5\u5177\u90fd\u91cd\u590d\u7684 reason \u8bf4\u660e:${reasonTokens} token × $withReason \u4e2a\u5de5\u5177 ≈ ${reasonTokens * withReason} token/\u8f6e\n")
        println(sb)
    }

    private companion object { const val SETTINGS = "com.android.settings" }
}
