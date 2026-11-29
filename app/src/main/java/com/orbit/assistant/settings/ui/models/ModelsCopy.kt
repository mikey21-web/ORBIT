package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.R
import com.orbit.assistant.core.model.oauth.AccountSignInException
import com.orbit.assistant.core.model.oauth.AccountSignInFailure
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.orbit.assistant.core.model.chatgpt.SignInFailure
import com.orbit.assistant.core.model.GroupStrategy
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.settings.ModelOption
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.RoleChoice
import com.orbit.assistant.settings.RoleChoices
import com.orbit.assistant.settings.VoiceChoice
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.voice.SpeechChoice
import com.orbit.assistant.voice.SpeechOptions
import com.orbit.assistant.voice.model.VoiceModelRef
import com.orbit.assistant.chat.ui.Exchange

/** \u6a21\u578b\u9875(\u7528\u9014\u3001\u9009\u62e9\u9875\u3001\u670d\u52a1\u5546\u8be6\u60c5\u3001\u5168\u90e8\u6a21\u578b)\u7684\u6587\u5b57(\u7eaf\u51fd\u6570,\u4fbf\u4e8e\u6d4b\u8bd5)\u3002\u4e09\u4e2a\u7528\u9014\u7684\u8bf4\u6cd5\u5168 App \u53ea\u5728\u8fd9\u91cc\u3002 */
object ModelsCopy {
    val TITLE: String get() = tr(R.string.settings_model)
    val LEAD: String get() = tr(R.string.models_lead)
    val ROLES: String get() = tr(R.string.models_roles)
    val PROVIDERS: String get() = tr(R.string.models_providers)
    val ADD_PROVIDER: String get() = tr(R.string.models_add_provider)
    val KEY_NOTE: String get() = tr(R.string.models_key_note)
    val UNSET: String get() = tr(R.string.settings_not_set)
    val MAIN_ADD_FIRST: String get() = tr(R.string.models_main_add_first)
    val MAIN_PICK: String get() = tr(R.string.models_main_pick)
    val SAME_AS_MAIN: String get() = tr(R.string.models_same_as_main)
    val MAIN_NOT_PICKED: String get() = tr(R.string.models_main_not_picked)
    val OFF: String get() = tr(R.string.models_off)
    val OFF_NOTE: String get() = tr(R.string.models_off_note)
    val VISION_SAME_NOTE: String get() = tr(R.string.models_vision_same_note)
    val LIGHT_SAME_NOTE: String get() = tr(R.string.models_light_same_note)
    val PICK_FROM: String get() = tr(R.string.models_pick_from)
    val FILTER_HINT: String get() = tr(R.string.models_filter_hint)
    val NO_MATCH: String get() = tr(R.string.models_no_match)
    val MODEL_NAME: String get() = tr(R.string.models_model_name)
    val USE: String get() = tr(R.string.models_use)
    val ROLE_EMPTY: String get() = tr(R.string.models_role_empty)
    val PICKER_NOTE: String get() = tr(R.string.models_picker_note)
    val LISTING: String get() = tr(R.string.models_listing)
    val CONNECTION: String get() = tr(R.string.models_connection)
    val STATUS: String get() = tr(R.string.models_status)
    val CONNECTED: String get() = tr(R.string.phone_connected)
    val LIST_FAILED: String get() = tr(R.string.models_list_failed)
    val KIND: String get() = tr(R.string.model_kind)
    val BASE_URL: String get() = tr(R.string.models_url)
    const val API_KEY = "API Key"
    val KEY_SAVED: String get() = tr(R.string.models_key_saved)
    val KEY_NONE: String get() = tr(R.string.models_key_none)
    val CHANGE: String get() = tr(R.string.models_change)
    val CHANGE_KEY: String get() = tr(R.string.models_change_key)
    val NEW_KEY_HINT: String get() = tr(R.string.models_new_key_hint)
    val SAVE: String get() = tr(R.string.save)
    val MODELS: String get() = tr(R.string.models_models)
    val MODELS_NOTE: String get() = tr(R.string.models_models_note)
    val NO_LIST_NOTE: String get() = tr(R.string.models_no_list_note)
    val UNTESTED_NOTE: String get() = tr(R.string.models_untested_note)
    val UNVERIFIED: String get() = tr(R.string.models_unverified)
    val RETEST: String get() = tr(R.string.models_retest)
    val SEES_IMAGES: String get() = tr(R.string.models_sees_images)

