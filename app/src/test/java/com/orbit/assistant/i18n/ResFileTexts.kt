package com.orbit.assistant.i18n

import com.orbit.assistant.R
import org.junit.rules.ExternalResource
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * JVM \u5355\u6d4b\u91cc\u7684\u754c\u9762\u6587\u5b57:\u76f4\u63a5\u8bfb `src/main/res/<folder>/` \u4e0b\u7684\u8d44\u6e90\u6587\u4ef6,\u6309\u5b89\u5353\u7684\u89c4\u5219\u53bb\u6389\u8f6c\u4e49,
 * \u514d\u5f97\u4e3a\u4e86\u53d6\u6587\u5b57\u8d77\u4e00\u4e2a\u5b89\u5353\u73af\u5883\u3002[folder] \u662f `values`(\u82f1\u6587)\u6216 `values-zh`(\u7b80\u4f53\u4e2d\u6587)\u6216 `values-b+zh+Hant`(\u7e41\u4f53\u4e2d\u6587)\u3002
 */
class ResFileTexts(folder: String, private val locale: Locale) : UiTexts {
    val strings: Map<String, String>
    val plurals: Map<String, Map<String, String>>

    init {
        val s = mutableMapOf<String, String>()
        val p = mutableMapOf<String, Map<String, String>>()
        resFiles(folder).forEach { f ->
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f)
            val nodes = doc.documentElement.childNodes
            for (i in 0 until nodes.length) {
                val e = nodes.item(i) as? Element ?: continue
                val name = e.getAttribute("name")
                when (e.tagName) {
                    "string" -> s[name] = unescape(e.textContent)
                    "plurals" -> {
                        val items = e.getElementsByTagName("item")
                        p[name] = (0 until items.length).associate { j ->
                            val item = items.item(j) as Element
                            item.getAttribute("quantity") to unescape(item.textContent)
                        }
                    }
                }
            }
        }
        strings = s
        plurals = p
    }

    override fun string(id: Int, args: Array<out Any?>): String {
        val name = stringNames[id] ?: error("no R.string with id $id")
        val raw = strings[name] ?: fallback?.strings?.get(name) ?: error("no string $name")
        return if (args.isEmpty()) raw else String.format(locale, raw, *args)
    }

    override fun plural(id: Int, count: Int, args: Array<out Any?>): String {
        val name = pluralNames[id] ?: error("no R.plurals with id $id")
        val forms = plurals[name] ?: error("no plurals $name")
        // \u82f1\u6587:1 \u7528 one;\u4e2d\u6587\u53ea\u6709 other
        val raw = (if (count == 1) forms["one"] else null) ?: forms.getValue("other")
        return String.format(locale, raw, *(if (args.isEmpty()) arrayOf(count) else args))
    }

    /** \u4e0d\u7ffb\u8bd1\u7684\u5b57(translatable="false")\u53ea\u5728\u9ed8\u8ba4\u6587\u4ef6\u91cc\u3002 */
    private val fallback: ResFileTexts? = if (folder == "values") null else english

    companion object {
        val chinese by lazy { ResFileTexts("values-zh", Locale.SIMPLIFIED_CHINESE) }
        val traditional by lazy { ResFileTexts("values-b+zh+Hant", Locale.TRADITIONAL_CHINESE) }
        val english: ResFileTexts by lazy { ResFileTexts("values", Locale.ENGLISH) }

        fun resFiles(folder: String): List<File> =
            (File("src/main/res/$folder").listFiles { f -> f.name.startsWith("strings") && f.name.endsWith(".xml") } ?: emptyArray())
                .sortedBy { it.name }

        private fun names(cls: Class<*>): Map<Int, String> = cls.fields.associate { it.getInt(null) to it.name }
        private val stringNames by lazy { names(R.string::class.java) }
        private val pluralNames by lazy { names(R.plurals::class.java) }

        /** \u5b89\u5353\u8d44\u6e90\u6587\u5b57\u7684\u8f6c\u4e49:\u5f15\u53f7\u91cc\u539f\u6837\u4fdd\u7559\u7a7a\u767d,\u5f15\u53f7\u5916\u8fde\u7eed\u7a7a\u767d\u5e76\u6210\u4e00\u4e2a;\u53cd\u659c\u6760\u8f6c\u4e49\u3002 */
        fun unescape(raw: String): String {
            val out = StringBuilder()
            var quoted = false
            var i = 0
            var space = false
            while (i < raw.length) {
                val c = raw[i]
                when {
                    c == '\\' && i + 1 < raw.length -> {
                        val n = raw[i + 1]
                        out.append(
                            when (n) {
                                'n' -> '\n'
                                't' -> '\t'
                                'u' -> raw.substring(i + 2, i + 6).toInt(16).toChar().also { i += 4 }
                                else -> n
                            },
                        )
                        i += 2
                        space = false
                        continue
                    }
                    c == '"' -> quoted = !quoted
                    !quoted && c.isWhitespace() -> {
                        if (!space) out.append(' ')
                        space = true
                        i++
                        continue
                    }
                    else -> out.append(c)
                }
                space = false
                i++
            }
            return if (raw.trim().startsWith('"')) out.toString() else out.toString().trim(' ')
        }
    }
}

/** \u6d4b\u8bd5\u91cc\u628a\u754c\u9762\u6587\u5b57\u56fa\u5b9a\u6210\u4e2d\u6587(\u65ad\u8a00\u5199\u7684\u662f\u4e2d\u6587)\u3002 */
class ChineseTexts : ExternalResource() {
    private var previous: UiTexts? = null
    override fun before() {
        previous = UiText.source
        UiText.source = ResFileTexts.chinese
    }

    override fun after() {
        UiText.source = previous
    }
}

/** \u6d4b\u8bd5\u91cc\u628a\u754c\u9762\u6587\u5b57\u6362\u6210\u82f1\u6587\u3002 */
class EnglishTexts : ExternalResource() {
    private var previous: UiTexts? = null
    override fun before() {
        previous = UiText.source
        UiText.source = ResFileTexts.english
    }

    override fun after() {
        UiText.source = previous
    }
}
