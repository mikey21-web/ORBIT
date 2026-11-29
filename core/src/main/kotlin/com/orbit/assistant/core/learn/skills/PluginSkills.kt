package com.orbit.assistant.core.learn.skills

import com.orbit.assistant.core.learn.knowledge.GuideInfo


const val PLUGIN_KIND = "plugin"


interface PluginSkills {
    
    fun entries(): List<GuideInfo>

    
    fun read(info: GuideInfo, file: String): String?
}