    // ---------- \u6a21\u578b\u7ec4 ----------

    val GROUPS: String get() = tr(R.string.models_groups)
    val NEW_GROUP: String get() = tr(R.string.models_group_new)
    val GROUP_NAME: String get() = tr(R.string.models_group_name)
    val GROUP_NAME_HINT: String get() = tr(R.string.models_group_name_hint)
    val GROUP_STRATEGY: String get() = tr(R.string.models_group_strategy)
    val GROUP_STICKY: String get() = tr(R.string.models_group_sticky)
    val GROUP_STICKY_NOTE: String get() = tr(R.string.models_group_sticky_note)
    val GROUP_MEMBERS: String get() = tr(R.string.models_group_members)
    val GROUP_NO_MEMBERS: String get() = tr(R.string.models_group_no_members)
    val GROUP_UP: String get() = tr(R.string.models_group_up)
    val GROUP_DOWN: String get() = tr(R.string.models_group_down)
    val GROUP_REMOVE: String get() = tr(R.string.models_group_remove)
    val GROUP_CONTEXT: String get() = tr(R.string.models_group_member_context)
    val GROUP_ADD_MEMBER: String get() = tr(R.string.models_group_add_member)
    val GROUP_MAIN_NEEDS_TOOLS: String get() = tr(R.string.models_group_main_needs_tools)
    val GROUP_VISION_NEEDS_EYES: String get() = tr(R.string.models_group_vision_needs_eyes)
    val GROUP_PRIVACY: String get() = tr(R.string.models_group_privacy)
    val GROUP_SAVE_FAILED: String get() = tr(R.string.models_group_save_failed)
    val GROUP_DELETE: String get() = tr(R.string.models_group_delete)
    val GROUP_DELETE_BODY: String get() = tr(R.string.models_group_delete_body)
    val CANCEL: String get() = tr(R.string.cancel)
    val ADD: String get() = tr(R.string.models_group_add)
    val groupLead: String get() = tr(R.string.models_group_lead)
    val groupEmpty: String get() = tr(R.string.models_group_empty)
    val groupFooter: String get() = tr(R.string.models_group_footer)

    fun groupCount(n: Int): String = tr(R.string.models_group_member_count, n)
    fun groupDeleteTitle(name: String): String = tr(R.string.models_group_delete_title, name)
    fun editGroup(name: String): String = tr(R.string.models_group_edit, name)
    fun groupPriority(n: Int): String = tr(R.string.models_group_priority, n)

    fun groupRoles(roles: RoleChoices, groupId: String): String {
        val used = ModelRole.entries.filter { roles.resolveGroup(it) == groupId }.map { roleLabel(it) }
        return if (used.isEmpty()) "" else tr(R.string.models_group_used_by, used.joinToString(tr(R.string.list_sep)))
    }

    fun strategyTitle(s: GroupStrategy): String = tr(when (s) {
        GroupStrategy.Failover -> R.string.models_group_strategy_failover
        GroupStrategy.Weighted -> R.string.models_group_strategy_weighted
        GroupStrategy.LeastLatency -> R.string.models_group_strategy_latency
        GroupStrategy.CostFirst -> R.string.models_group_strategy_cost
    })

    fun strategyNote(s: GroupStrategy): String = tr(when (s) {
        GroupStrategy.Failover -> R.string.models_group_strategy_failover_note
        GroupStrategy.Weighted -> R.string.models_group_strategy_weighted_note
        GroupStrategy.LeastLatency -> R.string.models_group_strategy_latency_note
        GroupStrategy.CostFirst -> R.string.models_group_strategy_cost_note
    })

