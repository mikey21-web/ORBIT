package com.orbit.assistant.core.learn.teach

import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.Message
import com.orbit.assistant.core.model.ModelReply
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.model.StopReason
import com.orbit.assistant.core.model.ToolSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TeachDraftTest {
    private val id = "b".repeat(32)

    private class FixedModel(private val reply: String) : ChatModel {
        override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 8_000, reasoning = false)
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply =
            ModelReply(listOf(Part.Text(reply)), StopReason.EndTurn, null)
    }

    private suspend fun drafted(reply: String) = TeachDraft.draft(
        session(), route(), FixedModel(reply), emptySet(), null, emptySet(), { false }, 1_000L,
    )

    private fun session() = TeachSession(
        id = id,
        goal = "\u5728\u5c0f\u7ea2\u4e66\u641c\u7d22\u88c5\u4fee\u5e76\u6536\u85cf\u7b2c\u4e00\u6761",
        phase = TeachPhase.Reviewing,
        steps = listOf(
            TeachStep(
                id = 1, atMs = 1_000L, packageName = "com.xingin.xhs", window = "\u9996\u9875",
                kind = TeachKind.Click, nodeName = "\u641c\u7d22", viewId = null,
                insufficient = false, sensitiveOmitted = false, needsClarification = false,
            ),
        ),
    )

    private fun route() = TeachRoute(
        steps = listOf(
            RouteStep("com.xingin.xhs", "\u542f\u52a8 com.xingin.xhs", null),
            RouteStep("com.xingin.xhs", "[\u89c2\u5bdf\u5230] \u70b9\u4e86\u300c\u641c\u7d22\u300d\uff08com.xingin.xhs · \u9996\u9875\uff09", TeachKind.Click),
        ),
        apps = listOf(RouteApp("com.xingin.xhs", "com.xingin.xhs", false)),
        folded = listOf("\u5207\u5230\u300c\u684c\u9762\u300d", "\u70b9\u4e86\u300c\u5c0f\u7ea2\u4e66\u300d"),
    )

    @Test fun requestTellsTheModelToUseDirectLaunchesAndLinks() {
        val req = TeachDraft.request(session(), route())
        assertTrue(req.contains("\u542f\u52a8 com.xingin.xhs"))
        assertTrue(req.contains("\u76f4\u63a5\u6253\u5f00"))
        assertTrue(req.contains("\u4e0d\u8981\u5199") && req.contains("\u684c\u9762"))
    }

    @Test fun requestCarriesTheFoldedHumanSteps() {
        val req = TeachDraft.request(session(), route())
        assertTrue(req.contains("\u5df2\u6309 Orbit \u7684\u76f4\u8fbe\u80fd\u529b\u7701\u6389"))
        assertTrue(req.contains("\u70b9\u4e86\u300c\u5c0f\u7ea2\u4e66\u300d"))
        assertTrue(req.contains("\u8f93\u5165\u7684\u6587\u5b57\u6ca1\u6709\u4fdd\u5b58"))
    }

    @Test fun localAssemblyNeverMentionsTheDesktop() {
        val md = TeachDraft.assemble(session(), route(), "xhs-search")
        assertFalse(md.contains("\u684c\u9762"))
        assertTrue(md.contains("\u542f\u52a8 com.xingin.xhs"))
    }

    @Test fun localAssemblyKeepsTheEvidenceCaveats() {
        val md = TeachDraft.assemble(session(), route(), "xhs-search")
        assertTrue(md.contains(TeachSkill.NOT_ABSENT))
        assertTrue(md.contains(TeachSkill.NOT_TRIAL_RUN))
        assertTrue(md.contains(TeachSkill.STOP_IF_UNMATCHED))
    }

    /** \u76ee\u6807\u662f\u4ec0\u4e48\u8bed\u8a00\uff0c\u6a21\u578b\u5c31\u6309\u4ec0\u4e48\u8bed\u8a00\u5199\uff1b\u6280\u80fd\u6b63\u6587\u4e0d\u5e26\u4e2d\u6587\u7684\u300c\u89c2\u5bdf\u5230\u300d\u4e5f\u4e0d\u80fd\u56e0\u6b64\u4e22\u6389\u6a21\u578b\u7a3f\u3002 */
    @Test fun modelDraftInTheGoalLanguageIsKeptWithoutChineseEvidenceLabels() = runBlocking {
        val reply = """
            ---
            name: xhs-search-save
            display: Search Xiaohongshu and save the first note
            description: When the user wants to search Xiaohongshu and save a note.
            apps: [com.xingin.xhs]
            aliases: [save a xiaohongshu note]
            source: demonstrated
            ---
            ## \u5165\u53e3
            Open Xiaohongshu directly. The search icon is at the top of the home feed.
            ## \u6b65\u9aa4
            1. Open Xiaohongshu.
            2. Search for the requested keyword and open the first note.
            3. Tap the star at the bottom right to save it.
            ## \u5bb9\u6613\u51fa\u9519\u7684\u5730\u65b9
            The star is the third icon in the bottom bar, not the heart.
            ## \u600e\u6837\u7b97\u529e\u6210(\u6838\u5b9e\u8bc1\u636e)
            The star turns yellow and a "Saved" toast appears.
            ## \u4ec0\u4e48\u65f6\u5019\u505c\u4e0b\u4ea4\u7ed9\u7528\u6237
            Stop if a login wall appears.
        """.trimIndent()
        val skill = drafted(reply)
        assertNotNull(skill)
        assertTrue(skill!!.skill.markdown.contains("The star is the third icon in the bottom bar"))
        assertFalse(skill.skill.markdown.contains("\u8fd9\u4efd\u7531\u672c\u673a\u6309\u793a\u8303\u8def\u7ebf\u6574\u7406"))
        assertTrue("\u4fdd\u7559\u7684\u6a21\u578b\u7a3f\u8981\u6807\u6210\u6a21\u578b\u5199\u7684", skill.byModel)
    }

    /** \u6a21\u578b\u7a3f\u4e0d\u6210\u5f62\u65f6\u4ecd\u7136\u9000\u56de\u672c\u673a\u6574\u7406\uff0c\u4e0d\u56e0\u6b64\u4e22\u6389\u6574\u6b21\u793a\u8303\u3002 */
    @Test fun brokenModelDraftFallsBackToLocalAssembly() = runBlocking {
        val skill = drafted("Just a sentence, no sections at all.")
        assertNotNull(skill)
        assertTrue(skill!!.skill.markdown.contains("\u8fd9\u4efd\u7531\u672c\u673a\u6309\u793a\u8303\u8def\u7ebf\u6574\u7406"))
        assertFalse("\u672c\u673a\u6574\u7406\u7684\u7a3f\u4e0d\u80fd\u88ab\u6807\u6210\u6a21\u578b\u5199\u7684", skill.byModel)
    }

    /** \u6a21\u578b\u8bf4\u300c\u8bd5\u8dd1\u6210\u529f\u300d\u5c31\u4e0d\u6536\u5b83\u7684\u7a3f\uff1a\u8865\u4e0a\u7684\u51fa\u5904\u63d0\u793a\u4e0d\u80fd\u628a\u8fd9\u53e5\u8bdd\u6d17\u767d\u3002 */    @Test fun modelClaimingATrialRunFallsBackToTheLocalAssembly() = runBlocking {
        val reply = """
            ---
            name: xhs-search-save
            display: \u5c0f\u7ea2\u4e66\u641c\u88c5\u4fee\u5e76\u6536\u85cf
            description: \u5f53\u6211\u8bf4\u300c\u5e2e\u6211\u627e\u88c5\u4fee\u6848\u4f8b\u5e76\u6536\u85cf\u7b2c\u4e00\u6761\u300d\u65f6\u7528
            apps: [com.xingin.xhs]
            aliases: []
            source: demonstrated
            ---
            ## \u5165\u53e3
            \u76f4\u63a5\u6253\u5f00\u5c0f\u7ea2\u4e66\u3002
            ## \u6b65\u9aa4
            1. \u70b9\u641c\u7d22\uff0c\u8f93\u5165\u5173\u952e\u8bcd\u3002
            ## \u5bb9\u6613\u51fa\u9519\u7684\u5730\u65b9
            \u6536\u85cf\u5728\u53f3\u4e0b\u89d2\uff0c\u4e0d\u662f\u5c0f\u5fc3\u5fc3\u3002
            ## \u600e\u6837\u7b97\u529e\u6210(\u6838\u5b9e\u8bc1\u636e)
            \u5df2\u7ecf\u8bd5\u8dd1\u6210\u529f\uff0c\u5e95\u90e8\u663e\u793a\u5df2\u6536\u85cf\u3002
            ## \u4ec0\u4e48\u65f6\u5019\u505c\u4e0b\u4ea4\u7ed9\u7528\u6237
            \u9047\u5230\u767b\u5f55\u9875\u5c31\u505c\u3002
        """.trimIndent()
        val skill = drafted(reply)
        assertNotNull(skill)
        assertFalse("\u58f0\u79f0\u8bd5\u8dd1\u6210\u529f\u7684\u6a21\u578b\u7a3f\u4e0d\u80fd\u6536", skill!!.skill.markdown.contains("\u5df2\u7ecf\u8bd5\u8dd1\u6210\u529f"))
        assertTrue(skill.skill.markdown.contains("\u8fd9\u4efd\u7531\u672c\u673a\u6309\u793a\u8303\u8def\u7ebf\u6574\u7406"))
    }

    /** \u53ea\u5269\u300c\u542f\u52a8 App\u300d\u7684\u8def\u7ebf\u6574\u4e0d\u51fa\u6280\u80fd:\u6ca1\u6709\u771f\u5b9e\u64cd\u4f5c\u7684\u793a\u8303\u4e0d\u8be5\u53d8\u6210\u4e00\u4efd\u7a7a\u58f3\u3002 */
    @Test fun aRouteWithoutAnyRealActionProducesNoSkill() = runBlocking {
        val onlyLaunch = TeachRoute(
            steps = listOf(RouteStep("com.xingin.xhs", "\u542f\u52a8 com.xingin.xhs", null)),
            apps = listOf(RouteApp("com.xingin.xhs", "com.xingin.xhs", false)),
            folded = emptyList(),
        )
        assertNull(TeachDraft.draft(session(), onlyLaunch, null, emptySet(), null, emptySet(), { false }, 1_000L))
    }
}
