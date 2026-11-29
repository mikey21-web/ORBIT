package com.orbit.assistant.cap.phone.shell

import com.orbit.assistant.core.device.shell.HelperLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import com.orbit.assistant.shell.IOrbitShell

/**
 * \u5185\u7f6e\u52a9\u624b\u7684\u8fde\u63a5\u3002\u52a9\u624b\u8fdb\u7a0b\u5e38\u9a7b,\u4e0d\u8ddf\u7740\u89e3\u7ed1\u7ed3\u675f:\u89e3\u7ed1\u65f6\u8ba9\u5b83\u64a4\u6389\u8fd9\u6b21\u7684\u6539\u52a8([IOrbitShell.releaseAll]),
 * \u6548\u679c\u4e0e\u670d\u52a1\u7ed3\u675f\u76f8\u540c;\u518d\u7ed1\u5b9a\u65f6\u76f4\u63a5\u7528\u624b\u91cc\u7684 Binder\u3002\u6ca1\u6709\u52a9\u624b\u65f6\u8bf7\u770b\u95e8\u72d7\u8d77\u4e00\u4e2a\u3002
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BuiltinShellConnection(hub: HelperHub, need: () -> Unit) : ShellBinding {
    // \u5355\u7ebf\u7a0b:\u64a4\u9500\u548c\u4e0b\u4e00\u6b21\u53d1\u5e03\u6309\u5148\u540e\u6267\u884c;\u64a4\u9500\u662f\u540c\u6b65 binder \u8c03\u7528,\u4e0d\u653e\u4e3b\u7ebf\u7a0b
    private val link = HelperLink(
        hub.shell,
        CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1)),
        release = { it.releaseAll() },
        need = need,
    )

    override val shell: StateFlow<IOrbitShell?> get() = link.shell
    override val dropped: StateFlow<Boolean> get() = link.dropped
    override fun bind() = link.bind()
    override fun unbind() = link.unbind()
    override fun reconnect() = link.reconnect()
}
