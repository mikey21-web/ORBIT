package com.orbit.assistant.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.speech.RecognitionService

/**
 * \u5728\u8bc6\u522b\u671f\u95f4\u4fdd\u6301\u4e00\u4efd\u516c\u5f00\u7684\u670d\u52a1\u8fde\u63a5,\u8ba9\u8bc6\u522b\u670d\u52a1\u80fd\u591f\u4f7f\u7528\u8c03\u7528\u65b9\u7684\u524d\u53f0\u80fd\u529b\u3002
 * \u8fd9\u91cc\u53ea\u7b49\u8fde\u63a5\u901a\u77e5,\u4e0d\u8c03\u7528\u670d\u52a1\u7684 Binder \u534f\u8bae;\u8bc6\u522b\u672c\u8eab\u4ecd\u4ea4\u7ed9 SpeechRecognizer\u3002
 */
internal class SpeechServiceLease(
    private val binder: Binder,
    private val onReady: () -> Unit,
    private val onUnavailable: () -> Unit,
) : AutoCloseable {
    /** \u5e73\u53f0\u8fde\u63a5\u7684\u8584\u63a5\u53e3;\u751f\u547d\u5468\u671f\u53ef\u4ee5\u4e0d\u4f9d\u8d56\u7cfb\u7edf\u5bf9\u8c61\u6d4b\u8bd5\u3002 */
    interface Binder {
        fun bind(onConnected: () -> Unit, onUnavailable: () -> Unit): Boolean
        fun unbind()
    }

    private val lock = Any()
    private var started = false
    private var binding = false
    private var accepted = false
    private var closed = false
    private var unbound = false
    private var ready = false
    private var pendingReady = false
    private var pendingUnavailable = false

    /**
     * \u6bcf\u4efd\u8fde\u63a5\u53ea\u53d1\u8d77\u4e00\u6b21\u3002false \u8868\u793a\u6ca1\u6709\u7ed1\u4e0a,\u7531\u8c03\u7528\u65b9\u4f7f\u7528\u666e\u901a\u8bc6\u522b\u8def\u5f84,\u8fd9\u91cc\u4e0d\u53e6\u53d1\u5931\u6548\u901a\u77e5\u3002
     * bind \u5185\u540c\u6b65\u5230\u6765\u7684\u56de\u8c03\u7b49\u5b83\u8fd4\u56de\u6210\u529f\u540e\u518d\u4ea4\u7ed9\u8c03\u7528\u65b9,\u907f\u514d\u5931\u8d25\u7684\u7ed1\u5b9a\u5148\u542f\u52a8\u8bc6\u522b\u3002
     */
    fun start(): Boolean {
        synchronized(lock) {
            if (closed) return false
            if (started) return binding || accepted
            started = true
            binding = true
        }
        val bound = try {
            binder.bind(::connected, ::unavailable)
        } catch (_: Exception) {
            false
        }
        val cleanup = synchronized(lock) {
            binding = false
            accepted = bound
            if (!bound) closed = true
            closed && takeUnbind()
        }
        if (cleanup) unbindQuietly()
        if (bound) {
            val failed = synchronized(lock) { pendingUnavailable }
            if (failed) unavailable() else {
                val notifyReady = synchronized(lock) { pendingReady }
                if (notifyReady) connected()
            }
        }
        return bound
    }

    private fun connected() = synchronized(lock) {
        if (closed || pendingUnavailable || ready) return@synchronized
        if (binding) {
            pendingReady = true
            return@synchronized
        }
        ready = true
        // \u56de\u8c03\u548c close \u4e32\u884c;\u8c03\u7528\u65b9\u5728\u56de\u8c03\u91cc close \u4e5f\u53ef\u4ee5\u91cd\u5165\u3002
        try {
            onReady()
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    private fun unavailable() {
        val cleanup = synchronized(lock) {
            if (closed) return
            if (binding) {
                pendingUnavailable = true
                return
            }
            closed = true
            takeUnbind()
        }
        if (cleanup) unbindQuietly()
        onUnavailable()
    }

    override fun close() {
        val cleanup = synchronized(lock) {
            if (closed) return
            closed = true
            // bind \u8fd8\u6ca1\u8fd4\u56de\u65f6\u4e0d\u80fd\u63d0\u524d\u89e3\u7ed1:\u5b83\u53ef\u80fd\u5c1a\u672a\u767b\u8bb0\u8fde\u63a5\u3002\u8fd4\u56de\u540e\u7531 start \u8865\u505a\u3002
            takeUnbind()
        }
        if (cleanup) unbindQuietly()
    }

    /** \u53ea\u5728\u9501\u5185\u8c03\u7528;\u5f00\u59cb\u8fc7\u7684\u7ed1\u5b9a\u5373\u4f7f\u8fd4\u56de false \u6216\u629b\u9519,\u4e5f\u6e05\u4e00\u6b21\u8fde\u63a5\u767b\u8bb0\u3002 */
    private fun takeUnbind(): Boolean {
        if (!started || binding || unbound) return false
        unbound = true
        return true
    }

    private fun unbindQuietly() {
        try {
            binder.unbind()
        } catch (_: Exception) {
            // \u6ca1\u6709\u767b\u8bb0\u6210\u529f\u3001\u670d\u52a1\u5df2\u7ecf\u6d88\u5931\u7b49\u60c5\u5f62\u4e5f\u7b97\u6536\u62fe\u5b8c\u4e86,\u4e0d\u91cd\u590d\u89e3\u7ed1\u3002
        }
    }

    companion object {
        /** \u4ec5\u7ed9\u8c03\u7528\u65b9\u672c\u6765\u5c31\u6709\u6743\u7ed1\u5b9a\u7684\u516c\u5f00\u670d\u52a1\u6301\u6709\u8fde\u63a5;\u4e0d\u7533\u8bf7\u6743\u9650,\u4e0d\u66f4\u6539\u7cfb\u7edf\u914d\u7f6e\u3002 */
        fun forService(
            context: Context,
            service: ComponentName,
            onReady: () -> Unit,
            onUnavailable: () -> Unit,
        ): SpeechServiceLease? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            return try {
                val app = context.applicationContext
                val info = app.packageManager.getServiceInfo(service, 0)
                if (!info.exported) return null
                val permission = info.permission
                if (!permission.isNullOrEmpty() && app.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return null
                SpeechServiceLease(ServiceBinder(app, service), onReady, onUnavailable)
            } catch (_: Exception) {
                null
            }
        }
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.R)
    private class ServiceBinder(private val context: Context, private val service: ComponentName) : Binder {
        private var connected: (() -> Unit)? = null
        private var unavailable: (() -> Unit)? = null
        private val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) { connected?.invoke() }
            override fun onServiceDisconnected(name: ComponentName?) { unavailable?.invoke() }
            override fun onNullBinding(name: ComponentName?) { unavailable?.invoke() }
            override fun onBindingDied(name: ComponentName?) { unavailable?.invoke() }
        }

        override fun bind(onConnected: () -> Unit, onUnavailable: () -> Unit): Boolean {
            connected = onConnected
            unavailable = onUnavailable
            return context.bindService(Intent(RecognitionService.SERVICE_INTERFACE).setComponent(service), connection,
                Context.BIND_AUTO_CREATE or Context.BIND_INCLUDE_CAPABILITIES)
        }

        override fun unbind() {
            // \u5373\u4f7f\u7cfb\u7edf\u7684\u89e3\u7ed1\u629b\u9519,\u4e5f\u4e0d\u8ba9\u8fdf\u5230\u56de\u8c03\u518d\u6301\u6709\u4f1a\u8bdd\u3002
            connected = null
            unavailable = null
            context.unbindService(connection)
        }
    }
}
