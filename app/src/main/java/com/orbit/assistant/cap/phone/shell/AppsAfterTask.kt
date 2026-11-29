package com.orbit.assistant.cap.phone.shell

/**
 * \u4efb\u52a1\u7ed3\u675f\u65f6 Orbit \u5c4f\u4e0a\u7684 App \u600e\u4e48\u529e(\u5916\u58f3\u4e00\u4fa7\u7684\u89c4\u5219,\u4e0d\u78b0\u7cfb\u7edf\u63a5\u53e3,\u5355\u5143\u6d4b\u8bd5\u76f4\u63a5\u6d4b)\u3002
 *
 * \u9ed8\u8ba4\u7559\u4e0b:\u632a\u5230\u4e3b\u5c4f\u3001\u6392\u5728\u6700\u540e\u9762,\u7528\u6237\u5728\u6700\u8fd1\u4efb\u52a1\u91cc\u770b\u5f97\u5230\u5b83\u505c\u5728 Orbit \u505a\u5b8c\u7684\u90a3\u4e00\u9875,\u4e0b\u6b21 Orbit \u6253\u5f00\u5b83\u4e5f\u63a5\u7740\u8fd9\u4e00\u9875\u3002
 * \u6b64\u523b\u6b63\u5728\u51fa\u58f0(\u64ad\u653e\u97f3\u89c6\u9891)\u7684\u9ed8\u8ba4\u5173\u6389,\u514d\u5f97\u4efb\u52a1\u7ed3\u675f\u3001\u9759\u97f3\u8fd8\u539f\u65f6\u7a81\u7136\u54cd\u8d77\u6765\u3002\u6a21\u578b\u6309\u7528\u6237\u7684\u8bdd\u6807\u8fc7\u7684([keep] / [close])
 * \u4f18\u5148\u4e8e\u9ed8\u8ba4\u3002Orbit \u81ea\u5df1\u7684\u9875\u9762\u3001\u4e0d\u662f\u666e\u901a App \u9875\u9762\u7684(\u684c\u9762\u3001\u6700\u8fd1\u4efb\u52a1\u4e00\u7c7b)\u4e00\u5f8b\u968f\u5c4f\u5173\u6389\u3002
 */
object AppsAfterTask {
    /** \u4e00\u4e2a\u4efb\u52a1\u7684\u53bb\u7559\u4e3a\u4ec0\u4e48\u8fd9\u6837\u5b9a;[wire] \u5199\u8fdb\u7ed3\u679c\u548c\u8fd0\u884c\u8bb0\u5f55\u3002 */
    enum class Why(val wire: String) {
        /** \u6a21\u578b\u6807\u8fc7\u3002 */
        Marked("marked"),
        /** \u6b64\u523b\u6b63\u5728\u51fa\u58f0\u3002 */
        Playing("playing"),
        /** \u8bfb\u4e0d\u5230\u5728\u4e0d\u5728\u51fa\u58f0,\u800c\u5b83\u6b63\u88ab Orbit \u9759\u7740:\u8fd8\u539f\u9759\u97f3\u65f6\u53ef\u80fd\u7a81\u7136\u54cd,\u6309\u51fa\u58f0\u7b97\u3002 */
        PlaybackUnknown("playback_unknown"),
        /** \u9ed8\u8ba4:\u7559\u4e0b\u3002 */
        Default("default"),
        /** Orbit \u81ea\u5df1\u7684\u9875\u9762\u3002 */
        Own("orbit"),
        /** \u4e0d\u662f\u666e\u901a App \u7684\u9875\u9762\u3002 */
        NotApp("not_app"),
        /** \u8fd9\u53f0\u7cfb\u7edf\u632a\u4e0d\u4e86\u4efb\u52a1,\u7167\u65e7\u968f\u5c4f\u5173\u6389\u3002 */
        MoveUnsupported("move_not_supported"),
        /** \u632a\u5230\u4e3b\u5c4f\u540e\u7b49\u5230\u8d85\u65f6\u8fd8\u770b\u5f97\u89c1:\u4e0d\u80fd\u7559\u5728\u7528\u6237\u773c\u524d,\u632a\u56de Orbit \u7684\u5c4f\u968f\u5c4f\u5173\u6389\u3002 */
        StillInFront("still_in_front"),
    }

