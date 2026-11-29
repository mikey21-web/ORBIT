package com.orbit.assistant.frontdesk

import android.content.Context
import com.orbit.assistant.core.model.ChatModel
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.ModelSession
import com.orbit.assistant.settings.ModelChoice
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.modelFor
import com.orbit.assistant.voice.model.ThinkModel
import com.orbit.assistant.voice.model.VoiceModelEnvironment

/**
 * \u524d\u53f0(\u804a\u5929\u548c\u901a\u8bdd)\u7528\u7684\u601d\u8003\u6a21\u578b:\u6309\u300c\u901a\u8bdd\u65b9\u5f0f\u300d\u91cc\u9009\u7684\u8f7b/\u4e3b\u6a21\u578b\u53d6;\u9009\u4e86\u8f7b\u6a21\u578b\u4f46\u6ca1\u914d\u65f6\u9000\u56de\u4e3b\u6a21\u578b\u3002
 * \u4e24\u4e2a\u90fd\u6ca1\u914d\u8fd4\u56de null,\u5165\u53e3\u636e\u6b64\u5f15\u5bfc\u7528\u6237\u5148\u53bb\u8bbe\u7f6e,\u4e0d\u9759\u9ed8\u5931\u8d25\u3002
 */
fun deskModel(
    context: Context,
    session: ModelSession = ModelSession.fresh(),
    mainOverride: ModelChoice? = null,
): ChatModel? {
    val think = VoiceModelEnvironment.get(context).catalog.state.value.selections.think
    val store = ProviderStore.get(context)
    return when (think) {
        ThinkModel.Light -> store.modelFor(ModelRole.Light, session, mainOverride) ?: store.modelFor(ModelRole.Main, session, mainOverride)
        ThinkModel.Main -> store.modelFor(ModelRole.Main, session, mainOverride)
    }
}
