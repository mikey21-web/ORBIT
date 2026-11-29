package com.orbit.assistant.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.settings.SkinBlur
import com.orbit.assistant.settings.SkinSpec
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * \u80cc\u666f\u56fe\u7247:\u7528\u6237\u4ece\u76f8\u518c\u9009\u7684\u4e00\u5f20\u56fe,\u5b58\u5728 App \u79c1\u6709\u76ee\u5f55 `files/skin/background.webp`\u3002
 * \u5bfc\u5165\u65f6\u6309\u5c4f\u5e55\u7f29\u5c0f\u3001\u91cd\u65b0\u7f16\u7801,\u539f\u56fe\u7684 EXIF(\u62cd\u6444\u5730\u70b9\u3001\u65f6\u95f4\u7b49)\u4e0d\u5e26\u8fdb\u6765;\u987a\u5e26\u53d6\u51fa\u56fe\u4e0a\u7684\u4e3b\u8272(\u89c1 [SkinAccent])\u3002
 * \u600e\u4e48\u663e\u793a(\u906e\u7f69\u3001\u6a21\u7cca\u3001\u4f4d\u7f6e\u3001\u5f3a\u8c03\u8272\u8ddf\u4e0d\u8ddf\u56fe\u7247)\u5728 [SkinSpec]\u3002
 */
object SkinImage {
    private const val DIR = "skin"
    private const val FILE = "background.webp"

    /** \u6a21\u7cca\u9760\u5148\u7f29\u5230\u5f88\u5c0f\u518d\u653e\u5927:\u957f\u8fb9\u7f29\u5230\u8fd9\u4e48\u591a\u50cf\u7d20\u3002\u5b89\u5353 11 \u4e5f\u80fd\u7528,\u663e\u793a\u65f6\u4e0d\u53e6\u7b97\u3002 */
    private const val LIGHT_BLUR_SIDE = 120
    private const val STRONG_BLUR_SIDE = 48

    private fun file(context: Context) = File(File(context.filesDir, DIR), FILE)

