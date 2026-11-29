package com.orbit.assistant.calls

import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.orbit.assistant.OrbitApp

/** \u8bf7\u793a\u4e3b\u4eba\u7684\u901a\u77e5\u91cc\u300c\u56de\u590d\u300d\u7684\u843d\u70b9:\u6e05\u5355\u91cc\u6ce8\u518c\u3001\u4e0d\u5bfc\u51fa;\u56de\u590d\u539f\u6587\u4ea4\u7ed9 [OwnerAskNotifier.deliver]\u3002 */
class OwnerReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != OwnerAskNotifier.ACTION_REPLY) return
        val app = context.applicationContext as? OrbitApp ?: return
        val reply = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(OwnerAskNotifier.KEY_REPLY)?.toString()
        OwnerAskNotifier.deliver(app, app.ownerQuestions, intent.getStringExtra(OwnerAskNotifier.EXTRA_TOKEN), reply,
            intent.getStringExtra(OwnerAskNotifier.EXTRA_CONVERSATION))
    }
}
