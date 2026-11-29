package com.orbit.assistant.task

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.orbit.assistant.chat.SharedFile
import com.orbit.assistant.core.agent.FailKind
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.remote.RemoteSteer
import com.orbit.assistant.core.remote.RemoteOwnership
import com.orbit.assistant.core.remote.RemoteTask
import com.orbit.assistant.core.remote.RemoteTaskError
import com.orbit.assistant.core.remote.RemoteTaskPage
import kotlinx.serialization.json.Json

/** \u552f\u4e00\u4e00\u7248\u8fdc\u7a0b\u6536\u4ef6\u8fc1\u79fb:v1 \u4e00\u6b21\u5347\u7ea7\u5230\u540c\u65f6\u5305\u542b\u9644\u4ef6\u3001\u8fd0\u884c\u7f16\u53f7\u548c\u4ee4\u724c\u5f52\u5c5e\u7684 v2\u3002 */
internal class RemoteTaskReceipts(
    context: Context, name: String = "remote-tasks.db",
    private val clock: () -> Long = System::currentTimeMillis, private val keep: Int = KEEP,
) : SQLiteOpenHelper(context, name, null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE receipts (
            id TEXT PRIMARY KEY NOT NULL, conversation TEXT, goal TEXT, started INTEGER NOT NULL,
            new_chat INTEGER NOT NULL, claimed INTEGER NOT NULL DEFAULT 0, result TEXT, steers TEXT,
            file_request TEXT, files TEXT, run_id TEXT, owner TEXT)""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        require(oldVersion == 1 && newVersion == 2) { "Unknown remote task receipt schema $oldVersion -> $newVersion" }
        // \u8fd9\u662f\u4e00\u6b21\u6709\u5e8f\u8fc1\u79fb\u3002\u4e0d\u8981\u5728\u4e0d\u540c\u529f\u80fd\u91cc\u5404\u81ea\u58f0\u660e\u4e92\u4e0d\u517c\u5bb9\u7684 v2\u3002
        db.execSQL("ALTER TABLE receipts ADD COLUMN file_request TEXT")
        db.execSQL("ALTER TABLE receipts ADD COLUMN files TEXT")
        db.execSQL("ALTER TABLE receipts ADD COLUMN run_id TEXT")
        db.execSQL("ALTER TABLE receipts ADD COLUMN owner TEXT")
    }

    private val json = Json { ignoreUnknownKeys = true }
    private fun decodeFiles(text: String?) = text?.let {
        runCatching { json.decodeFromString<List<SharedFile>>(it) }.getOrNull()
    }.orEmpty()

    private data class Entry(val task: RemoteTask, val newChat: Boolean, val fileRequest: String?, val rowId: Long)
    private val columns = "id, conversation, goal, started, result, steers, new_chat, run_id, files, owner, rowid, file_request"

    private fun Cursor.entry(): Entry {
        if (isNull(2)) throw RemoteTaskError.General(RemoteTaskError.Code.GONE, "This task's conversation was deleted.")
        val result = getString(4)?.let(RemoteTaskRecord::decode)
        val task = RemoteTask(
            id = getString(0), conversation = getString(1), goal = getString(2), createdAtMs = getLong(3),
            state = result?.state, steers = getString(5)?.let(RemoteTaskRecord::decodeSteers).orEmpty(),
            runId = getString(7) ?: result?.runId,
            files = decodeFiles(getString(8)).map { it.remoteFile() }, owner = getString(9),
        )
        return Entry(task, getInt(6) != 0, getString(11), getLong(10))
    }

    init {
        val interrupted: TaskState.Terminal = TaskState.Failed("The phone process stopped before this task finished.", FailKind.Interrupted)
        writableDatabase.execSQL("UPDATE receipts SET result=? WHERE result IS NULL AND goal IS NOT NULL",
            arrayOf(RemoteTaskRecord.encode(interrupted)))
        prune(clock())
    }

    private fun prune(now: Long) {
        writableDatabase.execSQL("""DELETE FROM receipts WHERE (result IS NOT NULL OR goal IS NULL) AND
            (started < ? OR rowid <= (SELECT rowid FROM receipts ORDER BY rowid DESC LIMIT 1 OFFSET ?))""",
            arrayOf<Any>(now - KEEP_MS, keep))
    }

    /** v1 \u6ca1\u6709\u4ee4\u724c\u6982\u5ff5\u3002\u9996\u4e2a\u8bfb\u53d6\u65e7\u4efb\u52a1\u7684\u5df2\u6388\u6743\u7535\u8111\u8ba4\u9886\u5b83;\u6b64\u540e\u6362\u4ee4\u724c\u4e0d\u80fd\u8bfb\u53d6\u6216\u5bfc\u51fa\u3002 */
    private fun claimLegacy(owner: String?) {
        if (owner != null) writableDatabase.update("receipts", ContentValues().apply { put("owner", owner) },
            "owner IS NULL", null)
    }

    fun migrateUsbOwner(previousOwner: String) {
        writableDatabase.update("receipts", ContentValues().apply { put("owner", RemoteOwnership.USB) },
            "owner=?", arrayOf(previousOwner))
    }

    fun find(id: String, goal: String? = null, requestedChat: String? = null, fileRequest: String? = null,
        owner: String? = null): RemoteTask? {
        claimLegacy(owner)
        val where = if (owner == null) "id=?" else "id=? AND owner=?"
        val args = if (owner == null) arrayOf(id) else arrayOf(id, owner)
        return readableDatabase.rawQuery("SELECT $columns FROM receipts WHERE $where", args).use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val entry = cursor.entry()
            val task = entry.task
            val originalChat = if (entry.newChat) null else task.conversation
            if ((goal != null && goal != task.goal) ||
                ((goal != null || fileRequest != null) && requestedChat != originalChat) ||
                (fileRequest != null && fileRequest != entry.fileRequest)) {
                throw RemoteTaskError.General(RemoteTaskError.Code.CONFLICT, "This request_id was already used for a different task.")
            }
            task
        }
    }

    /** \u9644\u4ef6\u4efb\u52a1\u843d\u5e93\u7684\u76ee\u6807\u5df2\u9644\u52a0\u6587\u4ef6\u8def\u5f84;\u91cd\u8bd5\u5e94\u6309\u539f\u59cb\u76ee\u6807\u3001\u4f1a\u8bdd\u548c\u9644\u4ef6\u7ec4\u6210\u7684\u8bf7\u6c42\u7b7e\u540d\u6838\u9a8c\u3002 */
    fun findFileRequest(id: String, requestedChat: String?, fileRequest: String, owner: String?): RemoteTask? =
        find(id, goal = null, requestedChat, fileRequest, owner)

    fun recent(limit: Int, owner: String? = null): List<RemoteTask> {
        claimLegacy(owner)
        val where = if (owner == null) "goal IS NOT NULL" else "goal IS NOT NULL AND owner=?"
        val args = if (owner == null) arrayOf(limit.toString()) else arrayOf(owner, limit.toString())
        return readableDatabase.rawQuery("SELECT $columns FROM receipts WHERE $where ORDER BY rowid DESC LIMIT ?", args)
            .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.entry().task) } }
    }

    /** rowid \u6e38\u6807\u53ea\u5411\u65e7\u8bb0\u5f55\u79fb\u52a8;\u540c\u65f6\u95f4\u6233\u548c\u7ffb\u9875\u671f\u95f4\u63d2\u5165\u7684\u65b0\u4efb\u52a1\u90fd\u4e0d\u4f1a\u8ba9\u8bb0\u5f55\u91cd\u590d\u6216\u6f0f\u6389\u3002 */
    fun page(limit: Int, before: String?, owner: String): RemoteTaskPage {
        claimLegacy(owner)
        val cursor = before?.toLongOrNull()?.takeIf { it > 0 }
        if (before != null && cursor == null)
            throw RemoteTaskError.General(RemoteTaskError.Code.INVALID_ARGUMENT, "Invalid pagination cursor")
        val rows = if (cursor == null) readableDatabase.rawQuery(
            "SELECT $columns FROM receipts WHERE goal IS NOT NULL AND owner=? ORDER BY rowid DESC LIMIT ?",
            arrayOf(owner, (limit + 1).toString()))
        else readableDatabase.rawQuery(
            "SELECT $columns FROM receipts WHERE goal IS NOT NULL AND owner=? AND rowid<? ORDER BY rowid DESC LIMIT ?",
            arrayOf(owner, cursor.toString(), (limit + 1).toString()))
        val entries = rows.use { buildList { while (it.moveToNext()) add(it.entry()) } }
        val page = entries.take(limit)
        return RemoteTaskPage(page.map { it.task }, if (entries.size > limit) page.last().rowId.toString() else null)
    }

    fun conversationAvailable(conversation: String, owner: String): Boolean {
        claimLegacy(owner)
        return readableDatabase.rawQuery("SELECT 1 FROM receipts WHERE conversation=? AND goal IS NOT NULL AND owner<>? LIMIT 1",
            arrayOf(conversation, owner)).use { !it.moveToFirst() }
    }

    fun insert(task: RemoteTask, newChat: Boolean, fileRequest: String? = null) {
        writableDatabase.insertOrThrow("receipts", null, ContentValues().apply {
            put("id", task.id); put("conversation", task.conversation); put("goal", task.goal)
            put("started", task.createdAtMs); put("new_chat", newChat); put("file_request", fileRequest)
            put("owner", task.owner)
        })
        prune(clock())
    }

    fun saveFiles(id: String, files: List<SharedFile>) {
        writableDatabase.update("receipts", ContentValues().apply { put("files", json.encodeToString(kotlinx.serialization.builtins.ListSerializer(SharedFile.serializer()), files)) },
            "id=? AND goal IS NOT NULL", arrayOf(id))
    }

    fun files(id: String): List<SharedFile> = readableDatabase.rawQuery(
        "SELECT files FROM receipts WHERE id=? AND goal IS NOT NULL", arrayOf(id)
    ).use { if (it.moveToFirst()) decodeFiles(it.getString(0)) else emptyList() }

    fun claimStart(id: String): Boolean = writableDatabase.update("receipts", ContentValues().apply { put("claimed", 1) },
        "id=? AND goal IS NOT NULL AND result IS NULL AND claimed=0", arrayOf(id)) == 1

    fun finish(id: String, state: TaskState.Terminal, steers: List<RemoteSteer>, onlyUnclaimed: Boolean = false, runId: String? = null): Boolean {
        val condition = "id=? AND goal IS NOT NULL AND result IS NULL" + if (onlyUnclaimed) " AND claimed=0" else ""
        return writableDatabase.update("receipts", ContentValues().apply {
            val end = if (state is TaskState.Succeeded) state.copy(sources = emptyList()) else state
            put("result", RemoteTaskRecord.encode(end, runId))
            if (runId != null) put("run_id", runId)
            if (steers.isNotEmpty()) put("steers", RemoteTaskRecord.encodeSteers(steers))
        }, condition, arrayOf(id)) == 1
    }

    fun forget(conversation: String) {
        writableDatabase.execSQL("""UPDATE receipts SET conversation=NULL, goal=NULL, result=NULL, steers=NULL,
            claimed=0, new_chat=0, run_id=NULL, files=NULL, file_request=NULL WHERE conversation=?""", arrayOf(conversation))
    }

    fun runId(taskId: String, owner: String? = null): String? {
        claimLegacy(owner)
        val where = if (owner == null) "id=? AND goal IS NOT NULL" else "id=? AND goal IS NOT NULL AND owner=?"
        val args = if (owner == null) arrayOf(taskId) else arrayOf(taskId, owner)
        return readableDatabase.rawQuery("SELECT run_id FROM receipts WHERE $where", args)
            .use { if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null }
    }

    fun taskIdForRun(runId: String, owner: String? = null): String? {
        claimLegacy(owner)
        val where = if (owner == null) "run_id=? AND goal IS NOT NULL" else "run_id=? AND goal IS NOT NULL AND owner=?"
        val args = if (owner == null) arrayOf(runId) else arrayOf(runId, owner)
        return readableDatabase.rawQuery("SELECT id FROM receipts WHERE $where", args)
            .use { if (it.moveToFirst()) it.getString(0) else null }
    }

    fun rememberRun(taskId: String, runId: String) {
        writableDatabase.update("receipts", ContentValues().apply { put("run_id", runId) },
            "id=? AND goal IS NOT NULL", arrayOf(taskId))
    }

    companion object {
        const val KEEP_MS = 30L * 24 * 60 * 60_000
        const val KEEP = 1_000
    }
}
