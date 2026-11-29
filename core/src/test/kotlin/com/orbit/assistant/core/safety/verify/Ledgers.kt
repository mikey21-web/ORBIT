package com.orbit.assistant.core.safety.verify

import com.orbit.assistant.core.screen.observation.InputHints
import com.orbit.assistant.core.screen.observation.ObsKind
import com.orbit.assistant.core.screen.observation.Observation
import com.orbit.assistant.core.screen.observation.Place

/** \u6d4b\u8bd5\u7528:\u6309\u7ed9\u7684\u8bfb\u5c4f\u3001\u547d\u4ee4\u8f93\u51fa\u3001\u5de5\u5177\u4e8b\u5b9e\u4f9d\u6b21\u8bb0\u8fdb\u4e00\u4efd\u8d26\u672c(\u7b2c\u51e0\u6b65\u6309\u5148\u540e\u7f16\u53f7)\u3002 */
fun ledgerOf(screens: List<String> = emptyList(), outputs: List<String> = emptyList(), facts: List<String> = emptyList()): EvidenceLedger =
    EvidenceLedger().also { l ->
        var step = 0
        screens.forEach { l.add(++step, ObsKind.Read, null, 0, it) }
        outputs.forEach { l.add(++step, ObsKind.Output, null, 0, it) }
        facts.forEach { l.add(++step, ObsKind.Fact, null, 0, it) }
    }

/** \u6d4b\u8bd5\u91cc\u5199\u7f51\u5740\u6216\u5305\u540d\u5f53\u5730\u65b9:http \u5f00\u5934\u7684\u662f\u7f51\u9875,\u5176\u4f59\u662f App\u3002 */
fun placeOf(where: String?): Place? = where?.let { if (it.startsWith("http")) Place.page(it) else Place.app(it) }

/** \u6d4b\u8bd5\u7528\u7684\u7b80\u5199:\u7b2c [step] \u6b65\u5728 [where] \u8bfb\u5230 [text]\u3002 */
fun EvidenceLedger.add(
    step: Int, kind: ObsKind, where: String?, atMs: Long, text: String,
    inputs: List<String>? = null, focused: String? = null, authored: String? = null, title: String? = null,
): Observation? = add(obs(step, kind, where, text, inputs, focused, authored, title), step, atMs)

/** \u6d4b\u8bd5\u7528:\u4e00\u6761\u89c2\u5bdf\u3002 */
fun obs(
    step: Int, kind: ObsKind, where: String?, text: String,
    inputs: List<String>? = null, focused: String? = null, authored: String? = null, title: String? = null,
) = Observation(kind, text, place = placeOf(where), title = title, authored = authored, inputs = inputs?.let { InputHints(it, focused) }, step = step)

/** \u6d4b\u8bd5\u7528:\u518d\u770b\u4e00\u773c\u8bfb\u5230\u7684\u6587\u5b57(\u7a7a\u4e32\u4e3a\u4ec0\u4e48\u4e5f\u6ca1\u8bfb\u5230)\u3002 */
fun freshOf(text: String): List<Observation> = if (text.isEmpty()) emptyList() else listOf(Observation(ObsKind.Read, text, inputs = InputHints(emptyList())))
