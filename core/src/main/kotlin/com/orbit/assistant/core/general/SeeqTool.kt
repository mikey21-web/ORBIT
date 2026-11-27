package com.orbit.assistant.core.general

import app.orbit.glasses.seeq.MockSeeQDevice
import app.orbit.glasses.seeq.SeeQCommandQueue
import app.orbit.glasses.seeq.SeeQControlResponseParser
import app.orbit.glasses.seeq.SeeQProtocol
import app.orbit.glasses.seeq.SeeQRecoveredPayloads
import com.orbit.assistant.core.prompt.Prompts
import com.orbit.assistant.core.tool.AgentTool
import com.orbit.assistant.core.tool.ArgError
import com.orbit.assistant.core.tool.Args
import com.orbit.assistant.core.tool.Concurrency
import com.orbit.assistant.core.tool.Risk
import com.orbit.assistant.core.tool.ToolContext
import com.orbit.assistant.core.tool.ToolDef
import com.orbit.assistant.core.tool.ToolExecution
import com.orbit.assistant.core.tool.Verb
import com.orbit.assistant.core.tool.ok
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.TimeUnit

/**
 * SeeQ glasses surface. Phase 1 is JVM-only: every call runs against the recovered
 * protocol and the mock device. No BLE radio, no vendor cloud, no firmware actions.
 *
 * The tool is hidden until [enabled] is set by the app's feature flag. Hardware
 * transport is added later behind a separate opt-in; OTA and factory/test commands
 * are deliberately absent from [OPS].
 */
internal object SeeqTool : AgentTool {
    @Volatile
    var enabled: Boolean = false

    private val OPS = setOf(
        "status", "device_info", "battery", "capabilities",
        "camera_status", "take_photo", "mock_notification"
    )

    override val verb: Verb = Verb.Query
    override val label: String = "SeeQ glasses"
    override val risk: Risk = Risk.Read
    override val concurrency: Concurrency = Concurrency.Serial
    override val def: ToolDef = ToolDef(
        "seeq",
        Prompts.tool("seeq"),
        mapOf(
            "op" to buildJsonObject {
                put("type", "string")
                put("description", "One of: ${OPS.joinToString(", ")}.")
            }
        ),
        listOf("op")
    )

    override fun available(ctx: ToolContext): Boolean = enabled

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution = withContext(Dispatchers.IO) {
        val op = a.str("op")!!.trim()
        if (op !in OPS) throw ArgError("op", "must be one of ${OPS.joinToString(", ")}")

        val device = MockSeeQDevice(emitNotificationOnConnect = false)
        val queue = SeeQCommandQueue(device, defaultTimeoutMs = 2_000, maxRetries = 1)
        device.onNotification = { bytes -> queue.onNotification(bytes) }
        try {
            when (op) {
                "status" -> ok {
                    put("transport", "mock")
                    put("hardware", false)
                    put("protocol", "Pebble SeeQ / PWH03 software-evidence implementation")
                    put("enabled", enabled)
                }
                "device_info" -> {
                    val frame = queue.submit(SeeQProtocol.CMD_DEVICE_INFO, byteArrayOf(0, 0)).get(3, TimeUnit.SECONDS)
                    val info = SeeQProtocol.parseDeviceFirmwareInfo(frame.toByteArray())
                        ?: throw IllegalStateException("unparsable device info")
                    ok {
                        put("firmware", info.firmwareVersion)
                        put("hardware", info.hardwareVersion)
                        put("wifiFirmware", info.wifiFirmwareVersion)
                        put("wifiHardware", info.wifiHardwareVersion)
                    }
                }
                "battery" -> {
                    val frame = queue.submit(SeeQProtocol.CMD_SYNC_BATTERY, byteArrayOf(0, 0)).get(3, TimeUnit.SECONDS)
                    val battery = SeeQProtocol.parseBatteryState(frame.toByteArray())
                        ?: throw IllegalStateException("unparsable battery state")
                    ok {
                        put("percent", battery.percent)
                        put("charging", battery.charging)
                    }
                }
                "capabilities" -> {
                    val frame = queue.submit(SeeQProtocol.CMD_WEAR_FUNCTION_SUPPORT, byteArrayOf(1, 0)).get(3, TimeUnit.SECONDS)
                    val caps = SeeQProtocol.parseCapabilities(frame.toByteArray())
                        ?: throw IllegalStateException("unparsable capabilities")
                    ok {
                        put("modelId", caps.modelId)
                        put("translation", caps.translationSupport)
                        put("wearCheck", caps.wearCheckSupport)
                        put("legacy", caps.legacyResponse)
                        put("supportAI", caps.supportAI?.toString() ?: "unknown")
                        put("gyro", caps.gyroSupport?.toString() ?: "unknown")
                    }
                }
                "camera_status" -> {
                    val frame = queue.submit(SeeQProtocol.CMD_CAMERA_STATUS_GET, byteArrayOf(1)).get(3, TimeUnit.SECONDS)
                    ok { put("response", frame.payload.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }) }
                }
                "take_photo" -> {
                    val frame = queue.submit(SeeQProtocol.CMD_GLASSES_CONTROL, SeeQRecoveredPayloads.TAKE_PHOTO).get(3, TimeUnit.SECONDS)
                    val status = SeeQControlResponseParser.parse(frame.toByteArray())
                    ok {
                        put("simulated", true)
                        put("response", status?.toString() ?: "unparsed")
                    }
                }
                "mock_notification" -> {
                    device.emitDeviceNotification("192.168.4.1")
                    ok {
                        put("simulated", true)
                        put("event", "preview_ip")
                        put("address", "192.168.4.1")
                    }
                }
                else -> throw ArgError("op", "unsupported operation")
            }
        } finally {
            queue.close()
        }
    }
}
