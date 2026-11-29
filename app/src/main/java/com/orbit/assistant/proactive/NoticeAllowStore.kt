package com.orbit.assistant.proactive

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.*

/**
 * \u4e3b\u52a8\u80fd\u529b\u8bfb\u54ea\u4e9b App \u7684\u901a\u77e5:\u5305\u540d\u767d\u540d\u5355,\u81ea\u5df1\u4e00\u4e2a JSON \u6587\u4ef6,\u6574\u4efd\u539f\u5b50\u66ff\u6362\u3002\u9ed8\u8ba4\u7a7a:\u4e00\u4e2a\u90fd\u4e0d\u8bfb\u3002
 *
 * \u6587\u4ef6\u8bfb\u4e0d\u51fa\u6765(\u574f\u4e86\u3001\u662f\u66f4\u65b0\u7684\u7248\u672c\u5199\u7684)\u6309\u7a7a\u7684\u7b97——\u5b81\u53ef\u5c11\u8bfb;\u4f46\u8fd9\u4e0d\u7b49\u4e8e\u7528\u6237\u4e00\u4e2a\u90fd\u6ca1\u9009:[readable] \u8fd9\u65f6\u4e3a false,
 * \u522b\u5904\u4e0d\u80fd\u51ed\u8fd9\u4efd\u7a7a\u540d\u5355\u53bb\u5220\u5df2\u7ecf\u6512\u4e0b\u7684\u4e1c\u897f(\u89c1 LearnRunner.poke)\u3002\u7528\u6237\u4e0b\u4e00\u6b21\u6539\u540d\u5355\u65f6\u7167\u5e38\u5199,\u4e4b\u540e\u5c31\u8bfb\u5f97\u51fa\u6765\u4e86\u3002
 *
 * \u5199\u4e0d\u4e0b\u53bb(\u5b58\u50a8\u6ee1\u4e86\u4e4b\u7c7b)\u65f6\u5f80\u5c11\u8bfb\u7684\u4e00\u8fb9\u9760:\u53bb\u6389\u4e00\u4e2a App \u7167\u6837\u5728\u5185\u5b58\u91cc\u751f\u6548(\u8fd9\u6b21\u8fd0\u884c\u91cc\u4e0d\u518d\u8bfb\u5b83),\u52a0\u4e00\u4e2a App \u4e0d\u751f\u6548;
 * \u4e24\u79cd\u90fd\u5982\u5b9e\u8bf4\u6ca1\u5b58\u4e0b\u6765([setAllowed] \u8fd4\u56de false),\u4e0d\u629b\u51fa\u53bb\u3002\u6ca1\u5b58\u4e0b\u6765\u7684\u300c\u53bb\u6389\u300d\u91cd\u542f\u540e\u8981\u8865\u505a,\u89c1 [AllowEdits]\u3002
 */
class NoticeAllowStore(private val file: File) {
    /** \u540d\u5355\u662f\u4e0d\u662f\u771f\u7684\u8bfb\u51fa\u6765\u4e86(\u6ca1\u6709\u6587\u4ef6\u7b97\u8bfb\u51fa\u6765\u4e86:\u5c31\u662f\u7a7a\u7684)\u3002 */
    @Volatile var readable: Boolean = true
        private set

    private val mutable = MutableStateFlow(load())
    val state: StateFlow<Set<String>> = mutable.asStateFlow()

    fun current(): Set<String> = mutable.value

    /**
     * \u5185\u5b58\u91cc\u7684\u540d\u5355\u6bd4\u6587\u4ef6\u91cc\u7684\u5c11(\u6709\u300c\u53bb\u6389\u300d\u6ca1\u5b58\u4e0b\u6765):\u4e0b\u6b21\u6539\u540d\u5355\u65f6\u4e0d\u7ba1\u53d8\u6ca1\u53d8\u90fd\u518d\u5199\u4e00\u904d\u3002
     * \u9875\u9762\u770b\u8fd9\u4e2a\u63d0\u793a\u7528\u6237\u518d\u9009\u4e00\u6b21——\u53ea\u8981\u8fd8\u6ca1\u5199\u6210\u5c31\u4e00\u76f4\u63d0\u793a,\u4e0d\u770b\u6700\u8fd1\u90a3\u4e00\u6b21\u6539\u52a8\u6210\u6ca1\u6210\u3002
     */
    @Volatile var dirty = false
        private set

