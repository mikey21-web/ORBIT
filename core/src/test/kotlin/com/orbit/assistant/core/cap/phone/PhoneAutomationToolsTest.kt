package com.orbit.assistant.core.cap.phone

import com.orbit.assistant.core.assembly.toolDispatcher
import com.orbit.assistant.core.model.Part
import com.orbit.assistant.core.tool.Args
import com.orbit.assistant.core.tool.FakeScreen
import com.orbit.assistant.core.tool.SubActions
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.run.record.Redactor
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.core.screen.uistate.ScreenPort
import com.orbit.assistant.core.screen.uistate.ScreenSnapshot
import com.orbit.assistant.core.screen.uistate.ScreenEvent
import com.orbit.assistant.core.screen.uistate.SystemCommandResult
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.UiTreeNode
import com.orbit.assistant.core.screen.uistate.UiWindowTree
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneAutomationToolsTest {
    private fun tree() = ScreenSnapshot("p1", "com.example.app", emptyList(), 1080, 2400, windows = listOf(
        UiWindowTree(1, "application", 0, "\u4f1a\u8bdd", "com.example.app", true, true, listOf(
            UiTreeNode("List", listOf(0, 100, 999, 900), resourceId = "id/messages", children = listOf(
                UiTreeNode("TextView", listOf(30, 200, 900, 260), ref = "@e2", text = "\u5348\u9910 350", resourceId = "id/message"),
                UiTreeNode("EditText", listOf(30, 900, 900, 950), ref = "@e3", text = "123456", secret = true),
            )),
        )),
    ))

    @Test fun queryKeepsParentRelationshipAndHidesSecret() {
        val found = PhoneAutomationEngine.find(tree(), PhoneAutomationEngine.Query(text = "\u5348\u9910"), 20)
        assertEquals(1, found["total"]!!.jsonPrimitive.content.toInt())
        val item = found["matches"]!!.jsonArray.single().jsonObject
        assertEquals("@e2", item["ref"]!!.jsonPrimitive.content)
        assertTrue(item["parents"]!!.jsonArray.isNotEmpty())
        assertEquals(0, PhoneAutomationEngine.find(tree(), PhoneAutomationEngine.Query(text = "123456"), 20)["total"]!!.jsonPrimitive.content.toInt())
    }

    @Test fun queryReturnsClickableAncestorForTextOnlyChild() {
        val screen = ScreenSnapshot("p1", "com.example.app", emptyList(), 1080, 2400, windows = listOf(
            UiWindowTree(1, "application", 0, null, "com.example.app", true, true, listOf(
                UiTreeNode("Row", listOf(0, 100, 999, 200), ref = "@e1", clickable = true, children = listOf(
                    UiTreeNode("TextView", listOf(30, 110, 600, 180), text = "\u6253\u5f00\u7fa4\u804a"),
                )),
            )),
        ))
        val item = PhoneAutomationEngine.find(screen, PhoneAutomationEngine.Query(text = "\u6253\u5f00\u7fa4\u804a"), 10)["matches"]!!.jsonArray.single().jsonObject
        assertEquals("@e1", item["actionRef"]!!.jsonPrimitive.content)
    }

    @Test fun resourceIdMatchResolvesNameFromClickableDescendant() {
        // do_each \u7528 resourceId \u547d\u4e2d\u53ef\u70b9\u5bb9\u5668(tile/\u5217\u8868\u9879),\u81ea\u8eab\u65e0\u6587\u5b57\u3001\u53ef\u89c1\u6587\u5b57\u5728\u5b50\u8282\u70b9\u4e0a;name \u4ece\u540e\u4ee3\u53d6(\u548c\u5143\u7d20\u8868 labelOf \u4e00\u81f4),
        // \u4f9b contentKey \u53bb\u91cd;\u70b9\u6309\u53e6\u8d70 ref\u3002\u6807\u9898 + \u6458\u8981\u4e24\u4e2a\u5b50\u8282\u70b9,\u62fc\u6210\u5168\u540d\u3002
        val screen = ScreenSnapshot("p1", "com.example.app", emptyList(), 1080, 2400, windows = listOf(
            UiWindowTree(1, "application", 0, null, "com.example.app", true, true, listOf(
                UiTreeNode("LinearLayout", listOf(0, 100, 999, 200), ref = "@t1", clickable = true, resourceId = "id/tile", children = listOf(
                    UiTreeNode("TextView", listOf(30, 110, 600, 180), text = "WLAN"),
                    UiTreeNode("TextView", listOf(30, 150, 600, 190), text = "\u5df2\u8fde\u63a5"),
                )),
            )),
        ))
        val found = PhoneAutomationEngine.find(screen, PhoneAutomationEngine.Query(resourceId = "id/tile"), 10)
        assertEquals(1, found["total"]!!.jsonPrimitive.content.toInt())
        val item = found["matches"]!!.jsonArray.single().jsonObject
        assertEquals("@t1", item["actionRef"]!!.jsonPrimitive.content)
        assertEquals("WLAN \u5df2\u8fde\u63a5", item["name"]!!.jsonPrimitive.content)
    }

    @Test fun queryDoesNotEncodeImageEvenWhenRunRecordsFrames() = runTest {
        var screenshots = 0
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot(): ScreenSnapshot = tree()
            override suspend fun screenshotPng(): ByteArray? { screenshots++; return byteArrayOf(1) }
        }
        val result = toolDispatcher(screen, recordFrames = true).executeRead(Part.ToolCall("q", "phone_query", """{"text":"\u5348\u9910"}"""))
        assertEquals("true", result.content["ok"]!!.jsonPrimitive.content)
        assertEquals(0, screenshots)
    }

    @Test fun collectMergesOverlapAndStopsAfterTwoPagesWithoutNewText() = runTest {
        val dispatcher = toolDispatcher(FakeScreen())
        val pages = listOf(listOf("\u7532", "\u4e59"), listOf("\u4e59", "\u4e19"), listOf("\u4e19", "\u4e01"), listOf("\u4e19", "\u4e01"), listOf("\u4e19", "\u4e01"))
        var reads = 0
        var scrolls = 0
        dispatcher.ctx.sub = SubActions { call ->
            if (call.name == "phone_scroll") {
                scrolls++
                ToolExecution(buildJsonObject { put("ok", true) })
            } else {
                val names = pages[reads++].mapIndexed { index, name -> buildJsonObject {
                    put("name", name)
                    put("center", buildJsonObject { put("x", 500); put("y", 145 + index * 100) })
                    put("size", JsonArray(listOf(999, 90).map(::JsonPrimitive)))
                } }
                ToolExecution(buildJsonObject {
                    put("ok", true); put("currentApp", "com.example.app"); put("snapshotId", "p$reads")
                    put("elements", JsonArray(names))
                })
            }
        }
        val args = Args(PhoneCollect.def, Json.parseToJsonElement("""{"direction":"down","pages":10}""").jsonObject)
        val result = PhoneCollect.execute(args, dispatcher.ctx).content
        assertEquals("no_new_content", result["stoppedBecause"]!!.jsonPrimitive.content)
        assertEquals(5, reads)
        assertEquals(4, scrolls)
        assertTrue(result["text"]!!.jsonPrimitive.content.contains("\u7532\n\u4e59\n\u4e19\n\u4e01"))
        assertFalse(result["truncated"]!!.jsonPrimitive.content.toBoolean())
    }

    @Test fun collectInterleavesOcrOnlyLinesInVisualOrder() = runTest {
        val dispatcher = toolDispatcher(FakeScreen())
        dispatcher.ctx.sub = SubActions {
            val elements = listOf("\u7b2c\u4e00\u6761" to 100, "\u7b2c\u4e09\u6761" to 300).map { (name, y) -> buildJsonObject {
                put("name", name)
                put("center", buildJsonObject { put("x", 500); put("y", y + 25) })
                put("size", JsonArray(listOf(800, 50).map(::JsonPrimitive)))
            } }
            ToolExecution(buildJsonObject {
                put("ok", true); put("currentApp", "com.example.app"); put("snapshotId", "p1")
                put("elements", JsonArray(elements))
                put("visibleText", JsonArray(listOf(buildJsonObject {
                    put("text", "\u7b2c\u4e8c\u6761")
                    put("bounds", JsonArray(listOf(100, 200, 900, 250).map(::JsonPrimitive)))
                })))
            })
        }
        val args = Args(PhoneCollect.def, Json.parseToJsonElement("""{"direction":"down","pages":1}""").jsonObject)
        val result = PhoneCollect.execute(args, dispatcher.ctx).content
        assertTrue(result["text"]!!.jsonPrimitive.content.contains("\u7b2c\u4e00\u6761\n\u7b2c\u4e8c\u6761\n\u7b2c\u4e09\u6761"))
    }

    @Test fun collectUsesOcrWhenAccessibilityTextIsUnreadable() = runTest {
        val dispatcher = toolDispatcher(FakeScreen())
        dispatcher.ctx.sub = SubActions {
            ToolExecution(buildJsonObject {
                put("ok", true); put("currentApp", "com.example.app"); put("snapshotId", "p1")
                put("readable", false); put("imageReason", "empty_elements")
                put("elements", JsonArray(emptyList()))
                put("visibleText", JsonArray(listOf(buildJsonObject {
                    put("text", "\u7fa4\u804a\u6d88\u606f\u6b63\u6587")
                    put("bounds", JsonArray(listOf(100, 200, 900, 250).map(::JsonPrimitive)))
                })))
            })
        }
        val args = Args(PhoneCollect.def, Json.parseToJsonElement("""{"direction":"down","pages":1}""").jsonObject)
        val result = PhoneCollect.execute(args, dispatcher.ctx).content
        assertEquals("true", result["ok"]!!.jsonPrimitive.content)
        assertTrue(result["text"]!!.jsonPrimitive.content.contains("\u7fa4\u804a\u6d88\u606f\u6b63\u6587"))
    }

    @Test fun collectFallsBackToElementsWhenTreeHasNoText() = runTest {
        val dispatcher = toolDispatcher(FakeScreen())
        dispatcher.ctx.sub = SubActions {
            // \u9aa8\u67b6 tree:\u53ea\u6709 role/ref/children,\u6ca1\u6709 text/bounds(\u548c UiTreeJson \u9aa8\u67b6\u4e00\u81f4)
            val tree = JsonArray(listOf(buildJsonObject {
                put("id", 1); put("type", "application"); put("layer", 0)
                put("nodes", JsonArray(listOf(buildJsonObject {
                    put("role", "RecyclerView"); put("scrollable", true)
                    put("children", JsonArray(listOf(
                        buildJsonObject { put("role", "TextView"); put("ref", "@e1") },
                        buildJsonObject { put("role", "TextView"); put("ref", "@e2") },
                    )))
                })))
            }))
            val elements = listOf("\u7b2c\u4e00\u6761" to 100, "\u7b2c\u4e8c\u6761" to 200).map { (name, y) -> buildJsonObject {
                put("name", name)
                put("center", buildJsonObject { put("x", 500); put("y", y + 25) })
                put("size", JsonArray(listOf(800, 50).map(::JsonPrimitive)))
            } }
            ToolExecution(buildJsonObject {
                put("ok", true); put("currentApp", "com.example.app"); put("snapshotId", "p1")
                put("tree", tree); put("elements", JsonArray(elements))
            })
        }
        val args = Args(PhoneCollect.def, Json.parseToJsonElement("""{"direction":"down","pages":1}""").jsonObject)
        val result = PhoneCollect.execute(args, dispatcher.ctx).content
        assertTrue(result["text"]!!.jsonPrimitive.content.contains("\u7b2c\u4e00\u6761\n\u7b2c\u4e8c\u6761"))
    }

    @Test fun runResolvesTargetsAgainAndStopsOnAmbiguity() = runTest {
        val dispatcher = toolDispatcher(FakeScreen())
        val calls = mutableListOf<String>()
        dispatcher.ctx.sub = SubActions { call ->
            calls += call.name
            when (call.name) {
                "phone_query" -> {
                    val target = Json.parseToJsonElement(call.argsJson).jsonObject["text"]!!.jsonPrimitive.content
                    ToolExecution(buildJsonObject {
                        put("ok", true); put("snapshotId", "p${calls.size}")
                        put("matches", JsonArray((if (target == "\u91cd\u590d") listOf("@e1", "@e2") else listOf("@e1")).map { ref ->
                            buildJsonObject { put("ref", ref); put("name", target); put("clickable", true) }
                        }))
                    })
                }
                "phone_list_elements" -> ToolExecution(buildJsonObject { put("ok", true); put("snapshotId", "p-final") })
                else -> ToolExecution(buildJsonObject { put("ok", true) })
            }
        }
        val json = """{"commands":[{"op":"tap","targetText":"\u641c\u7d22"},{"op":"tap","targetText":"\u7ed3\u679c"},{"op":"tap","targetText":"\u91cd\u590d"}]}"""
        val result = PhoneRun.execute(Args(PhoneRun.def, Json.parseToJsonElement(json).jsonObject), dispatcher.ctx).content
        assertEquals("phone_run_stopped", result["error"]!!.jsonPrimitive.content)
        assertEquals("ambiguous_target", result["reason"]!!.jsonPrimitive.content)
        assertEquals(2, result["completed"]!!.jsonPrimitive.content.toInt())
        assertEquals(2, calls.count { it == "phone_tap" })
        assertEquals(3, calls.count { it == "phone_query" })
    }

    @Test fun runTapsDirectRefWithoutQuery() = runTest {
        val dispatcher = toolDispatcher(FakeScreen())
        val calls = mutableListOf<String>()
        dispatcher.ctx.sub = SubActions { call ->
            calls += call.name
            ToolExecution(buildJsonObject { put("ok", true) })
        }
        val json = """{"commands":[{"op":"tap","ref":"@e1","snapshotId":"p1"}]}"""
        val result = PhoneRun.execute(Args(PhoneRun.def, Json.parseToJsonElement(json).jsonObject), dispatcher.ctx).content
        assertEquals("true", result["ok"]!!.jsonPrimitive.content)
        assertEquals(0, calls.count { it == "phone_query" })  // \u76f4\u63a5\u7ed9 ref,\u4e0d\u6309\u5b57\u91cd\u627e
        assertEquals(1, calls.count { it == "phone_tap" })
    }

    @Test fun doEachResolvesItemToDirectRef() = runTest {
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot(): ScreenSnapshot =
                ScreenSnapshot("p1", "com.example.app", emptyList(), 1080, 2400, windows = listOf(
                    UiWindowTree(1, "application", 0, null, "com.example.app", true, true, listOf(
                        UiTreeNode("LinearLayout", listOf(0, 100, 999, 200), ref = "@t1", clickable = true, resourceId = "id/tile", children = listOf(
                            UiTreeNode("TextView", listOf(30, 110, 600, 180), text = "WLAN"),
                        )),
                        UiTreeNode("LinearLayout", listOf(0, 210, 999, 310), ref = "@t2", clickable = true, resourceId = "id/tile", children = listOf(
                            UiTreeNode("TextView", listOf(30, 220, 600, 290), text = "\u84dd\u7259"),
                        )),
                    )),
                ))
        }
        val dispatcher = toolDispatcher(screen)
        val runCalls = mutableListOf<String>()
        dispatcher.ctx.sub = SubActions { call ->
            if (call.name == "phone_run") runCalls += call.argsJson
            ToolExecution(buildJsonObject { put("ok", true) })
        }
        val json = """{"item":{"resourceId":"id/tile"},"body":[{"op":"tap","targetText":"@item"},{"op":"observe"},{"op":"back"}]}"""
        val result = DoEach.execute(Args(DoEach.def, Json.parseToJsonElement(json).jsonObject), dispatcher.ctx).content
        assertEquals("true", result["ok"]!!.jsonPrimitive.content)
        assertEquals(2, result["done"]!!.jsonPrimitive.content.toInt())
        // @item \u6362\u6210 ref \u76f4\u70b9(\u5e26 snapshotId),\u4e0d\u9760\u540d\u5b57\u56de\u627e
        assertEquals(listOf("@t1", "@t2"), runCalls.map { args ->
            Json.parseToJsonElement(args).jsonObject["commands"]!!.jsonArray[0].jsonObject["ref"]!!.jsonPrimitive.content
        })
    }

    @Test fun runHidesNestedTypedTextInRecord() {
        val redacted = Redactor.args(Verb.PhoneRun, """{"commands":[{"op":"type","text":"\u79d8\u5bc6"},{"op":"tap","targetText":"\u53d1\u9001"}]}""", true)
        assertFalse(redacted.contains("\u79d8\u5bc6"))
        assertTrue(redacted.contains("\u53d1\u9001"))
    }

    @Test fun findScrollsUntilContentContainsTarget() = runTest {
        var page = 0
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot(): ScreenSnapshot {
                val row = UiTreeNode("TextView", listOf(20, 200, 900, 300), ref = "@e1", text = if (page >= 2) "\u76ee\u6807" else "\u7b2c$page \u9875")
                val list = UiTreeNode("List", listOf(0, 100, 999, 900), children = listOf(row))
                return tree().copy(windows = listOf(UiWindowTree(1, "application", 0, null, "com.example.app", true, true, listOf(list))))
            }
        }
        val dispatcher = toolDispatcher(screen)
        dispatcher.ctx.sub = SubActions { call ->
            if (call.name == "phone_scroll") page++
            ToolExecution(buildJsonObject { put("ok", true) })
        }
        val args = Args(PhoneFind.def, Json.parseToJsonElement("""{"text":"\u76ee\u6807","direction":"down"}""").jsonObject)
        val result = PhoneFind.execute(args, dispatcher.ctx).content
        assertEquals("true", result["found"]!!.jsonPrimitive.content)
        assertEquals("2", result["scrolls"]!!.jsonPrimitive.content)
        assertEquals("@e1", result["matches"]!!.jsonArray.single().jsonObject["ref"]!!.jsonPrimitive.content)
    }

    @Test fun extractGroupsListRowsAndOmitsSecretValue() = runTest {
        val base = tree()
        val root = base.windows.single().nodes.single()
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot(): ScreenSnapshot = base.copy(windows = base.windows.map {
                it.copy(nodes = listOf(root.copy(scrollable = true, children = root.children.map { child ->
                    if (child.secret) child.copy(editable = true) else child
                })))
            })
        }
        val dispatcher = toolDispatcher(screen)
        val list = PhoneExtract.execute(Args(PhoneExtract.def, Json.parseToJsonElement("""{"mode":"list"}""").jsonObject), dispatcher.ctx).content
        assertEquals("1", list["count"]!!.jsonPrimitive.content)
        assertTrue(list.toString().contains("\u5348\u9910 350"))
        assertFalse(list.toString().contains("123456"))
        val form = PhoneExtract.execute(Args(PhoneExtract.def, Json.parseToJsonElement("""{"mode":"form"}""").jsonObject), dispatcher.ctx).content
        assertEquals("true", form["items"]!!.jsonArray.single().jsonObject["secret"]!!.jsonPrimitive.content)
        assertFalse(form.toString().contains("123456"))
    }

    @Test fun waitUsesScreenConditionAndCommandUsesSystemPort() = runTest {
        var condition = ""
        var command = ""
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun waitFor(c: String, value: String?, timeoutMs: Long): Boolean {
                condition = "$c:$value:$timeoutMs"; return true
            }
            override suspend fun systemCommand(c: String): SystemCommandResult {
                command = c; return SystemCommandResult(0, "shell")
            }
        }
        val dispatcher = toolDispatcher(screen)
        val wait = PhoneWait.execute(Args(PhoneWait.def, Json.parseToJsonElement("""{"condition":"appear","value":"\u5b8c\u6210","timeoutMs":8000}""").jsonObject), dispatcher.ctx)
        assertEquals("true", wait.content["met"]!!.jsonPrimitive.content)
        assertEquals("appear:\u5b8c\u6210:8000", condition)
        val cmd = PhoneCommand.execute(Args(PhoneCommand.def, Json.parseToJsonElement("""{"command":"pm list packages"}""").jsonObject), dispatcher.ctx)
        assertEquals("pm list packages", command)
        assertTrue(cmd.content["output"]!!.jsonPrimitive.content.contains("shell"))
        assertFalse(Redactor.args(Verb.PhoneCommand, """{"command":"echo private"}""", false).contains("private"))
    }

    @Test fun gestureConvertsTwoFingerPathsToPixels() = runTest {
        var paths: List<List<Pair<Int, Int>>> = emptyList()
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun snapshot(): ScreenSnapshot = tree()
            override suspend fun gesture(p: List<List<Pair<Int, Int>>>, durationMs: Long): ActionResult {
                paths = p; return ActionResult.Ok(changed = true)
            }
        }
        val dispatcher = toolDispatcher(screen)
        val args = Args(PhoneGesture.def, Json.parseToJsonElement("""{"paths":[[[400,500],[200,500]],[[600,500],[800,500]]]}""").jsonObject)
        val result = PhoneGesture.execute(args, dispatcher.ctx)
        assertEquals("true", result.content["ok"]!!.jsonPrimitive.content)
        assertEquals(2, paths.size)
        assertTrue(paths[0][0].first < paths[1][0].first)
    }

    @Test fun eventWatchReturnsSeveralNotificationsFromOneSubscription() = runTest {
        var requested = ""
        val screen = object : ScreenPort by FakeScreen() {
            override suspend fun watchEvents(kind: String, packageName: String?, durationMs: Long, maxEvents: Int): List<ScreenEvent> {
                requested = "$kind:$packageName:$durationMs:$maxEvents"
                return listOf(ScreenEvent("notification", "com.example.app", "\u7b2c\u4e00\u6761"), ScreenEvent("notification", "com.example.app", "\u7b2c\u4e8c\u6761"))
            }
        }
        val dispatcher = toolDispatcher(screen)
        val args = Args(PhoneEventTool.def, Json.parseToJsonElement("""{"kind":"notification","mode":"watch","packageName":"com.example.app","timeoutMs":9000,"maxEvents":5}""").jsonObject)
        val result = PhoneEventTool.execute(args, dispatcher.ctx).content
        assertEquals("notification:com.example.app:9000:5", requested)
        assertEquals("2", result["count"]!!.jsonPrimitive.content)
        assertTrue(result.toString().contains("\u7b2c\u4e8c\u6761"))
    }
}
