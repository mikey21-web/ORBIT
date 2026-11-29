package com.orbit.assistant.wechat

import com.orbit.assistant.OrbitApp
import com.orbit.assistant.core.run.Channel
import com.orbit.assistant.core.run.Delivery
import com.orbit.assistant.core.run.DeliveryState
import com.orbit.assistant.core.run.Outbox
import com.orbit.assistant.core.cap.wechat.WechatAccount
import com.orbit.assistant.core.cap.wechat.WechatOwnerPort
import com.orbit.assistant.core.cap.wechat.WechatOwnerResult
import java.security.MessageDigest

/**
 * \u673a\u4e3b\u7ed3\u679c\u63a8\u9001\u7684\u51fa\u53e3:\u6784\u9020\u65f6\u5feb\u7167\u8d26\u53f7\u4e0e\u6295\u9012\u76ee\u6807,\u53d1\u9001\u65f6\u91cd\u8bfb\u6bd4\u5bf9——\u8fd0\u884c\u4e2d\u9014\u6362\u7ed1\u3001\u505c\u7528\u6216\u7ebf\u7a0b\u5931\u6548\u90fd\u5224
 * \u4e0d\u53ef\u7528\u4e14\u4e00\u6b21\u90fd\u4e0d\u53d1\u3002\u6295\u9012\u7ecf [Outbox]:\u540c\u4e00\u8fd0\u884c\u540c\u4e00\u6bb5\u6587\u672c\u53ea\u53d1\u4e00\u6b21,\u7ed3\u5c40\u4e0d\u660e\u4e5f\u4e0d\u81ea\u52a8\u91cd\u53d1\u3002
 */
class AndroidWechatOwnerPort internal constructor(
    private val store: WechatStore,
    private val channel: Channel,
    private val outbox: Outbox,
    private val runKey: String,
) : WechatOwnerPort {
    constructor(app: OrbitApp, runKey: String) : this(app.wechat.store, app.wechat.channel, app.outbox, runKey)

    private val expectedAccount: WechatAccount? = store.account()
    private val expectedPeer = store.boundOwnerPeer()

    override suspend fun send(text: String): WechatOwnerResult {
        val account = expectedAccount
        val peer = expectedPeer
        if (account == null || peer == null) {
            return WechatOwnerResult(WechatOwnerResult.Status.Unavailable,
                "No WeChat chat is bound to the owner; nothing was sent.")
        }
        if (store.account() != account || store.boundOwnerPeer() != peer) {
            return WechatOwnerResult(WechatOwnerResult.Status.Unavailable,
                "The WeChat binding changed or was paused during this run; nothing was sent.")
        }
        val id = "owner-send:$runKey:${sha256(peer.threadId + text)}"
        val record = outbox.deliver(channel, peer, Delivery.Result(id, peer.threadId, text))
        return when (record.state) {
            DeliveryState.Delivered -> WechatOwnerResult(WechatOwnerResult.Status.Delivered)
            DeliveryState.Uncertain -> WechatOwnerResult(WechatOwnerResult.Status.Uncertain,
                "The message was handed to the channel but delivery was not confirmed; it was not resent.")
            else -> WechatOwnerResult(WechatOwnerResult.Status.Failed,
                "The WeChat channel did not accept the message.")
        }
    }

    private companion object {
        fun sha256(text: String): String = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }.take(16)
    }
}
