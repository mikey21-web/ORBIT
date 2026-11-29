package com.orbit.assistant.cap.web

import com.orbit.assistant.core.cap.web.PageScriptProtocol
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** web_script \u7684\u300c\u4e0d\u8bfb\u503c\u7684\u8f93\u5165\u6846\u300d\u548c\u8bfb\u5c4f\u811a\u672c page.js \u662f\u540c\u4e00\u6761\u89c4\u5219:\u4e24\u8fb9\u7684 autocomplete \u6e05\u5355\u8981\u4e00\u81f4\u3002 */
class PageScriptSecretRuleTest {
    private val pageJs = File("src/main/assets/web/page.js").readText()

    private fun tokens(name: String): Set<String> {
        val body = Regex("var $name = \\{([^}]*)\\}").find(pageJs)!!.groupValues[1]
        return Regex("'([^']+)'").findAll(body).map { it.groupValues[1] }.toSet()
    }

    @Test fun autocompleteListMatchesPageScript() {
        assertEquals(tokens("PASSWORD_AUTOCOMPLETE") + tokens("SECRET_AUTOCOMPLETE"), PageScriptProtocol.SECRET_AUTOCOMPLETE.toSet())
    }
}
