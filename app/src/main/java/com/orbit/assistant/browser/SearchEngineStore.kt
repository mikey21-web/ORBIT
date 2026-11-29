package com.orbit.assistant.browser

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

/** \u6d4f\u89c8\u5668\u53ef\u9009\u7684\u641c\u7d22\u5f15\u64ce:\u5f53\u524d\u9009\u7684\u548c\u7528\u6237\u81ea\u5df1\u52a0\u7684\u3002 */
data class SearchEngineChoices(val selected: SearchEngineSpec, val custom: List<CustomSearchEngine>) {
    /** \u9009\u62e9\u5217\u8868\u91cc\u7684\u5168\u90e8:\u5185\u7f6e\u5728\u524d,\u81ea\u5b9a\u4e49\u5728\u540e\u3002 */
    val all: List<SearchEngineSpec> get() = SearchEngine.entries + custom
}

/**
 * \u7528\u6237\u5728\u8d77\u59cb\u9875\u9009\u7684\u641c\u7d22\u5f15\u64ce\u548c\u81ea\u5b9a\u4e49\u7684\u641c\u7d22\u5f15\u64ce,\u4e0b\u6b21\u6253\u5f00\u8fd8\u662f\u8fd9\u6837\u3002
 * \u5b58\u5728 App \u79c1\u6709\u76ee\u5f55\u7684\u4e00\u4e2a JSON \u6587\u4ef6\u91cc;\u6587\u4ef6\u4e0d\u5b58\u5728\u3001\u574f\u4e86\u6216\u8ba4\u4e0d\u51fa\u6765\u65f6\u7528 [SearchEngine.Bing]\u3001\u6ca1\u6709\u81ea\u5b9a\u4e49\u3002
 */
class SearchEngineStore(dir: File) {
    private val file = File(dir, FILE)
    private val _choices = MutableStateFlow(load())

    val choices: StateFlow<SearchEngineChoices> = _choices.asStateFlow()

    @Synchronized
    fun set(engine: SearchEngineSpec) {
        val c = _choices.value
        if (c.selected.id == engine.id) return
        _choices.value = c.copy(selected = engine)
        save(_choices.value)
    }

    /** \u52a0\u4e00\u4e2a\u81ea\u5b9a\u4e49\u641c\u7d22\u5f15\u64ce\u5e76\u6362\u6210\u5b83;\u540c\u4e00\u4e2a id \u5df2\u7ecf\u6709\u4e86\u5c31\u4e0d\u52a8\u3002 */
    @Synchronized
    fun addCustom(engine: CustomSearchEngine) {
        val c = _choices.value
        if (c.custom.any { it.id == engine.id }) return
        _choices.value = SearchEngineChoices(engine, c.custom + engine)
        save(_choices.value)
    }

    /** \u5220\u6389\u4e00\u4e2a\u81ea\u5b9a\u4e49\u641c\u7d22\u5f15\u64ce;\u5220\u7684\u662f\u5f53\u524d\u9009\u7684\u5c31\u6362\u56de\u5fc5\u5e94\u3002 */
    @Synchronized
    fun removeCustom(id: String) {
        val c = _choices.value
        val rest = c.custom.filterNot { it.id == id }
        if (rest.size == c.custom.size) return
        val selected = if (c.selected.id == id) SearchEngine.Bing else c.selected
        _choices.value = SearchEngineChoices(selected, rest)
        save(_choices.value)
    }

    private fun load(): SearchEngineChoices {
        if (!file.isFile) return SearchEngineChoices(SearchEngine.Bing, emptyList())
        return runCatching {
            val root = Json.parseToJsonElement(file.readText()) as? JsonObject ?: return@runCatching null
            val custom = (root["custom"] as? JsonArray)?.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val id = (o["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapNotNull null
                val name = (o["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapNotNull null
                val template = (o["template"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return@mapNotNull null
                CustomSearchEngine.create(id, name, template)
            }.orEmpty().distinctBy { it.id }
            val selectedId = (root["selected"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            SearchEngineChoices(custom.firstOrNull { it.id == selectedId } ?: SearchEngine.fromId(selectedId) ?: SearchEngine.Bing, custom)
        }.getOrNull() ?: SearchEngineChoices(SearchEngine.Bing, emptyList())
    }

    private fun save(choices: SearchEngineChoices) {
        runCatching {
            file.parentFile?.mkdirs()
            val json = buildJsonObject {
                put("selected", choices.selected.id)
                put(
                    "custom",
                    JsonArray(
                        choices.custom.map { e ->
                            buildJsonObject {
                                put("id", e.id)
                                put("name", e.displayName)
                                put("template", e.template)
                            }
                        },
                    ),
                )
            }.toString()
            // \u5148\u5199\u4e34\u65f6\u6587\u4ef6\u518d\u6539\u540d,\u5199\u5230\u4e00\u534a\u88ab\u6740\u4e0d\u4f1a\u7559\u4e0b\u534a\u4e2a\u6587\u4ef6
            val tmp = File(file.parentFile, "$FILE.tmp")
            tmp.writeText(json)
            if (!tmp.renameTo(file)) {
                file.writeText(json)
                tmp.delete()
            }
        }
    }

    private companion object {
        const val FILE = "browser_search_engines.json"
    }
}