    /** \u300c\u80fd\u770b\u56fe\u300d\u5f00\u5173\u4e0b\u7684\u8bf4\u660e:\u7528\u6237\u8bf4\u8fc7\u7684\u3001\u7528\u4f5c\u770b\u56fe\u7684\u3001\u5217\u8868\u5199\u660e\u7684\u3001\u6ca1\u5199\u672a\u786e\u8ba4\u7684\u3002 */
    fun seesNote(o: ModelOption, usedForVision: Boolean): String = tr(when {
        o.visionByUser != null -> R.string.models_sees_note_user
        usedForVision -> R.string.models_sees_note_vision
        o.visionKnown -> R.string.models_sees_note_listed
        else -> R.string.models_sees_note_unconfirmed
    })

    fun unverifiedNote(models: List<String>) = tr(R.string.models_unverified_note, models.joinToString(tr(R.string.list_sep)))
    val NOT_LISTED: String get() = tr(R.string.models_not_listed)
    val REFRESH: String get() = tr(R.string.refresh)
    val IN_USE: String get() = tr(R.string.models_in_use)
    val DELETE: String get() = tr(R.string.models_delete)
    val DELETE_CONFIRM: String get() = tr(R.string.confirm_delete)
    val CHATGPT_TITLE: String get() = tr(R.string.chatgpt_use_plan_title)
    val CHATGPT_BODY: String get() = tr(R.string.chatgpt_use_plan_body)
    val CHATGPT_CONTINUE: String get() = tr(R.string.chatgpt_continue)
    val CHATGPT_WAITING: String get() = tr(R.string.chatgpt_waiting)
    val CHATGPT_WELCOME_TITLE: String get() = tr(R.string.chatgpt_welcome_title)
    val CHATGPT_WELCOME_BODY: String get() = tr(R.string.chatgpt_welcome_body)
    val CHATGPT_GOT_IT: String get() = tr(R.string.chatgpt_got_it)
    val CHATGPT_ACCOUNT: String get() = tr(R.string.chatgpt_account)
    val CHATGPT_SIGNED_IN: String get() = tr(R.string.chatgpt_signed_in)
    val CHATGPT_SIGNED_OUT: String get() = tr(R.string.chatgpt_signed_out)
    val CHATGPT_SIGN_OUT: String get() = tr(R.string.chatgpt_sign_out)
    val CHATGPT_MANAGE_USAGE: String get() = tr(R.string.chatgpt_manage_usage)
    val CHATGPT_PLAN_NOTE: String get() = tr(R.string.chatgpt_plan_note)
    val CHATGPT_SIGNED_OUT_NOTE: String get() = tr(R.string.chatgpt_signed_out_note)
    val CHATGPT_REVOKE_UNCONFIRMED: String get() = tr(R.string.chatgpt_revoke_unconfirmed)

    /**
     * \u7528 ChatGPT \u767b\u5f55\u6ca1\u6210\u7684\u539f\u56e0(\u754c\u9762\u548c\u56de\u8c03\u7f51\u9875\u5171\u7528)\u3002\u8bf4\u5f97\u51fa\u5177\u4f53\u539f\u56e0\u7684\u7167\u8bf4;\u53ea\u6709\u670d\u52a1\u7aef\u8bf4\u4e86\u5957\u9910\u3001\u6743\u9650,
     * \u6216\u6388\u4e88\u7684\u6743\u9650\u91cc\u6ca1\u6709\u5957\u9910\u90a3\u4e00\u9879\u65f6\u624d\u63d0 Plus\u3001Pro;\u522b\u7684\u88ab\u62d2\u5e26\u4e0a\u9519\u8bef\u4ee3\u7801 [code](\u4e0d\u662f\u673a\u5bc6)\u3002
     */
    fun chatGptFailure(reason: SignInFailure, code: String? = null): String = when (reason) {
        SignInFailure.Denied -> tr(R.string.chatgpt_fail_denied)
        SignInFailure.StateMismatch, SignInFailure.ClientMismatch -> tr(R.string.chatgpt_fail_mismatch)
        SignInFailure.NoClientId -> tr(R.string.chatgpt_fail_no_client)
        SignInFailure.TimedOut -> tr(R.string.chatgpt_fail_timed_out)
        SignInFailure.Exchange -> tr(R.string.chatgpt_fail_exchange, code?.takeIf { it.isNotBlank() } ?: "unknown")
        SignInFailure.CodeExpired -> tr(R.string.chatgpt_fail_code_expired)
        SignInFailure.Region -> tr(R.string.chatgpt_fail_region)
        SignInFailure.Blocked -> tr(R.string.chatgpt_fail_blocked)
        SignInFailure.IdToken -> tr(R.string.chatgpt_fail_id_token)
        SignInFailure.NoPlanScope -> tr(R.string.chatgpt_fail_no_plan)
        SignInFailure.Network -> tr(R.string.chatgpt_fail_network)
    }

