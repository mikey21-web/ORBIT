package com.orbit.assistant.chat.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.graphics.drawable.toBitmap
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.uiLocale
import kotlin.random.Random
import com.orbit.assistant.settings.RecommendedTask
import com.orbit.assistant.ui.theme.OrbitIcons

/**
 * \u4e00\u6761\u7a7a\u5bf9\u8bdd\u91cc\u7684\u793a\u4f8b:\u70b9\u4e86\u628a [task] \u7684\u63d0\u793a\u8bcd\u586b\u8fdb\u8f93\u5165\u6846;[app] \u662f\u624b\u673a\u4e0a\u5bf9\u5e94 App \u7684\u56fe\u6807,
 * \u6ca1\u6709\u65f6\u770b [site](\u7f51\u7ad9\u81ea\u5e26\u7684\u6807\u5fd7),\u518d\u6ca1\u6709\u7528 [fallback]\u3002
 */
internal data class Idea(val task: RecommendedTask, val app: ImageBitmap?, val fallback: ImageVector, val site: Int? = null, val blurb: String? = null)

/** \u5185\u7f6e\u7684\u7075\u611f\u793a\u4f8b:\u6587\u5b57 + \u7528\u54ea\u7c7b\u7cfb\u7edf\u52a8\u4f5c\u627e\u5230\u63a5\u5b83\u7684 App\u3002\u627e\u4e0d\u5230 App \u7684\u4e0d\u663e\u793a\u3002 */
private class Seed(val id: String, val text: Int, val intent: () -> Intent, val fallback: ImageVector)

