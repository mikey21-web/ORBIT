package com.orbit.assistant.core.screen.uistate

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.execute
import com.orbit.assistant.core.screen.uistate.AppCopies.User
import com.orbit.assistant.core.screen.uistate.AppCopies.Verdict
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCopiesTest {
    private val secondary = "android.os.usertype.full.SECONDARY"

    // \u4e00\u53f0\u5b89\u5353 14 \u771f\u673a `dumpsys user` \u91cc\u7684\u4e09\u4efd\u7528\u6237(\u540d\u5b57\u7565\u53bb)
    private val dump = """
        Users:
          UserInfo{0:Owner:4c13} isPrimary=true
            Type: android.os.usertype.full.SYSTEM
            Flags: 19475 (ADMIN|FULL|INITIALIZED|MAIN|PRIMARY|SYSTEM)
            State: RUNNING_UNLOCKED
          UserInfo{10:Space:2000410}
            Type: android.os.usertype.full.SECONDARY
            Flags: 33555472 (FULL|HW_HIDDENSPACE|INITIALIZED)
            State: -1
          UserInfo{128:Clones:4000410} parentId=0
            Type: android.os.usertype.full.SECONDARY
            Flags: 67109904 (CLONED_PROFILE|FULL|INITIALIZED)
            State: RUNNING_UNLOCKED
    """.trimIndent()

    private val owner = User(0, 0x4c13, "android.os.usertype.full.SYSTEM", AppCopies.NO_PROFILE_GROUP, running = true,
        flagNames = listOf("ADMIN", "FULL", "INITIALIZED", "MAIN", "PRIMARY", "SYSTEM"))
    private val privateSpace = User(10, 0x2000410, secondary, AppCopies.NO_PROFILE_GROUP, running = false,
        flagNames = listOf("FULL", "HW_HIDDENSPACE", "INITIALIZED"))
    private val appClones = User(128, 0x4000410, secondary, profileGroupId = 0, running = true, parentId = 0,
        flagNames = listOf("CLONED_PROFILE", "FULL", "INITIALIZED"))

    @Test fun parsesFlagNamesAndParentFromDumpsys() {
        val d = AppCopies.parseDumpsys(dump)
        assertEquals(listOf("ADMIN", "FULL", "INITIALIZED", "MAIN", "PRIMARY", "SYSTEM"), d[0]?.flagNames)
        assertEquals(null, d[0]?.parentId)
        assertEquals(AppCopies.Dumped(listOf("FULL", "HW_HIDDENSPACE", "INITIALIZED"), null), d[10])
        assertEquals(AppCopies.Dumped(listOf("CLONED_PROFILE", "FULL", "INITIALIZED"), 0), d[128])
    }

    @Test fun theCloneProfileIsUsableAndThePrivateSpaceNeverIs() {
        assertEquals(listOf(128), AppCopies.usable(0, listOf(owner, privateSpace, appClones)))
        assertEquals(Verdict.Copy, AppCopies.verdict(appClones, 0, 0))
        // \u53ea\u9760\u4e0a\u7ea7\u7528\u6237\u4e5f\u7b97\u8fde\u5728\u4e00\u8d77(\u8d44\u6599\u7ec4\u8bfb\u4e0d\u5230\u65f6)
        assertEquals(Verdict.Copy, AppCopies.verdict(appClones.copy(profileGroupId = AppCopies.NO_PROFILE_GROUP), 0, 0))
        // \u79c1\u5bc6\u7a7a\u95f4\u5c31\u7b97\u89e3\u9501\u4e86\u3001\u5728\u8fd0\u884c\u3001\u548c\u673a\u4e3b\u8fde\u5728\u4e00\u8d77\u3001\u8fd8\u6807\u7740\u5206\u8eab\u4e00\u7c7b\u7684\u7279\u5f81,\u4e5f\u4e0d\u5217
        val unlocked = privateSpace.copy(running = true, profileGroupId = 0, parentId = 0, mediaShared = true)
        assertEquals(Verdict.Private, AppCopies.verdict(unlocked, 0, 0))
        assertEquals(listOf(128), AppCopies.usable(0, listOf(owner, unlocked, appClones)))
        // \u6807\u8bb0\u540d\u5e26 PRIVATE\u3001\u7c7b\u578b\u5e26 private\u3001\u7cfb\u7edf\u6807\u660e\u5bf9\u522b\u7684 App \u9690\u85cf:\u90fd\u4e0d\u5217
        val linkedClone = appClones.copy(id = 20)
        assertEquals(Verdict.Private, AppCopies.verdict(linkedClone.copy(flagNames = listOf("CLONED_PROFILE", "PRIVATE_SPACE")), 0, 0))
        assertEquals(Verdict.Private, AppCopies.verdict(linkedClone.copy(type = "android.os.usertype.profile.PRIVATE"), 0, 0))
        assertEquals(Verdict.Private, AppCopies.verdict(linkedClone.copy(hidden = true), 0, 0))
    }

    @Test fun onlyRunningUnlockedUnpausedLinkedProfilesCount() {
        assertEquals(Verdict.Self, AppCopies.verdict(owner, 0, 0))
        assertEquals(Verdict.Stopped, AppCopies.verdict(appClones.copy(running = false), 0, 0))
        assertEquals(Verdict.Locked, AppCopies.verdict(appClones.copy(unlocked = false), 0, 0))
        // \u539f\u7248\u7684\u5206\u8eab\u7c7b\u578b\u3001\u5de5\u4f5c\u8d44\u6599\u7c7b\u578b;\u6682\u505c\u7684\u5de5\u4f5c\u8d44\u6599(\u5b89\u9759\u6a21\u5f0f)\u4e0d\u7b97
        assertEquals(Verdict.Copy, AppCopies.verdict(User(30, 0x1030, "android.os.usertype.profile.CLONE", 0, running = true), 0, 0))
        val work = User(11, 0x1030, AppCopies.TYPE_MANAGED, profileGroupId = 0, running = true)
        assertEquals(Verdict.Copy, AppCopies.verdict(work, 0, 0))
        assertEquals(Verdict.Quiet, AppCopies.verdict(work.copy(quiet = true), 0, 0))
        assertEquals(Verdict.Quiet, AppCopies.verdict(work.copy(flags = work.flags or AppCopies.FLAG_QUIET_MODE), 0, 0))
        // \u8bbf\u5ba2(\u6309\u6807\u8bb0\u540d,\u8bfb\u4e0d\u5230\u6807\u8bb0\u540d\u65f6\u6309\u6807\u8bb0\u4f4d)\u3001\u53e6\u4e00\u4e2a\u5b8c\u6574\u7528\u6237(\u4e0d\u548c\u673a\u4e3b\u8fde\u5728\u4e00\u8d77):\u4e0d\u5217
        val guest = User(12, 0x414 or AppCopies.FLAG_GUEST, "android.os.usertype.full.GUEST", 0, running = true, mediaShared = true)
        assertEquals(Verdict.Flags, AppCopies.verdict(guest, 0, 0))
        assertEquals(Verdict.Flags, AppCopies.verdict(guest.copy(flags = 0x410, flagNames = listOf("FULL", "GUEST")), 0, 0))
        val other = User(13, 0x410, secondary, AppCopies.NO_PROFILE_GROUP, running = true, mediaShared = true)
        assertEquals(Verdict.NotLinked, AppCopies.verdict(other, 0, 0))
        // \u53e6\u4e00\u4e2a\u7528\u6237\u81ea\u5df1\u7684\u5206\u8eab
        assertEquals(Verdict.NotLinked, AppCopies.verdict(appClones.copy(profileGroupId = 13, parentId = 13), 0, 0))
        // \u8fde\u5728\u4e00\u8d77,\u4f46\u770b\u4e0d\u51fa\u662f\u5206\u8eab\u6216\u5de5\u4f5c\u8d44\u6599
        assertEquals(Verdict.NotCopy, AppCopies.verdict(appClones.copy(flagNames = listOf("FULL", "INITIALIZED")), 0, 0))
        // \u770b\u4e0d\u51fa\u7c7b\u578b\u548c\u6807\u8bb0\u540d\u3001\u4f46\u548c\u4e0a\u7ea7\u5171\u7528\u5a92\u4f53\u7684\u7b97
        assertEquals(Verdict.Copy, AppCopies.verdict(User(15, 0x1010, null, 0, running = true, mediaShared = true), 0, 0))
        assertEquals(emptyList<Int>(), AppCopies.usable(0, listOf(owner, guest, other)))
    }

    @Test fun summaryHasIdsFlagNamesAndVerdictsButNoNames() {
        val s = AppCopies.summary(0, listOf(owner, privateSpace, appClones))
        assertEquals(
            "2 other, 1 usable: 10 flags=0x2000410 (FULL|HW_HIDDENSPACE|INITIALIZED) type=$secondary group=-10000 stopped -> private; " +
                "128 flags=0x4000410 (CLONED_PROFILE|FULL|INITIALIZED) type=$secondary group=0 parent=0 unlocked -> copy",
            s,
        )
        assertEquals("no other users", AppCopies.summary(0, listOf(owner)))
    }

    @Test fun copiesFollowTheAppListAndOnlyCountAppsTheCurrentUserHas() {
        val apps = listOf("com.example.chat" to "Chat", "com.example.notes" to "Notes")
        val users = listOf(UserProfile(128, "\u5206\u8eab\u5e94\u7528", true), UserProfile(11, "", true))
        val packages = mapOf(128 to setOf("com.example.chat", "com.example.only.there"), 11 to setOf("com.example.chat", "com.example.notes"))
        assertEquals(
            listOf(AppCopy("com.example.chat", 128, "\u5206\u8eab\u5e94\u7528"), AppCopy("com.example.chat", 11, ""), AppCopy("com.example.notes", 11, "")),
            AppCopies.copies(apps, users, packages),
        )
        assertEquals("Chat (another copy: \u5206\u8eab\u5e94\u7528)", AppCopy("com.example.chat", 128, "\u5206\u8eab\u5e94\u7528").label("Chat"))
        assertEquals("Chat (another copy: user 11)", AppCopy("com.example.chat", 11, "").label("Chat"))
    }

    private val chatCopy = AppCopy("com.example.chat", 128, "\u5206\u8eab\u5e94\u7528")

    private inner class CopyScreen(private val copies: List<AppCopy> = listOf(chatCopy)) : ScreenPort by FakeScreen() {
        val opened = mutableListOf<String>()
        override suspend fun listApps() = listOf("com.example.chat" to "Chat", "com.example.notes" to "Notes")
        override suspend fun appCopies() = copies
        override suspend fun openApp(packageName: String, cold: Boolean): ActionResult { opened += packageName; return ActionResult.Ok() }
        override suspend fun openAppCopy(packageName: String, userId: Int, cold: Boolean): ActionResult {
            opened += "$packageName@$userId${if (cold) " cold" else ""}"
            return ActionResult.Ok()
        }
    }

    @Test fun listAppsAddsOneEntryPerCopyWithItsUser() = runTest {
        val r = toolDispatcher(CopyScreen()).executeRead(Part.ToolCall("a", "phone_list_apps", "{}"))
        val apps = r.content["apps"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("Chat", "Chat (another copy: \u5206\u8eab\u5e94\u7528)", "Notes"), apps.map { it["label"]!!.jsonPrimitive.content })
        assertEquals(listOf("com.example.chat", "com.example.chat", "com.example.notes"), apps.map { it["package"]!!.jsonPrimitive.content })
        assertEquals(128, apps[1]["user"]!!.jsonPrimitive.int)
        assertFalse("user" in apps[0])
        assertFalse("user" in apps[2])
        // \u53e6\u4e00\u4efd\u7528\u6237\u7684\u6761\u76ee\u4e5f\u53ea\u5199\u5728 apps \u91cc,\u4e0d\u518d\u989d\u5916\u590d\u5236\u4e00\u4efd packages \u6570\u7ec4\u3002
        assertFalse("packages" in r.content)
    }

    @Test fun singleCopyAppsListAndLaunchAsBefore() = runTest {
        val screen = CopyScreen(copies = emptyList())
        val list = toolDispatcher(screen).executeRead(Part.ToolCall("a", "phone_list_apps", "{}"))
        assertEquals(2, list.content["apps"]!!.jsonArray.size)
        assertTrue(list.content["apps"]!!.jsonArray.none { "user" in it.jsonObject })
        val r = toolDispatcher(screen).execute(Part.ToolCall("l", "phone_launch_app", """{"package":"com.example.chat"}"""))
        assertEquals("true", r.content["ok"]!!.jsonPrimitive.content)
        assertEquals(listOf("com.example.chat"), screen.opened)
    }

    @Test fun launchWithUserOpensThatCopy() = runTest {
        val screen = CopyScreen()
        val r = toolDispatcher(screen).execute(Part.ToolCall("l", "phone_launch_app", """{"package":"com.example.chat","user":128,"cold":true}"""))
        assertEquals("true", r.content["ok"]!!.jsonPrimitive.content)
        assertEquals(listOf("com.example.chat@128 cold"), screen.opened)
    }

    @Test fun launchWithAnUnlistedUserIsRefusedWithoutLaunching() = runTest {
        val screen = CopyScreen()
        // \u6ca1\u5217\u51fa\u7684\u7528\u6237(\u5982\u79c1\u5bc6\u7a7a\u95f4 10)\u3001\u5217\u51fa\u7684\u7528\u6237\u91cc\u6ca1\u6709\u7684 App:\u90fd\u4e0d\u6253\u5f00
        for (args in listOf("""{"package":"com.example.chat","user":10}""", """{"package":"com.example.notes","user":128}""")) {
            val r = toolDispatcher(screen).execute(Part.ToolCall("l", "phone_launch_app", args))
            assertEquals(args, "false", r.content["ok"]!!.jsonPrimitive.content)
            assertEquals(args, "copy_not_found", r.content["error"]?.jsonPrimitive?.content ?: r.content["reason"]?.jsonPrimitive?.content)
        }
        // \u4e0d\u662f\u6574\u6570\u3001\u8d85\u51fa\u7528\u6237\u7f16\u53f7\u8303\u56f4:\u53c2\u6570\u9519
        for (args in listOf("""{"package":"com.example.chat","user":"abc"}""", """{"package":"com.example.chat","user":-1}""", """{"package":"com.example.chat","user":1.5}""")) {
            val r = toolDispatcher(screen).execute(Part.ToolCall("l", "phone_launch_app", args))
            assertEquals(args, "false", r.content["ok"]!!.jsonPrimitive.content)
        }
        assertEquals(emptyList<String>(), screen.opened)
    }

    private inner class ShownScreen(private val result: ActionResult) : ScreenPort by FakeScreen() {
        override suspend fun listApps() = listOf("com.example.chat" to "Chat")
        override suspend fun appCopies() = listOf(chatCopy)
        override suspend fun openAppCopy(packageName: String, userId: Int, cold: Boolean) = result
    }

    private suspend fun launchCopy(result: ActionResult) =
        toolDispatcher(ShownScreen(result)).execute(Part.ToolCall("l", "phone_launch_app", """{"package":"com.example.chat","user":128}"""))

    @Test fun theResultSaysWhichCopyIsShowing() = runTest {
        // \u8981\u7684\u90a3\u4efd\u5f00\u51fa\u6765\u4e86:\u7167\u5b9e\u5e26\u4e0a\u662f\u54ea\u4e00\u4efd,\u4e0d\u518d\u63d0\u9192\u300c\u8fd9\u662f\u53e6\u4e00\u4efd\u300d
        val right = launchCopy(ActionResult.Ok(inProfile = OpenedElsewhere.OTHER_PROFILE, profileUser = 128, requestedUser = 128))
        assertEquals(128, right.content["profileUser"]!!.jsonPrimitive.int)
        assertEquals("true", right.content["requestedCopy"]!!.jsonPrimitive.content)
        assertFalse(right.content["hint"]?.jsonPrimitive?.content.orEmpty().contains("not the main one"))
        // \u5f00\u51fa\u6765\u7684\u662f\u672c\u6765\u90a3\u4efd:\u660e\u8bf4\u4e0d\u662f\u8981\u7684\u90a3\u4efd
        val wrong = launchCopy(ActionResult.Ok(inProfile = OpenedElsewhere.MAIN_PROFILE, profileUser = 0, requestedUser = 128))
        assertEquals("false", wrong.content["requestedCopy"]!!.jsonPrimitive.content)
        assertTrue(wrong.content["hint"]!!.jsonPrimitive.content.contains("This is the main app, not the requested copy."))
        // \u7cfb\u7edf\u4e00\u76f4\u5f00\u522b\u7684\u90a3\u4efd:\u7167\u5b9e\u5931\u8d25
        val failed = launchCopy(ActionResult.Failed("copy_not_opened", "The main app opened instead (user 0). Requested: the copy in user 128."))
        assertEquals("copy_not_opened", failed.content["error"]!!.jsonPrimitive.content)
        assertTrue(failed.content["message"]!!.jsonPrimitive.content.contains("user 128"))
    }

    @Test fun chooserOptionIndicesFollowTheOptions() {
        fun el(i: Int, name: String, clickable: Boolean = true) =
            UiElement("@e$i", "LinearLayout", name, 0, 0, listOf(100, 300 + i * 100, 900, 380 + i * 100), null, clickable, false, false)
        // \u4e24\u9879\u540d\u5b57\u4e00\u6a21\u4e00\u6837(\u53ea\u9760\u89d2\u6807\u533a\u5206):\u4e24\u4e2a\u90fd\u8981\u70b9\u5f97\u5230
        val window = listOf(el(0, "\u4f7f\u7528\u4ee5\u4e0b\u65b9\u5f0f\u6253\u5f00", clickable = false), el(1, "Chat"), el(2, "Chat"), el(3, "\u53d6\u6d88"))
        assertEquals(listOf(1, 2), LaunchChooser.optionIndices("Chat", window))
        assertEquals(null, LaunchChooser.optionIndices("Chat", listOf(el(0, "\u53d6\u6d88"))))
    }
}
