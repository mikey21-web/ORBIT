package com.orbit.assistant.proactive

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

/** \u901a\u77e5\u76d1\u542c\u7684\u6e05\u5355\u5199\u6cd5:\u9ed8\u8ba4\u505c\u7528(\u6ca1\u5f00\u529f\u80fd\u65f6\u7cfb\u7edf\u300c\u901a\u77e5\u4f7f\u7528\u6743\u300d\u91cc\u6ca1\u6709 Orbit),\u53ea\u6ee4\u5e38\u9a7b\u901a\u77e5\u3002 */
class ProactiveManifestTest {
    private val ns = "http://schemas.android.com/apk/res/android"

    @Test fun listenerIsDisabledByDefaultAndOnlyFiltersOngoing() {
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
        val services = doc.getElementsByTagName("service")
        val s = (0 until services.length).map { services.item(it) as Element }
            .single { it.getAttributeNS(ns, "name") == ".proactive.NoticeListenerService" }
        assertEquals("false", s.getAttributeNS(ns, "enabled"))
        assertEquals("android.permission.BIND_NOTIFICATION_LISTENER_SERVICE", s.getAttributeNS(ns, "permission"))
        val metas = s.getElementsByTagName("meta-data")
        val filters = (0 until metas.length).map { metas.item(it) as Element }
            .single { it.getAttributeNS(ns, "name") == "android.service.notification.disabled_filter_types" }
        assertEquals("ongoing", filters.getAttributeNS(ns, "value"))
    }
}
