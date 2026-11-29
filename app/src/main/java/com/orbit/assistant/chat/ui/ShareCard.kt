package com.orbit.assistant.chat.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.orbit.assistant.R
import com.orbit.assistant.about.OrbitLinks
import com.orbit.assistant.ui.theme.LightColors
import com.orbit.assistant.ui.theme.LocalOrbitColors
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import com.orbit.assistant.settings.ui.models.use
import com.orbit.assistant.ui.MarkdownText

/** \u8981\u5206\u4eab\u7684\u4e00\u95ee\u4e00\u7b54\u3002 */
data class ShareRequest(val goal: String, val answer: String)

/**
 * \u5206\u4eab\u5361\u7247(\u6837\u5f0f 1 · \u767d\u5361):\u9876\u90e8 Orbit logo + \u540d\u5b57,\u4e2d\u95f4\u300c\u95ee + \u7b54\u300d,\u5e95\u90e8\u9879\u76ee\u5730\u5740\u3002
 * \u56fa\u5b9a\u5bbd\u5ea6\u3001\u9ad8\u5ea6\u968f\u5185\u5bb9\u6491\u5f00,\u767d\u5e95\u3001\u6d45\u8272,\u4e0d\u968f\u754c\u9762\u6df1\u6d45\u8272\u53d8\u5316;\u6b63\u6587\u7528 Markdown \u6e32\u67d3\u3001\u4e0d\u622a\u65ad\u3002
 */
@Composable
fun ShareCardContent(goal: String, answer: String, logo: ImageBitmap, modifier: Modifier = Modifier) {
    val ink = LightColors.ink
    val ink2 = LightColors.ink2
    val ink3 = LightColors.ink3
    Column(modifier.background(LightColors.surface).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(logo, null, Modifier.width(132.dp).height(42.dp), contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(ink))
            Spacer(Modifier.width(10.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.share_card_question), style = OrbitType.Hint.copy(fontWeight = FontWeight.SemiBold), color = LightColors.accent)
        Spacer(Modifier.height(3.dp))
        Text(goal, style = OrbitType.BodyStrong, color = ink)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.share_card_answer), style = OrbitType.Hint.copy(fontWeight = FontWeight.SemiBold), color = ink3)
        Spacer(Modifier.height(6.dp))
        MarkdownText(answer, OrbitType.Body.copy(color = ink2))
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(LightColors.hair))
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.share_card_made_by), style = OrbitType.Hint, color = ink3, modifier = Modifier.weight(1f))
            Text(OrbitLinks.REPO_LABEL, style = OrbitType.Hint.copy(fontWeight = FontWeight.SemiBold), color = ink2)
        }
    }
}

/**
 * \u5206\u4eab\u5361\u7247\u7684\u79bb\u5c4f\u6e32\u67d3 + \u5206\u4eab:[request] \u975e\u7a7a\u65f6\u628a\u5361\u7247\u753b\u8fdb\u79bb\u5c4f\u56fe\u5c42\u3001\u5b58\u6210 PNG \u4ea4\u7cfb\u7edf\u5206\u4eab\u9762\u677f,\u7136\u540e [onDone] \u6e05\u7a7a\u3002
 * \u653e\u5728\u5bf9\u8bdd\u6846/\u9875\u9762\u6839\u5904;\u5e73\u65f6\u4e3a null \u4e0d\u5360\u753b\u9762\u3002\u5361\u7247\u5bbd\u56fa\u5b9a\u3001\u9ad8\u968f\u5185\u5bb9,\u8f6c\u51fa\u7684\u4f4d\u56fe\u4e5f\u968f\u5185\u5bb9\u53d8\u9ad8\u3002
 */
@Composable
fun ShareCardHost(request: ShareRequest?, onDone: () -> Unit) {
    val context = LocalContext.current
    val graphicsLayer = rememberGraphicsLayer()
    val logo = remember {
        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
        BitmapFactory.decodeResource(context.resources, R.drawable.orbit_launcher_art, opts).asImageBitmap()
    }
    if (request != null) {
        Box(
            Modifier
                .offset(y = (-20000).dp)
                .width(360.dp)
                .drawWithContent {
                    graphicsLayer.record { this@drawWithContent.drawContent() }
                    drawLayer(graphicsLayer)
                },
        ) {
            CompositionLocalProvider(LocalOrbitColors provides LightColors) {
                ShareCardContent(request.goal, request.answer, logo)
            }
        }
        LaunchedEffect(request) {
            var image: ImageBitmap? = null
            var frames = 0
            while (image == null && frames < 12) {
                withFrameNanos { }
                image = graphicsLayer.toImageBitmap()
                frames++
            }
            if (image != null) {
                val uri = withContext(Dispatchers.IO) { saveShareCard(context, image.asAndroidBitmap()) }
                if (uri != null) {
                    val send = Intent(Intent.ACTION_SEND).setType("image/png")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(send, context.getString(R.string.share)))
                }
            }
            onDone()
        }
    }
}

/** \u628a\u5361\u7247\u4f4d\u56fe\u5199\u6210 PNG \u653e\u8fdb cache/report-share/,\u8fd4\u56de\u4ea4\u7ed9\u5206\u4eab\u9762\u677f\u7684\u53ea\u8bfb content:// \u5730\u5740;\u5931\u8d25\u4e3a null\u3002 */
private fun saveShareCard(context: Context, bitmap: Bitmap): Uri? = runCatching {
    val dir = File(context.cacheDir, "report-share").apply { mkdirs() }
    val file = File(dir, "orbit-share-${System.currentTimeMillis()}.png")
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    FileProvider.getUriForFile(context, "${context.packageName}.reportfiles", file)
}.getOrNull()
