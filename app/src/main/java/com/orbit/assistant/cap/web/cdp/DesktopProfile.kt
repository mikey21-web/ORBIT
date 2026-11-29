package com.orbit.assistant.cap.web.cdp

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

/** \u5185\u6838\u81ea\u62a5\u7684\u4e00\u4e2a\u54c1\u724c\u53ca\u7248\u672c(UA-CH \u7684 brands / fullVersionList \u5404\u53d6\u4e00\u79cd\u7248\u672c)\u3002 */
data class Brand(val brand: String, val major: String, val full: String)

/**
 * \u684c\u9762\u7248\u7f51\u9875\u7684\u8eab\u4efd:Linux \u684c\u9762\u7684 UA \u4e0e UA-CH,\u5185\u6838\u7248\u672c\u53f7\u5982\u5b9e\u6cbf\u7528\u672c\u673a WebView \u7684,\u54c1\u724c\u6cbf\u7528\u5185\u6838\u81ea\u5df1\u7684(\u53bb\u6389 Android WebView)\u3002
 * \u9875\u9762\u80fd\u8bfb\u5230\u7684\u90fd\u8981\u548c\u8fd9\u4e2a\u8eab\u4efd\u5bf9\u5f97\u4e0a:UA / UA-CH / navigator.platform \u4e0e\u89c6\u53e3\u3001\u5c4f\u5e55\u3001\u50cf\u7d20\u6bd4\u7531\u4eff\u771f\u8bbe([userAgentOverride]\u3001
 * [metricsOverride]\u3001[emulationCalls]);\u4eff\u771f\u8bbe\u4e0d\u4e86\u7684(\u89e6\u6478\u80fd\u529b\u3001\u6307\u9488\u4e0e\u60ac\u505c\u7684\u5a92\u4f53\u67e5\u8be2\u3001\u7a97\u53e3\u5916\u6846\u3001WebView \u7279\u6709\u7684\u75d5\u8ff9)
 * \u7531\u6587\u6863\u5f00\u59cb\u65f6\u6ce8\u5165\u7684 [identityScript] \u8865\u4e0a\u3002\u65f6\u533a\u4e0d\u52a8,\u6cbf\u7528\u672c\u673a\u7684;\u8bed\u8a00\u9ed8\u8ba4\u4e5f\u6cbf\u7528\u672c\u673a\u7684,\u7528\u6237\u5728 Orbit \u91cc\u9009\u5b9a\u4e86\u8bed\u8a00\u65f6
 * \u8bf7\u6c42\u5934\u4e0e navigator.language(s) \u6362\u6210\u90a3\u4e00\u79cd(\u89c1 [PageLanguage])\u3002
 * \u624b\u673a\u7248\u7ad9\u70b9\u4e00\u5f8b\u4e0d\u6539,\u7528\u672c\u673a\u771f\u5b9e\u7684\u624b\u673a\u8eab\u4efd\u3002
 */
object DesktopProfile {
    /** \u684c\u9762\u7248\u7684\u89c6\u53e3\u5bbd\u5ea6(CSS \u50cf\u7d20)\u3002 */
    const val WIDTH = 1280
    const val FALLBACK_HEIGHT = 800
    /** \u684c\u9762\u7248\u6807\u7b7e\u7684\u5bbf\u4e3b\u663e\u793a:\u6309 1 CSS \u50cf\u7d20\u5bf9 1 \u50cf\u7d20\u753b\u684c\u9762\u89c6\u53e3\u3002 */
    const val HOST_WIDTH = WIDTH
    const val HOST_HEIGHT = 800
    const val HOST_DPI = 160
    const val NAVIGATOR_PLATFORM = "Linux x86_64"
    const val PLATFORM = "Linux"
    /** \u684c\u9762\u6d4f\u89c8\u5668\u7a97\u53e3\u91cc\u7f51\u9875\u4e4b\u5916\u7684\u90e8\u5206(\u6807\u7b7e\u680f\u3001\u5730\u5740\u680f)\u7684\u9ad8\u5ea6:\u7a97\u53e3\u5916\u6846\u6bd4\u7f51\u9875\u89c6\u53e3\u9ad8\u8fd9\u4e48\u591a\u3002 */
    const val WINDOW_CHROME_PX = 85
    private const val WEBVIEW_BRAND = "Android WebView"
    private val CHROME = Regex("""Chrome/(\d+)((?:\.\d+)*)""")

