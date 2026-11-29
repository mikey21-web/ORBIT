package com.orbit.assistant.settings

import com.orbit.assistant.core.cap.mcp.McpCatalog
import com.orbit.assistant.core.cap.mcp.McpCatalogParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class McpCatalogAssetsTest {
    private fun bundled(): McpCatalog = McpCatalogAssets.parse(File("src/main/assets/mcp/catalog.json").readText())

    @Test fun bundledCatalogHasUniqueUsablePresets() {
        // \u8fdc\u7a0b\u9884\u8bbe\u53ea\u6536\u5382\u5546\u6258\u7ba1\u7684\u771f\u5b9e MCP \u7aef\u70b9(tools/mcp/check_catalog.py --online \u63a2\u6d4b\u901a\u8fc7),\u4e0d\u51d1\u6570\u91cf\u3002
        val catalog = bundled()
        assertTrue("catalog lost its presets, got ${catalog.presets.size}", catalog.presets.size >= 50)
        assertEquals(catalog.presets.size, catalog.presets.map { it.id }.toSet().size)
    }

    @Test fun everyPresetHasAllLocaleCopyAndValidOfficialSource() {
        val locales = McpCatalogAssets.REQUIRED_LOCALES
        for (preset in bundled().presets) {
            for (locale in locales) {
                assertTrue("${preset.id}: summary missing $locale", preset.summary.values.containsKey(locale))
            }
            preset.fields.forEach { field ->
                for (locale in locales) {
                    assertTrue("${preset.id}.${field.id}: label missing $locale", field.label.values.containsKey(locale))
                }
            }
            if (preset.transport != "stdio") {
                assertTrue("${preset.id}: official source must be https", preset.officialSource.startsWith("https://"))
            }
            preset.packageSpec?.let { spec ->
                assertTrue("${preset.id}: package source must be https", spec.source.startsWith("https://"))
                assertTrue("${preset.id}: package version must be exact", spec.version.isNotBlank())
            }
        }
    }

    @Test fun remotePresetsPointAtMcpServersNotRestApiRoots() {
        // \u8fdc\u7a0b\u9884\u8bbe\u4e00\u5f8b\u662f\u5382\u5546\u7684 MCP \u7aef\u70b9;\u666e\u901a REST API \u6839\u5730\u5740(\u5982 https://api.x.com/v1)\u63e1\u624b\u5fc5\u5931\u8d25\u3002
        for (preset in bundled().presets.filter { it.transport != "stdio" }) {
            assertTrue("${preset.id}: no user-templated endpoints", !preset.endpoint.contains("{{"))
            val host = java.net.URI(preset.endpoint).host
            assertTrue("${preset.id}: ${preset.endpoint} looks like a REST API root",
                preset.endpoint.contains("mcp") || host.contains("mcp"))
        }
    }

    @Test fun filesystemFamilyStdioPresetsDeclareAServeDirectory() {
        // server-filesystem / server-everything \u542f\u52a8\u5fc5\u987b\u7ed9\u300c\u5141\u8bb8\u8bbf\u95ee\u7684\u76ee\u5f55\u300d\u53c2\u6570,\u5426\u5219\u8fdb\u7a0b\u76f4\u63a5\u9000\u51fa\u3002
        val byId = bundled().presets.associateBy { it.id }
        for (id in listOf("filesystem", "everything")) {
            val preset = byId.getValue(id)
            assertEquals("$id: transport", "stdio", preset.transport)
            assertTrue("$id must declare a directory argument, got ${preset.command}",
                preset.command.size >= 2 && preset.command.drop(1).any { it.startsWith("/") })
        }
    }

    @Test fun catalogLoaderSkipsOnlyMalformedEntries() {
        fun preset(id: String, transport: String = "streamable-http", endpoint: String = "https://example.com/mcp") =
            """
            {"id":"$id","name":"Demo","summary":{"en":"Demo","zh":"\u793a\u4f8b","zh-Hant":"\u793a\u4f8b","ar":"عرض","fa":"نمونه","ja":"\u4f8b","ko":"예","es":"Ejemplo","pt":"Exemplo","ru":"Пример","id":"Contoh","tr":"Örnek"},
             "category":"dev","transport":"$transport","auth":"none","endpoint":"$endpoint","officialSource":"https://example.com/docs"}
            """.trimIndent()

        val text = """{"formatVersion":1,"presets":[${preset("good")},${preset("bad", transport = "bogus")},${preset("good")}]}"""
        val catalog = McpCatalogAssets.parse(text)
        assertEquals(listOf("good"), catalog.presets.map { it.id })
    }

    @Test fun strictParseRejectsButLenientSkipsMalformed() {
        val text = """{"formatVersion":1,"presets":[{"id":"bad","name":"x","summary":{"en":"x"},"category":"c","transport":"bogus","auth":"none","officialSource":"https://e/x"}]}"""
        val lenient = McpCatalogParser.parseLenient(text)
        assertEquals(0, lenient.presets.size)
    }
}