    /** \u8bfb\u56fe\u3001\u7f29\u5230\u4e0d\u5927\u4e8e\u5c4f\u5e55\u957f\u8fb9\u3001\u5b58\u4e0b,\u6210\u529f\u540e\u6362\u65b0\u7248\u672c\u8ba9\u754c\u9762\u5f53\u573a\u6362\u4e0a\u3002\u8bfb\u4e0d\u51fa\u8fd4\u56de false,\u539f\u6765\u7684\u4e0d\u52a8\u3002 */
    suspend fun import(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val metrics = context.resources.displayMetrics
        val maxSide = max(metrics.widthPixels, metrics.heightPixels)
        val bitmap = try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val scale = minOf(1f, maxSide.toFloat() / max(w, h))
                decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } catch (e: IOException) {
            return@withContext false
        } catch (e: RuntimeException) {
            return@withContext false
        }
        val hue = SkinAccent.hue(pixels(shrink(bitmap, 48)))
        val target = file(context)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "$FILE.tmp")
        val written = try {
            tmp.outputStream().use { bitmap.compress(lossyWebp(), 85, it) }
        } catch (e: IOException) {
            false
        } finally {
            bitmap.recycle()
        }
        if (!written || !tmp.renameTo(target)) {
            tmp.delete()
            return@withContext false
        }
        val flags = FeatureFlags.get(context)
        // \u65b0\u56fe\u4ece\u5c45\u4e2d\u5f00\u59cb;\u906e\u7f69\u3001\u6a21\u7cca\u3001\u8ddf\u4e0d\u8ddf\u56fe\u7247\u53d6\u8272\u6cbf\u7528\u4e0a\u6b21\u7684\u9009\u62e9
        flags.setSkin(flags.skin().copy(version = System.currentTimeMillis(), focus = 0f, hue = hue))
        true
    }

    /** \u6362\u56de\u7eaf\u8272\u5e95,\u5220\u6389\u5b58\u4e0b\u7684\u56fe\u3002 */
    fun clear(context: Context) {
        val flags = FeatureFlags.get(context)
        flags.setSkin(flags.skin().copy(version = 0L, hue = null))
        file(context).delete()
        cached = null
    }

    /** \u8fdb\u7a0b\u91cc\u53ea\u7559\u4e00\u4efd\u89e3\u7801\u597d\u7684\u56fe(\u6309\u7248\u672c\u548c\u6a21\u7cca\u7a0b\u5ea6),\u5404\u9875\u9762\u5171\u7528\u3002 */
    @Volatile private var cached: Pair<Pair<Long, SkinBlur>, ImageBitmap>? = null

    fun cachedFor(version: Long, blur: SkinBlur): ImageBitmap? = cached?.takeIf { it.first == version to blur }?.second

    fun load(context: Context, version: Long, blur: SkinBlur): ImageBitmap? {
        if (version == 0L) return null
        cachedFor(version, blur)?.let { return it }
        val full = BitmapFactory.decodeFile(file(context).path) ?: return null
        val shown = when (blur) {
            SkinBlur.Off -> full
            SkinBlur.Light -> shrink(full, LIGHT_BLUR_SIDE).also { full.recycle() }
            SkinBlur.Strong -> shrink(full, STRONG_BLUR_SIDE).also { full.recycle() }
        }
        return shown.asImageBitmap().also { cached = (version to blur) to it }
    }

    /** \u4e00\u534a\u4e00\u534a\u5730\u7f29\u5230\u957f\u8fb9\u4e0d\u8d85\u8fc7 [side],\u6bd4\u4e00\u6b65\u7f29\u5230\u4f4d\u5e73\u6ed1,\u653e\u5927\u56de\u53bb\u5c31\u662f\u67d4\u548c\u7684\u6a21\u7cca\u3002 */
    private fun shrink(src: Bitmap, side: Int): Bitmap {
        var b = src
        while (max(b.width, b.height) > side) {
            val f = max(0.5f, side.toFloat() / max(b.width, b.height))
            val next = Bitmap.createScaledBitmap(b, (b.width * f).roundToInt().coerceAtLeast(1), (b.height * f).roundToInt().coerceAtLeast(1), true)
            if (b !== src) b.recycle()
            b = next
        }
        return if (b === src) src.copy(Bitmap.Config.ARGB_8888, false) else b
    }

    private fun pixels(b: Bitmap): IntArray = IntArray(b.width * b.height).also {
        b.getPixels(it, 0, b.width, 0, 0, b.width, b.height)
        b.recycle()
    }
}

/**
 * \u9875\u9762\u80cc\u666f(\u56fe\u7247 + \u906e\u7f69)\u3002\u9875\u9762\u5e95([com.orbit.assistant.ui.components.PageBackground])\u753b\u5b83;
 * \u9876\u680f\u3001\u8f93\u5165\u680f\u5e95\u4e0b\u7684\u6e10\u9690\u8fd9\u4e9b\u8981\u6321\u4f4f\u6eda\u52a8\u5185\u5bb9\u7684\u5730\u65b9,\u7167\u7740\u540c\u4e00\u4f4d\u7f6e\u518d\u753b\u4e00\u904d,\u770b\u8d77\u6765\u548c\u9875\u9762\u5e95\u8fde\u6210\u4e00\u7247\u3002
 */
@Stable
class SkinBackdrop(image: ImageBitmap) {
    // \u62d6\u6ed1\u5757\u65f6\u53ea\u6362\u8fd9\u51e0\u4e2a\u503c,\u4e0d\u91cd\u5efa\u5bf9\u8c61:\u91cf\u597d\u7684\u9875\u9762\u4f4d\u7f6e\u7559\u7740,\u753b\u9762\u4e0d\u95ea
    var image by mutableStateOf(image)
    var focus by mutableStateOf(0f)
    var scrim by mutableStateOf(Color.Transparent)

    /** \u9875\u9762\u5e95\u5728\u7a97\u53e3\u91cc\u7684\u4f4d\u7f6e\u548c\u5927\u5c0f,\u7531\u9875\u9762\u5e95\u91cf\u597d\u3002 */
    var pageOrigin by mutableStateOf(Offset.Zero)
    var pageSize by mutableStateOf(IntSize.Zero)