    /**
     * \u8bfb\u4e0d\u8bfb\u8fd9\u4e2a App \u7684\u901a\u77e5\u3002\u8fd4\u56de\u662f\u4e0d\u662f\u5df2\u7ecf\u5b58\u4e0b\u6765\u4e86(\u540d\u5355\u672c\u6765\u5c31\u662f\u8fd9\u6837\u3001\u6587\u4ef6\u4e5f\u5bf9\u5f97\u4e0a\u7684,\u4e0d\u7528\u5199,\u7b97\u5b58\u4e0b\u6765\u4e86)\u3002
     * \u6ca1\u5b58\u4e0b\u6765\u65f6:\u53bb\u6389\u7684\u7167\u6837\u5728\u5185\u5b58\u91cc\u53bb\u6389,\u52a0\u7684\u4e0d\u52a0(\u8fd9\u4e2a App \u672c\u6765\u5c31\u5728\u540d\u5355\u91cc\u7684\u4e0d\u53d7\u5f71\u54cd,\u4ecd\u7b97\u6210)\u3002
     */
    @Synchronized fun setAllowed(pkg: String, allowed: Boolean): Boolean {
        val now = current()
        val next = if (allowed) now + pkg else now - pkg
        if (next == now && !dirty) return true
        if (persist(next)) return true
        if (!allowed) {
            mutable.value = next
            dirty = true
            return false
        }
        // \u6ca1\u5199\u6210\u7684\u53ea\u662f\u8865\u5199\u522b\u7684 App \u7684\u300c\u53bb\u6389\u300d:\u8fd9\u4e2a App \u672c\u6765\u5c31\u5728\u540d\u5355\u91cc,\u6587\u4ef6\u91cc\u4e5f\u5728
        return next == now
    }

    @Synchronized fun clear(): Boolean {
        if (persist(emptySet())) return true
        mutable.value = emptySet()
        dirty = true
        return false
    }

