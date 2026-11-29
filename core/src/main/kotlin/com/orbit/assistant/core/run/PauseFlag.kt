package com.orbit.assistant.core.run


fun interface PauseFlag {
    fun paused(): Boolean

    companion object {
        
        val Never = PauseFlag { false }

        
        const val REASON = "orbit_paused"
        
        const val REMOTE_MESSAGE = "Orbit is paused on the phone, so it did not start or queue this request. Resume Orbit on the phone, then send it again."
    }
}
