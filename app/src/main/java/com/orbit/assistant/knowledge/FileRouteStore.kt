package com.orbit.assistant.knowledge

import android.content.Context
import com.orbit.assistant.core.learn.replay.MAX_ROUTE_BYTES
import com.orbit.assistant.core.learn.replay.MAX_ROUTE_STEPS
import com.orbit.assistant.core.learn.replay.Route
import com.orbit.assistant.core.learn.replay.RouteCodec
import com.orbit.assistant.core.learn.replay.RouteStore
import com.orbit.assistant.core.learn.replay.replacing
import com.orbit.assistant.core.learn.replay.withCurrentToolNames
import com.orbit.assistant.core.assembly.knownTools
import com.orbit.assistant.core.assembly.legacyNames
import com.orbit.assistant.core.tool.ToolIndex
import com.orbit.assistant.core.tool.LegacyNames
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * \u8def\u7ebf\u5b58\u6210 `<dir>/<\u9996\u4e2a\u5305\u540d>/<id>.json`;\u8d85\u8fc7 [max] \u6761\u65f6\u5220\u6700\u4e45\u6ca1\u7528\u7684\u3002
 * \u8bfb\u4e0d\u4e86\u7684\u6587\u4ef6\u76f4\u63a5\u5220\u6389(\u5f00\u53d1\u671f\u683c\u5f0f\u53d8\u4e86\u4e0d\u505a\u517c\u5bb9)\u3002\u4ea7\u54c1\u8def\u5f84\u7528 [shared],\u5168\u8fdb\u7a0b\u4e00\u4e2a\u5b9e\u4f8b\u3001\u4e00\u628a\u9501\u3002
 */
class FileRouteStore(
    private val dir: File, private val max: Int = 200,
    /** \u6539\u540d\u524d\u8bb0\u4e0b\u7684\u8def\u7ebf\u8bfb\u51fa\u65f6\u628a\u65e7\u5de5\u5177\u540d\u6362\u6210\u73b0\u5728\u7684\u3002 */
    private val legacy: LegacyNames = legacyNames(), private val tools: ToolIndex = knownTools(),
) : RouteStore {
    init { require(max > 0) { "max must be positive" } }

    private val lock = Any()

    override fun all(): List<Route> = synchronized(lock) { load().map { it.second } }

    override fun put(r: Route) = synchronized(lock) { putLocked(r, load()) }

    override fun putReplacing(r: Route) = synchronized(lock) {
        val existing = load()
        val old = existing.filter { it.second.template == r.template }
        putLocked(replacing(r, old.map { it.second }), existing)
        old.filter { it.second.id != r.id }.forEach { it.first.delete() }
        pruneEmptyDirs()
    }

    override fun update(id: String, change: (Route) -> Route?) = synchronized(lock) {
        val existing = load()
        existing.firstOrNull { it.second.id == id }?.second?.let(change)?.let { putLocked(it, existing) }
        Unit
    }

    override fun remove(id: String) = synchronized(lock) {
        load().filter { it.second.id == id }.forEach { it.first.delete() }
        pruneEmptyDirs()
    }

    override fun clear() = synchronized(lock) { dir.deleteRecursively(); Unit }

    override fun count(): Int = synchronized(lock) { load().size }

    private fun putLocked(r: Route, existing: List<Pair<File, Route>>) {
        val bytes = RouteCodec.encode(r).toByteArray()
        require(r.steps.size <= MAX_ROUTE_STEPS && bytes.size <= MAX_ROUTE_BYTES) { "route ${r.id} too large" }
        val f = fileOf(r)
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, "${f.name}.tmp")
        FileOutputStream(tmp).use { out -> out.write(bytes); out.fd.sync() }
        // \u539f\u5b50\u66ff\u6362:\u65e7\u6587\u4ef6\u5728\u65b0\u6587\u4ef6\u5c31\u4f4d\u524d\u4e00\u76f4\u5b8c\u597d
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        // \u540c id \u6362\u4e86\u9996\u4e2a\u5305\u540d:\u65e7\u4f4d\u7f6e\u7684\u90a3\u4efd\u5220\u6389
        existing.filter { it.second.id == r.id && it.first.absoluteFile != f.absoluteFile }.forEach { it.first.delete() }
        val kept = existing.filter { it.second.id != r.id } + (f to r)
        kept.sortedBy { it.second.lastUsedMs }.take((kept.size - max).coerceAtLeast(0)).forEach { it.first.delete() }
        pruneEmptyDirs()
    }

    private fun fileOf(r: Route) = File(File(dir, safe(r.packages.firstOrNull() ?: NO_PACKAGE)), "${safe(r.id)}.json")

    private fun load(): List<Pair<File, Route>> =
        (dir.listFiles()?.filter { it.isDirectory } ?: emptyList()).flatMap { d ->
            (d.listFiles()?.filter { it.isFile && it.name.endsWith(".json") } ?: emptyList()).mapNotNull { f ->
                try {
                    f to RouteCodec.decode(f.readText()).withCurrentToolNames(legacy, tools)
                } catch (e: Exception) {
                    f.delete()
                    null
                }
            }
        }

    private fun pruneEmptyDirs() {
        dir.listFiles()?.filter { it.isDirectory && it.list()?.isEmpty() == true }?.forEach { it.delete() }
    }

    /** \u7ed9\u51fa\u8fdb\u7a0b\u91cc\u90a3\u4e00\u4efd\u7684 Application\u3002 */
    interface Owner {
        val routes: FileRouteStore
    }

    companion object {
        const val DIR = "routes"
        private const val NO_PACKAGE = "_"
        private val UNSAFE = Regex("[^A-Za-z0-9._-]")
        private fun safe(s: String) = UNSAFE.replace(s, "_").ifEmpty { "_" }.let { if (it == "." || it == "..") "_" else it }

        /** \u4ea7\u54c1\u91cc\u7684\u90a3\u4efd(App \u5efa):files/routes \u4e0b\u3002 */
        fun create(context: Context): FileRouteStore = FileRouteStore(File(context.applicationContext.filesDir, DIR))

        /** App \u5185\u5171\u7528\u7684\u90a3\u4efd(\u7ecf [Owner] \u7ed9\u51fa;\u4efb\u52a1\u7ed3\u675f\u8bb0\u5f55\u3001\u8bbe\u7f6e\u9875\u6e05\u9664\u90fd\u7528\u5b83):\u5168\u8fdb\u7a0b\u4e00\u4e2a\u5b9e\u4f8b\u3001\u4e00\u628a\u9501\u3002 */
        fun shared(context: Context): FileRouteStore = (context.applicationContext as? Owner)?.routes
            ?: error("the Application (${context.applicationContext.javaClass.name}) must implement FileRouteStore.Owner to give the route store")
    }
}