    /** \u5728 [scope] \u91cc\u753b\u51fa\u9875\u9762\u80cc\u666f\u5bf9\u5e94\u7684\u90a3\u4e00\u5757;[origin] \u662f\u8fd9\u5757\u5728\u7a97\u53e3\u91cc\u7684\u4f4d\u7f6e\u3002 */
    fun draw(scope: DrawScope, origin: Offset) = with(scope) {
        val pw = pageSize.width.toFloat()
        val ph = pageSize.height.toFloat()
        clipRect {
            if (pw > 0f && ph > 0f) {
                // \u548c\u56fe\u7247\u94fa\u6ee1\u9875\u9762(\u88c1\u6389\u591a\u51fa\u6765\u7684\u90e8\u5206)\u4e00\u6837\u7684\u4f4d\u7f6e,\u5de6\u53f3\u5c45\u4e2d,\u4e0a\u4e0b\u6309 focus
                val scale = max(pw / image.width, ph / image.height)
                val dw = image.width * scale
                val dh = image.height * scale
                val left = (pw - dw) / 2f - (origin.x - pageOrigin.x)
                val top = (ph - dh) * (focus + 1f) / 2f - (origin.y - pageOrigin.y)
                drawImage(
                    image, IntOffset.Zero, IntSize(image.width, image.height),
                    IntOffset(left.roundToInt(), top.roundToInt()), IntSize(dw.roundToInt(), dh.roundToInt()),
                    filterQuality = FilterQuality.High,
                )
            }
            drawRect(scrim)
        }
    }
}

/** \u9875\u9762\u5e95\u4e0b\u6709\u80cc\u666f\u56fe\u7247\u65f6\u4e3a\u5b83;\u9876\u680f\u3001\u6e10\u9690\u636e\u6b64\u51b3\u5b9a\u753b\u7eaf\u8272\u8fd8\u662f\u753b\u80cc\u666f\u3002 */
val LocalSkinBackdrop = staticCompositionLocalOf<SkinBackdrop?> { null }

/** \u8bbe\u7f6e\u91cc\u7684\u80cc\u666f\u56fe\u7247\u600e\u4e48\u663e\u793a\u3002\u6539\u4e86\u5f53\u573a\u6362,\u4e0d\u91cd\u5efa\u754c\u9762\u3002 */
@Composable
fun appearanceSkin(): SkinSpec {
    val context = LocalContext.current
    val flags = remember(context) { FeatureFlags.get(context) }
    val spec by remember(flags) { flags.skinChanges() }.collectAsState(flags.skin())
    return spec
}

/** \u6b64\u523b\u7684\u9875\u9762\u80cc\u666f;\u6ca1\u8bbe\u80cc\u666f\u56fe\u7247(\u6216\u56fe\u8bfb\u4e0d\u51fa)\u65f6\u4e3a null\u3002 */
@Composable
fun rememberSkinBackdrop(): SkinBackdrop? {
    val context = LocalContext.current
    val spec = appearanceSkin()
    val image by produceState(SkinImage.cachedFor(spec.version, spec.blur), spec.version, spec.blur) {
        value = withContext(Dispatchers.IO) { SkinImage.load(context, spec.version, spec.blur) }
    }
    val bg = OrbitTheme.colors.bg
    val img = image ?: return null
    val backdrop = remember { SkinBackdrop(img) }
    // \u8fd9\u51e0\u4e2a\u503c\u53ea\u5728\u753b\u7684\u65f6\u5019\u8bfb,\u7ec4\u5408\u65f6\u76f4\u63a5\u6362\u4e0a
    backdrop.image = img
    backdrop.focus = spec.focus
    backdrop.scrim = bg.copy(alpha = spec.scrim / 100f)
    return backdrop
}

// WEBP_LOSSY \u4ece Android 11 \u8d77\u624d\u6709;\u66f4\u65e9\u7684\u7cfb\u7edf\u91cc\u65e7\u7684 WEBP \u5728\u8d28\u91cf\u4f4e\u4e8e 100 \u65f6\u5c31\u662f\u6709\u635f\u538b\u7f29
private fun lossyWebp(): Bitmap.CompressFormat =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY
    else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
