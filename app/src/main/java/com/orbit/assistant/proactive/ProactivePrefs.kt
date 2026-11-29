package com.orbit.assistant.proactive

import android.content.SharedPreferences
import com.orbit.assistant.core.proactive.TriageConsent

/**
 * \u4e3b\u52a8\u80fd\u529b\u7684\u51e0\u9879\u5c0f\u72b6\u6001:\u6253\u5f00\u529f\u80fd\u7684\u65f6\u95f4\u3001\u4e0a\u6b21\u9501\u5c4f\u7684\u65f6\u95f4\u3001\u53bb\u91cd\u8868(\u53ea\u6709\u901a\u77e5\u952e\u7684\u54c8\u5e0c\u548c\u65f6\u95f4,\u4e0d\u542b\u901a\u77e5\u5185\u5bb9,\u4e5f\u6ca1\u6709\u539f\u59cb\u7684\u952e)\u3001
 * \u7528\u6237\u540c\u610f\u8fc7\u7684\u670d\u52a1\u5546 id \u4e0e\u6a21\u578b\u540d;\u51e0\u4e2a\u5b50\u5f00\u5173\u548c\u5404\u4e2a App \u7684\u6765\u6e90\u6863\u4f4d;\u5f52\u7eb3\u91cc\u8fd8\u6ca1\u843d\u76d8\u7684\u5220\u9664([LearnPurges]:
 * \u5305\u540d\u3001\u300c\u654f\u611f\u7c7b\u300d\u8fd9\u4e2a\u8bb0\u53f7,\u548c\u5355\u5220\u7684\u90a3\u4e9b——\u8bdd\u9898\u3001\u53e5\u5b50\u7684\u968f\u673a\u7f16\u53f7,\u67d0\u5929\u67d0\u5468\u67d0\u6708\u7684\u65e5\u5b50,\u8054\u7cfb\u4eba\u7684\u8eab\u4efd id\u3002
 * \u8054\u7cfb\u4eba\u7684\u8eab\u4efd id \u662f\u4ece App \u548c\u4f1a\u8bdd\u540d\u7b97\u51fa\u6765\u7684\u54c8\u5e0c,\u548c\u53bb\u91cd\u8868\u91cc\u901a\u77e5\u952e\u7684\u54c8\u5e0c\u662f\u4e00\u7c7b\u4e1c\u897f:\u6ca1\u6709\u540d\u5b57\u672c\u8eab,\u4f46\u4e0d\u662f\u968f\u673a\u7684);
 * \u4eca\u5929\u7684\u63d0\u9192\u5bf9\u8bdd\u662f\u54ea\u4e00\u4e2a(\u5bf9\u8bdd id \u548c\u65e5\u5b50)\u3002\u6536\u4ef6\u7bb1\u3001\u5224\u5b9a\u7ed3\u679c\u90fd\u4e0d\u843d\u76d8;
 * \u901a\u77e5\u6587\u5b57\u53ea\u5728\u7528\u6237\u70b9\u5f00\u63d0\u9192\u65f6\u5199\u8fdb\u90a3\u4e2a\u5bf9\u8bdd(\u89c1 [NoticeTalks]),\u4e0d\u5728\u8fd9\u91cc\u3002
 */
class ProactivePrefs(private val prefs: SharedPreferences) : LearnPurges, AllowRevokes {
    var enabledAtMs: Long
        get() = prefs.getLong(ENABLED_AT, 0L)
        set(v) { prefs.edit().putLong(ENABLED_AT, v).apply() }

    var lastLockedAtMs: Long
        get() = prefs.getLong(LAST_LOCKED_AT, 0L)
        set(v) { prefs.edit().putLong(LAST_LOCKED_AT, v).apply() }

    var dedup: String?
        get() = prefs.getString(DEDUP, null)
        set(v) { prefs.edit().putString(DEDUP, v).apply() }

    fun clearDedup() { prefs.edit().remove(DEDUP).apply() }