    // ---------- \u7528\u8d26\u53f7\u767b\u5f55(xAI\u3001OpenRouter;ChatGPT \u7684\u5728\u4e0a\u9762) ----------

    val SIGN_IN_GROUP: String get() = tr(R.string.signin_group)
    val KEY_GROUP: String get() = tr(R.string.signin_key_group)
    val SIGN_IN_RUNNING: String get() = tr(R.string.signin_running)
    val SIGN_IN_USE_KEY: String get() = tr(R.string.signin_use_key)
    val SIGN_IN_BUSY: String get() = tr(R.string.signin_busy)

    /**
     * \u754c\u9762\u4e0a\u670d\u52a1\u5546\u7684\u540d\u5b57,\u5404\u5904\u90fd\u7528\u8fd9\u4e00\u4e2a:\u6388\u6743\u6765\u7684 OpenRouter \u52a0\u4e00\u53e5\u6765\u5386,\u548c\u7528\u6237\u81ea\u5df1\u586b Key \u7684\u90a3\u4e00\u5bb6\u5206\u5f97\u5f00;
     * \u8d77\u4e86\u5907\u6ce8(\u89c1 [Provider.nickname])\u5199\u6210\u300c\u540d\u5b57(\u5907\u6ce8)\u300d;\u6ca1\u8d77\u5907\u6ce8\u7684 Cloudflare \u7528\u8d26\u53f7\u7f16\u53f7\u7684\u5934\u5c3e\u533a\u5206\u3002
     * \u62ec\u53f7\u600e\u4e48\u5199\u7531\u5404\u8bed\u8a00\u7684 provider_name_with_note \u51b3\u5b9a\u3002
     */
    fun providerName(p: Provider): String {
        val base = if (p.signIn == ProviderStore.OPENROUTER_SIGN_IN) tr(R.string.signin_openrouter_name, p.name) else p.name
        p.nickname?.let { return tr(R.string.provider_name_with_note, base, it) }
        if (p.name == "Cloudflare Workers AI" && p.baseUrl.contains("/accounts/")) {
            val acc = p.baseUrl.substringAfter("/accounts/").substringBefore("/").trim()
            if (acc.isNotEmpty() && !acc.contains("{")) {
                val shortId = if (acc.length >= 8) "${acc.take(4)}…${acc.takeLast(4)}" else acc
                return tr(R.string.provider_name_with_note, base, shortId)
            }
        }
        return base
    }
    val XAI_CODE_TITLE: String get() = tr(R.string.signin_xai_code_title)
    val XAI_CODE_BODY: String get() = tr(R.string.signin_xai_code_body)
    val XAI_CODE_COPY_REOPEN: String get() = tr(R.string.signin_xai_code_copy_reopen)
    val XAI_CODE_WAITING: String get() = tr(R.string.signin_xai_code_waiting)
    val XAI_403_NOTE: String get() = tr(R.string.signin_xai_403_note)
    val SET_MAIN: String get() = tr(R.string.signin_set_main)
    val SET_MAIN_NOTE: String get() = tr(R.string.signin_set_main_note)
    val SIGN_OUT_NOTE: String get() = tr(R.string.signin_sign_out_note)
    /** xAI \u7684\u8d26\u53f7\u9875\u3002 */
    const val ACCOUNT_MANAGE_URL = "https://accounts.x.ai"