    /**
     * \u5c4f\u4e0a\u7684\u4e00\u4e2a\u4efb\u52a1:[keys] \u662f\u5b83\u7684\u9875\u9762\u6240\u5c5e\u7684\u5305\u6362\u6210\u7684\u952e(\u89c1 [keyOf]),[playing] \u8bfb\u4e0d\u5230\u65f6\u4e3a null,
     * [muted] \u662f\u5b83\u6b64\u523b\u6b63\u88ab Orbit \u9759\u7740(\u6536\u5c3e\u65f6\u4f1a\u8fd8\u539f)\u3002
     */
    data class Task(val id: Int, val keys: List<String>, val standard: Boolean, val own: Boolean, val playing: Boolean?, val muted: Boolean = false)

    data class Fate(val task: Task, val keep: Boolean, val why: Why) {
        val key: String get() = task.keys.firstOrNull().orEmpty()
    }

    /** \u952e:\u672c\u6765\u90a3\u4efd(Orbit \u6240\u5728\u7684\u7528\u6237)\u5c31\u662f\u5305\u540d,\u53e6\u4e00\u4efd\u662f \u5305\u540d@\u7528\u6237,\u548c\u9759\u97f3\u8bb0\u5f55\u540c\u4e00\u79cd\u5199\u6cd5([AppAudioKey])\u3002 */
    fun keyOf(packageName: String, userId: Int, myUser: Int): String =
        AppAudioKey.of(packageName, userId.takeIf { it != myUser && it >= 0 })

    /** \u6a21\u578b\u6807\u7684\u952e\u6362\u6210\u540c\u4e00\u79cd\u5199\u6cd5:\u5199\u6210 Orbit \u6240\u5728\u7528\u6237\u7684\u53e6\u4e00\u4efd\u7b49\u4e8e\u672c\u6765\u90a3\u4efd;\u4e0d\u5408\u683c\u5f0f\u7684\u4e22\u6389\u3002 */
    fun normalize(keys: Array<String>?, myUser: Int): Set<String> = keys.orEmpty().mapNotNull { k ->
        AppAudioKey.parse(k)?.let { (pkg, user) -> AppAudioKey.of(pkg, user?.takeIf { it != myUser }) }
    }.toSet()

    fun decide(tasks: List<Task>, keep: Set<String>, close: Set<String>): List<Fate> = tasks.map { t ->
        when {
            t.own -> Fate(t, false, Why.Own)
            !t.standard -> Fate(t, false, Why.NotApp)
            t.keys.any { it in close } -> Fate(t, false, Why.Marked)
            t.keys.any { it in keep } -> Fate(t, true, Why.Marked)
            t.playing == true -> Fate(t, false, Why.Playing)
            // \u8bfb\u4e0d\u5230\u5728\u4e0d\u5728\u51fa\u58f0:\u6ca1\u88ab\u9759\u7740\u7684\u7559\u4e0b(\u5b83\u8981\u51fa\u58f0\u65e9\u5c31\u6709\u58f0\u4e86,\u6536\u5c3e\u4e0d\u6539\u53d8\u4ec0\u4e48);\u9759\u7740\u7684\u6309\u51fa\u58f0\u7b97,\u514d\u5f97\u8fd8\u539f\u65f6\u7a81\u7136\u54cd
            t.playing == null && t.muted -> Fate(t, false, Why.PlaybackUnknown)
            else -> Fate(t, true, Why.Default)
        }
    }

    /**
     * \u632a\u8fc7\u53bb\u4e4b\u540e\u518d\u770b\u4e00\u773c:\u6ca1\u6807\u8fc7 keep\u3001\u8fd9\u4f1a\u513f\u5f00\u59cb\u51fa\u58f0\u7684,\u6539\u6210\u5173\u6389(\u9759\u97f3\u4e00\u8fd8\u539f\u5c31\u4f1a\u54cd)\u3002\u6807\u8fc7 keep \u7684\u7167\u7559\u3002
     */
    fun recheck(fate: Fate, playingNow: Boolean?): Fate =
        if (fate.keep && fate.why != Why.Marked && playingNow == true) fate.copy(keep = false, why = Why.Playing) else fate