    /**
     * \u7528\u6237\u540c\u610f\u628a\u901a\u77e5\u6587\u5b57\u53d1\u7ed9\u54ea\u4e00\u5bb6\u7684\u54ea\u4e2a\u6a21\u578b(\u5224\u5b9a\u3001\u5f52\u7eb3\u90fd\u7528\u5b83);\u6ca1\u540c\u610f\u8fc7\u3001\u6216\u5173\u6389\u603b\u5f00\u5173\u4e4b\u540e\u4e3a null\u3002
     * \u6ca1\u6709\u5b83,\u4ec0\u4e48\u90fd\u4e0d\u53d1\u3002
     */
    var consent: TriageConsent?
        get() {
            val provider = prefs.getString(CONSENT_PROVIDER, null) ?: return null
            val model = prefs.getString(CONSENT_MODEL, null) ?: return null
            return TriageConsent(provider, model)
        }
        set(v) {
            val e = prefs.edit()
            if (v == null) e.remove(CONSENT_PROVIDER).remove(CONSENT_MODEL)
            else e.putString(CONSENT_PROVIDER, v.providerId).putString(CONSENT_MODEL, v.model)
            e.commit()
        }

    /** \u300c\u654f\u611f\u7c7b\u63a8\u65ad\u300d(\u5065\u5eb7\u3001\u8d22\u52a1\u3001\u5b97\u6559\u3001\u653f\u6cbb\u3001\u6027\u53d6\u5411);\u9ed8\u8ba4\u5173\u3002 */
    var learnSensitive: Boolean
        get() = prefs.getBoolean(LEARN_SENSITIVE, false)
        set(v) { prefs.edit().putBoolean(LEARN_SENSITIVE, v).commit() }

    /**
     * \u300c\u5f53\u65e5\u6d88\u606f\u5f52\u7eb3\u300d:\u9ed8\u8ba4\u5173\u3002\u5f00\u7740\u65f6\u5f52\u7eb3\u7684 App \u7684\u901a\u77e5\u539f\u6587\u4f1a\u52a0\u5bc6\u5b58\u5728\u672c\u673a(\u6700\u591a\u4e24\u5929,\u89c1 [NoticeJournalFile]);
     * \u5173\u6389\u65f6\u5b58\u7740\u7684\u539f\u6587\u4e00\u5e76\u5220\u6389(\u5df2\u7ecf\u5f52\u7eb3\u51fa\u7684\u53e5\u5b50\u548c\u5404\u7ea7\u5f52\u7eb3\u7559\u7740)\u3002\u6709\u81ea\u5df1\u7684\u8bf4\u660e,\u4e0d\u8ddf\u7740\u603b\u5f00\u5173\u7684\u540c\u610f\u81ea\u52a8\u6253\u5f00\u3002
     */
    var learnDigest: Boolean
        get() = prefs.getBoolean(LEARN_DIGEST, false)
        set(v) { prefs.edit().putBoolean(LEARN_DIGEST, v).commit() }

    /** \u6fc0\u8fdb\u7a0b\u5ea6(\u89c1 [com.orbit.assistant.core.proactive.LearnLevel]);\u5b58\u7684\u662f\u5b83\u7684\u540d\u5b57,\u9ed8\u8ba4\u6700\u4fdd\u5b88\u7684\u4e00\u6863\u3002 */
    var learnLevel: String?
        get() = prefs.getString(LEARN_LEVEL, null)
        set(v) { prefs.edit().putString(LEARN_LEVEL, v).commit() }

    /** \u6765\u6e90\u6863\u4f4d\u8c03\u6210\u300c\u9ad8\u300d\u7684 App(\u53ea\u6709\u5305\u540d);\u300c\u4f4e\u300d\u7684\u5728 [learnOptOut] \u91cc,\u8bfb\u800c\u4e24\u8fb9\u90fd\u4e0d\u5728\u7684\u662f\u300c\u4e2d\u300d\u3002 */
    var learnHigh: Set<String>
        get() = prefs.getStringSet(LEARN_HIGH, null)?.toSet().orEmpty()
        set(v) { prefs.edit().putStringSet(LEARN_HIGH, HashSet(v)).commit() }

