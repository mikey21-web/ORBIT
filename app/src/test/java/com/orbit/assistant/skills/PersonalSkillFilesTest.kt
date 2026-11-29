package com.orbit.assistant.skills

import com.orbit.assistant.core.learn.skills.PersonalSkill
import com.orbit.assistant.core.learn.skills.PersonalSkills
import com.orbit.assistant.core.learn.skills.SkillStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class PersonalSkillFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun files() = PersonalSkillFiles(tmp.root)
    private fun skill(name: String, body: String = "\u6b63\u6587", status: SkillStatus = SkillStatus.active, replaces: String? = null) =
        PersonalSkill(name, "---\nname: $name\n---\n$body", status, "run-7", replaces, 123L, listOf("pass", "fail"))

    @Test fun roundTripActiveAndPending() {
        val a = skill("lao-ma-msg")
        val s = skill("my-trip", status = SkillStatus.suspended)
        files().apply { put(a); put(s); putPending("d1", skill("draft-one")) }
        val f = files()
        assertEquals(listOf(a, s), f.list())
        assertEquals(a, f.get("lao-ma-msg"))
        assertNull(f.get("nope"))
        assertEquals(listOf(skill("draft-one", status = SkillStatus.pending)), f.pending())
        assertTrue(File(tmp.root, "skills/personal/lao-ma-msg/SKILL.md").exists())
        assertTrue(File(tmp.root, "skills/pending/d1/meta.json").exists())
        f.remove("my-trip")
        assertEquals(listOf(a), files().list())
        assertTrue(runCatching { f.put(skill("../evil")) }.isFailure)
    }

    @Test fun approveMovesDraftAndAppliesEdit() {
        val f = files()
        f.putPending("d1", skill("draft-one"))
        val got = f.approve("d1", editedMarkdown = "---\nname: draft-one\n---\n\u6539\u8fc7\u7684\u6b63\u6587")!!
        assertEquals(SkillStatus.trial, got.status)
        assertEquals(listOf(got), files().list())
        assertEquals("---\nname: draft-one\n---\n\u6539\u8fc7\u7684\u6b63\u6587", files().get("draft-one")!!.markdown)
        assertFalse(File(tmp.root, "skills/pending/d1").exists())
        assertNull(f.approve("d1"))
        // \u66f4\u65b0\u8349\u7a3f\u8986\u76d6\u5df2\u6709\u6280\u80fd,\u4e0d\u65b0\u589e\u4e00\u4efd
        f.putPending("d2", skill("draft-two", body = "\u65b0\u7248\u672c", replaces = "draft-one"))
        f.approve("d2")
        assertEquals(listOf("draft-one"), files().list().map { it.name })
        assertTrue(files().get("draft-one")!!.markdown.endsWith("\u65b0\u7248\u672c"))
        assertNull(files().get("draft-one")!!.replacesDraftOf)
    }

    @Test fun approveRewritesNameLine() {
        val f = files()
        f.put(skill("draft-one"))
        f.putPending("d2", skill("other-name", replaces = "draft-one"))
        f.approve("d2", editedMarkdown = "---\nname: typed-by-user\n---\n\u6539\u8fc7")
        assertEquals("---\nname: draft-one\n---\n\u6539\u8fc7", files().get("draft-one")!!.markdown)
    }

    @Test fun staleUpdateDraftDoesNotOverwriteChangedOriginal() {
        val f = files()
        val original = skill("draft-one", body = "\u539f\u6587")
        f.put(original)
        f.putPending("d2", skill("other-name", replaces = "draft-one")
            .copy(baseHash = PersonalSkills.fingerprint(original.markdown)))
        f.put(skill("draft-one", body = "\u522b\u4eba\u6539\u8fc7"))
        assertNull(f.approve("d2"))
        assertTrue(f.get("draft-one")!!.markdown.endsWith("\u522b\u4eba\u6539\u8fc7"))
        assertEquals(1, f.pending().size)
    }

    @Test fun rejectDeletesDraft() {
        val f = files()
        f.putPending("d1", skill("draft-one"))
        f.reject("d1")
        assertTrue(f.pending().isEmpty())
        assertFalse(File(tmp.root, "skills/pending/d1").exists())
        assertTrue(f.list().isEmpty())
    }

    @Test fun overwrittenSkillCanBeRestoredFromAppendOnlyJournal() {
        val f = files()
        f.put(skill("my-trip", body = "\u65e7\u7248\u672c"))
        f.put(skill("my-trip", body = "\u65b0\u7248\u672c"))
        val lines = File(tmp.root, "skills/changes.jsonl").readLines()
        val revision = (Json.parseToJsonElement(lines.last()) as JsonObject)["revision"] as JsonPrimitive
        assertTrue(f.restore(revision.content))
        assertTrue(files().get("my-trip")!!.markdown.endsWith("\u65e7\u7248\u672c"))
        assertTrue(File(tmp.root, "skills/changes.jsonl").readLines().size > lines.size)
        f.remove("my-trip")
        assertTrue(File(tmp.root, "skills/archive").listFiles().orEmpty().isNotEmpty())
    }

    @Test fun missingSkillFileStillListed() {
        files().put(skill("lao-ma-msg"))
        File(tmp.root, "skills/personal/lao-ma-msg/SKILL.md").delete()
        assertEquals("", files().get("lao-ma-msg")!!.markdown) // \u6280\u80fd\u76ee\u5f55\u636e\u6b64\u62a5\u300c\u574f\u4e86\u300d
    }
}
