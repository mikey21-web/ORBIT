package com.orbit.assistant.frontdesk

import com.orbit.assistant.OrbitApp
import com.orbit.assistant.core.frontdesk.DeskPersona
import com.orbit.assistant.core.prompt.PersonaPrompt
import com.orbit.assistant.settings.FeatureFlags

/**
 * \u524d\u53f0\u6b64\u523b\u7528\u7684\u4eba\u683c,\u548c\u540e\u53f0\u4efb\u52a1\u53d6\u6cd5\u4e00\u6837(\u89c1 RunPrepStages):\u8bbe\u7f6e\u91cc\u9009\u7684\u5728\u7528\u7684\u90a3\u4e00\u5957,\u5bf9\u6240\u6709\u5bf9\u8bdd\u4e00\u6837;
 * \u4eba\u683c\u529f\u80fd\u5173\u7740\u3001\u6216\u6ca1\u9009\u65f6\u662f\u9ed8\u8ba4\u7684\u79f0\u547c\u3001\u6ca1\u6709\u4eba\u683c\u5c42\u3002\u804a\u5929\u6bcf\u4e00\u8f6e\u3001\u901a\u8bdd\u6bcf\u6b21\u63a5\u901a\u65f6\u53d6\u4e00\u6b21\u3002
 */
fun deskPersona(app: OrbitApp): DeskPersona {
    val persona = if (FeatureFlags.get(app).persona()) app.personas.active() else null
    val assistant = PersonaPrompt.nickname(persona?.nickname)
    return DeskPersona(assistant, persona?.let { PersonaPrompt.layer(it.name, it.prompt, it.style, assistant) })
}