    /** \u4ece\u5185\u6838\u9ed8\u8ba4 UA \u91cc\u53d6\u7248\u672c:(\u4e3b\u7248\u672c, \u5b8c\u6574\u7248\u672c)\u3002 */
    fun version(defaultUa: String): Pair<String, String>? =
        CHROME.find(defaultUa)?.let { m -> m.groupValues[1] to (m.groupValues[1] + m.groupValues[2]) }

    /** UA \u91cc\u7684\u7248\u672c\u6309\u60ef\u4f8b\u53ea\u5199\u4e3b\u7248\u672c(\u5176\u4f59\u4e3a 0)\u3002 */
    fun userAgent(major: String): String =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36"

    /** \u5185\u6838\u7ed9\u7684\u54c1\u724c\u53bb\u6389 Android WebView;\u62ff\u4e0d\u5230\u65f6\u7528 Chromium \u52a0\u4e00\u4e2a\u5360\u4f4d\u54c1\u724c\u3002 */
    fun brands(engine: List<Brand>?, major: String, full: String): List<Brand> =
        engine?.filter { it.brand != WEBVIEW_BRAND }?.takeIf { l -> l.any { it.brand == "Chromium" } }
            ?: listOf(Brand("Chromium", major, full), Brand("Not_A Brand", "24", "24.0.0.0"))

    /**
     * `Emulation.setUserAgentOverride` \u7684\u53c2\u6570\u3002\u8fd9\u91cc\u4e0d\u5e26 acceptLanguage:\u8ddf\u968f\u7cfb\u7edf\u65f6\u8bed\u8a00\u4fdd\u6301\u7528\u6237\u7684;
     * \u7528\u6237\u5728 Orbit \u91cc\u9009\u5b9a\u4e86\u8bed\u8a00\u65f6\u7531 [PageLanguage.withLanguage] \u52a0\u4e0a\u3002
     */
    fun userAgentOverride(major: String, full: String, brands: List<Brand>): JsonObject = buildJsonObject {
        put("userAgent", userAgent(major))
        put("platform", NAVIGATOR_PLATFORM)
        put("userAgentMetadata", metadata(brands, full, PLATFORM, "", "x86", "", mobile = false, bitness = "64", wow64 = false))
    }

    /** CDP \u7684 `Emulation.UserAgentMetadata`(UA-CH);\u684c\u9762\u8eab\u4efd\u4e0e\u624b\u673a\u7248\u7684\u9ed8\u8ba4\u8eab\u4efd([PageLanguage.mobileOverride])\u5171\u7528\u3002 */
    fun metadata(
        brands: List<Brand>, fullVersion: String, platform: String, platformVersion: String,
        architecture: String, model: String, mobile: Boolean, bitness: String, wow64: Boolean,
    ): JsonObject = buildJsonObject {
        put("brands", JsonArray(brands.map { b -> buildJsonObject { put("brand", b.brand); put("version", b.major) } }))
        put("fullVersionList", JsonArray(brands.map { b -> buildJsonObject { put("brand", b.brand); put("version", b.full) } }))
        put("fullVersion", fullVersion)
        put("platform", platform)
        put("platformVersion", platformVersion)
        put("architecture", architecture)
        put("model", model)
        put("mobile", mobile)
        put("bitness", bitness)
        put("wow64", wow64)
    }

    /** \u89c6\u53e3\u9ad8\u5ea6\u6309\u5bbf\u4e3b\u7684\u5bbd\u9ad8\u6bd4\u653e\u5927\u5230\u684c\u9762\u5bbd\u5ea6,\u6574\u9875\u6b63\u597d\u94fa\u6ee1\u5bbf\u4e3b;\u5bbf\u4e3b\u5c3a\u5bf8\u672a\u77e5\u65f6\u7528 800\u3002 */
    fun height(viewW: Int, viewH: Int): Int =
        if (viewW > 0 && viewH > 0) (WIDTH.toDouble() * viewH / viewW).roundToInt() else FALLBACK_HEIGHT