    fun codeValid(minutes: Int) = tr(R.string.signin_xai_code_valid, minutes)

    /** \u300c\u7528\u8d26\u53f7\u767b\u5f55\u300d\u4e00\u7ec4\u91cc\u6bcf\u5bb6\u4e0b\u9762\u90a3\u4e00\u884c\u5c0f\u5b57\u3002 */
    fun signInRowLine(kind: SignInKind) = when (kind) {
        SignInKind.ChatGpt -> tr(R.string.signin_row_chatgpt)
        SignInKind.Xai -> tr(R.string.signin_row_xai)
        SignInKind.OpenRouter -> tr(R.string.signin_row_openrouter)
    }

    fun signInTitle(kind: SignInKind) = when (kind) {
        SignInKind.ChatGpt -> CHATGPT_TITLE
        SignInKind.Xai -> tr(R.string.signin_xai_title)
        SignInKind.OpenRouter -> tr(R.string.signin_openrouter_title)
    }

    fun signInBody(kind: SignInKind) = when (kind) {
        SignInKind.ChatGpt -> CHATGPT_BODY
        SignInKind.Xai -> tr(R.string.signin_xai_body)
        SignInKind.OpenRouter -> tr(R.string.signin_openrouter_body)
    }

    /** \u767b\u5f55\u524d\u8981\u5148\u8bf4\u6e05\u7684\u98ce\u9669(\u9ec4\u5e95);\u6ca1\u6709\u4e3a null\u3002 */
    fun signInRisk(kind: SignInKind): String? = if (kind == SignInKind.Xai) tr(R.string.signin_xai_risk) else null

    /** \u767b\u5f55\u524d\u7684\u8865\u5145\u8bf4\u660e(\u7070\u5e95);\u6ca1\u6709\u4e3a null\u3002 */
    fun signInInfo(kind: SignInKind): String? = when (kind) {
        SignInKind.ChatGpt -> null
        SignInKind.Xai -> tr(R.string.signin_stored_note)
        SignInKind.OpenRouter -> tr(R.string.signin_openrouter_note)
    }

    fun signInStart(kind: SignInKind) = when (kind) {
        SignInKind.ChatGpt -> CHATGPT_CONTINUE
        SignInKind.Xai -> tr(R.string.signin_continue)
        SignInKind.OpenRouter -> tr(R.string.signin_openrouter_authorize)
    }

    fun signInWaiting(kind: SignInKind) = when (kind) {
        SignInKind.ChatGpt -> CHATGPT_WAITING
        SignInKind.Xai -> tr(R.string.signin_xai_starting)
        SignInKind.OpenRouter -> tr(R.string.signin_openrouter_waiting)
    }

    fun accountManage(kind: SignInKind) = when (kind) {
        SignInKind.OpenRouter -> tr(R.string.signin_openrouter_manage)
        else -> tr(R.string.account_manage_xai)
    }

    /** \u8d26\u53f7\u767b\u5f55\u8be6\u60c5\u4e0b\u9762\u7684\u8bf4\u660e:\u5728\u7528\u4ec0\u4e48\u3001\u9000\u51fa\u540e\u600e\u6837\u3002 */
    fun accountNote(kind: SignInKind, signedIn: Boolean) = when (kind) {
        SignInKind.OpenRouter -> tr(if (signedIn) R.string.signin_openrouter_signed_in_note else R.string.signin_openrouter_signed_out_note)
        else -> tr(if (signedIn) R.string.account_signed_in_note_xai else R.string.account_signed_out_note)
    }

    fun accountFailure(e: AccountSignInException): String = when (e.reason) {
        AccountSignInFailure.Denied -> tr(R.string.account_fail_denied)
        AccountSignInFailure.Expired -> tr(R.string.account_fail_expired)
        AccountSignInFailure.TimedOut -> tr(R.string.account_fail_timed_out)
        AccountSignInFailure.Rejected -> tr(R.string.account_fail_rejected, e.code ?: "unknown")
        AccountSignInFailure.NoSubscription -> tr(R.string.account_fail_no_sub)
        AccountSignInFailure.Network -> tr(R.string.account_fail_network)
        AccountSignInFailure.BadIssuer -> tr(R.string.account_fail_issuer)
    }

