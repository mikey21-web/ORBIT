package com.orbit.assistant.i18n

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.icu.util.ULocale
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * App \u754c\u9762\u7684\u8bed\u8a00:\u8ddf\u968f\u7cfb\u7edf,\u6216\u8005\u9009\u5b9a\u4e0b\u9762\u7684\u4e00\u79cd\u3002\u8d44\u6e90\u91cc\u82f1\u6587\u662f\u9ed8\u8ba4(`values/`),\u7b80\u4f53\u4e2d\u6587\u5728 `values-zh/`\u3001\u7e41\u4f53\u4e2d\u6587\u5728 `values-b+zh+Hant/`,
 * \u963f\u62c9\u4f2f\u8bed\u5728 `values-ar/`,\u5176\u4ed6\u8bed\u8a00\u5404\u5728 `values-<\u8bed\u8a00>/`(\u5370\u5c3c\u8bed\u6cbf\u7528\u5b89\u5353\u7684\u65e7\u4ee3\u7801 `values-in/`)\u3002\u5b89\u5353\u6309\u8bed\u8a00\u548c\u6587\u5b57\u4f53\u7cfb\u6311\u8d44\u6e90,
 * \u6240\u4ee5\u300c\u8ddf\u968f\u7cfb\u7edf\u300d\u65f6\u7cfb\u7edf\u8bed\u8a00\u6709\u8bd1\u6587\u5c31\u663e\u793a\u5b83,\u6ca1\u6709\u5c31\u663e\u793a\u82f1\u6587;\u67d0\u79cd\u8bed\u8a00\u7f3a\u4e86\u54ea\u6761,\u90a3\u6761\u4e5f\u663e\u793a\u82f1\u6587\u3002
 *
 * \u5b89\u5353 13 \u8d77\u7531\u7cfb\u7edf\u7684\u300c\u5e94\u7528\u8bed\u8a00\u300d\u7ba1(LocaleManager):\u7cfb\u7edf\u8bb0\u4f4f\u9009\u62e9\u3001\u5957\u5230\u6574\u4e2a\u8fdb\u7a0b\u3001\u91cd\u5efa\u754c\u9762,
 * \u7cfb\u7edf\u8bbe\u7f6e\u91cc\u7684\u300c\u5e94\u7528\u8bed\u8a00\u300d\u548c\u8fd9\u91cc\u7684\u5f00\u5173\u662f\u540c\u4e00\u4e2a\u503c\u3002\u5b89\u5353 11\u300112 \u6ca1\u6709\u8fd9\u9879,\u7531\u8fd9\u91cc\u8bb0\u5728\u672c\u5730,
 * \u7ecf [wrap] \u5957\u5230\u754c\u9762\u7684 Context\u3001\u7ecf [resources] \u5957\u5230\u754c\u9762\u4ee5\u5916\u53d6\u6587\u5b57\u7684\u5730\u65b9,\u6362\u4e86\u4e4b\u540e\u91cd\u5efa\u5f53\u524d\u754c\u9762\u3002
 */
enum class AppLanguage(val tag: String?, val speechTag: String?) {
    System(null, null),
    SimplifiedChinese("zh-Hans", "zh-CN"),
    TraditionalChinese("zh-Hant", "zh-TW"),
    Arabic("ar", "ar-MA"),
    Persian("fa", "fa-IR"),
    English("en", "en-US"),
    Japanese("ja", "ja-JP"),
    Korean("ko", "ko-KR"),
    Spanish("es", "es-ES"),
    Portuguese("pt", "pt-BR"),
    Russian("ru", "ru-RU"),
    Indonesian("id", "id-ID"),
    Turkish("tr", "tr-TR"),
    Vietnamese("vi", "vi-VN");

    /** \u8bed\u8a00\u4ee3\u7801(\u4e0d\u5e26\u6587\u5b57\u4f53\u7cfb\u548c\u5730\u533a);\u8ddf\u968f\u7cfb\u7edf\u65f6\u4e3a null\u3002 */
    val language: String? get() = tag?.let { Locale.forLanguageTag(it).language.let(::modernCode) }

    companion object {
        private const val PREFS = "app_language"
        private const val KEY_TAG = "tag"
        private const val KEY_PROMPTED = "language_prompted"

        /** \u662f\u5426\u5df2\u7ecf\u5411\u7528\u6237\u5c55\u793a\u8fc7\u521d\u6b21/\u66f4\u65b0\u8bed\u8a00\u9009\u62e9\u63d0\u793a\u3002 */
        fun hasPrompted(context: Context): Boolean =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_PROMPTED, false)

