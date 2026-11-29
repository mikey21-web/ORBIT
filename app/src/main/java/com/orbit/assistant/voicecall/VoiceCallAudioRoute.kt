package com.orbit.assistant.voicecall

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** \u8bed\u97f3\u901a\u8bdd\u7684\u51fa\u58f0\u8bbe\u5907\u3002Speaker \u5916\u653e;Earpiece/Wired/Bluetooth \u90fd\u662f\u300c\u79c1\u5bc6\u542c\u97f3\u8bbe\u5907\u300d(\u58f0\u97f3\u4e0d\u5916\u653e)\u3002 */
enum class RouteDevice { Speaker, Earpiece, Wired, Bluetooth }

/**
 * \u514d\u63d0\u8def\u7531\u51b3\u7b56,\u7eaf\u51fd\u6570,\u5168\u7ec4\u5408\u53ef\u6d4b\u3002
 *
 * \u7b56\u7565,\u4e09\u6001 [speakerRequested]:
 * - `true`(\u7528\u6237\u8981\u514d\u63d0):\u626c\u58f0\u5668\u5728\u573a\u5c31\u7528,\u4e0d\u5728\u573a\u9000\u56de\u79c1\u5bc6\u6700\u4f18\u3002
 * - `false`(\u7528\u6237\u5173\u514d\u63d0):\u79c1\u5bc6\u6700\u4f18——\u6709\u7ebf > \u84dd\u7259 > \u542c\u7b52,\u65e0\u79c1\u5bc6\u8bbe\u5907\u624d\u7559\u626c\u58f0\u5668(\u5e73\u677f\u5f62\u6001)\u3002
 * - `null`(\u8fd8\u6ca1\u8868\u6001,\u81ea\u52a8):\u6709\u7ebf > \u84dd\u7259 > \u626c\u58f0\u5668——\u63d2\u7740\u7684\u8033\u673a\u51e0\u4e4e\u603b\u662f\u7528\u6237\u521a\u63a5\u4e0a\u7684,\u76f4\u63a5\u63a5\u7ba1;
 *   \u6ca1\u4eba\u8d34\u8033\u542c\u52a9\u624b\u8bf4\u8bdd,\u6240\u4ee5\u81ea\u52a8\u6001\u8df3\u8fc7\u542c\u7b52\u3002
 * \u51b3\u7b56\u672c\u8eab\u4e0e SDK \u65e0\u5173:[sdkInt] \u53ea\u5728\u843d\u5730\u5c42\u5206\u6d41(API 31+ setCommunicationDevice,\u4ee5\u4e0b speakerphone \u5f00\u5173),
 * \u53c2\u6570\u4fdd\u7559\u5728\u7b7e\u540d\u91cc\u8ba9\u8c03\u7528\u70b9\u4e0d\u5fc5\u53e6\u5199\u5206\u6d41\u3002
 */
fun chooseRoute(available: List<RouteDevice>, sdkInt: Int, speakerRequested: Boolean?): RouteDevice {
    val set = available.toSet()
    if (speakerRequested == true && RouteDevice.Speaker in set) return RouteDevice.Speaker
    when {
        RouteDevice.Wired in set -> return RouteDevice.Wired
        RouteDevice.Bluetooth in set -> return RouteDevice.Bluetooth
    }
    return when {
        speakerRequested == false && RouteDevice.Earpiece in set -> RouteDevice.Earpiece
        RouteDevice.Speaker in set -> RouteDevice.Speaker
        RouteDevice.Earpiece in set -> RouteDevice.Earpiece
        else -> RouteDevice.Speaker
    }
}