    /** \u6765\u6e90\u6863\u4f4d\u662f\u300c\u4f4e\u300d\u7684 App(\u53ea\u6709\u5305\u540d):\u8bfb\u5b83\u7684\u901a\u77e5\u3001\u5224\u5b9a\u548c\u63d0\u9192,\u4f46\u4e0d\u4ece\u5b83\u5f52\u7eb3\u3002\u9ed8\u8ba4\u7a7a\u3002 */
    var learnOptOut: Set<String>
        get() = prefs.getStringSet(LEARN_OPT_OUT, null)?.toSet().orEmpty()
        set(v) { prefs.edit().putStringSet(LEARN_OPT_OUT, HashSet(v)).commit() }

    /** \u4eca\u5929\u7684\u63d0\u9192\u5bf9\u8bdd(\u89c1 [NoticeTalks]):\u5bf9\u8bdd id,\u548c\u5b83\u662f\u54ea\u4e00\u5929\u5f00\u7684(\u672c\u5730\u65e5\u671f\u7684\u7eaa\u5143\u65e5)\u3002\u6ca1\u5f00\u8fc7\u4e3a null\u3002 */
    var hintTalk: Pair<String, Long>?
        get() {
            val id = prefs.getString(HINT_TALK_ID, null) ?: return null
            return id to prefs.getLong(HINT_TALK_DAY, Long.MIN_VALUE)
        }
        set(v) {
            val e = prefs.edit()
            if (v == null) e.remove(HINT_TALK_ID).remove(HINT_TALK_DAY) else e.putString(HINT_TALK_ID, v.first).putLong(HINT_TALK_DAY, v.second)
            e.apply()
        }

    /** \u8bdd\u9898\u6c60\u4e0a\u8fd8\u6ca1\u505a\u6210\u7684\u5220\u9664\u3001\u5408\u5e76(\u89c1 [LearnPurges]),\u6309\u8bb0\u4e0b\u7684\u5148\u540e\u3002 */
    override var topicPurges: Set<String>
        get() = ordered(LEARN_PURGE_TOPICS)
        set(v) { prefs.edit().putOrdered(LEARN_PURGE_TOPICS, v).commit() }

    /** \u8054\u7cfb\u4eba\u4e0a\u8fd8\u6ca1\u505a\u6210\u7684,\u6309\u8bb0\u4e0b\u7684\u5148\u540e\u3002 */
    override var contactPurges: Set<String>
        get() = ordered(LEARN_PURGE_CONTACTS)
        set(v) { prefs.edit().putOrdered(LEARN_PURGE_CONTACTS, v).commit() }

    /** \u4e24\u4efd\u4e00\u6b21\u843d\u76d8:\u4e2d\u95f4\u8fdb\u7a0b\u6ca1\u4e86\u4e5f\u4e0d\u4f1a\u53ea\u8bb0\u4e0a\u4e00\u534a\u3002 */
    override fun addToTopicsAndContacts(mark: String) {
        prefs.edit()
            .putOrdered(LEARN_PURGE_TOPICS, topicPurges - mark + mark)
            .putOrdered(LEARN_PURGE_CONTACTS, contactPurges - mark + mark)
            .commit()
    }