    /**
     * \u4eff\u771f\u753b\u9762\u7684\u7f29\u653e:\u4e0d\u7f29\u65f6 1 CSS \u50cf\u7d20\u5360 [density](\u4e0d\u52a0\u4eff\u771f\u65f6\u9875\u9762\u7684 devicePixelRatio)\u4e2a\u89c6\u56fe\u50cf\u7d20,
     * \u684c\u9762\u5bbd\u5ea6\u7684\u9875\u9762\u53ef\u80fd\u53ea\u9732\u51fa\u5de6\u8fb9\u4e00\u622a;\u7f29\u5230\u6574\u9875 [WIDTH] \u6b63\u597d\u94fa\u6ee1\u89c6\u56fe\u5bbd\u5ea6,\u89c6\u56fe\u50cf\u7d20\u4e0e CSS \u50cf\u7d20\u4e4b\u6bd4\u5c31\u662f viewW / WIDTH
     * (\u8bfb\u5c4f\u6362\u7b97\u6309\u5b83)\u3002\u684c\u9762\u5bbf\u4e3b\u4e0a\u89c6\u56fe\u5bbd\u5c31\u662f [WIDTH],\u4e00\u6bd4\u4e00\u3002
     */
    fun fitScale(viewW: Int, density: Float): Double? =
        if (viewW > 0 && density > 0f) viewW / (WIDTH * density.toDouble()) else null

    /**
     * `Emulation.setDeviceMetricsOverride` \u7684\u53c2\u6570:\u684c\u9762\u5bbd\u5ea6\u3001\u50cf\u7d20\u6bd4 1\u3001\u975e\u79fb\u52a8\u7aef;[scale] \u628a\u6574\u9875\u7f29\u5230\u5bbf\u4e3b\u5bbd\u5ea6\u91cc\u663e\u793a\u3002
     * \u5c4f\u5e55\u6309\u300c\u7a97\u53e3\u94fa\u6ee1\u6574\u4e2a\u5c4f\u5e55\u300d\u7b97:\u5bbd\u540c\u89c6\u53e3,\u9ad8\u662f\u89c6\u53e3\u52a0\u4e0a\u6d4f\u89c8\u5668\u7a97\u53e3\u7684\u5916\u6846([WINDOW_CHROME_PX]),\u548c\u811a\u672c\u7ed9\u7684 outerHeight \u4e00\u81f4\u3002
     */
    fun metricsOverride(viewW: Int, viewH: Int, scale: Double?): JsonObject = buildJsonObject {
        val h = height(viewW, viewH)
        put("width", WIDTH)
        put("height", h)
        put("deviceScaleFactor", 1)
        put("mobile", false)
        put("screenWidth", WIDTH)
        put("screenHeight", h + WINDOW_CHROME_PX)
        put("screenOrientation", buildJsonObject {
            val landscape = WIDTH >= h + WINDOW_CHROME_PX
            put("type", if (landscape) "landscapePrimary" else "portraitPrimary")
            put("angle", 0)
        })
        scale?.let { put("scale", it) }
    }

    /**
     * \u684c\u9762\u7248\u5728 UA \u4e0e\u89c6\u53e3\u4e4b\u5916\u8fd8\u8981\u53d1\u7684\u4eff\u771f\u547d\u4ee4(\u65b9\u6cd5, \u53c2\u6570):\u4e0d\u5f00\u89e6\u6478\u4eff\u771f\u3001\u9f20\u6807\u4e0d\u6d3e\u751f\u89e6\u6478\u4e8b\u4ef6\u3001
     * \u6307\u9488\u4e0e\u60ac\u505c\u6309\u9f20\u6807\u62a5(\u5185\u6838\u4e0d\u8ba4\u8fd9\u51e0\u9879\u5a92\u4f53\u7279\u6027\u65f6\u8fd9\u4e00\u6761\u4e0d\u8d77\u4f5c\u7528,\u7531 [identityScript] \u515c\u5e95)\u3002
     * \u6bcf\u6761\u5355\u72ec\u53d1,\u54ea\u6761\u88ab\u62d2\u90fd\u4e0d\u5f71\u54cd\u522b\u7684\u3002
     */
    fun emulationCalls(): List<Pair<String, JsonObject>> = listOf(
        "Emulation.setTouchEmulationEnabled" to buildJsonObject { put("enabled", false) },
        "Emulation.setEmitTouchEventsForMouse" to buildJsonObject { put("enabled", false) },
        "Emulation.setEmulatedMedia" to buildJsonObject {
            put("features", JsonArray(DESKTOP_MEDIA.map { (n, v) -> buildJsonObject { put("name", n); put("value", v) } }))
        },
    )