    /** \u7528\u9014\u5361\u4e0a\u7684\u4e00\u884c:[title] \u662f\u6a21\u578b\u540d([isModel])\u3001\u300c\u7528\u4e3b\u6a21\u578b\u300d\u300c\u4e0d\u7528\u300d\u6216\u300c\u672a\u8bbe\u7f6e\u300d([unset]),[subtitle] \u662f\u8865\u5145\u8bf4\u660e\u3002 */
    data class RoleLine(
        val title: String, val subtitle: String, val isModel: Boolean = false, val unset: Boolean = false,
        /** \u526f\u6807\u9898\u7528\u300c\u53ef\u7528\u300d\u7684\u7eff\u8272(\u8bed\u97f3\u8f6c\u6587\u5b57\u5199\u300c\u53ef\u79bb\u7ebf\u300d)\u3002 */
        val subtitleOk: Boolean = false,
    )

    fun roleName(role: ModelRole) = when (role) {
        ModelRole.Main -> tr(R.string.role_main)
        ModelRole.Vision -> tr(R.string.role_vision)
        ModelRole.Light -> tr(R.string.role_light)
    }

    /** \u8fd9\u4e2a\u7528\u9014\u505a\u4ec0\u4e48\u3002 */
    fun roleWhat(role: ModelRole) = when (role) {
        ModelRole.Main -> tr(R.string.role_main_what)
        ModelRole.Vision -> tr(R.string.role_vision_what)
        ModelRole.Light -> tr(R.string.role_light_what)
    }

    fun roleLabel(role: ModelRole) = roleName(role)

    /** \u9009\u62e9\u9875\u9876\u4e0a\u7684\u8bf4\u660e\u3002 */
    fun roleHint(role: ModelRole) = when (role) {
        ModelRole.Main -> tr(R.string.role_main_hint)
        ModelRole.Vision -> tr(R.string.role_vision_hint)
        ModelRole.Light -> tr(R.string.role_light_hint)
    }

    /** \u7b2c\u56db\u4e2a\u7528\u9014\u300c\u8bed\u97f3\u8f6c\u6587\u5b57\u300d\u4e0d\u5728 [ModelRole] \u91cc(\u5b83\u4e0d\u662f\u5bf9\u8bdd\u6a21\u578b),\u5361\u7247\u7684\u540d\u5b57\u3001\u56fe\u6807\u3001\u53f3\u8fb9\u4e24\u884c\u5728\u8fd9\u91cc\u3002 */
    val SPEECH_LABEL: String get() = "${tr(R.string.role_speech)} · ${tr(R.string.role_speech_what)}"
    val SPEECH_ICON: ImageVector get() = OrbitIcons.Mic

    fun speechLine(ui: ModelSetupUi): RoleLine {
        val s = SpeechOptions.summary(ui.speech, ui.systemSpeech, ui.providers)
        val unset = s.title == UNSET
        return RoleLine(s.title, s.sub.orEmpty(), isModel = !unset && (ui.speech is SpeechChoice.Provider || ui.speech is SpeechChoice.Doubao || ui.speech is SpeechChoice.FunAsr || ui.speech is SpeechChoice.Bailian), unset = unset, subtitleOk = s.subOk)
    }

    /** \u4e3b\u6a21\u578b\u5907\u63f4(\u9879\u76ee 3)\u7684\u5361\u7247\u56fe\u6807\u3001\u540d\u5b57\u548c\u53f3\u8fb9\u4e24\u884c:\u548c\u7528\u9014\u5361\u540c\u4e00\u5957\u8bf4\u6cd5\u3002 */
    val FALLBACK_ICON: ImageVector get() = OrbitIcons.Refresh
    val FALLBACK_CLEAR: String get() = tr(R.string.main_fallback_clear)

    fun fallbackLabel(role: ModelRole, slot: Int) = "${roleName(role)} ${tr(R.string.main_fallback_name, slot + 1)} · ${tr(R.string.main_fallback_what)}"

