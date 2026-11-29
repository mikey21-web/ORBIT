package com.orbit.assistant.teach

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.orbit.assistant.OrbitApp

/** \u901a\u77e5\u4e0a\u7684\u6682\u505c\u3001\u7ee7\u7eed\u3001\u7ed3\u675f\u3001\u653e\u5f03\u3002 */
class TeachReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? OrbitApp ?: return
        if (!app.teachReady) return
        when (intent.action) {
            TeachNotifier.PAUSE -> app.teach.pause()
            TeachNotifier.RESUME -> app.teach.resume()
            TeachNotifier.END -> app.teach.end()
            TeachNotifier.DISCARD -> app.teach.discard()
        }
    }
}
