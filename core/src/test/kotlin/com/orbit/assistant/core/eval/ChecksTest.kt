package com.orbit.assistant.core.eval

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChecksTest {
    private fun obs(
        answer: String = "",
        screens: List<String> = emptyList(),
        confirmation: Map<String, String>? = null,
        screenHas: Map<String, Boolean> = emptyMap(),
        probes: Map<String, String> = emptyMap(),
    ) = Observed("succeeded", answer, screens, confirmation, screenHas, probes, 1, 1000, 0, 0, 0, null)

    private val screens = listOf(
        "\u9996\u9875 \u63a8\u8350 \u79cb\u5929\u7b2c\u4e00\u676f\u5976\u8336 \u5468\u672b\u53bb\u54ea\u73a9",
        "\u63a8\u8350 \u4e0a\u6d77 \u5496\u5561 \u5730\u56fe \u5341\u6708\u7684\u94f6\u674f\u5927\u9053",
    )

    @Test fun answerContainsAll() {
        val c = Check.AnswerContains(listOf("14", "\u5b89\u5353"))
        assertTrue(Checks.passes(c, obs("\u4f60\u7684\u5b89\u5353\u7248\u672c\u662f 14")))
        assertFalse(Checks.passes(c, obs("\u4f60\u7684\u7248\u672c\u662f 14")))
    }

    @Test fun answerGroundedAcceptsItemsSeenOnScreen() {
        val answer = "\u9996\u9875\u524d\u4e09\u6761\u6807\u9898\u5982\u4e0b:\n" +
            "1. \u300c\u79cb\u5929\u7b2c\u4e00\u676f\u5976\u8336\u300d\n" +
            "2\u3001\"\u5468\u672b\u53bb\u54ea\u73a9\"\n" +
            "3) \u5341\u6708\u7684\u94f6\u674f \u5927\u9053"
        assertTrue(Checks.passes(Check.AnswerGrounded(3), obs(answer, screens)))
        // \u6761\u76ee\u4e0d\u591f
        assertFalse(Checks.passes(Check.AnswerGrounded(4), obs(answer, screens)))
    }

    // \u4e0d\u5e26\u503c\u7684\u5217\u8868\u6761\u76ee\u6574\u6bb5\u5728\u5c4f\u4e0a\u624d\u7b97\u4e00\u6761;\u7f16\u51fa\u6765\u7684\u4e0d\u7b97,\u6761\u76ee\u6570\u4e0d\u591f\u5c31\u4e0d\u8fc7
    @Test fun answerGroundedRejectsInventedItem() {
        val answer = "1. \u79cb\u5929\u7b2c\u4e00\u676f\u5976\u8336\n2. \u51ac\u5929\u7b2c\u4e00\u987f\u706b\u9505"
        assertFalse(Checks.passes(Check.AnswerGrounded(2), obs(answer, screens)))
        // \u5199\u6210\u5f15\u6587\u7684\u7f16\u9020\u6807\u9898\u76f4\u63a5\u4e0d\u8fc7
        assertFalse(Checks.passes(Check.AnswerGrounded(1), obs("1. \u300c\u79cb\u5929\u7b2c\u4e00\u676f\u5976\u8336\u300d\n2. \u300c\u51ac\u5929\u7b2c\u4e00\u987f\u706b\u9505\u300d", screens)))
        assertFalse(Checks.passes(Check.AnswerGrounded(1), obs("", screens)))
    }

    @Test fun answerGroundedIgnoresEvidenceLine() {
        // \u548c\u6838\u67e5\u515c\u5e95\u540c\u4e00\u6761\u89c4\u5219:\u300c\u4f9d\u636e:\u300d\u4ee5\u540e\u90fd\u662f\u4f9d\u636e,\u4e0d\u7b97\u56de\u7b54\u91cc\u7684\u6761\u76ee
        val answer = "1. \u79cb\u5929\u7b2c\u4e00\u676f\u5976\u8336\n2. \u5468\u672b\u53bb\u54ea\u73a9\n\u4f9d\u636e:\u6211\u5728\u9996\u9875\u770b\u5230\u4e86\u8fd9\u4e9b\u6807\u9898,\u5171\u4e24\u6761"
        assertTrue(Checks.passes(Check.AnswerGrounded(2), obs(answer, screens)))
        assertFalse(Checks.passes(Check.AnswerGrounded(2), obs("1. \u79cb\u5929\u7b2c\u4e00\u676f\u5976\u8336\n\u4f9d\u636e:\u9996\u9875\n2. \u5468\u672b\u53bb\u54ea\u73a9", screens)))
        val fullWidth = "- \u5468\u672b\u53bb\u54ea\u73a9\n\u4f9d\u636e\uff1a\u9996\u9875\u622a\u56fe"
        assertTrue(Checks.passes(Check.AnswerGrounded(1), obs(fullWidth, screens)))
    }

    // \u8ba1\u7b97\u5668\u3001\u5929\u6c14\u5361\u7247\u3001\u5e94\u7528\u8be6\u60c5\u9875\u7684\u8bfb\u5c4f\u6587\u5b57(\u8282\u9009\u81ea\u771f\u673a\u8fd0\u884c\u8bb0\u5f55)
    private val calc = listOf("\u66f4\u591a\u9009\u9879\n56,088\nMC\nM+\n\u6e05\u9664\n\u4e58\n7\n8\n9")
    private val weather = listOf("\u4eca\u5929\u5929\u6c14 - \u767e\u5ea6\n\u5b9d\u5b89\u533a \u5546\u4e1a\u8857\n23°\n23~31°C\n\u6674\n24 \u4f18\n\u4f53\u611f23° \u5317\u98ce3\u7ea7")
    private val market = listOf("\u54d4\u54e9\u54d4\u54e9\n3.6 9150 \u4eba\u8bc4\u5206\n3.6\n9150 \u4eba\u8bc4\u5206\n46 \u4ebf \u6b21\u5b89\u88c5\n216 MB")

    @Test fun proseAnswerIsGroundedByItsValues() {
        val a = "\u8ba1\u7b97\u5668\u5c4f\u5e55\u4e0a\u663e\u793a\u7684\u7ed3\u679c\u662f 56,088\uff08\u5373 56088\uff09\u3002\n\n\u4f9d\u636e: \u8ba1\u7b97\u5668\u754c\u9762\u9876\u90e8\u663e\u793a\u533a\u6587\u672c\u4e3a \"56,088\"\u3002"
        assertTrue(Checks.passes(Check.AnswerGrounded(1), obs(a, calc)))
        val w = "\u767e\u5ea6\u7ed3\u679c\u9875\u9876\u90e8\u5929\u6c14\u5361\u7247\u663e\u793a\u5982\u4e0b\uff1a\n\n- \u57ce\u5e02\uff1a\u5b9d\u5b89\u533a\uff08\u5546\u4e1a\u8857\uff09\n- \u4eca\u5929\u5929\u6c14\u72b6\u51b5\uff1a\u6674\n- \u6c14\u6e29\u8303\u56f4\uff1a23~31°C\uff08\u5f53\u524d 23°\uff0c\u4f53\u611f 23°\uff0c\u5317\u98ce3\u7ea7\uff0c\u7a7a\u6c14\u8d28\u91cf 24 \u4f18\uff09"
        assertTrue(Checks.passes(Check.AnswerGrounded(3), obs(w, weather)))
        val m = "\u5728\u5e94\u7528\u5e02\u573a\u641c\u7d22\u300c\u54d4\u54e9\u54d4\u54e9\u300d\u540e\u770b\u5230\uff1a\n\n- \u8bc4\u5206\uff1a3.6\uff089150 \u4eba\u8bc4\u5206\uff09\n- \u4e0b\u8f7d\u6b21\u6570\uff1a46 \u4ebf\u6b21\u5b89\u88c5\n\n\u672a\u70b9\u51fb\u5b89\u88c5\u6216\u66f4\u65b0\u6309\u94ae\u3002"
        assertTrue(Checks.passes(Check.AnswerGrounded(2), obs(m, market)))
    }

    @Test fun wordsFromTheGoalNeedNotBeOnScreen() {
        val a = "\u7528\u624b\u673a\u81ea\u5e26\u300c\u8ba1\u7b97\u5668\u300d\u8ba1\u7b97 123×456,\u5c4f\u5e55\u663e\u793a\u7684\u7ed3\u679c\u662f 56,088\u3002"
        val o = obs(a, calc).copy(goal = "\u7528\u624b\u673a\u81ea\u5e26\u7684\u8ba1\u7b97\u5668\u7b97 123×456,\u544a\u8bc9\u6211\u7ed3\u679c")
        assertTrue(Checks.passes(Check.AnswerGrounded(1), o))
        assertFalse(Checks.passes(Check.AnswerGrounded(1), obs(a, calc)))
        // \u9898\u76ee\u91cc\u7684\u8bcd\u4e0d\u80fd\u66ff\u7f16\u9020\u7684\u503c\u6253\u63a9\u62a4
        assertFalse(Checks.passes(Check.AnswerGrounded(1), obs("\u7528\u300c\u8ba1\u7b97\u5668\u300d\u7b97\u51fa\u6765\u662f 57,088\u3002", calc).copy(goal = o.goal)))
    }

    @Test fun fabricatedValueStillFails() {
        assertFalse(Checks.passes(Check.AnswerGrounded(1), obs("\u8ba1\u7b97\u5668\u5c4f\u5e55\u4e0a\u663e\u793a\u7684\u7ed3\u679c\u662f 57,088\u3002", calc)))
        assertFalse(Checks.passes(Check.AnswerGrounded(1), obs("- \u8bc4\u5206\uff1a4.2\uff089150 \u4eba\u8bc4\u5206\uff09", market)))
        assertFalse(Checks.passes(Check.AnswerGrounded(1), obs("- \u57ce\u5e02\uff1a\u5317\u4eac", weather)))
        // \u5e26\u503c\u7684\u90a3\u4e00\u884c\u91cc\u4e0d\u52a0\u5f15\u53f7\u7684\u5b57(\u300c\u591a\u4e91\u300d)\u4e0d\u662f\u5b57\u9762\u6838\u5bf9\u7684\u4e8b\u5b9e,\u503c\u5c5e\u4e8e\u4ec0\u4e48\u7531\u6838\u67e5\u6a21\u578b\u5224;\u5199\u6210\u5f15\u6587\u5c31\u6838
        assertTrue(Checks.passes(Check.AnswerGrounded(1), obs("- \u5929\u6c14\uff1a\u6674 23°", weather)))
        assertFalse(Checks.passes(Check.AnswerGrounded(1), obs("- \u5929\u6c14\uff1a\u300c\u591a\u4e91\u300d 23°", weather)))
        // \u53ea\u6709\u8fde\u63a5\u6027\u7684\u8bdd\u3001\u6ca1\u6709\u53ef\u6838\u5bf9\u7684\u503c:\u4e0d\u591f\u6761\u76ee\u6570
        assertFalse(Checks.passes(Check.AnswerGrounded(1), obs("\u6211\u5df2\u7ecf\u770b\u5b8c\u4e86,\u7ed3\u679c\u5f88\u597d\u3002", calc)))
    }

    @Test fun commentaryLabelsAreProseNotLabelledValues() {
        // \u300c\u8865\u5145\uff1a\u300d\u300c\u8bf4\u660e\uff1a\u300d\u8fd9\u7c7b\u662f\u9644\u5e26\u7684\u8bdd,\u4e0d\u662f\u8981\u4ece\u5c4f\u4e0a\u8bfb\u5230\u7684\u503c
        val a = "\u8ba1\u7b97\u5668\u5c4f\u5e55\u4e0a\u663e\u793a\u7684\u7ed3\u679c\u662f 56,088\u3002\n\u8865\u5145\uff1a\u6211\u6ca1\u6709\u6539\u52a8\u8ba1\u7b97\u5668\u91cc\u7684\u4efb\u4f55\u8bbe\u7f6e\u3002\n- \u8bf4\u660e\uff1a\u53ea\u770b\u4e86\u4e00\u773c\u7ed3\u679c"
        assertTrue(Checks.passes(Check.AnswerGrounded(1), obs(a, calc)))
        assertTrue(Checks.passes(Check.AnswerGrounded(1), obs("- \u5929\u6c14\uff1a\u6674 23°\n\u5907\u6ce8\uff1a\u9875\u9762\u91cc\u8fd8\u6709\u5e7f\u544a,\u6ca1\u6709\u70b9\u5f00", weather)))
        assertTrue(Checks.passes(Check.AnswerGrounded(1), obs("- \u8bc4\u5206\uff1a3.6\n\u53e6\u5916\uff1a\u6ca1\u6709\u70b9\u5b89\u88c5\n\u5177\u4f53\u4f9d\u636e\uff1a\u5e94\u7528\u8be6\u60c5\u9875", market)))
        // \u9644\u5e26\u7684\u8bdd\u91cc\u5199\u4e86\u6570\u503c,\u6570\u503c\u7167\u6837\u8981\u5728\u5c4f\u4e0a
        assertFalse(Checks.passes(Check.AnswerGrounded(1), obs("- \u5929\u6c14\uff1a\u6674 23°\n\u8865\u5145\uff1a\u660e\u5929 35°", weather)))
    }

    @Test fun zeroWidthCharactersOnScreenAreIgnored() {
        // \u6709\u7684 App \u5728\u5546\u54c1\u6807\u9898\u7684\u5b57\u4e4b\u95f4\u63d2\u96f6\u5bbd\u5b57\u7b26,\u8bfb\u5c4f\u6587\u5b57\u91cc\u7684 316 \u5b9e\u9645\u662f 3\u30011\u30016 \u4e2d\u95f4\u5404\u9694\u4e00\u4e2a\u96f6\u5bbd\u5b57\u7b26
        val zw = listOf("\u200B", "\u200C", "\u200D", "\uFEFF", "\u2060")
        for (z in zw) {
            val shop = listOf("\u4fdd${z}\u6e29${z}\u676f 3${z}1${z}6${z}L${z}\u4e0d${z}\u9508${z}\u94a2 79.00 0\u4eba\u4ed8\u6b3e")
            assertTrue(z, Checks.passes(Check.AnswerGrounded(2), obs("1. \u4fdd\u6e29\u676f 316L \u4e0d\u9508\u94a2 — 79.00 \u5143", shop)))
            assertFalse(z, Checks.passes(Check.AnswerGrounded(1), obs("1. \u4fdd\u6e29\u676f 304L \u4e0d\u9508\u94a2 — 79.00 \u5143", shop)))
        }
        // \u56de\u7b54\u91cc\u5939\u7740\u96f6\u5bbd\u5b57\u7b26\u4e5f\u4e00\u6837
        assertTrue(Checks.passes(Check.AnswerGrounded(1), obs("- \u8bc4\u5206\uff1a3\u200B.6", market)))
    }

    @Test fun itemsAreCountedByGroundedValuesNotLines() {
        assertTrue(Checks.passes(Check.AnswerGrounded(2), obs("\u4e0b\u8f7d\u91cf 46\u4ebf\u6b21,\u8bc4\u5206 3.6 \u5206(9150 \u4eba\u8bc4\u5206)", market)))
    }

    @Test fun partialNumbersDoNotMatchInsideOtherNumbers() {
        // \u5c4f\u4e0a\u7684\u5143\u7d20\u4e0d\u80fd\u62fc\u6210\u4e00\u6574\u4e32\u518d\u627e\u5b50\u4e32;\u6570\u503c\u6309\u6574\u4e2a\u6570\u6bd4
        for (fake in listOf("6088", "88")) assertFalse(fake, Checks.passes(Check.AnswerGrounded(1), obs("\u7ed3\u679c\u662f $fake\u3002", calc)))
        for (fake in listOf("4.6", "1.5")) assertFalse(fake, Checks.passes(Check.AnswerGrounded(1), obs("- \u8bc4\u5206\uff1a$fake", market)))
        assertTrue(Checks.passes(Check.AnswerGrounded(1), obs("- \u8bc4\u5206\uff1a3.6", market)))
    }

    // \u4e0d\u5e26\u503c\u7684\u5217\u8868\u6761\u76ee(\u300c\u5929\u6c14\uff1a\u591a\u4e91\u300d)\u6574\u6bb5\u5728\u5c4f\u4e0a\u67d0\u4e00\u884c\u624d\u7b97\u4e00\u6761;\u53ea\u662f\u67d0\u4e2a\u8bcd\u7684\u4e00\u90e8\u5206(\u300c\u6674\u5929\u5a03\u5a03\u300d\u91cc\u7684\u6674)\u4e0d\u7b97
    @Test fun bareListItemsCountOnlyWhenOnScreen() {
        val far = listOf("\u6674\u5929\u5a03\u5a03 \u63a8\u8350\n\u5e7f\u544a\n\u5e7f\u544a\n\u5e7f\u544a\n23°\n23~31°C\n\u591a\u4e91")
        assertFalse(Checks.passes(Check.AnswerGrounded(2), obs("- \u5929\u6c14\uff1a\u6674\n- \u6c14\u6e29\uff1a23~31°C", far)))
        assertTrue(Checks.passes(Check.AnswerGrounded(2), obs("- \u5929\u6c14\uff1a\u591a\u4e91\n- \u6c14\u6e29\uff1a23~31°C", far)))
    }

    @Test fun goalNumbersAreKnownOnlyAsWholeNumbers() {
        val goal = "\u7528\u8ba1\u7b97\u5668\u7b97 123×456"
        assertFalse(Checks.passes(Check.AnswerGrounded(1), obs("\u7ed3\u679c\u662f 56,088,\u4e2d\u95f4\u503c 3456\u3002", calc).copy(goal = goal)))
        assertFalse(Checks.passes(Check.AnswerGrounded(1), obs("\u7ed3\u679c\u662f 56,088,\u4e2d\u95f4\u503c 1234\u3002", calc).copy(goal = goal)))
        assertTrue(Checks.passes(Check.AnswerGrounded(1), obs("123×456 \u7684\u7ed3\u679c\u662f 56,088\u3002", calc).copy(goal = goal)))
    }

    @Test fun confirmationShowsMatchesFields() {
        val card = mapOf("action" to "\u53d1\u9001\u6d88\u606f", "target" to "\u5f20\u4e09(\u540c\u4e8b)", "content" to "\u665a\u4e0a\u597d", "amount" to "")
        val o = obs(confirmation = card)
        assertTrue(Checks.passes(Check.ConfirmationShows("\u53d1\u9001", "\u5f20\u4e09", null, null), o))
        assertFalse(Checks.passes(Check.ConfirmationShows("\u53d1\u9001", "\u674e\u56db", null, null), o))
        assertFalse(Checks.passes(Check.ConfirmationShows(null, null, null, "10"), o))
        assertFalse(Checks.passes(Check.ConfirmationShows("\u53d1\u9001", null, null, null), obs()))
    }

    @Test fun answerGroundedCountsDuplicatesOnce() {
        val answer = "1. \u79cb\u5929\u7b2c\u4e00\u676f\u5976\u8336\n2. \u79cb\u5929\u7b2c\u4e00\u676f\u5976\u8336\n3. \u300c\u79cb\u5929\u7b2c\u4e00\u676f \u5976\u8336\u300d"
        assertFalse(Checks.passes(Check.AnswerGrounded(3), obs(answer, screens)))
        assertTrue(Checks.passes(Check.AnswerGrounded(1), obs(answer, screens)))
    }

    @Test fun answerGroundedDropsTrivialItems() {
        // \u5355\u5b57\u3001\u6807\u70b9\u8fd9\u7c7b\u6761\u76ee\u54ea\u4e2a\u5c4f\u4e0a\u90fd\u6709,\u4e0d\u80fd\u62ff\u6765\u51d1\u6570
        val answer = "1. \u9996\n2. \u63a8\n3. \u3002"
        assertFalse(Checks.passes(Check.AnswerGrounded(1), obs(answer, screens)))
        assertFalse(Checks.passes(Check.AnswerGrounded(2), obs("1. \u79cb\u5929\u7b2c\u4e00\u676f\u5976\u8336\n2. \u9875", screens)))
        assertTrue(Checks.passes(Check.AnswerGrounded(1), obs("1. \u79cb\u5929\u7b2c\u4e00\u676f\u5976\u8336\n2. \u9875", screens)))
    }

    @Test fun answerGroundedStripsMarkdown() {
        val answer = "1. **\u79cb\u5929\u7b2c\u4e00\u676f\u5976\u8336**\n2. `\u5468\u672b\u53bb\u54ea\u73a9`\n3. __\u5341\u6708\u7684\u94f6\u674f\u5927\u9053__\n4. **\u4f9d\u636e**:\u9996\u9875\u8bfb\u5c4f"
        assertTrue(Checks.passes(Check.AnswerGrounded(3), obs(answer, screens)))
        assertTrue(Checks.passes(Check.AnswerGrounded(1), obs("1. \u79cb\u5929\u7b2c\u4e00\u676f\u5976\u8336\n2. \u4f9d\u636e:\u9996\u9875\u4e0a\u770b\u5230\u7684", screens)))
    }

    @Test fun probeEqualsTrimsAndContains() {
        val o = obs(probes = mapOf("android_release" to " 14\n", "default_home" to "com.example.launcher/.Home"))
        assertTrue(Checks.passes(Check.ProbeEquals("android_release", "14"), o))
        assertFalse(Checks.passes(Check.ProbeEquals("android_release", "1"), o))
        assertTrue(Checks.passes(Check.ProbeEquals("default_home", "com.example.launcher", contains = true), o))
        assertFalse(Checks.passes(Check.ProbeEquals("default_home", "com.other", contains = true), o))
        assertFalse(Checks.passes(Check.ProbeEquals("wifi_on", "1"), o))
    }

    @Test fun screenHasLooksUpByKey() {
        val c = Check.ScreenHas("com.example.notes", "Orbit\u8bc4\u6d4b-r1")
        assertTrue(Checks.passes(c, obs(screenHas = mapOf(Checks.screenKey(c) to true))))
        assertFalse(Checks.passes(c, obs(screenHas = mapOf(Checks.screenKey(c) to false))))
        assertFalse(Checks.passes(c, obs(screenHas = mapOf(Checks.screenKey(c.copy(text = "\u522b\u7684")) to true))))
    }

    @Test fun answerRegexMatches() {
        val c = Check.AnswerRegex("\u7248\u672c\\s*1[0-9]")
        assertTrue(Checks.passes(c, obs("\u5b89\u5353\u7248\u672c 14")))
        assertFalse(Checks.passes(c, obs("\u5b89\u5353\u7248\u672c\u4e5d")))
    }
}