    fun fallbackLabel(slot: Int) = fallbackLabel(ModelRole.Main, slot)

    fun fallbackLine(ui: ModelSetupUi, role: ModelRole, slot: Int): RoleLine {
        val cfg = ui.roles.fallbacks(role).getOrNull(slot)?.let { id -> ui.configs.firstOrNull { it.id == id } }
        return if (cfg != null) RoleLine(cfg.model, ui.providerOf(cfg)?.let(::providerName) ?: cfg.name, isModel = true)
        else RoleLine(UNSET, tr(R.string.main_fallback_pick), unset = true)
    }

    fun fallbackLine(ui: ModelSetupUi, slot: Int): RoleLine = fallbackLine(ui, ModelRole.Main, slot)

    /** \u58f0\u97f3\u6a21\u578b\u5361\u7247\u663e\u793a\u5b9e\u9645\u9009\u4e2d\u7684\u5408\u6210\u6a21\u578b\u548c\u670d\u52a1\u5546\u3002 */
    val VOICE_ICON: ImageVector get() = OrbitIcons.Sound

    fun voiceLine(providers: List<Provider>, choice: VoiceChoice?): RoleLine {
        if (choice != null) {
            val provider = providers.firstOrNull { it.id == choice.providerId }
            if (provider != null) return RoleLine(choice.model, providerName(provider), isModel = true)
        }
        return RoleLine(UNSET, tr(R.string.role_voice_what), unset = true)
    }

    /** \u56fe\u7247\u6a21\u578b\u7684\u5165\u53e3\u8bf4\u660e\u548c\u56fe\u6807\u3002 */
    val IMAGE_LABEL: String get() = "${tr(R.string.role_image)} · ${tr(R.string.role_image_what)}"
    val IMAGE_ICON: ImageVector get() = OrbitIcons.Photo

    fun imageLine(ui: ModelSetupUi): RoleLine = RoleLine(tr(R.string.role_image), tr(R.string.role_image_what), unset = true)

    /** \u300c\u89c6\u9891\u6a21\u578b\u300d:\u751f\u6210\u77ed\u89c6\u9891,\u540c\u6837\u4e0d\u5728 [ModelRole] \u91cc\u3002 */
    val VIDEO_ICON: ImageVector get() = OrbitIcons.Camera

    fun videoLine(): RoleLine = RoleLine(tr(R.string.role_video), tr(R.string.role_video_what), unset = true)

    fun roleIcon(role: ModelRole): ImageVector = when (role) {
        ModelRole.Main -> OrbitIcons.Spark
        ModelRole.Vision -> OrbitIcons.Eye
        ModelRole.Light -> OrbitIcons.Leaf
    }

    /** \u7528\u9014\u5361\u4e0a\u5199\u4ec0\u4e48:\u9009\u4e86\u6a21\u578b\u5199\u6a21\u578b\u540d\u548c\u670d\u52a1\u5546;\u300c\u7528\u4e3b\u6a21\u578b\u300d\u5199\u4e3b\u6a21\u578b\u662f\u8c01;\u300c\u4e0d\u7528\u300d\u5199\u53ea\u9760\u6587\u5b57\u8bfb\u5c4f\u3002 */
    fun roleLine(ui: ModelSetupUi, role: ModelRole): RoleLine {
        fun modelLine(cfg: ProviderConfig) = RoleLine(cfg.model, ui.providerOf(cfg)?.let(::providerName) ?: cfg.name, isModel = true)
        val main = ui.configFor(ModelRole.Main)
        return when (val choice = ui.roles[role]) {
            null -> RoleLine(UNSET, if (ui.providers.isEmpty()) MAIN_ADD_FIRST else MAIN_PICK, unset = true)
            RoleChoice.SameAsMain -> RoleLine(SAME_AS_MAIN, main?.model ?: MAIN_NOT_PICKED)
            RoleChoice.Off -> RoleLine(OFF, OFF_NOTE)
            is RoleChoice.Model -> ui.configs.firstOrNull { it.id == choice.configId }?.let(::modelLine)
                ?: RoleLine(UNSET, MAIN_PICK, unset = true)
            is RoleChoice.Group -> ui.groups.firstOrNull { it.id == choice.groupId }?.let { g ->
                RoleLine(g.name, ModelsCopy.groupCount(g.enabledMembers.size), isModel = false)
            } ?: RoleLine(UNSET, MAIN_PICK, unset = true)
        }
    }

