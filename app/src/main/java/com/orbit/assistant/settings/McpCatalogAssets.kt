package com.orbit.assistant.settings

import android.content.Context
import com.orbit.assistant.core.cap.mcp.McpCatalog
import com.orbit.assistant.core.cap.mcp.McpCatalogParser

/**
 * \u968f App \u6253\u5305\u7684 MCP \u670d\u52a1\u76ee\u5f55:\u8bfb `assets/mcp/catalog.json`,\u5bbd\u677e\u89e3\u6790(\u5355\u6761\u635f\u574f\u8df3\u8fc7,\u4e0d\u963b\u585e\u5176\u4f59\u6761\u76ee)\u3002
 * \u76ee\u5f55\u53ea\u542b\u58f0\u660e\u5f0f\u3001\u65e0\u79d8\u5bc6\u7684\u9884\u8bbe;\u79d8\u5bc6\u5728\u8fde\u63a5\u65f6\u624d\u7531\u7528\u6237\u8f93\u5165\u5e76\u7ecf\u52a0\u5bc6\u5b58\u50a8\u6295\u9012\u3002
 */
object McpCatalogAssets {
    const val ASSET_PATH = "mcp/catalog.json"

    /** \u76ee\u5f55\u6587\u6848\u5fc5\u987b\u8986\u76d6\u7684 UI \u8bed\u8a00;\u670d\u52a1\u4e13\u6709\u540d\u79f0\u4e0d\u7ffb\u8bd1\u3002 */
    val REQUIRED_LOCALES: List<String> = listOf("en", "zh", "zh-Hant", "ar", "fa", "ja", "ko", "es", "pt", "ru", "id", "tr")

    fun load(context: Context): McpCatalog = parse(
        context.assets.open(ASSET_PATH).use { it.readBytes().toString(Charsets.UTF_8) },
    )

    /** \u5bbd\u677e\u89e3\u6790;\u5355\u6761\u574f\u9884\u8bbe\u88ab\u8df3\u8fc7,\u76ee\u5f55\u7ea7\u9519\u8bef\u7167\u5e38\u629b\u51fa\u3002 */
    fun parse(text: String): McpCatalog = McpCatalogParser.parseLenient(text)
}