    /** \u6574\u4efd\u5199\u4e0b\u53bb;\u6210\u4e86\u624d\u6362\u5185\u5b58\u91cc\u7684\u90a3\u4efd\u3002\u5199\u4e0d\u4e0b\u53bb(\u5b58\u50a8\u6ee1\u4e86\u3001\u76ee\u5f55\u4e0d\u53ef\u5199)\u8fd4\u56de false,\u5185\u5b58\u91cc\u7684\u4e0d\u52a8\u3002 */
    private fun persist(next: Set<String>): Boolean {
        try {
            file.parentFile?.mkdirs()
            val json = buildJsonObject {
                put("version", 1)
                put("allowed", JsonArray(next.sorted().map(::JsonPrimitive)))
            }
            val tmp = File(file.parentFile, file.name + ".tmp")
            // \u5148\u843d\u76d8\u518d\u66ff\u6362:\u65ad\u7535\u540e\u4e0d\u4f1a\u7559\u4e0b\u4e00\u4e2a\u7a7a\u6587\u4ef6\u9876\u66ff\u539f\u6765\u7684\u540d\u5355
            java.io.FileOutputStream(tmp).use { out ->
                out.write(json.toString().toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: java.io.IOException) {
            return false
        } catch (e: SecurityException) {
            return false
        }
        readable = true
        dirty = false
        mutable.value = next
        return true
    }

    private fun load(): Set<String> {
        if (!file.exists()) return emptySet()
        return runCatching {
            val o = Json.parseToJsonElement(file.readText()).jsonObject
            require(o["version"]?.jsonPrimitive?.int == 1)
            o.getValue("allowed").jsonArray.map { it.jsonPrimitive.content }.toSet()
        }.getOrElse {
            readable = false
            emptySet()
        }
    }
}

/** \u7528\u6237\u9009\u4e86\u300c\u4e0d\u8bfb\u300d\u3001\u540d\u5355\u6587\u4ef6\u5374\u6ca1\u5199\u6210\u7684 App(\u53ea\u6709\u5305\u540d):\u5b58\u5728\u504f\u597d\u91cc,\u91cd\u542f\u540e\u5148\u7167\u529e\u3002 */
interface AllowRevokes {
    var allowRevoked: Set<String>
}

/**
 * \u6539\u540d\u5355\u7684\u4e24\u6b65:\u5199\u540d\u5355\u6587\u4ef6;\u300c\u4e0d\u8bfb\u300d\u6ca1\u5199\u6210\u65f6\u628a\u8fd9\u4e2a App \u8bb0\u8fdb [AllowRevokes]\u3002
 * \u4e0d\u8bb0\u7684\u8bdd,\u8fd9\u6b21\u8fd0\u884c\u91cc\u662f\u4e0d\u8bfb\u4e86,\u53ef\u6587\u4ef6\u91cc\u8fd8\u7559\u7740\u5b83,\u8fdb\u7a0b\u4e00\u91cd\u542f\u53c8\u8bfb\u8d77\u6765,\u7528\u6237\u5e76\u4e0d\u77e5\u9053\u3002
 *
 * \u8fd9\u4e00\u8bb0\u53ea\u662f\u5c3d\u529b\u800c\u4e3a:\u540d\u5355\u5199\u4e0d\u4e0b\u53bb\u591a\u534a\u662f\u5b58\u50a8\u6ee1\u4e86,\u90a3\u65f6\u504f\u597d\u591a\u534a\u4e5f\u5199\u4e0d\u4e0b\u53bb(\u5199\u6ca1\u5199\u6210\u8fd9\u91cc\u4e0d\u77e5\u9053)\u3002
 * \u771f\u6b63\u515c\u5e95\u7684\u662f\u9875\u9762\u4e0a\u90a3\u53e5\u300c\u6ca1\u5b58\u4e0b\u6765,\u8bf7\u518d\u9009\u4e00\u6b21\u300d——\u53ea\u8981\u540d\u5355\u8fd8\u6ca1\u5199\u6210\u5c31\u4e00\u76f4\u5728([NoticeAllowStore.dirty])\u3002
 */
internal object AllowEdits {
    /** \u8bfb\u4e0d\u8bfb\u8fd9\u4e2a App:\u8fd4\u56de\u540d\u5355\u6587\u4ef6\u5b58\u4e0b\u6765\u6ca1\u6709(\u89c1 [NoticeAllowStore.setAllowed])\u3002 */
    fun set(store: NoticeAllowStore, revokes: AllowRevokes, pkg: String, allowed: Boolean): Boolean {
        val saved = store.setAllowed(pkg, allowed)
        val pending = revokes.allowRevoked
        val next = when {
            !allowed && !saved -> pending + pkg
            saved -> pending - pkg
            else -> pending
        }
        if (next != pending) revokes.allowRevoked = next
        return saved
    }

    /** \u542f\u52a8\u65f6:\u4e0a\u6b21\u6ca1\u5b58\u4e0b\u6765\u7684\u300c\u4e0d\u8bfb\u300d\u5148\u4ece\u5185\u5b58\u91cc\u7684\u540d\u5355\u53bb\u6389,\u518d\u8bd5\u7740\u5199\u4e00\u904d;\u5199\u6210\u4e86\u7684\u4e0d\u518d\u8bb0\u3002\u8981\u5728\u8bfb\u4efb\u4f55\u901a\u77e5\u4e4b\u524d\u8c03\u3002 */
    fun replay(store: NoticeAllowStore, revokes: AllowRevokes) {
        val pending = revokes.allowRevoked
        if (pending.isEmpty()) return
        val left = pending.filterNot { store.setAllowed(it, false) }.toSet()
        if (left != pending) revokes.allowRevoked = left
    }
}
