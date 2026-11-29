package com.orbit.assistant.core.agent

import com.orbit.assistant.core.learn.knowledge.GuideCatalog
import com.orbit.assistant.core.learn.knowledge.KnowledgeStore
import com.orbit.assistant.core.model.ToolSpec
import com.orbit.assistant.core.testing.FakeRequest
import com.orbit.assistant.core.testing.Screen
import com.orbit.assistant.core.testing.ScriptedScreen
import com.orbit.assistant.core.testing.button
import com.orbit.assistant.core.testing.fakeModel
import com.orbit.assistant.core.testing.label
import com.orbit.assistant.core.assembly.toolDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * \u6210\u672c\u5256\u6790:\u8dd1\u771f\u5b9e AgentLoop \u62ff\u6bcf\u8f6e\u7684\u786e\u5207 token \u7ed3\u6784,\u518d\u5957\u4e00\u4e2a\u7f13\u5b58\u6a21\u578b\u4f30\u300c\u94b1\u300d\u82b1\u5728\u54ea\u3002
 * \u53e3\u5f84:overhead = \u7cfb\u7edf\u63d0\u793a\u8bcd + \u5de5\u5177\u5b9a\u4e49(\u6bcf\u8f6e\u91cd\u53d1\u3001\u53ef\u7f13\u5b58);history = \u6d88\u606f\u6587\u672c(\u53ef\u7f13\u5b58);
 * image = \u6bcf\u6b21\u770b\u5c4f\u4e00\u5f20 ~1280px JPEG(983 token)\u3002\u5047\u6a21\u578b\u65e0\u89c6\u89c9,\u622a\u56fe\u6309 983/\u6b21\u4f30\u7b97,\u843d\u5728\u89c2\u5bdf\u7ed3\u679c\u8fdb\u5165\u7684\u4e0b\u4e00\u8f6e\u3002
 * \u7f13\u5b58\u6a21\u578b(Anthropic \u5f0f):\u547d\u4e2d\u524d\u7f00 ×0.1\u3001\u65b0\u5199\u5165 ×1.25\u3002
 * \u8dd1\u6cd5:./gradlew :core:test --tests '*CostBreakdownTest' --info
 */
class CostBreakdownTest {

    private fun overheadTokens(system: String, tools: List<ToolSpec>): Int =
        TokenEstimate.of(system) + tools.sumOf { TokenEstimate.of(it.name + it.description + it.parametersJsonSchema) }

    private fun historyTokens(req: FakeRequest): Int = TokenEstimate.of(req.messages)

    /** \u4e00\u4e2a\u300c\u770b\u5c4f → \u70b9 → \u770b\u5c4f …\u300d\u7684\u624b\u673a\u4efb\u52a1:cycles \u6b21\u70b9\u51fb,cycles+1 \u6b21\u770b\u5c4f,2+2*cycles \u8f6e\u3002 */
    private suspend fun phoneScenario(name: String, cycles: Int): List<FakeRequest> {
        val screens = (0..cycles).map { i ->
            Screen("com.android.settings", listOf(
                label("@e1", "\u9875\u9762 ${i + 1} \u7684\u6807\u9898", 120),
                button("@e2", "\u4e0b\u4e00\u9875\u6309\u94ae $i", 420),
                label("@e3", "\u8fd9\u9875\u6b63\u6587\u7684\u4e00\u4e9b\u8bf4\u660e\u6587\u5b57 ${i}", 280),
            ))
        }
        val main = fakeModel(name) {
            reply { thinking("\u5148\u770b\u5f53\u524d\u8fd9\u4e00\u5c4f"); text("\u770b\u4e00\u4e0b\u5f53\u524d\u5c4f\u5e55"); call("phone_observe") }
            repeat(cycles) { i ->
                call("phone_tap", "ref" to "@e2", "snapshotId" to "s${i + 1}")
                call("phone_observe")
            }
            answer("\u505a\u5b8c\u4e86,\u4e00\u5171\u770b\u4e86 ${cycles + 1} \u9875\u3002")
        }
        val catalog by lazy { GuideCatalog.loadBundled() }
        val bundled by lazy { KnowledgeStore(KnowledgeStore.loadBundled()) }
        val loop = AgentLoop(
            main, toolDispatcher(ScriptedScreen(screens), skills = catalog), SystemPrompt.identity(),
            maxSteps = 300, knowledge = bundled, skills = catalog,
        )
        loop.run("\u5b8c\u6210\u8fd9\u4e2a\u591a\u6b65\u624b\u673a\u4efb\u52a1")
        return main.requests
    }

