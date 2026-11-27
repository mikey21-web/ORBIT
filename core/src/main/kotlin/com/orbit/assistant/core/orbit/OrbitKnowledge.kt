package com.orbit.assistant.core.orbit

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class OrbitEntity(
    val id: String,
    val kind: String,
    val label: String,
    val properties: JsonObject,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

data class OrbitRelation(
    val from: String,
    val to: String,
    val kind: String,
    val confidence: Double = 1.0,
)

class KnowledgeGraph {
    private val entities = LinkedHashMap<String, OrbitEntity>()
    private val relations = mutableListOf<OrbitRelation>()

    fun add(entity: OrbitEntity): OrbitEntity {
        entities[entity.id] = entity
        return entity
    }

    fun relate(from: String, to: String, kind: String, confidence: Double = 1.0): OrbitRelation {
        require(entities.containsKey(from) && entities.containsKey(to))
        val relation = OrbitRelation(from, to, kind, confidence)
        relations += relation
        return relation
    }

    fun entity(id: String): OrbitEntity? = entities[id]

    fun entities(kind: String? = null): List<OrbitEntity> =
        entities.values.filter { kind == null || it.kind == kind }

    fun related(id: String, kind: String? = null): List<OrbitEntity> =
        relations.filter { it.from == id && (kind == null || it.kind == kind) }
            .mapNotNull { entities[it.to] }

    fun search(query: String): List<OrbitEntity> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return emptyList()
        return entities.values.filter {
            it.id.contains(q, true) || it.label.contains(q, true) ||
                it.properties.toString().contains(q, true)
        }
    }

    fun snapshot(): String = "entities=${entities.size} relations=${relations.size}"
}

class DigitalTwin {
    private val facts = LinkedHashMap<String, String>()

    fun learn(key: String, value: String) {
        facts[key.lowercase()] = value
    }

    fun learnFromText(text: String) {
        val trimmed = text.trim()
        if (trimmed.length >= 4) facts["last_statement"] = trimmed
    }

    fun fact(key: String): String? = facts[key.lowercase()]

    fun snapshot(): JsonObject = buildJsonObject {
        facts.forEach { (key, value) -> put(key, value) }
    }
}

class UniversalSearch(
    private val graph: KnowledgeGraph,
    private val twin: DigitalTwin,
) {
    fun search(query: String): List<String> {
        val graphHits = graph.search(query).map { "${it.kind}:${it.label}" }
        val twinHit = twin.fact(query)?.let { listOf("twin:$it") }.orEmpty()
        return graphHits + twinHit
    }
}
