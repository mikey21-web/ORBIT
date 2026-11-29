package com.orbit.assistant.ui.terminal

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.cap.sandbox.WorkspaceKey
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.animationsOff
import com.orbit.assistant.ui.theme.appearanceDark
import com.orbit.assistant.ui.theme.systemBarsFor

/**
 * \u7528\u6237\u7ec8\u7aef:\u4e00\u4e2a\u72ec\u7acb\u9875\u9762,\u91cc\u9762\u662f\u8fd9\u4e2a\u5bf9\u8bdd\u5de5\u4f5c\u533a\u7684 shell\u3002\u4e0d\u7ecf\u8fc7\u6a21\u578b,\u4e0d\u5199\u8fd0\u884c\u8bb0\u5f55;
 * \u79bb\u5f00\u9875\u9762\u4e0d\u4f1a\u7ed3\u675f\u4f1a\u8bdd(\u8f6c\u5c4f\u3001\u6309 Home \u518d\u56de\u6765\u90fd\u8fd8\u5728),\u8fdb\u7a0b\u88ab\u6740\u65f6\u968f App \u4e00\u8d77\u7ed3\u675f\u3002
 */
class TerminalActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val conversationId = intent.getStringExtra(EXTRA_CONVERSATION)
        val workspaceKey = intent.getStringExtra(EXTRA_WORKSPACE)?.let(WorkspaceKey::parse)
        if (conversationId == null && workspaceKey == null) { finish(); return }
        val title = intent.getStringExtra(EXTRA_TITLE)
        val app = applicationContext as OrbitApp
        setContent {
            val dark = appearanceDark()
            LaunchedEffect(dark) { systemBarsFor(dark) }
            OrbitTheme(dark = dark, reduceMotion = animationsOff(this)) {
                TerminalRoute(app, conversationId, workspaceKey, title, onDone = ::finish)
            }
        }
    }

    companion object {
        const val EXTRA_CONVERSATION = "conversationId"
        const val EXTRA_WORKSPACE = "workspaceKey"
        const val EXTRA_TITLE = "title"
    }
}

/** \u4ece\u5bf9\u8bdd\u83dc\u5355\u6216\u8bbe\u7f6e\u91cc\u7684\u5de5\u4f5c\u533a\u884c\u6253\u5f00\u7ec8\u7aef\u3002 */
object TerminalLauncher {
    fun open(context: Context, conversationId: String, title: String?) {
        val intent = Intent(context, TerminalActivity::class.java)
            .putExtra(TerminalActivity.EXTRA_CONVERSATION, conversationId)
            .putExtra(TerminalActivity.EXTRA_TITLE, title)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun openWorkspace(context: Context, workspace: WorkspaceKey, title: String?) {
        val intent = Intent(context, TerminalActivity::class.java)
            .putExtra(TerminalActivity.EXTRA_WORKSPACE, workspace.wire)
            .putExtra(TerminalActivity.EXTRA_TITLE, title)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