    @Test fun costAcrossScenarios() = runTest {
        val imgPerObserve = 983
        val scenarios = listOf(
            "\u7b80\u5355(3\u6b21\u770b\u5c4f)" to 2,
            "\u4e2d\u7b49(8\u6b21\u770b\u5c4f)" to 7,
            "\u957f\u4efb\u52a1(16\u6b21\u770b\u5c4f)" to 15,
        )

        val sb = StringBuilder()
        sb.append("=== \u6210\u672c\u5256\u6790(\u771f\u5b9e AgentLoop \u7684 token \u7ed3\u6784 + \u4f30\u7b97\u7f13\u5b58\u6210\u672c) ===\n\n")
        sb.append("\u7f13\u5b58\u6a21\u578b:Anthropic \u5f0f —— \u547d\u4e2d\u524d\u7f00 ×0.1\u3001\u65b0\u5199\u5165 ×1.25;\u56fe\u7247\u662f\u65b0\u5185\u5bb9(×1.25 \u9996\u6b21,\u968f\u5386\u53f2\u590d\u8bfb ×0.1)\u3002\n\n")

        for ((name, cycles) in scenarios) {
            val requests = phoneScenario(name, cycles)
            val turns = requests.size
            val observes = cycles + 1

            var prevOverhead = 0
            var prevHistory = 0
            var totalOverhead = 0
            var totalHistory = 0
            var cachedCost = 0.0
            var writtenCost = 0.0

            requests.forEachIndexed { i, req ->
                val overhead = overheadTokens(req.system, req.tools)
                val hist = historyTokens(req)
                val newImg = if (i % 2 == 1) imgPerObserve else 0 // \u89c2\u5bdf\u7ed3\u679c\u622a\u56fe\u5728\u4e0b\u4e00\u8f6e\u8fdb\u5386\u53f2
                totalOverhead += overhead
                totalHistory += hist
                val overheadChanged = overhead != prevOverhead
                val cached = (if (overheadChanged) 0 else overhead) + prevHistory + (i / 2) * imgPerObserve
                val written = (if (overheadChanged) overhead else 0) + (hist - prevHistory).coerceAtLeast(0) + newImg
                cachedCost += 0.1 * cached
                writtenCost += 1.25 * written
                prevOverhead = overhead
                prevHistory = hist
            }
            val imageTokens = observes * imgPerObserve
            val totalTokens = totalOverhead + totalHistory + imageTokens
            val estCost = cachedCost + writtenCost

            sb.append("■ $name  —  $turns \u8f6e / $observes \u6b21\u770b\u5c4f\n")
            sb.append("   token \u6784\u6210: \u56fa\u5b9a\u5f00\u9500(\u7cfb\u7edf+\u5de5\u5177) %8d  (%.0f%%)\n".format(totalOverhead, totalOverhead * 100.0 / totalTokens))
            sb.append("               \u5386\u53f2\u6587\u672c        %8d  (%.0f%%)\n".format(totalHistory, totalHistory * 100.0 / totalTokens))
            sb.append("               \u56fe\u7247            %8d  (%.0f%%)\n".format(imageTokens, imageTokens * 100.0 / totalTokens))
            sb.append("               \u5408\u8ba1            %8d token\n".format(totalTokens))
            sb.append("   \u4f30\u7b97\u6210\u672c(\u7f13\u5b58\u540e): ~%.0f \u8ba1\u4ef7\u5355\u4f4d  (\u65e0\u7f13\u5b58 %.0f, \u7f13\u5b58\u7701 %.0f%%)\n".format(
                estCost, totalTokens * 1.0, (1 - estCost / totalTokens) * 100))
            sb.append("   \u5176\u4e2d: \u7f13\u5b58\u8bfb ~%.0f (%.0f%%), \u65b0\u5199\u5165 ~%.0f (%.0f%%)\n\n".format(
                cachedCost, cachedCost * 100.0 / estCost, writtenCost, writtenCost * 100.0 / estCost))
        }
        println(sb)
    }
}