    /**
     * `dumpsys audio` \u91cc\u6b63\u5728\u64ad\u653e\u7684\u90a3\u4e9b uid:\u6bcf\u4e2a\u64ad\u653e\u5668\u4e00\u884c `AudioPlaybackConfiguration piid:.. u/pid:<uid>/<pid> state:started ..`\u3002
     * \u8ba4\u4e0d\u51fa\u662f\u97f3\u9891\u670d\u52a1\u7684\u8f93\u51fa(\u6ca1\u6709\u64ad\u653e\u8bb0\u5f55\u90a3\u4e00\u6bb5)\u65f6\u4e3a null,\u8c03\u7528\u65b9\u6309\u300c\u8bfb\u4e0d\u5230\u300d\u5904\u7406\u3002
     */
    fun playingUids(dumpsys: String): Set<Int>? {
        if (!dumpsys.contains(PLAYBACK_SECTION)) return null
        return dumpsys.lineSequence().filter { "AudioPlaybackConfiguration" in it }
            .mapNotNull { PLAYER.find(it) }
            .filter { it.groupValues[2] == "started" }
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .filter { it >= 0 }
            .toSet()
    }

    /** \u7ed3\u679c\u91cc\u5173\u6389\u7684\u90a3\u4e00\u9879:\u952e:\u539f\u56e0\u3002 */
    fun closedEntry(f: Fate): String = "${f.key}:${f.why.wire}"

    /**
     * \u8bca\u65ad\u4fe1\u606f\u91cc\u7684\u4e00\u884c:\u53ea\u6570\u4e2a\u6570,\u4e0d\u5217\u5305\u540d(\u8bca\u65ad\u4fe1\u606f\u4e0d\u5199\u88c5\u4e86\u4ec0\u4e48\u3001\u5f00\u8fc7\u4ec0\u4e48)\u3002
     * \u5982\u300ckept 1, closed 1 (playing 1)\u300d\u300cclosed 2 (move not supported)\u300d\u300cnone\u300d\u3002
     */
    fun diagnosticsLine(kept: Int, closed: List<String>, note: String?): String {
        if (kept == 0 && closed.isEmpty()) return note?.let { "none ($it)" } ?: "none"
        val reasons = closed.map { it.substringAfterLast(':') }.groupingBy { it }.eachCount()
            .entries.sortedBy { it.key }.joinToString(", ") { "${it.key.replace('_', ' ')} ${it.value}" }
        val parts = listOfNotNull(
            "kept $kept".takeIf { kept > 0 },
            if (closed.isEmpty()) null else "closed ${closed.size}" + (if (reasons.isEmpty()) "" else " ($reasons)"),
        )
        return parts.joinToString(", ") + (note?.let { "; $it" } ?: "")
    }

    // finishDisplay \u7684 Bundle
    const val KEY_KEPT = "kept"
    const val KEY_CLOSED = "closed"
    const val KEY_NOTE = "note"

    /** \u632a\u4e0d\u4e86\u65f6\u5199\u8fdb note \u7684\u8bdd\u3002 */
    const val NOTE_MOVE_UNSUPPORTED = "move not supported"
    const val NOTE_PLAYBACK_UNKNOWN = "playback unknown"
    /** \u6709\u4efb\u52a1\u632a\u8fc7\u53bb\u4ee5\u540e\u4e00\u76f4\u770b\u5f97\u89c1,\u6ca1\u7559\u4e0b\u3002 */
    const val NOTE_STILL_IN_FRONT = "still visible on main, closed"
    /** \u524d\u9762\u5e26\u4e2a\u6570:\u632a\u8fc7\u53bb\u4e86\u5374\u6ca1\u80fd\u53d6\u6d88\u9690\u85cf,\u6700\u8fd1\u4efb\u52a1\u91cc\u770b\u4e0d\u89c1,\u4e0b\u6b21\u6253\u5f00\u540c\u4e00\u4efd\u65f6\u632a\u56de\u6765\u8865\u4e0a\u3002 */
    const val NOTE_LEFT_HIDDEN = "left hidden on main"
    /** \u8bfb\u4e0d\u4e86\u4e3b\u5c4f\u7684\u4efb\u52a1\u5217\u8868,\u6ca1\u6838\u5bf9\u4e0a\u7559\u4e0b\u7684\u662f\u4e0d\u662f\u5df2\u9000\u5230\u540e\u9762\u3002 */
    const val NOTE_SETTLE_UNKNOWN = "behind check unavailable"

    // AudioPlaybackConfiguration.PLAYER_STATE_STARTED
    const val PLAYER_STATE_STARTED = 2
    private const val PLAYBACK_SECTION = "PlaybackActivityMonitor"
    private val PLAYER = Regex("""u/pid:(-?\d+)/-?\d+\s+state:(\w+)""")
}