    /**
     * \u684c\u9762\u7248\u7684\u89c6\u53e3\u7528\u54ea\u4e00\u6761:Agent \u7684\u6807\u7b7e\u7528\u4eff\u771f\u628a\u6574\u9875 [WIDTH] \u7f29\u8fdb\u89c6\u56fe([metricsOverride],\u8bfb\u5c4f\u548c\u8f93\u5165\u5750\u6807\u6309 [scale] \u6362\u7b97);
     * \u7528\u6237\u4eb2\u624b\u770b\u3001\u4eb2\u624b\u70b9\u7684\u6807\u7b7e([handOperated])\u4e0d\u52a0\u89c6\u53e3\u4eff\u771f(\u64a4\u9500\u90a3\u4e00\u6761),\u4ea4\u7ed9 WebView \u81ea\u5df1\u7684\u5bbd\u89c6\u53e3\u4e0e\u603b\u89c8\u6a21\u5f0f——
     * \u6253\u5f00\u65f6\u6574\u9875\u7f29\u8fdb\u5c4f\u5e55,\u53cc\u6307\u80fd\u653e\u5927;\u4eff\u771f\u5b9a\u6b7b\u4e86\u7f29\u653e,\u653e\u5927\u4e0d\u4e86\u3002UA\u3001UA-CH\u3001\u8eab\u4efd\u8865\u4e01\u4e24\u79cd\u6807\u7b7e\u4e00\u6837\u3002
     */
    fun viewportCall(handOperated: Boolean, viewW: Int, viewH: Int, scale: Double?): Pair<String, JsonObject> =
        if (handOperated) "Emulation.clearDeviceMetricsOverride" to JsonObject(emptyMap())
        else "Emulation.setDeviceMetricsOverride" to metricsOverride(viewW, viewH, scale)

    /** \u624b\u673a\u7248\u6362\u56de\u65f6\u64a4\u9500 [emulationCalls] \u91cc\u6539\u8fc7\u7684\u5a92\u4f53\u7279\u6027(\u7a7a\u5217\u8868\u5373\u64a4\u9500)\u3002 */
    fun clearMediaCall(): Pair<String, JsonObject> =
        "Emulation.setEmulatedMedia" to buildJsonObject { put("features", JsonArray(emptyList())) }

    private val DESKTOP_MEDIA = listOf("pointer" to "fine", "any-pointer" to "fine", "hover" to "hover", "any-hover" to "hover")