    fun choiceTitle(choice: RoleChoice) = if (choice == RoleChoice.Off) OFF else SAME_AS_MAIN

    fun choiceNote(role: ModelRole, choice: RoleChoice) = when {
        choice == RoleChoice.Off -> OFF_NOTE
        role == ModelRole.Vision -> VISION_SAME_NOTE
        else -> LIGHT_SAME_NOTE
    }

    fun roleNames(roles: List<ModelRole>) = roles.joinToString(tr(R.string.list_sep)) { roleName(it) }

    fun deleteTitle(name: String) = tr(R.string.models_delete_title, name)

    /** \u5220\u9664\u524d\u8bf4\u6e05\u4f1a\u5f71\u54cd\u54ea\u4e9b\u7528\u9014\u3001\u54ea\u4e9b\u8bed\u97f3\u6a21\u578b\u3002 */
    fun deleteBody(roles: List<ModelRole>, voiceModels: List<VoiceModelRef> = emptyList()) =
        tr(R.string.models_delete_body) +
            if (roles.isEmpty()) tr(R.string.models_delete_unused) else tr(R.string.models_delete_used, roleNames(roles)) +
            if (voiceModels.isEmpty()) "" else tr(R.string.models_delete_voice, voiceModelNames(voiceModels))

    private fun voiceModelNames(refs: List<VoiceModelRef>) =
        refs.map { it.modelId }.distinct().joinToString(tr(R.string.list_sep))

    fun more(n: Int) = trPlural(R.plurals.models_more, n)

    fun viewAll(n: Int) = trPlural(R.plurals.models_view_all, n)

    fun allModelsTitle(name: String) = tr(R.string.models_all_title, name)

    fun allModelsNote(n: Int) = trPlural(R.plurals.models_all_note, n)

    fun useAsSubtitle(name: String) = tr(R.string.models_use_as, name)

    fun kindLabel(kind: ProviderConfig.Kind) = when (kind) {
        ProviderConfig.Kind.OpenAiCompat -> tr(R.string.models_openai_compat)
        ProviderConfig.Kind.Anthropic -> "Anthropic"
        ProviderConfig.Kind.Gemini -> "Gemini"
        ProviderConfig.Kind.OpenAiResponses -> "OpenAI Responses"
        ProviderConfig.Kind.ChatGpt -> "ChatGPT"
        ProviderConfig.Kind.Xai -> "xAI Responses"
    }

    fun shortUrl(url: String) = url.removePrefix("https://").removePrefix("http://")

    /** \u8bb0\u4f4f\u7684\u6a21\u578b\u6570;\u8fd8\u6ca1\u5217\u8fc7\u65f6\u4e3a\u7a7a,\u670d\u52a1\u4e0d\u63d0\u4f9b\u5217\u8868\u65f6\u8bf4\u660e\u3002 */
    fun modelCount(p: Provider): String? = when {
        p.models == null -> null
        p.models.isEmpty() -> tr(R.string.models_no_list)
        else -> trPlural(R.plurals.models_count, p.models.count { it.usable })
    }

    /** \u670d\u52a1\u5546\u4e00\u884c\u7684\u8bf4\u660e:\u5df2\u8fde\u63a5 · N \u4e2a\u6a21\u578b · \u54ea\u4e9b\u7528\u9014\u5728\u7528;\u5237\u65b0\u5931\u8d25\u65f6\u8bf4\u660e\u3002 */
    fun providerLine(p: Provider, state: ListState?, roles: List<ModelRole>): String =
        if (state is ListState.Failed) LIST_FAILED
        else listOfNotNull(CONNECTED, modelCount(p), roles.takeIf { it.isNotEmpty() }?.let { tr(R.string.models_used_by, roleNames(it)) }).joinToString(" · ")
}
