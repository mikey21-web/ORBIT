package com.orbit.assistant.ui.viewer

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.AppLanguage
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.animationsOff
import com.orbit.assistant.ui.theme.systemBarsFor

/**
 * App \u91cc\u7684\u6587\u4ef6\u67e5\u770b\u9875:\u7f51\u9875\u3001Markdown\u3001PDF\u3001\u56fe\u7247\u548c\u6587\u672c\u7c7b\u6587\u4ef6\u5728\u8fd9\u91cc\u76f4\u63a5\u770b,\u4e0d\u7528\u53e6\u627e App\u3002
 * \u81ea\u6210\u4e00\u4e2a Activity,\u5bf9\u8bdd\u91cc\u7684\u6587\u4ef6\u5361\u7247\u4e4b\u5916,\u522b\u5904(\u60ac\u6d6e\u80f6\u56ca\u3001\u901a\u77e5)\u4e5f\u80fd\u7528 [FileViewer.open] \u6253\u5f00\u3002
 */
class FileViewerActivity : ComponentActivity() {
    // \u5b89\u5353 12 \u53ca\u4ee5\u524d\u5957\u4e0a App \u91cc\u9009\u7684\u8bed\u8a00;13 \u8d77\u7cfb\u7edf\u81ea\u5df1\u5957
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val uri = intent.data
        if (uri == null) { finish(); return }
        val name = intent.getStringExtra(EXTRA_NAME) ?: uri.lastPathSegment.orEmpty()
        val kind = FileViewer.kindOf(this, uri, name)
        setContent {
            val dark = com.orbit.assistant.ui.theme.appearanceDark()
            androidx.compose.runtime.LaunchedEffect(dark) { systemBarsFor(dark) }
            OrbitTheme(dark = dark, reduceMotion = animationsOff(this)) {
                com.orbit.assistant.ui.AdaptiveWindow {
                    FileViewerScreen(uri, name, kind, onBack = ::finish)
                }
            }
        }
    }

    companion object {
        const val EXTRA_NAME = "name"
    }
}

/** \u6253\u5f00\u6587\u4ef6\u7684\u5165\u53e3:\u80fd\u5728 App \u91cc\u770b\u7684\u8fdb [FileViewerActivity],\u5176\u4f59\u4ea4\u7ed9\u7cfb\u7edf\u91cc\u80fd\u6253\u5f00\u5b83\u7684 App\u3002 */
object FileViewer {
    fun kindOf(context: Context, uri: Uri, name: String): ViewerKind? =
        ViewerKinds.of(runCatching { context.contentResolver.getType(uri) }.getOrNull(), name)

    fun open(context: Context, uri: Uri, name: String) {
        if (kindOf(context, uri, name) == null) { openElsewhere(context, uri, name); return }
        val intent = Intent(context, FileViewerActivity::class.java).setData(uri).putExtra(FileViewerActivity.EXTRA_NAME, name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    /** \u7528\u5176\u4ed6\u5e94\u7528\u6253\u5f00:\u7cfb\u7edf\u7684\u9009\u62e9\u9762\u677f,\u6ca1\u6709\u80fd\u6253\u5f00\u7684 App \u65f6\u63d0\u793a\u4e00\u53e5\u3002 */
    fun openElsewhere(context: Context, uri: Uri, name: String) {
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeOf(context, uri))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        start(context, Intent.createChooser(intent, name), tr(R.string.viewer_no_open_app))
    }

    /** \u5206\u4eab:\u628a\u6587\u4ef6\u53d1\u7ed9\u522b\u7684 App(\u5e26\u8bfb\u53d6\u6388\u6743)\u3002 */
    fun share(context: Context, uri: Uri, name: String) {
        val intent = Intent(Intent.ACTION_SEND).setType(mimeOf(context, uri)).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        start(context, Intent.createChooser(intent, name), tr(R.string.viewer_no_share_app))
    }

    private fun mimeOf(context: Context, uri: Uri): String =
        runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: "*/*"

    private fun start(context: Context, chooser: Intent, failure: String) {
        try {
            context.startActivity(chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, failure, Toast.LENGTH_SHORT).show()
        }
    }
}
