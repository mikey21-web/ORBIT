package com.orbit.assistant.mcp.ui

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import com.orbit.assistant.settings.ui.models.use

/**
 * \u4e00\u4e2a\u54c1\u724c\u6807\u5fd7:24×24 \u89c6\u53e3\u91cc\u7684\u82e5\u5e72 path(`d` \u4e3a\u65e7\u7248\u5355 path \u5199\u6cd5)\u3001\u56fe\u5f62\u989c\u8272\u3001\u586b\u5145\u89c4\u5219\u3002
 * [tile] \u662f\u592a\u4eae\u7684\u54c1\u724c\u8272:\u6b64\u65f6\u5b83\u505a\u5e95\u8272\u3001\u56fe\u5f62\u7528\u6df1\u8272;\u4e3a\u7a7a\u5219\u7528\u9ed8\u8ba4\u6d45\u8272\u5e95\u3002
 */
@Serializable
data class McpLogoData(
    val color: String,
    val tile: String? = null,
    val paths: List<String> = emptyList(),
    val d: String = "",
    val evenOdd: Boolean = false,
) {
    val allPaths: List<String> get() = (paths + d).filter { it.isNotBlank() }
}

@Serializable
private data class McpLogosDto(val formatVersion: Int, val logos: Map<String, McpLogoData>)

/**
 * \u54c1\u724c logo \u8d44\u4ea7:\u89e3\u6790 `assets/mcp/mcp-logos.json`,\u628a\u6bcf\u4e2a\u54c1\u724c\u7684 path + \u5b98\u65b9\u54c1\u724c\u8272\u61d2\u52a0\u8f7d\u6210
 * \u81ea\u7740\u8272\u7684 [ImageVector](\u4e0d\u5f15\u56fe\u7247\u52a0\u8f7d\u5e93)\u3002`logo(id)` \u672a\u547d\u4e2d\u8fd4\u56de null,\u7531\u8c03\u7528\u65b9\u9000\u56de\u5206\u7c7b\u56fe\u6807\u3002
 */
class McpLogos private constructor(private val logos: Map<String, McpLogoData>) {
    private val cache = mutableMapOf<String, ImageVector?>()

    /** \u6709\u54c1\u724c\u6807\u65f6\u5b83\u7684\u5e95\u8272(\u54c1\u724c\u81ea\u5e26\u7684\u4eae\u8272\u5e95,\u5426\u5219\u9ed8\u8ba4\u6d45\u8272\u5e95);\u6ca1\u6709\u54c1\u724c\u6807\u8fd4\u56de null\u3002 */
    fun tile(id: String): Color? {
        val data = logos[id] ?: return null
        return data.tile?.let(::parseColor) ?: DefaultTile
    }

    fun logo(id: String): ImageVector? {
        val data = logos[id] ?: return null
        return cache.getOrPut(id) { runCatching { vector(data) }.getOrNull() }
    }

    private fun vector(data: McpLogoData): ImageVector =
        ImageVector.Builder(
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            val fill = SolidColor(parseColor(data.color))
            val rule = if (data.evenOdd) PathFillType.EvenOdd else PathFillType.NonZero
            data.allPaths.forEach { d ->
                addPath(pathData = PathParser().parsePathString(d).toNodes(), fill = fill, pathFillType = rule)
            }
        }.build()

    companion object {
        const val ASSET_PATH = "mcp/mcp-logos.json"
        private val json = Json { ignoreUnknownKeys = true }
        private val hex = Regex("^#?[0-9A-Fa-f]{6}$")

        /** \u54c1\u724c\u6807\u7684\u9ed8\u8ba4\u5e95:\u4e24\u79cd\u6a21\u5f0f\u90fd\u7528\u56fa\u5b9a\u6d45\u8272,\u6df1\u8272\u54c1\u724c\u6807\u5728\u6df1\u8272\u6a21\u5f0f\u4e0b\u4e5f\u53ef\u8bfb(\u751f\u6210\u5668\u6309\u5b83\u7b97\u5bf9\u6bd4\u5ea6)\u3002 */
        val DefaultTile = Color(0xFFF4F4F5)

        /** \u5bbd\u677e\u89e3\u6790:\u6574\u4f53\u635f\u574f\u8fd4\u56de\u7a7a;\u5355\u6761\u6ca1\u6709 path \u6216 color \u975e\u6cd5\u5219\u8df3\u8fc7\u8be5\u6761\u3002 */
        fun parse(text: String): McpLogos = try {
            val dto = json.decodeFromString<McpLogosDto>(text)
            McpLogos(dto.logos.filterValues { it.allPaths.isNotEmpty() && hex.matches(it.color) && (it.tile == null || hex.matches(it.tile)) })
        } catch (e: Exception) {
            McpLogos(emptyMap())
        }

        fun load(context: Context): McpLogos = try {
            parse(context.assets.open(ASSET_PATH).use { it.readBytes().toString(Charsets.UTF_8) })
        } catch (e: Exception) {
            McpLogos(emptyMap())
        }

        private fun parseColor(c: String): Color = Color(0xFF000000L or c.removePrefix("#").toLong(16))
    }
}
