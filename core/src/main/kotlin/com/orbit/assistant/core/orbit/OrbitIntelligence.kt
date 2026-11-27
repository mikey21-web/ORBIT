package com.orbit.assistant.core.orbit

data class AudioFrame(
    val source: String,
    val samples: FloatArray,
    val sampleRate: Int,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class AudioInsight(
    val hasSpeech: Boolean,
    val speaker: String?,
    val wakeWord: String?,
    val sounds: List<String>,
)

interface AudioIntelligence {
    fun analyze(frame: AudioFrame): AudioInsight
}

class MockAudioIntelligence(
    private val wakeWord: String = "hey diya",
) : AudioIntelligence {
    override fun analyze(frame: AudioFrame): AudioInsight = AudioInsight(
        hasSpeech = frame.samples.isNotEmpty(),
        speaker = if (frame.samples.isNotEmpty()) "unknown" else null,
        wakeWord = if (frame.samples.size > 8) wakeWord else null,
        sounds = emptyList(),
    )
}

data class VisualFrame(
    val source: String,
    val width: Int,
    val height: Int,
    val bytes: ByteArray,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class VisualInsight(
    val ocr: String,
    val objects: List<String>,
    val persons: List<String>,
    val scene: String,
)

interface VisualIntelligence {
    fun analyze(frame: VisualFrame, personRecognitionConsent: Boolean): VisualInsight
}

class MockVisualIntelligence : VisualIntelligence {
    override fun analyze(frame: VisualFrame, personRecognitionConsent: Boolean): VisualInsight = VisualInsight(
        ocr = "",
        objects = listOf("frame"),
        persons = if (personRecognitionConsent) listOf("known") else emptyList(),
        scene = "${frame.width}x${frame.height}",
    )
}

data class SpatialPoint(val x: Float, val y: Float, val z: Float, val label: String)

class SpatialIndex {
    private val points = mutableListOf<SpatialPoint>()

    fun add(point: SpatialPoint) {
        points += point
    }

    fun nearest(x: Float, y: Float, z: Float): SpatialPoint? =
        points.minByOrNull { distance(it, x, y, z) }

    private fun distance(p: SpatialPoint, x: Float, y: Float, z: Float): Float {
        val dx = p.x - x
        val dy = p.y - y
        val dz = p.z - z
        return dx * dx + dy * dy + dz * dz
    }
}

interface InternetResearch {
    fun search(query: String): List<String>
}

class MockInternetResearch : InternetResearch {
    override fun search(query: String): List<String> = listOf("result:$query")
}

interface DocumentStore {
    fun ingest(name: String, text: String): String
    fun retrieve(query: String): List<String>
}

class MockDocumentStore : DocumentStore {
    private val docs = LinkedHashMap<String, String>()

    override fun ingest(name: String, text: String): String {
        docs[name] = text
        return name
    }

    override fun retrieve(query: String): List<String> =
        docs.filter { it.value.contains(query, true) }.keys.toList()
}