    /**
     * \u6309\u8bb0\u4e0b\u7684\u5148\u540e\u8bfb\u51fa\u6765\u3002\u504f\u597d\u91cc\u7684\u5b57\u7b26\u4e32\u96c6\u5408\u4e0d\u4fdd\u5148\u540e,\u6240\u4ee5\u5148\u540e\u53e6\u5b58\u6210\u4e00\u884c\u4e00\u4e2a\u7684\u5b57\u7b26\u4e32([key] \u52a0 [ORDER]),\u548c\u96c6\u5408\u4e00\u8d77\u5199\u3002
     * \u4e24\u6837\u5bf9\u4e0d\u4e0a\u65f6(\u53ea\u8ba4\u96c6\u5408\u7684\u65e7\u7248\u672c\u540e\u6765\u53c8\u6539\u8fc7)\u53ea\u8ba4\u96c6\u5408,\u5148\u540e\u5c31\u6ca1\u6709\u4e86\u3002
     */
    private fun ordered(key: String): Set<String> {
        val set = prefs.getStringSet(key, null)?.toSet().orEmpty()
        val order = prefs.getString(key + ORDER, null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()
        return if (order.size == set.size && order.toSet() == set) LinkedHashSet(order) else set
    }

    private fun SharedPreferences.Editor.putOrdered(key: String, v: Set<String>): SharedPreferences.Editor =
        putStringSet(key, HashSet(v)).putString(key + ORDER, v.joinToString("\n"))

    /** \u53e5\u5b50\u548c\u5404\u7ea7\u5f52\u7eb3\u4e0a\u8fd8\u6ca1\u843d\u76d8\u7684\u5220\u9664(\u5305\u540d,\u548c\u5355\u5220\u7684\u8bb0\u53f7:\u53e5\u5b50\u7684\u7f16\u53f7\u3001\u67d0\u5929\u67d0\u5468\u67d0\u6708\u7684\u65e5\u5b50)\u3002 */
    override var digestPurges: Set<String>
        get() = prefs.getStringSet(LEARN_PURGE_DIGEST, null)?.toSet().orEmpty()
        set(v) { prefs.edit().putStringSet(LEARN_PURGE_DIGEST, HashSet(v)).commit() }

    /** \u901a\u77e5\u539f\u6587\u4e0a\u8fd8\u6ca1\u843d\u76d8\u7684\u6309 App \u5220\u9664(\u5305\u540d)\u3002 */
    override var journalPurges: Set<String>
        get() = prefs.getStringSet(LEARN_PURGE_JOURNAL, null)?.toSet().orEmpty()
        set(v) { prefs.edit().putStringSet(LEARN_PURGE_JOURNAL, HashSet(v)).commit() }

    /** \u7528\u6237\u9009\u4e86\u300c\u4e0d\u8bfb\u300d\u3001\u540d\u5355\u6587\u4ef6\u6ca1\u5199\u6210\u7684 App(\u53ea\u6709\u5305\u540d);\u542f\u52a8\u65f6\u8865\u505a([AllowEdits.replay])\u3002 */
    override var allowRevoked: Set<String>
        get() = prefs.getStringSet(ALLOW_REVOKED, null)?.toSet().orEmpty()
        set(v) { prefs.edit().putStringSet(ALLOW_REVOKED, HashSet(v)).commit() }

    companion object {
        const val FILE = "proactive"
        private const val ENABLED_AT = "enabled_at_ms"
        private const val LAST_LOCKED_AT = "last_locked_at_ms"
        private const val DEDUP = "dedup_v2"
        // \u952e\u540d\u91cc\u53ea\u5199\u7740\u5224\u5b9a,\u5b58\u7684\u662f\u5224\u5b9a\u548c\u5f52\u7eb3\u5171\u7528\u7684\u90a3\u4e00\u4efd\u540c\u610f
        private const val CONSENT_PROVIDER = "triage_consent_provider"
        private const val CONSENT_MODEL = "triage_consent_model"
        private const val LEARN_OPT_OUT = "learn_opt_out"
        private const val LEARN_SENSITIVE = "learn_sensitive"
        private const val LEARN_DIGEST = "learn_digest"
        private const val LEARN_LEVEL = "learn_level"
        private const val LEARN_HIGH = "learn_high"
        private const val LEARN_PURGE_TOPICS = "learn_purge_topics"
        /** \u8bb0\u7740\u7684\u90a3\u4e9b\u7684\u5148\u540e(\u89c1 [ordered]):\u952e\u540d\u662f\u96c6\u5408\u7684\u952e\u52a0\u4e0a\u5b83\u3002 */
        private const val ORDER = "_order"
        private const val HINT_TALK_ID = "hint_talk_id"
        private const val HINT_TALK_DAY = "hint_talk_day"
        private const val LEARN_PURGE_CONTACTS = "learn_purge_contacts"
        private const val LEARN_PURGE_DIGEST = "learn_purge_digest"
        private const val LEARN_PURGE_JOURNAL = "learn_purge_journal"
        private const val ALLOW_REVOKED = "allow_revoked"
    }
}
