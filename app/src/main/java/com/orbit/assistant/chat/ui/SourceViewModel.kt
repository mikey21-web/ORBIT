package com.orbit.assistant.chat.ui

import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.record.RunStore
import java.io.File

data class SourceEntry(
    val step: Int,
    val place: String?,
    val title: String?,
    val text: String?,
    val screenshots: List<Int>,
)

data class SourceUi(val legacyText: String?, val entries: List<SourceEntry>)

/** \u4ece\u5df2\u4fdd\u5b58\u7684\u8fd0\u884c\u8bb0\u5f55\u8fd8\u539f\u56de\u7b54\u6765\u6e90\uff1b\u65e7\u8bb0\u5f55\u6ca1\u6709 Sources \u65f6\u4fdd\u7559\u6700\u540e\u4e00\u7ec4\u622a\u56fe\u3002 */
class SourceViewModel(
    private val store: RunStore,
    private val runId: String?,
    private val legacyText: String?,
    private val appLabel: (String) -> String = { it },
) {
    fun load(): SourceUi {
        val events = runId?.let(store::events).orEmpty()
        val observations = events.filterIsInstance<RunEvent.Observed>().associateBy { it.id }
        val sources = events.filterIsInstance<RunEvent.Sources>().lastOrNull()?.items.orEmpty()
        val entries = if (sources.isNotEmpty()) sources.map { source ->
            val observed = observations[source.obsId]
            SourceEntry(
                step = source.step,
                place = source.place?.let { evidencePlace(it, appLabel) },
                title = source.title ?: observed?.title,
                text = observed?.text?.takeIf(String::isNotBlank),
                screenshots = source.mediaIds.distinct(),
            )
        } else {
            val last = events.filterIsInstance<RunEvent.Media>().groupBy { it.step }.maxByOrNull { it.key }
            last?.let { (step, shots) ->
                listOf(SourceEntry(step, shots.lastOrNull { it.place != null }?.place?.let { evidencePlace(it, appLabel) },
                    null, null, shots.map { it.mediaId }.distinct()))
            }.orEmpty()
        }
        return SourceUi(legacyText, entries)
    }

    fun screen(id: Int): File? = runId?.let { store.screen(it, id) }
}

private fun evidencePlace(place: String, appLabel: (String) -> String): String = when {
    place.startsWith("\u7f51\u7ad9 ") -> place.removePrefix("\u7f51\u7ad9 ")
    place.startsWith("http://") || place.startsWith("https://") -> runCatching { java.net.URI(place).host }.getOrNull() ?: place
    com.orbit.assistant.core.tool.PACKAGE_NAME_RE.matches(place) -> appLabel(place)
    else -> place
}