    /**
     * \u684c\u9762\u7248\u5728\u6bcf\u4e2a\u6587\u6863(\u542b\u6846\u67b6)\u5f00\u59cb\u65f6\u6ce8\u5165\u7684\u8865\u4e01,\u53ea\u8865\u4eff\u771f\u8bbe\u4e0d\u4e86\u7684:
     * - \u89e6\u6478:navigator.maxTouchPoints \u4e3a 0,\u53bb\u6389 ontouch* \u5904\u7406\u5668\u5c5e\u6027,`document.createEvent('TouchEvent')` \u50cf\u684c\u9762\u4e00\u6837\u62a5\u4e0d\u652f\u6301;
     * - \u6307\u9488\u4e0e\u60ac\u505c:matchMedia \u91cc\u7684 pointer / any-pointer / hover / any-hover \u6309\u9f20\u6807\u56de\u7b54(\u5176\u4f59\u7167\u539f\u6837\u4ea4\u7ed9\u5185\u6838),
     *   \u8fd4\u56de\u5bf9\u8c61\u7684 media \u4ecd\u662f\u9875\u9762\u7ed9\u7684\u539f\u6587(\u6539\u5728\u539f\u578b\u7684 getter \u4e0a,\u5bf9\u8c61\u4e0a\u4e0d\u591a\u51fa\u81ea\u6709\u5c5e\u6027);
     * - \u7a97\u53e3\u5916\u6846:outerWidth = innerWidth,outerHeight = innerHeight + [WINDOW_CHROME_PX];
     * - navigator.platform \u4e3a [NAVIGATOR_PLATFORM](\u6ca1\u6709 DevTools \u65f6\u4e5f\u5bf9\u5f97\u4e0a UA);navigator.webdriver \u4e3a\u5047;
     *   navigator.connection \u53bb\u6389\u53ea\u6709\u624b\u673a\u624d\u6709\u7684 type;\u6ca1\u6709 window.chrome \u65f6\u8865\u4e00\u4e2a\u7a7a\u5bf9\u8c61(\u684c\u9762\u6d4f\u89c8\u5668\u4e0a\u5b83\u603b\u5728)\u3002
     * \u6362\u8fc7\u7684 getter \u5148\u8c03\u539f\u6765\u7684(\u63a5\u6536\u8005\u4e0d\u5bf9\u65f6\u7167\u6837\u62a5 Illegal invocation)\u518d\u7ed9\u65b0\u503c;\u6362\u8fc7\u7684\u65b9\u6cd5\u4fdd\u7559\u539f\u6765\u7684 length;
     * \u5b83\u4eec\u7684\u6e90\u7801\u6309\u5185\u7f6e\u51fd\u6570\u7684\u6837\u5b50\u663e\u793a,\u522b\u7684\u7a97\u53e3\u91cc\u7684 toString \u770b\u4e5f\u4e00\u6837(\u5404\u7a97\u53e3\u7684\u8865\u4e01\u6e90\u7801\u76f8\u540c,\u6309\u6e90\u7801\u8ba4)\u3002
     * \u9875\u9762\u811a\u672c\u65b0\u5efa\u7684\u540c\u6e90\u6846\u67b6(about:blank\u3001srcdoc)\u4e0d\u4e00\u5b9a\u7ecf\u8fc7\u6587\u6863\u5f00\u59cb\u6ce8\u5165:\u7b2c\u4e00\u6b21\u7ecf contentWindow / contentDocument
     * \u53d6\u5230\u65f6\u5728\u6846\u67b6\u81ea\u5df1\u7684\u73af\u5883\u91cc\u8865\u4e0a\u540c\u4e00\u4efd(\u6846\u67b6\u7981\u6b62 eval \u65f6\u9000\u56de\u5728\u672c\u73af\u5883\u91cc\u8865)\u3002\u5df2\u7ecf\u62a5 0 \u4e2a\u89e6\u70b9\u7684\u7a97\u53e3\u4e0d\u518d\u8865\u3002
     * \u4e0d\u78b0 UA\u3001\u8bed\u8a00\u3001\u65f6\u533a\u3001\u786c\u4ef6\u53c2\u6570\u3002
     */
    fun identityScript(): String = IDENTITY_SCRIPT
        .replace("__PLATFORM__", NAVIGATOR_PLATFORM)
        .replace("__CHROME_PX__", WINDOW_CHROME_PX.toString())