private val seeds = listOf(
    Seed("maps", R.string.chat_idea_maps, { Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=coffee")) }, OrbitIcons.Globe),
    Seed("camera", R.string.chat_idea_camera, { Intent(MediaStore.ACTION_IMAGE_CAPTURE) }, OrbitIcons.Camera),
    Seed("sms", R.string.chat_idea_sms, { Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")) }, OrbitIcons.Message),
    Seed("news", R.string.chat_idea_news, { Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")) }, OrbitIcons.Search),
    Seed("dark", R.string.chat_idea_dark, { Intent(Settings.ACTION_SETTINGS) }, OrbitIcons.Moon),
    Seed("music", R.string.chat_idea_music, { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC) }, OrbitIcons.Spark),
    Seed("email", R.string.chat_idea_email, { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL) }, OrbitIcons.Message),
    Seed("screenshot", R.string.chat_idea_screenshot, { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY) }, OrbitIcons.Photo),
    Seed("meeting", R.string.chat_idea_meeting, { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR) }, OrbitIcons.Calendar),
)

/** \u6848\u4f8b\u5e93\u91cc\u624b\u673a\u88c5\u4e86\u7684\u5c11\u4e8e\u8fd9\u4e48\u591a\u6761,\u5c31\u62ff\u7cfb\u7edf\u52a8\u4f5c\u7684\u793a\u4f8b\u8865\u4e0a,\u514d\u5f97\u6eda\u52a8\u6761\u592a\u7a7a\u3002 */
private const val MIN_LIBRARY = 8

/** \u7a7a\u5bf9\u8bdd\u7684\u5185\u5bb9:\u4e0a\u9762\u8f6e\u64ad\u7684\u51e0\u6761\u63a8\u5e7f\u793a\u4f8b,\u4e0b\u9762\u4e24\u6761\u6eda\u52a8\u7684\u793a\u4f8b\u3002 */
internal data class EmptyIdeas(val featured: List<Idea>, val rows: List<List<Idea>>)

/**
 * \u4e0a\u9762\u7684\u63a8\u5e7f\u5361\u662f [ChatCopy.promos] \u5199\u6b7b\u7684\u51e0\u6761,\u6309\u5f53\u524d\u754c\u9762\u8bed\u8a00;\u4e0b\u9762\u4e24\u6761\u6eda\u52a8\u6761\u6765\u81ea [IdeaLibrary] \u6848\u4f8b\u5e93,
 * \u53ea\u5217\u624b\u673a\u4e0a\u88c5\u4e86\u7684 App\u3002\u88c5\u5f97\u592a\u5c11\u65f6\u7528\u51e0\u6761\u7cfb\u7edf\u52a8\u4f5c(\u5730\u56fe\u3001\u76f8\u673a\u3001\u65e5\u5386……)\u8865\u4e0a\u3002\u8bfb PackageManager,\u653e\u5728\u540e\u53f0\u7ebf\u7a0b\u8c03\u7528\u3002
 */
internal fun loadEmptyIdeas(context: Context, random: Random): EmptyIdeas {
    val pm = context.packageManager
    fun iconOf(pkg: String): ImageBitmap? = icons.getOrPut(pkg) {
        runCatching { pm.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull() ?: return null
    }
    fun handler(intent: Intent): String? = runCatching {
        pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }.firstOrNull { it != "android" && it != context.packageName }
    }.getOrNull()

    val featured = ChatCopy.promos.mapIndexed { i, p ->
        val (pkg, site) = when (p.kind) {
            ChatCopy.ExampleKind.Web -> null to R.drawable.ic_site_github
            // \u4e2d\u6587\u754c\u9762\u662f\u5c0f\u7ea2\u4e66,\u5176\u4ed6\u8bed\u8a00\u662f X;\u6ca1\u88c5 App \u65f6 X \u7528\u81ea\u5df1\u7684\u6807\u5fd7
            ChatCopy.ExampleKind.Follow -> if (uiLocale().language == "zh") "com.xingin.xhs" to null else "com.twitter.android" to R.drawable.ic_site_x
            ChatCopy.ExampleKind.GroupChat -> "com.tencent.mm" to null
            ChatCopy.ExampleKind.Share -> context.packageName to null
            else -> null to null
        }
        Idea(RecommendedTask("promo-$i", p.title, p.prompt), pkg?.let(::iconOf), fallbackFor(p.kind), site, p.blurb)
    }
    val library = IdeaLibrary.load(context, uiLocale()).mapIndexedNotNull { i, e ->
        val icon = e.packages.firstNotNullOfOrNull(::iconOf) ?: return@mapIndexedNotNull null
        e.scene to Idea(RecommendedTask("idea-lib-$i", e.text, e.text), icon, OrbitIcons.Spark)
    }
    val filler = if (library.size >= MIN_LIBRARY) emptyList() else seeds.mapNotNull { seed ->
        val pkg = handler(seed.intent()) ?: return@mapNotNull null
        val text = tr(seed.text)
        "system-${seed.id}" to Idea(RecommendedTask("idea-${seed.id}", text, text), iconOf(pkg), seed.fallback)
    }
    val rows = IdeaLibrary.arrange(library + filler, { it.first }, random).map { row -> row.map { it.second } }
    return EmptyIdeas(featured, rows)
}

/** \u5df2\u7ecf\u753b\u597d\u7684 App \u56fe\u6807,\u6309\u5305\u540d;App \u6362\u4e86\u56fe\u6807\u8981\u7b49\u8fdb\u7a0b\u91cd\u542f\u624d\u66f4\u65b0,\u591f\u7528\u3002 */
private val icons = java.util.concurrent.ConcurrentHashMap<String, ImageBitmap>()

private fun fallbackFor(kind: ChatCopy.ExampleKind): ImageVector = when (kind) {
    ChatCopy.ExampleKind.Web -> OrbitIcons.Globe
    ChatCopy.ExampleKind.Follow -> OrbitIcons.Person
    ChatCopy.ExampleKind.GroupChat -> OrbitIcons.Message
    ChatCopy.ExampleKind.Share -> OrbitIcons.Share
    ChatCopy.ExampleKind.Alarm -> OrbitIcons.Alarm
    ChatCopy.ExampleKind.Schedule -> OrbitIcons.Calendar
}
