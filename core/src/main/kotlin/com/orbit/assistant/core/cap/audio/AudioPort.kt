package com.orbit.assistant.core.cap.audio

import com.orbit.assistant.core.model.SavedAudio
import com.orbit.assistant.core.model.StoredAudio
import com.orbit.assistant.core.model.TtsCapabilities
import com.orbit.assistant.core.model.TtsRequest
import com.orbit.assistant.core.model.TtsResponse


interface AudioPort {
    val modelName: String
    val capabilities: TtsCapabilities

    
    suspend fun synthesize(request: TtsRequest): TtsResponse

    
    suspend fun store(response: TtsResponse, nameHint: String?, text: String): StoredAudio

    
    suspend fun saveToMusic(path: String, name: String?): SavedAudio

    
    suspend fun speak(request: TtsRequest)
}
