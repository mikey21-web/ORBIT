package com.orbit.assistant.wechat

import android.util.Log
import com.orbit.assistant.core.agent.AttachmentLines
import com.orbit.assistant.core.run.Channel
import com.orbit.assistant.core.run.ChannelInput
import com.orbit.assistant.core.run.ChannelInputSink
import com.orbit.assistant.core.run.ChannelPeer
import com.orbit.assistant.core.run.Delivery
import com.orbit.assistant.core.run.SendOutcome
import com.orbit.assistant.core.cap.wechat.WechatApi
import com.orbit.assistant.core.cap.wechat.WechatApiException
import com.orbit.assistant.core.cap.wechat.WechatAccount
import com.orbit.assistant.core.cap.wechat.WechatUserContent
import com.orbit.assistant.core.cap.wechat.WechatUpdates
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/** \u5fae\u4fe1\u53ea\u9002\u914d\u6536\u53d1\uff1b\u4e3b\u4eba\u6821\u9a8c\u3001\u63d0\u95ee\u8def\u7531\u548c\u4efb\u52a1\u6267\u884c\u90fd\u5728\u901a\u7528\u6e20\u9053\u5c42\u3002 */
class WechatChannel(
    private val store: WechatStore,
    private val api: WechatApi,
    private val activeAsk: (String) -> Delivery.Ask? = { null },
    private val log: (String) -> Unit = { Log.i(TAG, it) },
    private val imageFiles: WechatImageFiles? = null,
    private val imageFailureText: () -> String = { "The images could not be received. No task was started. Please resend fewer or smaller images." },
    private val reportImageFailure: (suspend (ChannelPeer, Delivery.Notice) -> Unit)? = null,
) : Channel {
    override val id = ID
    override val confirms = false
    override val supportsImages = true
    @Volatile private var sink: ChannelInputSink? = null
    private val pollLock = Mutex()

    override fun isAlive(peer: ChannelPeer): Boolean {
        return store.accepts(peer)
    }

    override fun start(sink: ChannelInputSink): AutoCloseable {
        this.sink = sink
        return AutoCloseable { if (this.sink === sink) this.sink = null }
    }

    override fun acknowledge(messageId: String) = store.acknowledge(messageId)

    override suspend fun send(peer: ChannelPeer, delivery: Delivery): SendOutcome {
        if (peer.channelId != id || !isAlive(peer)) return SendOutcome.Failed
        val account = store.account() ?: return SendOutcome.Failed
        if (delivery is Delivery.Image) return sendImage(account, peer, delivery)
        val text = when (delivery) {
            is Delivery.Ask -> delivery.text
            is Delivery.Result -> delivery.text
            is Delivery.Notice -> delivery.text
            is Delivery.Progress -> delivery.text
            is Delivery.Image -> error("handled above")
        }
        return withContext(Dispatchers.IO) {
            val started = System.nanoTime()
            val outcome = try {
                // \u4e0e\u56fe\u7247\u8def\u5f84\u540c\u6b3e\u590d\u67e5:\u6392\u961f\u5230\u771f\u6b63\u8c03 API \u4e4b\u95f4\u6682\u505c\u6216\u6362\u7ed1,\u65e7\u6295\u9012\u4e0d\u80fd\u53d1\u51fa\u3002
                if (!store.accepts(peer, account)) return@withContext SendOutcome.Failed
                api.sendText(account, peer.peerId, delivery.id, text, store.contextToken(peer.peerId))
                SendOutcome.Delivered
            } catch (e: CancellationException) {
                throw e
            } catch (_: WechatApiException) {
                SendOutcome.Failed
            } catch (_: IOException) {
                SendOutcome.Uncertain
            }
            log("${delivery::class.simpleName} send $outcome in ${(System.nanoTime() - started) / 1_000_000} ms")
            outcome
        }
    }

    private suspend fun sendImage(account: WechatAccount, peer: ChannelPeer, delivery: Delivery.Image): SendOutcome =
        withContext(Dispatchers.IO) {
            val files = imageFiles ?: return@withContext SendOutcome.Failed
            // Nothing is visible in the chat until sendImage. An upload failure is a definite failure.
            val uploaded = try {
                val bytes = files.read(delivery)
                if (!store.accepts(peer, account)) return@withContext SendOutcome.Failed
                api.uploadImage(account, peer.peerId, bytes)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { return@withContext SendOutcome.Failed }
            // Uploads may take time. Never send a completed old upload after pause/unbind/rebinding.
            if (!store.accepts(peer, account)) return@withContext SendOutcome.Failed
            try {
                api.sendImage(account, peer.peerId, delivery.id, uploaded, store.contextToken(peer.peerId))
                SendOutcome.Delivered
            } catch (e: CancellationException) { throw e }
            catch (_: WechatApiException) { SendOutcome.Failed }
            catch (_: IOException) { SendOutcome.Uncertain }
        }

    /** \u5148\u8865\u4ea4\u4e0a\u6b21\u672a\u767b\u8bb0\u7684\u6d88\u606f\uff0c\u518d\u53d6\u65b0\u6d88\u606f\uff1b\u4efb\u52a1\u767b\u8bb0\u5904\u505a\u6700\u7ec8\u5e42\u7b49\u3002 */
    suspend fun pollOnce(): WechatUpdates? = pollLock.withLock {
        val input = sink ?: return@withLock null
        val account = store.account()?.takeIf { store.enabled() } ?: return@withLock null
        store.pending().forEach { pending ->
            if (!current(account, input) || !store.accepts(pending.peer, account)) return@withLock null
            dispatchPending(pending, account, input)
        }
        val updates = api.updatesCancellable(account, store.cursor())
        // \u6362\u7ed1\u6216\u505c\u6b62\u540e\uff0c\u65e7\u8bf7\u6c42\u7684\u7ed3\u679c\u4e0d\u80fd\u518d\u5199\u5165\u65b0\u4f1a\u8bdd\uff0c\u4e5f\u4e0d\u80fd\u63a8\u8fdb\u65b0\u8d26\u53f7\u7684\u6e38\u6807\u3002
        if (store.account() != account || sink !== input || !store.enabled()) return@withLock null
        updates.msgs.forEach { message ->
            val owner = account.ownerId
            if (message.fromUserId != owner) return@forEach
            val content = message.userContent() ?: return@forEach
            val messageId = message.serverMessageId() ?: return@forEach
            val peer = store.messagePeer(account, message.contextToken) ?: return@withLock null
            // Check before downloading/importing: replay must reuse the journal's workspace paths.
            if (store.hasMessage(messageId)) return@forEach
            if (store.account() != account || sink !== input || !store.enabled()) return@withLock null
            val askId = activeInputAskId(peer.threadId)
            val images = resolveImages(content, peer, account)
            if (images != null && images.isEmpty()) {
                if (content.text.isBlank()) return@forEach
                store.journal(messageId, peer, content.text, askId, expectedAccount = account,
                    requireMatchingAsk = false, sourceImages = emptyList())
            } else {
                try {
                    if (images == null) throw IOException("The original quoted message is unavailable")
                    val files = imageFiles ?: throw IOException("Image storage unavailable")
                    files.receive(peer, images) { stored ->
                        if (!current(account, input)) return@receive false
                        if (askId != null && activeInputAskId(peer.threadId) != askId) {
                            store.acknowledge(messageId, account)
                            return@receive false
                        }
                        val text = AttachmentLines.composeBytes(content.text, stored.map { it.path to it.bytes })
                        store.journal(messageId, peer, text, askId, expectedAccount = account,
                            requireMatchingAsk = askId != null,
                            sourceImages = if (content.images.isEmpty()) emptyList() else stored)
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    if (!current(account, input)) return@withLock null
                    store.journal(messageId, peer, imageFailureText(), imageFailure = true, expectedAccount = account)
                }
            }
            if (!current(account, input)) return@withLock null
            store.pending().firstOrNull { it.messageId == messageId }?.let { dispatchPending(it, account, input) }
        }
        if (updates.cursor.isNotEmpty() && current(account, input)) store.saveCursor(updates.cursor, account)
        updates
    }

    /** An unresolved quote must never launch its caption with a guessed attachment. */
    private fun resolveImages(content: WechatUserContent, peer: ChannelPeer, account: WechatAccount): List<WechatImageSource>? {
        if (content.references.isEmpty()) return content.images.map(::DownloadWechatImage)
        return content.references.flatMap { ref ->
            val item = ref.item
            val inline = item?.imageItem
            val media = inline?.media
            when {
                item != null && item.type != 0 && item.type != 2 -> emptyList()
                inline != null && (!media?.fullUrl.isNullOrBlank() || !media?.encryptQueryParam.isNullOrBlank()) ->
                    listOf(DownloadWechatImage(inline))
                else -> ref.targetId()?.let { store.sourceImages(peer, account, it) }
                    ?: return null
            }
        }
    }

    private fun current(account: WechatAccount, input: ChannelInputSink) =
        store.account() == account && sink === input && store.enabled()

    private fun activeInputAskId(threadId: String): String? =
        activeAsk(threadId)?.takeIf { it.kind == Delivery.Ask.Kind.Input }?.askId

    private suspend fun dispatchPending(pending: PendingWechatMessage, account: WechatAccount, input: ChannelInputSink) {
        if (!current(account, input) || !store.accepts(pending.peer, account)) return
        if (pending.imageFailure) {
            val notice = Delivery.Notice("wechat:image-failed:${pending.peer.threadId}:${pending.messageId}",
                pending.peer.threadId, pending.text)
            if (reportImageFailure != null) reportImageFailure.invoke(pending.peer, notice) else send(pending.peer, notice)
            if (current(account, input)) store.acknowledge(pending.messageId, account)
        } else {
            val requireMatchingAsk = pending.requireMatchingAsk ?: (pending.replyToAskId != null &&
                AttachmentLines.parse(pending.text).files.any { (path, _) -> LEGACY_IMAGE_PATH.matches(path) })
            input.receive(ChannelInput.Text(pending.peer, pending.messageId, pending.text,
                pending.replyToAskId, requireMatchingAsk))
        }
    }

    companion object {
        const val ID = "wechat"
        private const val TAG = "OrbitWechat"
        private val LEGACY_IMAGE_PATH = Regex("""/workspace/inbox/wechat-\d+(?: \(\d+\))?\.(?:png|jpe?g|gif|webp)""")
    }
}
