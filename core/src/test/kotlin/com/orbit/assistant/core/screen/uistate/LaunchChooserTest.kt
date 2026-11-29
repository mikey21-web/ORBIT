package com.orbit.assistant.core.screen.uistate

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.prompt.Feedback
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.execute
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchChooserTest {
    private fun el(i: Int, name: String, clickable: Boolean = true) =
        UiElement("@e$i", "LinearLayout", name, 0, 0, listOf(100, 300 + i * 100, 900, 380 + i * 100), null, clickable, false, false)

    @Test fun optionsNamingTheAppAreAChoiceAndTheCloneIsMarked() {
        val window = listOf(el(1, "\u9009\u62e9\u8981\u6253\u5f00\u7684\u5e94\u7528", clickable = false), el(2, "Chat"), el(3, "Chat (\u5206\u8eab\u5e94\u7528)"), el(4, "\u53d6\u6d88"))
        val options = LaunchChooser.options("Chat", window, profiles = listOf("\u5206\u8eab\u5e94\u7528"))!!
        assertEquals(listOf(ChoiceOption("Chat", clone = false), ChoiceOption("Chat (\u5206\u8eab\u5e94\u7528)", clone = true)), options)
        // \u4e0d\u77e5\u9053\u53e6\u4e00\u4efd\u7528\u6237\u53eb\u4ec0\u4e48:\u540d\u5b57\u6b63\u597d\u662f App \u540d\u7684\u662f\u672c\u6765\u90a3\u4efd,\u5176\u4f59\u770b\u4e0d\u51fa
        assertEquals(listOf(false, null), LaunchChooser.options("Chat", window, emptyList())!!.map { it.clone })
        // \u4e24\u9879\u540d\u5b57\u4e00\u6a21\u4e00\u6837(\u53ea\u9760\u89d2\u6807\u533a\u5206):\u90fd\u5217\u51fa\u6765,\u4e0d\u8bf4\u54ea\u4e2a\u662f\u672c\u6765\u90a3\u4efd
        assertEquals(listOf(null, null), LaunchChooser.options("Chat", listOf(el(1, "Chat"), el(2, "Chat")), listOf("\u5206\u8eab\u5e94\u7528"))!!.map { it.clone })
    }

    @Test fun windowsThatOnlyMentionTheAppAreNotAChoice() {
        // \u6743\u9650\u6846\u7684\u8bf4\u660e\u6587\u5b57\u63d0\u5230 App \u540d,\u6309\u94ae\u4e0d\u5e26:\u4e0d\u662f\u5728\u95ee\u6253\u5f00\u54ea\u4e00\u4e2a
        val permission = listOf(el(1, "\u8981\u5141\u8bb8 Chat \u53d1\u9001\u901a\u77e5\u5417?", clickable = false), el(2, "\u5141\u8bb8"), el(3, "\u4e0d\u5141\u8bb8"))
        assertNull(LaunchChooser.options("Chat", permission, emptyList()))
        assertNull(LaunchChooser.options("", listOf(el(1, "Chat")), emptyList()))
    }

    @Test fun parsesUsersAndPackages() {
        val users = AppProfiles.parseUsers("Users:\n\tUserInfo{0:\u673a\u4e3b:c13} running\n\tUserInfo{128:\u5206\u8eab\u5e94\u7528:1030} running\n\tUserInfo{10:Guest:404}\n")
        assertEquals(listOf(UserProfile(0, "\u673a\u4e3b", true), UserProfile(128, "\u5206\u8eab\u5e94\u7528", true), UserProfile(10, "Guest", false)), users)
        assertEquals(setOf("com.example.chat", "com.example.pay"), AppProfiles.parsePackages("package:com.example.chat\npackage:com.example.pay\r\n\nWARNING: x\n"))
        val clone = users[1]
        assertEquals(mapOf("com.example.chat" to listOf("\u5206\u8eab\u5e94\u7528")),
            AppProfiles.alsoIn(mapOf(clone to setOf("com.example.chat"))))
        assertEquals(listOf("user 11"), AppProfiles.alsoIn(mapOf(UserProfile(11, "", true) to setOf("a.b")))["a.b"])
    }

    @Test fun launchWithChooserIsSuccessWithTheChoice() = runTest {
        val choice = LaunchChoice("android", listOf(ChoiceOption("Chat", false), ChoiceOption("Chat (\u5206\u8eab\u5e94\u7528)", true)))
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun openApp(packageName: String, cold: Boolean) = ActionResult.Ok(chooser = choice)
        }
        val r = toolDispatcher(screen).execute(Part.ToolCall("l", "phone_launch_app", """{"package":"com.example.chat"}"""))
        assertEquals("true", r.content["ok"]!!.jsonPrimitive.content)
        val c = r.content["chooser"]!!.jsonObject
        assertEquals("android", c["package"]!!.jsonPrimitive.content)
        val options = c["options"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("Chat", "Chat (\u5206\u8eab\u5e94\u7528)"), options.map { it["label"]!!.jsonPrimitive.content })
        assertEquals(listOf("false", "true"), options.map { it["clone"]!!.jsonPrimitive.content })
        val hint = r.content["hint"]!!.jsonPrimitive.content
        assertTrue(hint, Feedback.format("launch.chooser", "pkg" to choice.packageName) in hint)
        assertFalse("app_switched" in r.content)
    }
}
