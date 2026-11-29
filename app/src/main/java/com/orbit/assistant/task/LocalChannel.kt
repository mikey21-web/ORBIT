package com.orbit.assistant.task

import com.orbit.assistant.core.run.Channel
import com.orbit.assistant.core.run.ChannelInput
import com.orbit.assistant.core.run.ChannelInputSink
import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.Delivery
import com.orbit.assistant.core.run.SendOutcome

/** \u624b\u673a\u4e0a\u7684\u4efb\u52a1\u5361\u7247\u548c\u901a\u77e5\uff1a\u4efb\u52a1\u670d\u52a1\u4ecd\u7ed8\u5236\u73b0\u6709\u754c\u9762\uff0c\u6b64\u9002\u914d\u5668\u627f\u63a5\u9001\u8fbe\u8d26\u672c\u3002 */
class LocalChannel(private val deliverLocal: suspend (ChannelPeer, Delivery) -> SendOutcome) : Channel {
    override val id = ID
    override val confirms = true
    private var sink: ChannelInputSink? = null

    override fun start(sink: ChannelInputSink): AutoCloseable {
        this.sink = sink
        return AutoCloseable { if (this.sink === sink) this.sink = null }
    }

    override suspend fun send(peer: ChannelPeer, delivery: Delivery): SendOutcome =
        if (delivery is Delivery.Image) SendOutcome.Failed else deliverLocal(peer, delivery)
    suspend fun receive(input: ChannelInput) { sink?.receive(input) }

    companion object { const val ID = "local" }
}
