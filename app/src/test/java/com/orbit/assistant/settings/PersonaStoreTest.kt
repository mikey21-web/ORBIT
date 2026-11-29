package com.orbit.assistant.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.orbit.assistant.core.prompt.PersonaStyle
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PersonaStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun store(dir: File = tmp.root) = PersonaStore(dir)

    @Test fun addPersistsAcrossInstances() {
        val dir = tmp.newFolder("p")
        val a = store(dir)
        val p = a.add("\u5199\u4f5c\u52a9\u624b", "\u5148\u5217\u63d0\u7eb2", "\u5148\u7ed9\u7ed3\u8bba\uff0c\u518d\u5c55\u5f00\u3002").getOrThrow()
        assertEquals(listOf(p), a.personas.value)
        assertEquals(listOf(p), store(dir).personas.value)
        assertTrue(File(dir, "personas.json").readText().contains("\"version\": 1"))
    }

    @Test fun updateBumpsRevisionAndKeepsCreatedAt() {
        val dir = tmp.newFolder("p")
        val s = store(dir)
        val p = s.add("P", "", "a").getOrThrow()
        val next = s.update(p.copy(name = "Q", prompt = "b")).getOrThrow()
        assertEquals(p.createdAt, next.createdAt)
        assertEquals(p.revision + 1, next.revision)
        assertEquals("Q", store(dir).get(p.id)?.name)
    }

    @Test fun duplicateGetsNewIdAndRevision() {
        val dir = tmp.newFolder("p")
        val s = store(dir)
        val p = s.add("P", "", "a").getOrThrow()
        val copy = s.duplicate(p.id).getOrThrow()
        assertNotEquals(p.id, copy.id)
        assertEquals(1, copy.revision)
        assertFalse(copy.builtin)
        assertEquals(2, store(dir).personas.value.size)
    }

    /** \u9009\u9879\u8ddf\u7740\u4eba\u683c\u5b58\u4e0b\u6765,\u590d\u5236\u3001\u6539\u540d\u90fd\u5e26\u7740;\u53ea\u6709\u9009\u9879\u3001\u6ca1\u5199\u6307\u4ee4\u7684\u4eba\u683c\u4e5f\u80fd\u5b58\u3002 */
    @Test fun styleIsStoredAndCarriedByUpdateAndDuplicate() {
        val dir = tmp.newFolder("p")
        val s = store(dir)
        val style = PersonaStyle(base = PersonaStyle.Base.Crisp, emoji = PersonaStyle.Level.Less)
        val p = s.add("\u5e72\u7ec3", "", "", style).getOrThrow()
        assertEquals(style, store(dir).get(p.id)?.style)
        assertTrue(File(dir, "personas.json").readText().contains("\"base\": \"crisp\""))
        val renamed = s.update(p.copy(name = "\u66f4\u5e72\u7ec3")).getOrThrow()
        assertEquals(style, renamed.style)
        val changed = s.update(renamed.copy(style = style.copy(length = PersonaStyle.Level.Less))).getOrThrow()
        assertEquals(PersonaStyle.Level.Less, store(dir).get(p.id)?.style?.length)
        assertEquals(changed.style, s.duplicate(p.id).getOrThrow().style)
    }

    /** \u52a0\u9009\u9879\u4e4b\u524d\u5b58\u7684\u6587\u4ef6\u6ca1\u6709 style:\u7167\u5e38\u8bfb\u51fa\u6765,\u9009\u9879\u5168\u662f\u9ed8\u8ba4\u3002 */
    @Test fun filesWrittenBeforeOptionsStillLoad() {
        val dir = tmp.newFolder("p")
        File(dir, "personas.json").writeText(
            """{"version":1,"personas":[{"id":"old-1","name":"\u5199\u4f5c\u52a9\u624b","description":"","prompt":"\u5148\u7ed9\u7ed3\u8bba\u3002","revision":3,"createdAt":1,"updatedAt":2,"builtin":false}]}""",
        )
        val p = store(dir).get("old-1")!!
        assertEquals("\u5148\u7ed9\u7ed3\u8bba\u3002", p.prompt)
        assertEquals(3, p.revision)
        assertTrue(p.style.isDefault)
    }

    /** \u4e0d\u8ba4\u8bc6\u7684\u9009\u9879\u53d6\u503c(\u4ee5\u540e\u7684\u7248\u672c\u3001\u624b\u6539\u7684\u6587\u4ef6)\u6309\u9ed8\u8ba4\u8bfb;\u6587\u4ef6\u4e0d\u88ab\u6539\u540d\u6210 .bad,\u522b\u7684\u4eba\u683c\u4e5f\u8fd8\u5728\u3002 */
    @Test fun unknownOptionValuesLoadAsDefaultInsteadOfInvalidatingTheFile() {
        val dir = tmp.newFolder("p")
        File(dir, "personas.json").writeText(
            """{"version":1,"personas":[
              {"id":"a","name":"A","prompt":"x","style":{"base":"sarcastic","emoji":"more","length":"huge","future":true}},
              {"id":"b","name":"B","prompt":"y","style":{"base":"warm"}}]}""",
        )
        val s = store(dir)
        assertEquals(PersonaStyle(emoji = PersonaStyle.Level.More), s.get("a")?.style)
        assertEquals(PersonaStyle(base = PersonaStyle.Base.Warm), s.get("b")?.style)
        assertEquals(listOf("personas.json"), dir.list()!!.toList())
    }

    /** \u8bbe\u7f6e\u91cc\u9009\u7684\u5728\u7528\u7684\u90a3\u4e00\u5957:\u8bb0\u5f97\u4f4f,\u53ea\u80fd\u6307\u5411\u5217\u8868\u91cc\u6709\u7684,\u5220\u6389\u5b83\u5c31\u56de\u5230\u6ca1\u6709\u5728\u7528\u7684\u3002 */
    @Test fun activePersonaPersistsAndClearsWhenDeleted() {
        val dir = tmp.newFolder("p")
        val s = store(dir)
        assertNull(s.activeId.value)
        assertNull(s.active())
        val a = s.add("A", "", "a").getOrThrow()
        val b = s.add("B", "", "b").getOrThrow()
        assertNull("adding does not select", s.activeId.value)
        assertFalse(s.setActive("missing"))
        assertTrue(s.setActive(a.id))
        assertEquals(a, s.active())
        assertEquals(a.id, store(dir).activeId.value)
        // \u6539\u5185\u5bb9\u4e0d\u52a8\u5728\u7528\u7684;\u5728\u7528\u7684\u62ff\u5230\u7684\u662f\u6539\u5b8c\u7684\u90a3\u4efd
        val renamed = s.update(a.copy(name = "A2")).getOrThrow()
        assertEquals(renamed, store(dir).active())
        // \u5220\u522b\u7684\u4e0d\u5f71\u54cd;\u5220\u5728\u7528\u7684,\u540c\u4e00\u6b21\u5199\u76d8\u91cc\u6e05\u6389
        assertTrue(s.delete(b.id))
        assertEquals(a.id, s.activeId.value)
        assertTrue(s.delete(a.id))
        assertNull(s.activeId.value)
        assertNull(store(dir).activeId.value)
        assertTrue(s.setActive(null))
    }

    /** \u65e7\u6587\u4ef6\u6ca1\u6709 active;\u624b\u6539\u7684\u6587\u4ef6\u91cc active \u6307\u5411\u4e0d\u5b58\u5728\u7684\u4eba\u683c:\u90fd\u5f53\u6ca1\u6709\u5728\u7528\u7684,\u6587\u4ef6\u7167\u5e38\u8bfb\u3002 */
    @Test fun missingOrDanglingActiveMeansNothingInUse() {
        val old = tmp.newFolder("old")
        File(old, "personas.json").writeText("""{"version":1,"personas":[{"id":"a","name":"A","prompt":"x"}]}""")
        assertNull(store(old).activeId.value)
        assertEquals("A", store(old).get("a")?.name)
        val dangling = tmp.newFolder("dangling")
        File(dangling, "personas.json").writeText("""{"version":1,"active":"gone","personas":[{"id":"a","name":"A","prompt":"x"}]}""")
        assertNull(store(dangling).activeId.value)
        assertEquals(listOf("personas.json"), dangling.list()!!.toList())
    }

    /** \u4eba\u683c\u9875\u76f4\u63a5\u6539\u5728\u7528\u7684\u90a3\u4e00\u5957:\u8fd8\u6ca1\u6709\u65f6\u7b2c\u4e00\u6b21\u6539\u52a8\u624d\u5efa\u4e00\u5957\u5e76\u8bbe\u4e3a\u5728\u7528;\u6539\u5b8c\u7b49\u4e8e\u9ed8\u8ba4\u7684\u4e0d\u5efa\u3002 */
    @Test fun editActiveCreatesOnTheFirstRealChangeThenUpdatesInPlace() {
        val dir = tmp.newFolder("p")
        val s = store(dir)
        // \u70b9\u4e86\u672c\u6765\u5c31\u9009\u7740\u7684\u300c\u9ed8\u8ba4\u300d:\u4ec0\u4e48\u90fd\u4e0d\u7559
        s.editActive("\u6211\u7684\u98ce\u683c") { it.copy(style = it.style.copy(base = PersonaStyle.Base.Default)) }.getOrThrow()
        assertTrue(s.personas.value.isEmpty())
        assertNull(s.activeId.value)
        assertFalse(File(dir, "personas.json").exists())

        val first = s.editActive("\u6211\u7684\u98ce\u683c") { it.copy(style = it.style.copy(base = PersonaStyle.Base.Crisp)) }.getOrThrow()
        assertEquals("\u6211\u7684\u98ce\u683c", first.name)
        assertEquals(first.id, store(dir).activeId.value)
        assertEquals(1, first.revision)

        val second = s.editActive("\u4e0d\u4f1a\u7528\u5230") { it.copy(style = it.style.copy(emoji = PersonaStyle.Level.Less)) }.getOrThrow()
        assertEquals(first.id, second.id)
        assertEquals("\u6211\u7684\u98ce\u683c", second.name)
        assertEquals(2, second.revision)
        assertEquals(PersonaStyle(base = PersonaStyle.Base.Crisp, emoji = PersonaStyle.Level.Less), store(dir).active()?.style)
        assertEquals(1, s.personas.value.size)

        // \u518d\u70b9\u4e00\u6b21\u5df2\u7ecf\u9009\u7740\u7684\u6863\u4f4d:\u4e0d\u5199\u3001\u4e0d\u6da8\u4fee\u8ba2\u53f7
        val same = s.editActive("\u4e0d\u4f1a\u7528\u5230") { it.copy(style = it.style.copy(emoji = PersonaStyle.Level.Less)) }.getOrThrow()
        assertEquals(2, same.revision)
        assertEquals(second.updatedAt, same.updatedAt)
    }

    /** \u5b58\u7740\u51e0\u5957\u3001\u4f46\u6ca1\u6709\u5728\u7528\u7684(\u4ece\u6309\u5bf9\u8bdd\u7ed1\u5b9a\u7684\u65e7\u7248\u5347\u7ea7\u4e0a\u6765\u5c31\u662f\u8fd9\u6837):\u7b2c\u4e00\u6b21\u6539\u52a8\u65b0\u5efa\u4e00\u5957\u5e76\u9009\u7528,\u539f\u6709\u7684\u4e0d\u52a8\u3002 */
    @Test fun editActiveWithSavedPersonasButNoneInUseAddsANewOneAndLeavesTheRestAlone() {
        val dir = tmp.newFolder("p")
        val s = store(dir)
        val old = s.add("Crisp", "", "", PersonaStyle(base = PersonaStyle.Base.Crisp)).getOrThrow()
        assertNull(s.activeId.value)
        val created = s.editActive("\u6211\u7684\u98ce\u683c") { it.copy(style = it.style.copy(base = PersonaStyle.Base.Playful)) }.getOrThrow()
        assertNotEquals(old.id, created.id)
        assertEquals("\u6211\u7684\u98ce\u683c", created.name)
        assertEquals(created.id, store(dir).activeId.value)
        assertEquals(old, store(dir).get(old.id))
        assertEquals(2, s.personas.value.size)
    }

    /** \u79f0\u547c\u8ddf\u7740\u4eba\u683c\u5b58;\u53ea\u6539\u79f0\u547c\u4e5f\u7b97\u771f\u7684\u6539\u52a8(\u4f1a\u5efa\u4e00\u5957\u5e76\u5728\u7528);\u5e26\u7b26\u53f7\u3001\u592a\u957f\u7684\u79f0\u547c\u5b58\u4e0d\u8fdb\u53bb\u3002 */
    @Test fun nicknameIsStoredAndValidated() {
        val dir = tmp.newFolder("p")
        val s = store(dir)
        val p = s.editActive("\u6211\u7684\u98ce\u683c") { it.copy(nickname = "Kaguya") }.getOrThrow()
        assertEquals("Kaguya", store(dir).active()?.nickname)
        assertEquals("Kaguya", p.assistant)
        assertFalse(p.changesNothing)
        assertTrue(s.editActive("x") { it.copy(nickname = "Kaguya!") }.isFailure)
        assertTrue(s.editActive("x") { it.copy(nickname = "\u5b57".repeat(17)) }.isFailure)
        assertEquals("Kaguya", s.active()?.nickname)
        // \u6e05\u7a7a\u5c31\u662f\u9ed8\u8ba4\u7684 Orbit;\u8fd9\u4e00\u5957\u522b\u7684\u4e5f\u90fd\u662f\u9ed8\u8ba4,\u5c31\u4ec0\u4e48\u90fd\u4e0d\u6539\u4e86
        val cleared = s.editActive("x") { it.copy(nickname = "") }.getOrThrow()
        assertEquals("ORBIT", cleared.assistant)
        assertTrue(cleared.changesNothing)
    }

    /** \u79f0\u547c\u586b\u7684\u5c31\u662f Orbit\u3001\u522b\u7684\u5168\u9ed8\u8ba4:\u7b49\u4e8e\u6ca1\u6539,\u4e0d\u5efa\u3002\u65e7\u6587\u4ef6\u6ca1\u6709 nickname:\u6309 Orbit\u3002 */
    @Test fun defaultNicknameChangesNothing() {
        val dir = tmp.newFolder("p")
        val s = store(dir)
        s.editActive("\u6211\u7684\u98ce\u683c") { it.copy(nickname = " ORBIT ") }.getOrThrow()
        assertTrue(s.personas.value.isEmpty())
        File(dir, "personas.json").writeText("""{"version":1,"personas":[{"id":"a","name":"A","prompt":"x"}]}""")
        assertEquals("ORBIT", store(dir).get("a")?.assistant)
    }

    /** \u65b0\u5efa\u7684\u4e00\u5957\u76f4\u63a5\u5728\u7528;\u6539\u540d\u53ea\u52a8\u540d\u79f0;\u590d\u5236\u7684\u540d\u79f0\u7531\u754c\u9762\u7ed9\u3001\u4e0d\u662f\u5728\u7528\u7684\u3002 */
    @Test fun createRenameAndDuplicate() {
        val dir = tmp.newFolder("p")
        val s = store(dir)
        val a = s.create(" \u5de5\u4f5c ").getOrThrow()
        assertEquals("\u5de5\u4f5c", a.name)
        assertEquals(a.id, s.activeId.value)
        assertTrue(a.style.isDefault)
        val renamed = s.rename(a.id, "\u4e0a\u73ed").getOrThrow()
        assertEquals("\u4e0a\u73ed", store(dir).get(a.id)?.name)
        assertEquals(a.id, s.activeId.value)
        assertTrue(s.rename(a.id, "  ").isFailure)
        assertTrue(s.rename(a.id, "x".repeat(41)).isFailure)
        assertEquals("\u4e0a\u73ed", s.get(a.id)?.name)
        val copy = s.duplicate(a.id) { "$it \u526f\u672c" }.getOrThrow()
        assertEquals("\u4e0a\u73ed \u526f\u672c", copy.name)
        assertEquals(renamed.id, s.activeId.value)
        val long = s.create("y".repeat(40)).getOrThrow()
        assertEquals(40, s.duplicate(long.id) { "$it \u526f\u672c" }.getOrThrow().name.length)
    }

    /** \u6700\u591a 20 \u5957:\u5230\u4e86\u4e0a\u9650,\u65b0\u5efa\u3001\u590d\u5236\u3001\u7b2c\u4e00\u6b21\u6539\u52a8\u90fd\u4e0d\u518d\u52a0\u3002 */
    @Test fun thereIsAnUpperLimitOnHowManyAreKept() {
        val s = store(tmp.newFolder("p"))
        repeat(PersonaStore.MAX_PERSONAS) { assertTrue(s.add("P$it", "", "x").isSuccess) }
        assertTrue(s.add("more", "", "x").isFailure)
        assertTrue(s.create("more").isFailure)
        assertTrue(s.duplicate(s.personas.value.first().id).isFailure)
        assertTrue(s.editActive("\u6211\u7684\u98ce\u683c") { it.copy(prompt = "\u77ed\u4e00\u70b9") }.isFailure)
        assertEquals(PersonaStore.MAX_PERSONAS, s.personas.value.size)
    }

    @Test fun deleteRemovesOnlyThatPersona() {
        val dir = tmp.newFolder("p")
        val s = store(dir)
        val a = s.add("A", "", "a").getOrThrow()
        val b = s.add("B", "", "b").getOrThrow()
        assertTrue(s.delete(a.id))
        assertNull(s.get(a.id))
        assertEquals(listOf(b), store(dir).personas.value)
        assertFalse(s.delete("missing"))
    }

    @Test fun invalidInputIsRejected() {
        val dir = tmp.newFolder("p")
        val s = store(dir)
        assertTrue(s.add("", "", "a").isFailure)
        assertTrue(s.add("x".repeat(PersonaPromptLimit.NAME + 1), "", "a").isFailure)
        assertTrue(s.add("P", "x".repeat(PersonaStore.MAX_DESCRIPTION + 1), "a").isFailure)
        assertTrue(s.add("P", "", "x".repeat(PersonaPromptLimit.CHARS + 1)).isFailure)
        assertTrue(s.personas.value.isEmpty())
    }

    @Test fun corruptFileIsSetAside() {
        val dir = tmp.newFolder("p")
        File(dir, "personas.json").writeText("{not json")
        val s = store(dir)
        assertTrue(s.personas.value.isEmpty())
        assertTrue(dir.listFiles().orEmpty().any { it.name.startsWith("personas.json.bad-") })
    }

    @Test fun emptyPromptIsAllowed() {
        val dir = tmp.newFolder("p")
        val p = store(dir).add("P", "", "").getOrThrow()
        assertEquals("", p.prompt)
    }

    @Test fun idsAreValidated() {
        assertTrue(PersonaStore.isValidId("abc-123_X"))
        assertFalse(PersonaStore.isValidId("../escape"))
        assertFalse(PersonaStore.isValidId(""))
        assertFalse(PersonaStore.isValidId(null))
    }

    /** \u6d4b\u8bd5\u91cc\u7528\u5230\u7684\u4e0a\u9650,\u548c PersonaPrompt \u7684\u5e38\u91cf\u5bf9\u4e0a;\u6539\u540d\u65f6\u53ea\u6539\u8fd9\u91cc\u4e00\u5904\u3002 */
    private object PersonaPromptLimit {
        const val NAME = com.orbit.assistant.core.prompt.PersonaPrompt.MAX_NAME
        const val CHARS = com.orbit.assistant.core.prompt.PersonaPrompt.MAX_PROMPT_CHARS
    }
}
