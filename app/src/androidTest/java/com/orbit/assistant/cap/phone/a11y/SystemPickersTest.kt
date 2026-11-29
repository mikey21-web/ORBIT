package com.orbit.assistant.cap.phone.a11y

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** \u771f\u673a:\u7cfb\u7edf\u9009\u62e9\u5668\u3001\u6587\u4ef6\u9009\u62e9\u5668\u3001\u6743\u9650\u6846\u7684\u5305\u540d\u6309\u6807\u51c6 Intent \u80fd\u89e3\u6790\u51fa\u6765,\u4e14\u4e0d\u4f1a\u628a\u666e\u901a App \u7b97\u8fdb\u53bb\u3002 */
@RunWith(AndroidJUnit4::class)
class SystemPickersTest {
    @Test
    fun resolvesThePickersOfThisDevice() {
        val pm = InstrumentationRegistry.getInstrumentation().targetContext.packageManager
        val pickers = SystemPickers.resolve(pm)
        // \u81f3\u5c11\u89e3\u6790\u51fa\u6743\u9650\u6846\u548c\u6587\u4ef6\u9009\u62e9\u5668(AOSP \u90fd\u6709)
        assertTrue(pickers.toString(), pickers.size >= 3)
        val documents = pm.resolveActivity(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 0)
            ?.activityInfo?.packageName
        assertTrue("$documents not in $pickers", documents == null || documents in pickers)
        assertTrue(pickers.none { it == "com.android.settings" || it.startsWith("com.orbit") })
        assertTrue(SystemPickers.settingsPackage(pm) == DeviceSupport.SETTINGS)
    }
}