    private val IDENTITY_SCRIPT = """
(function desktopIdentity(W) {
  'use strict';
  try { if (!W.navigator || W.navigator.maxTouchPoints === 0) return; } catch (e) { return; }
  var FP = W.Function.prototype, readSource = FP.toString, ours = new Set(), lists = new WeakMap();
  function ownFn(fn) { ours.add(readSource.call(fn)); return fn; }
  function accessor(target, prop, answer) {
    var old = target && Object.getOwnPropertyDescriptor(target, prop);
    if (!old || typeof old.get !== 'function' || !old.configurable) return;
    var realGet = old.get;
    var get = ownFn(Object.getOwnPropertyDescriptor({ get [prop]() { return answer(realGet.call(this), this); } }, prop).get);
    Object.defineProperty(target, prop, { get: get, set: old.set, enumerable: old.enumerable, configurable: true });
  }
  function method(target, prop, body) {
    var old = target && Object.getOwnPropertyDescriptor(target, prop);
    if (!old || typeof old.value !== 'function' || !old.configurable) return;
    var real = old.value;
    var fn = ownFn({ [prop]() { return body.call(this, real, arguments); } }[prop]);
    Object.defineProperty(fn, 'length', { value: real.length, configurable: true });
    Object.defineProperty(target, prop, { value: fn, writable: old.writable, enumerable: old.enumerable, configurable: true });
  }
  function constant(v) { return function () { return v; }; }

  method(FP, 'toString', function (real, args) {
    var text = real.apply(this, args);
    return ours.has(text) ? 'function ' + this.name + '() { [native code] }' : text;
  });

  var nav = W.Navigator && W.Navigator.prototype;
  accessor(nav, 'maxTouchPoints', constant(0));
  accessor(nav, 'platform', constant('__PLATFORM__'));
  accessor(nav, 'webdriver', constant(false));

  [W, W.Document && W.Document.prototype, W.Element && W.Element.prototype,
   W.HTMLElement && W.HTMLElement.prototype, W.SVGElement && W.SVGElement.prototype].forEach(function (o) {
    if (!o) return;
    ['ontouchstart', 'ontouchend', 'ontouchmove', 'ontouchcancel'].forEach(function (p) {
      var d = Object.getOwnPropertyDescriptor(o, p);
      if (d && d.configurable) delete o[p];
    });
  });
  method(W.Document && W.Document.prototype, 'createEvent', function (real, args) {
    if (args.length && /^\s*touchevents?\s*${'$'}/i.test(String(args[0]))) {
      throw new W.DOMException("Failed to execute 'createEvent' on 'Document': The provided event type ('" + args[0] + "') is invalid.", 'NotSupportedError');
    }
    return real.apply(this, args);
  });

  var FEATURE = /\(\s*(any-)?(pointer|hover)\s*(?::\s*([a-z-]+)\s*)?\)/gi;
  var TRUE_Q = '(min-width: 0px)', FALSE_Q = '(max-width: 0px) and (min-width: 1px)';
  function asMouse(all, any, feature, value) {
    if (!value) return TRUE_Q;
    value = value.toLowerCase();
    return (feature.toLowerCase() === 'pointer' ? value === 'fine' : value === 'hover') ? TRUE_Q : FALSE_Q;
  }
  method(W, 'matchMedia', function (real, args) {
    if (!args.length) return real.apply(this, args);
    var query = String(args[0]);
    FEATURE.lastIndex = 0;
    if (!FEATURE.test(query)) return real.apply(this, args);
    var list = real.call(this, query.replace(FEATURE, asMouse));
    lists.set(list, real.call(this, query).media);
    return list;
  });
  accessor(W.MediaQueryList && W.MediaQueryList.prototype, 'media', function (v, self) { return lists.has(self) ? lists.get(self) : v; });

  accessor(W, 'outerWidth', function () { return W.innerWidth; });
  accessor(W, 'outerHeight', function () { return W.innerHeight + __CHROME_PX__; });

  var conn = W.NetworkInformation && W.NetworkInformation.prototype;
  ['type', 'ontypechange'].forEach(function (p) {
    var d = conn && Object.getOwnPropertyDescriptor(conn, p);
    if (d && d.configurable) delete conn[p];
  });

  if (!('chrome' in W)) Object.defineProperty(W, 'chrome', { value: {}, writable: true, enumerable: true, configurable: true });

  // \u811a\u672c\u91cc\u65b0\u5efa\u7684 about:blank / srcdoc \u6846\u67b6\u4e0d\u4e00\u5b9a\u7ecf\u8fc7\u6587\u6863\u5f00\u59cb\u6ce8\u5165:\u7b2c\u4e00\u6b21\u88ab\u53d6\u5230\u65f6\u8865\u4e0a\u540c\u4e00\u4efd
  var self = desktopIdentity, source = readSource.call(self);
  function adopt(child) {
    try { if (!child || child === W || child.navigator.maxTouchPoints === 0) return; } catch (e) { return; }
    try { child.Function('W', 'return (' + source + ')(W);')(child); } catch (e) { try { self(child); } catch (e2) {} }
  }
  var frame = W.HTMLIFrameElement && W.HTMLIFrameElement.prototype;
  accessor(frame, 'contentWindow', function (v) { adopt(v); return v; });
  accessor(frame, 'contentDocument', function (v) { if (v) adopt(v.defaultView); return v; });
})(window);
"""
}
