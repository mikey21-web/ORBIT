package com.orbit.assistant.task

import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.RunOrigin
import com.orbit.assistant.wechat.WechatChannel

/**
 * \u5f00\u8dd1\u65f6\u4e3a\u5b9a\u65f6\u4efb\u52a1\u3001\u5df2\u6388\u6743\u7684\u5fae\u4fe1\u4efb\u52a1\u3001\u6216\u672c\u673a\u5f00\u5173\u5f00\u7740\u7684\u754c\u9762\u4efb\u52a1\u63d0\u4f9b\u89e3\u9501\uff1b\u5b9e\u9645\u89e3\u9501\u65f6\u4ecd\u91cd\u65b0\u8bfb\u53d6\u5bf9\u5e94\u6388\u6743\u3002
 * \u5176\u4ed6\u6765\u6e90(MCP\u3001\u5b50\u4efb\u52a1)\u6c38\u8fdc\u62ff\u4e0d\u5230\u89e3\u9501\u6388\u6743\u3002
 */
internal fun taskUnlockAuthorization(
    origin: RunOrigin,
    peer: ChannelPeer?,
    localUnlockEnabled: () -> Boolean = { false },
    canUnlockWechat: (ChannelPeer?) -> Boolean,
): (() -> Boolean)? = when {
    origin == RunOrigin.Trigger -> ({ true })
    origin == RunOrigin.Channel && peer?.channelId == WechatChannel.ID && canUnlockWechat(peer) ->
        ({ canUnlockWechat(peer) })
    origin == RunOrigin.Ui && localUnlockEnabled() -> ({ localUnlockEnabled() })
    else -> null
}
