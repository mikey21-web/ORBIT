package com.orbit.assistant.settings.ui.models

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import com.orbit.assistant.ui.components.OrbitDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.orbit.assistant.ui.MainActivity

/** \u7b2c\u4e00\u6b21\u7528 ChatGPT \u767b\u5f55\u6210\u529f\u540e\u8bf4\u660e\u4e00\u6b21:Orbit \u91cc\u7684\u7528\u91cf\u8d70\u4f60\u7684 ChatGPT \u5957\u9910\u3002 */
@Composable
internal fun ChatGptWelcome(onDismiss: () -> Unit) {
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(ModelsCopy.CHATGPT_WELCOME_TITLE) },
        text = { Text(ModelsCopy.CHATGPT_WELCOME_BODY) },
        confirmButton = { TextButton(onDismiss) { Text(ModelsCopy.CHATGPT_GOT_IT) } },
    )
}

/**
 * \u767b\u5f55\u8981\u7528\u7684\u7cfb\u7edf\u80fd\u529b:\u6388\u6743\u9875\u7528\u7cfb\u7edf\u6d4f\u89c8\u5668\u6253\u5f00;\u56de\u8c03\u9875(\u6362\u5b8c\u4ee4\u724c\u4e4b\u540e\u624d\u7ed9\u51fa)\u5199\u6210\u529f\u6216\u5931\u8d25\u7684\u539f\u56e0,\u518d\u653e\u4e00\u4e2a\u56de\u5230 Orbit \u7684\u94fe\u63a5(intent \u94fe\u63a5,\u70b9\u4e86\u7531\u6d4f\u89c8\u5668\u6253\u5f00 Orbit);
 * \u767b\u5f55\u5b8c(\u6210\u529f\u6216\u5931\u8d25)\u628a Orbit \u5e26\u56de\u524d\u53f0\u3002\u5b89\u5353\u9650\u5236\u540e\u53f0\u6253\u5f00\u754c\u9762,\u5e26\u4e0d\u56de\u6765\u65f6\u7528\u6237\u70b9\u56de\u8c03\u9875\u7684\u94fe\u63a5\u6216\u4ece\u6700\u8fd1\u4efb\u52a1\u56de\u6765\u3002
 */
internal class AndroidSignInBrowser(private val context: Context) : SignInBrowser {
    override fun open(url: String) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, tr(R.string.chatgpt_no_browser), Toast.LENGTH_SHORT).show()
        }
    }

    override fun returnToApp() {
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        }
    }

    override fun page(failure: String?): String {
        val text = failure ?: tr(R.string.chatgpt_page_done)
        val back = "intent:#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;package=${context.packageName};end"
        return SignInPage.html(tr(R.string.chatgpt_page_title), text, tr(R.string.chatgpt_page_back), back)
    }
}

/** \u56de\u8c03\u540e\u6d4f\u89c8\u5668\u91cc\u90a3\u4e00\u9875:\u4e00\u53e5\u8bdd\u52a0\u4e00\u4e2a\u56de\u5230 App \u7684\u6309\u94ae\u3002\u6587\u5b57\u8f6c\u4e49\u540e\u653e\u8fdb\u53bb\u3002 */
internal object SignInPage {
    fun html(title: String, text: String, back: String, backUrl: String): String {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        return """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">""" +
            """<title>${esc(title)}</title><style>body{font-family:sans-serif;margin:0;padding:48px 24px;text-align:center;color:#1d1d1f;background:#fff}""" +
            """p{font-size:17px;line-height:1.5}a{display:inline-block;margin-top:16px;padding:12px 28px;border-radius:999px;background:#1d1d1f;""" +
            """color:#fff;text-decoration:none;font-size:16px}</style></head><body><p>${esc(text)}</p><a href="${esc(backUrl)}">${esc(back)}</a></body></html>"""
    }
}
