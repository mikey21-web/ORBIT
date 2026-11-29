package com.orbit.assistant.selfcheck

/**
 * \u81ea\u68c0\u91cc\u6309\u8fd4\u56de\u3001\u7b49\u9875\u9762\u79bb\u5f00:\u6309\u4e4b\u524d\u5f39\u7740\u8f93\u5165\u6cd5\u7684\u90a3\u4e00\u4e0b,\u5b89\u5353\u5148\u62ff\u53bb\u6536\u8d77\u8f93\u5165\u6cd5(\u6216\u5148\u6e05\u6389\u6ca1\u4e0a\u5c4f\u7684\u5b57),\u4e0d\u7b97\u4e00\u6b21;
 * \u8f93\u5165\u6cd5\u6ca1\u5f39\u7740\u65f6\u6309\u4e86 [tries] \u4e0b\u9875\u9762\u8fd8\u5728\u624d\u7b97\u5931\u8d25\u3002\u4e00\u5171\u6700\u591a\u6309 [maxPresses] \u4e0b,\u8f93\u5165\u6cd5\u6536\u4e0d\u8d77\u6765\u4e5f\u4e0d\u4f1a\u4e00\u76f4\u6309\u4e0b\u53bb\u3002
 */
internal object BackPresses {
    suspend fun until(
        tries: Int,
        maxPresses: Int,
        keyboardUp: suspend () -> Boolean,
        press: suspend () -> Unit,
        left: suspend () -> Boolean,
    ): Boolean {
        var counted = 0
        var presses = 0
        while (counted < tries && presses < maxPresses) {
            val keyboard = keyboardUp()
            press()
            presses++
            if (left()) return true
            if (!keyboard) counted++
        }
        return false
    }
}
