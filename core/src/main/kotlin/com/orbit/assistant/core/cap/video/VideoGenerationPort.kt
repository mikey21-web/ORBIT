package com.orbit.assistant.core.cap.video

import com.orbit.assistant.core.model.VideoCapabilities
import com.orbit.assistant.core.model.VideoJobStage


class VideoTake(
    val path: String,
    val durationMs: Long?,
    val width: Int,
    val height: Int,
    val poster: ByteArray? = null,
)


class VideoGenerationRequest(
    val prompt: String,
    val durationSec: Int,
    val aspect: String,
    val resolution: String,
    val firstFramePath: String? = null,
)


interface VideoGenerationPort {
    val modelName: String
    val capabilities: VideoCapabilities

    
    suspend fun generate(request: VideoGenerationRequest, onStage: suspend (VideoJobStage) -> Unit = {}): VideoTake
}