/**
 * \u901a\u8bdd\u514d\u63d0\u8def\u7531:\u628a [chooseRoute] \u7684\u51b3\u7b56\u843d\u5230\u7cfb\u7edf\u97f3\u9891\u4e0a\u3002
 *
 * - API 31+:setCommunicationDevice \u7cbe\u786e\u9009\u4e2d;\u6302\u65ad clearCommunicationDevice \u6062\u590d\u9ed8\u8ba4\u3002
 * - API 29–30:speakerphone \u5f00\u5173(\u79c1\u5bc6\u8bbe\u5907\u7684\u9009\u62e9\u7531\u7cfb\u7edf\u6309\u8fde\u63a5\u72b6\u6001\u81ea\u52a8\u5b8c\u6210);\u6302\u65ad\u6062\u590d\u901a\u8bdd\u524d\u7684\u5f00\u5173\u72b6\u6001\u3002
 * - \u9009\u4e2d\u6001\u59cb\u7ec8\u8bfb\u7cfb\u7edf\u5b9e\u9645\u901a\u4fe1\u8bbe\u5907([route] \u53ea\u53cd\u6620\u7cfb\u7edf\u8bfb\u6570,\u4e0d\u8bb0\u8d26\u81ea\u5df1\u7684\u610f\u56fe)\u3002
 * - AudioDeviceCallback \u70ed\u63d2\u62d4:\u8bbe\u5907\u589e\u51cf\u65f6\u91cd\u65b0\u51b3\u7b56\u5e76\u5e94\u7528\u3002
 *
 * \u88c5\u914d\u987a\u5e8f:\u5148\u8ba9\u901a\u8bdd\u97f3\u9891\u5b9e\u73b0\u8fdb\u5165 MODE_IN_COMMUNICATION([VoiceCallAudio.requestCallAudio]),\u518d [begin];
 * \u6302\u65ad\u5148 [end] \u6062\u590d\u8def\u7531,\u518d abandonCallAudio \u9000\u6a21\u5f0f\u3002\u672c\u7c7b\u4e0d\u78b0\u97f3\u9891\u6a21\u5f0f\u4e0e\u7126\u70b9(\u90a3\u662f VoiceCallAudio \u7684\u5730\u76d8)\u3002
 */
// isSpeakerphoneOn/isWiredHeadsetOn/isBluetoothScoOn \u5df2\u5f03\u7528,\u4f46\u5b83\u4eec\u662f API 29–30 \u7684\u552f\u4e00\u843d\u5730\u8def\u5f84,31+ \u4e0d\u8d70\u8fd9\u91cc
@Suppress("DEPRECATION")
class VoiceCallAudioRoute(context: Context) {
    private val manager = context.applicationContext.getSystemService(AudioManager::class.java)

    private val _route = MutableStateFlow(RouteDevice.Speaker)
    /** \u5f53\u524d\u751f\u6548\u7684\u51fa\u58f0\u8bbe\u5907,\u8bfb\u7cfb\u7edf\u5b9e\u9645\u72b6\u6001,\u4e0d\u662f\u300c\u6211\u4eec\u5e0c\u671b\u7684\u72b6\u6001\u300d\u3002 */
    val route: StateFlow<RouteDevice> = _route

    private val lock = Any()
    private var active = false
    private var speakerRequested: Boolean? = null // \u6ca1\u8868\u6001:\u81ea\u52a8——\u63d2\u7740\u7684\u8033\u673a\u63a5\u7ba1,\u5426\u5219\u5916\u653e(\u89c1 chooseRoute)
    private var legacySpeakerBefore = false