        /** \u6807\u8bb0\u5df2\u63d0\u793a\u6216\u5df2\u8bbe\u7f6e\uff0c\u4e0d\u518d\u4e3b\u52a8\u5f39\u51fa\u8be2\u95ee\u3002 */
        fun markPrompted(context: Context) {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_PROMPTED, true).apply()
        }

        /** \u5b89\u5353 12 \u53ca\u4ee5\u524d\u9009\u5b9a\u7684\u8bed\u8a00;null \u8868\u793a\u8ddf\u968f\u7cfb\u7edf\u3002\u8fdb\u7a0b\u91cc\u8bfb\u4e00\u6b21,\u6362\u7684\u65f6\u5019\u66f4\u65b0\u3002 */
        @Volatile
        private var legacyTag: String? = null
        @Volatile
        private var legacyLoaded = false

        /** \u5b89\u5353 12 \u53ca\u4ee5\u524d\u6309\u9009\u5b9a\u8bed\u8a00\u5efa\u51fa\u7684\u8d44\u6e90,\u8ddf\u7740\u8bed\u8a00\u6362\u3002 */
        @Volatile
        private var cached: Pair<String, Resources>? = null

        private val systemManaged get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

        fun current(context: Context): AppLanguage = fromTag(
            if (systemManaged) {
                context.getSystemService(LocaleManager::class.java).applicationLocales.takeUnless { it.isEmpty }?.get(0)?.toLanguageTag()
            } else {
                legacy(context)
            },
        )

        /**
         * \u5b9e\u9645\u751f\u6548\u7684\u8bed\u8a00:\u9009\u5b9a\u8bed\u8a00\u76f4\u63a5\u8fd4\u56de;\u8ddf\u968f\u7cfb\u7edf\u65f6\u6309\u7cfb\u7edf\u5f53\u524d\u8bed\u8a00\u6620\u5c04\u5230\u652f\u6301\u7684\u67d0\u4e00\u9879
         * (\u4e2d\u6587\u6309\u6587\u5b57\u4f53\u7cfb\u5206\u7b80\u7e41,\u4e0d\u652f\u6301\u7684\u843d\u82f1\u6587)\u3002\u7ed9\u754c\u9762\u4e0a\u5199\u505c\u9a7b\u8bf4\u660e\u3001\u8bed\u8a00\u6307\u4ee4\u7b49\u8981\u7528\u5230
         * \u786e\u5b9a\u8bed\u8a00\u6807\u7b7e\u3001\u53c8\u62ff\u4e0d\u5230\u7528\u6237\u660e\u786e\u9009\u62e9\u7684\u5730\u65b9,\u907f\u514d\u628a\u300c\u8ddf\u968f\u7cfb\u7edf\u300d\u5f53\u6210\u4e2d\u6587\u3002
         */
        fun resolved(context: Context): AppLanguage {
            val cur = current(context)
            if (cur != System) return cur
            return fromTag(Locale.getDefault().toLanguageTag())
        }

        /** \u8bed\u8a00\u6807\u7b7e\u5bf9\u5e94\u54ea\u4e00\u9879:\u89c1 [fromTag];\u6807\u7b7e\u91cc\u6ca1\u5199\u6587\u5b57\u4f53\u7cfb\u65f6,\u6309 ICU \u7684\u5e38\u89c1\u5199\u6cd5\u8865\u51fa\u6765\u3002 */
        fun fromTag(tag: String?): AppLanguage = fromTag(tag) { ULocale.addLikelySubtags(ULocale.forLanguageTag(it)).script }

        /**
         * \u4e2d\u6587\u6309\u6587\u5b57\u4f53\u7cfb\u5206:\u5199\u7684\u6216 [likelyScript] \u8865\u51fa\u7684\u662f Hant \u5c31\u662f\u7e41\u9ad4\u4e2d\u6587,\u522b\u7684\u4e2d\u6587\u662f\u7b80\u4f53\u4e2d\u6587;
         * \u5176\u4ed6\u8bed\u8a00\u6309\u8bed\u8a00\u4ee3\u7801\u5bf9\u4e0a\u4e00\u9879(\u5730\u533a\u4e0d\u7ba1),\u5bf9\u4e0d\u4e0a\u7684\u662f\u82f1\u6587\u3002\u4ee5\u524d\u9009\u300c\u4e2d\u6587\u300d\u5b58\u4e0b\u7684 zh-Hans \u4ecd\u662f\u7b80\u4f53\u4e2d\u6587\u3002
         */
        internal fun fromTag(tag: String?, likelyScript: (String) -> String): AppLanguage {
            if (tag.isNullOrEmpty()) return System
            val l = Locale.forLanguageTag(tag)
            val code = modernCode(l.language)
            if (code == "zh") return if (l.script.ifEmpty { likelyScript(tag) } == "Hant") TraditionalChinese else SimplifiedChinese
            return entries.firstOrNull { it.tag != null && it.language == code } ?: English
        }

        /** \u5b89\u5353\u4e0a java.util.Locale \u4ecd\u7ed9\u51e0\u79cd\u8bed\u8a00\u7528\u65e7\u4ee3\u7801(\u5370\u5c3c\u8bed\u662f in\u3001\u5e0c\u4f2f\u6765\u8bed\u662f iw…),\u7edf\u4e00\u6210\u73b0\u884c\u4ee3\u7801\u518d\u6bd4\u3002 */
        internal fun modernCode(language: String): String = when (language) {
            "in" -> "id"
            "iw" -> "he"
            "ji" -> "yi"
            else -> language
        }

        /** \u6362\u8bed\u8a00\u5e76\u91cd\u5efa\u754c\u9762\u3002\u5b89\u5353 13 \u8d77\u4ea4\u7ed9\u7cfb\u7edf(\u7cfb\u7edf\u81ea\u5df1\u91cd\u5efa);\u4e4b\u524d\u8bb0\u5728\u672c\u5730,\u91cd\u5efa [context] \u6240\u5728\u7684\u754c\u9762\u3002 */
        fun set(context: Context, language: AppLanguage) {
            markPrompted(context)
            if (systemManaged) {
                context.getSystemService(LocaleManager::class.java).applicationLocales =
                    language.tag?.let(LocaleList::forLanguageTags) ?: LocaleList.getEmptyLocaleList()
                return
            }
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_TAG, language.tag).commit()
            legacyTag = language.tag
            legacyLoaded = true
            cached = null
            applyDefaultLocale(context)
            context.activity()?.recreate()
        }

        /** App \u542f\u52a8\u65f6\u8c03:\u5b89\u5353 12 \u53ca\u4ee5\u524d\u9009\u4e86\u8bed\u8a00\u65f6,\u628a\u8fdb\u7a0b\u7684\u9ed8\u8ba4 Locale(\u65e5\u671f\u3001\u6570\u5b57\u7684\u683c\u5f0f)\u4e5f\u6362\u6210\u5b83\u3002 */
        fun applyDefaultLocale(context: Context) {
            if (systemManaged) return
            val locales = legacyLocales(context) ?: Resources.getSystem().configuration.locales
            Locale.setDefault(locales[0])
        }

        /** \u5957\u4e0a App \u8bed\u8a00\u7684 Context:\u5728 Activity \u7684 attachBaseContext \u548c\u975e Activity \u5efa\u754c\u9762\u7684\u5730\u65b9\u7528\u3002\u5b89\u5353 13 \u8d77\u539f\u6837\u8fd4\u56de\u3002 */
        fun wrap(base: Context): Context {
            val locales = legacyLocales(base) ?: return base
            return base.createConfigurationContext(Configuration().apply { setLocales(locales) })
        }

        /**
         * \u754c\u9762\u4ee5\u5916\u53d6\u6587\u5b57\u7528\u7684\u8d44\u6e90:\u8ddf\u7740 App \u8bed\u8a00\u3002\u5b89\u5353 13 \u8d77\u4e5f\u6309\u7cfb\u7edf\u8bb0\u4e0b\u7684\u5e94\u7528\u8bed\u8a00\u53e6\u5efa\u4e00\u4efd,
         * \u4e0d\u76f4\u63a5\u7528 Application \u7684\u8d44\u6e90:\u8fdb\u7a0b\u4e0d\u662f\u7cfb\u7edf\u6309 App \u6b63\u5e38\u62c9\u8d77\u65f6(\u5982\u6d4b\u8bd5\u542f\u52a8),\u90a3\u4efd\u8d44\u6e90\u8fd8\u662f\u7cfb\u7edf\u8bed\u8a00\u3002
         */
        fun resources(app: Context): Resources {
            val tag = if (systemManaged) {
                app.getSystemService(LocaleManager::class.java).applicationLocales.takeUnless { it.isEmpty }?.toLanguageTags()
            } else {
                legacy(app)
            }
            if (tag == null) return app.resources
            cached?.takeIf { it.first == tag }?.let { return it.second }
            val r = app.createConfigurationContext(Configuration().apply { setLocales(LocaleList.forLanguageTags(tag)) }).resources
            cached = tag to r
            return r
        }

        private fun legacyLocales(context: Context): LocaleList? =
            if (systemManaged) null else legacy(context)?.let(LocaleList::forLanguageTags)

        private fun legacy(context: Context): String? {
            if (!legacyLoaded) {
                legacyTag = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TAG, null)
                legacyLoaded = true
            }
            return legacyTag
        }

        private fun Context.activity(): Activity? {
            var c: Context? = this
            while (c is ContextWrapper) {
                if (c is Activity) return c
                c = c.baseContext
            }
            return null
        }
    }
}
