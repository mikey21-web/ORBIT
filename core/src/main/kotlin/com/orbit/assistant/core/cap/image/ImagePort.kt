package com.orbit.assistant.core.cap.image

import com.orbit.assistant.core.model.GeneratedImage
import com.orbit.assistant.core.model.ImageCapabilities
import com.orbit.assistant.core.model.ImageReference
import com.orbit.assistant.core.model.ImageRequest
import com.orbit.assistant.core.model.ImageResponse


interface ImagePort {
    
    val modelName: String

    
    val capabilities: ImageCapabilities

    
    suspend fun generate(request: ImageRequest): ImageResponse

    
    suspend fun readReference(path: String): ImageReference

    
    suspend fun store(image: GeneratedImage, nameHint: String?, prompt: String): StoredImage

    
    suspend fun saveToGallery(path: String, name: String?): SavedImage
}


class StoredImage(val path: String, val bytes: Int, val width: Int, val height: Int)


class SavedImage(val savedAs: String, val uri: String, val bytes: Long)