    private val hotPlug = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }

    /** \u901a\u8bdd\u5f00\u59cb:\u63a5\u7ba1\u8def\u7531\u5e76\u6ce8\u518c\u70ed\u63d2\u62d4\u76d1\u542c\u3002\u53ef\u91cd\u590d\u8c03\u7528(\u5e42\u7b49);[speaker] \u53ea\u7531\u754c\u9762\u4e0a\u7684\u514d\u63d0\u5f00\u5173\u7ed9\u3002 */
    fun begin(speaker: Boolean? = null) {
        synchronized(lock) {
            if (!active) {
                active = true
                legacySpeakerBefore = manager.isSpeakerphoneOn
                manager.registerAudioDeviceCallback(hotPlug, null)
            }
            speakerRequested = speaker
        }
        refresh()
    }

    /** \u514d\u63d0\u5f00\u5173:\u8bf7\u6c42\u5916\u653e\u6216\u56de\u5230\u79c1\u5bc6\u8bbe\u5907\u3002 */
    fun setSpeakerRequested(requested: Boolean) {
        synchronized(lock) { speakerRequested = requested }
        refresh()
    }

    /** \u6302\u65ad:\u6062\u590d\u901a\u8bdd\u524d\u7684\u8def\u7531\u5e76\u6458\u6389\u70ed\u63d2\u62d4\u76d1\u542c\u3002\u53ef\u91cd\u590d\u8c03\u7528(\u5e42\u7b49)\u3002 */
    fun end() {
        synchronized(lock) {
            if (!active) return
            active = false
            manager.unregisterAudioDeviceCallback(hotPlug)
            runCatching {
                if (Build.VERSION.SDK_INT >= 31) {
                    manager.clearCommunicationDevice()
                } else {
                    manager.isSpeakerphoneOn = legacySpeakerBefore
                }
            }
        }
    }

    /** \u70ed\u63d2\u62d4\u6216\u5916\u90e8\u6539\u53d8\u8def\u7531\u540e:\u91cd\u65b0\u51b3\u7b56\u3001\u5e94\u7528\u3001\u5e76\u628a\u7cfb\u7edf\u5b9e\u9645\u9009\u4e2d\u6001\u5237\u8fdb [route]\u3002 */
    private fun refresh() {
        val decision = synchronized(lock) {
            if (!active) return
            val available = availableDevices()
            available to chooseRoute(available, Build.VERSION.SDK_INT, speakerRequested)
        }
        applyLocked(desired = decision.second, available = decision.first)
    }

    private fun applyLocked(desired: RouteDevice, available: List<RouteDevice>) {
        if (Build.VERSION.SDK_INT >= 31) {
            val current = manager.communicationDevice
            if (routeOf(current) != desired) {
                val target = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { routeOf(it) == desired }
                if (target == null || !manager.setCommunicationDevice(target)) {
                    // \u76ee\u6807\u8bbe\u5907\u521a\u88ab\u62d4\u6389/\u7cfb\u7edf\u62d2\u9009:\u7559\u5728\u7cfb\u7edf\u9ed8\u8ba4\u4e0a,\u9009\u4e2d\u6001\u7167\u5b9e\u8bfb
                }
            }
        } else {
            val wantSpeaker = desired == RouteDevice.Speaker
            if (manager.isSpeakerphoneOn != wantSpeaker) {
                runCatching { manager.isSpeakerphoneOn = wantSpeaker }
            }
        }
        _route.value = readSystemRoute(available)
    }

    /** \u7cfb\u7edf\u5f53\u524d\u5b9e\u9645\u901a\u4fe1\u8bbe\u5907;\u8bfb\u4e0d\u5230\u901a\u4fe1\u8bbe\u5907\u65f6\u6309\u53ef\u7528\u96c6\u5408\u63a8\u9ed8\u8ba4(\u542c\u7b52\u5728\u573a\u9ed8\u8ba4\u542c\u7b52,\u5426\u5219\u626c\u58f0\u5668)\u3002 */
    private fun readSystemRoute(available: List<RouteDevice>): RouteDevice {
        if (Build.VERSION.SDK_INT >= 31) {
            routeOf(manager.communicationDevice)?.let { return it }
            return if (RouteDevice.Earpiece in available) RouteDevice.Earpiece else RouteDevice.Speaker
        }
        return when {
            manager.isSpeakerphoneOn -> RouteDevice.Speaker
            manager.isWiredHeadsetOn -> RouteDevice.Wired
            manager.isBluetoothScoOn -> RouteDevice.Bluetooth
            RouteDevice.Earpiece in available -> RouteDevice.Earpiece
            else -> RouteDevice.Speaker
        }
    }

    private fun availableDevices(): List<RouteDevice> =
        manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).mapNotNull { routeOf(it) }.distinct()

    private companion object {
        fun routeOf(device: AudioDeviceInfo?): RouteDevice? = when (device?.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> RouteDevice.Speaker
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> RouteDevice.Earpiece
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            -> RouteDevice.Wired
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_HEARING_AID,
            -> RouteDevice.Bluetooth
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
            -> RouteDevice.Wired
            else -> null
        }
    }
}
