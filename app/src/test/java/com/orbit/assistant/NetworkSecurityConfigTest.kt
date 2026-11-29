package com.orbit.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * \u7f51\u7edc\u5b89\u5168\u914d\u7f6e\u7684\u5b88\u62a4:\u4f01\u4e1a\u5185\u7f51\u81ea\u5efa\u670d\u52a1\u9760\u8fd9\u4e24\u6761\u58f0\u660e\u76f4\u8fde(\u660e\u6587 http + \u7528\u6237\u5b89\u88c5\u7684 CA),
 * \u5220\u6389\u4efb\u4f55\u4e00\u6761\u90fd\u4f1a\u9000\u5316\u6210\u300c\u53ea\u4fe1\u7cfb\u7edf\u8bc1\u4e66\u7684\u52a0\u5bc6\u7aef\u70b9\u300d,#361 \u7684\u573a\u666f\u91cd\u65b0\u8fde\u4e0d\u4e0a\u3002
 */
class NetworkSecurityConfigTest {

    private fun config(): Element {
        val file = File("src/main/res/xml/network_security_config.xml")
        assertTrue("network security config not found from ${File(".").absolutePath}", file.exists())
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement as Element
    }

    private fun baseConfig(): Element {
        val configs = config().getElementsByTagName("base-config")
        assertEquals("expected exactly one base-config", 1, configs.length)
        return configs.item(0) as Element
    }

    /** \u7528\u6237\u81ea\u5df1\u5728\u672c\u673a\u6216\u5c40\u57df\u7f51\u8dd1\u7684\u6a21\u578b\u670d\u52a1\u591a\u534a\u53ea\u6709 http,\u8fd9\u6761\u5220\u4e86\u5b83\u4eec\u5168\u8fde\u4e0d\u4e0a\u3002 */
    @Test
    fun cleartextIsBlockedByDefaultExceptLocalHosts() {
        assertEquals("false", baseConfig().getAttribute("cleartextTrafficPermitted"))
        val configs = config().getElementsByTagName("domain-config")
        assertEquals("expected exactly one domain-config", 1, configs.length)
        val local = configs.item(0) as Element
        assertEquals("true", local.getAttribute("cleartextTrafficPermitted"))
        val domains = local.getElementsByTagName("domain")
        val names = (0 until domains.length).map { domains.item(it).textContent.trim() }
        assertEquals(2, names.size)
        assertEquals(setOf("localhost", "127.0.0.1"), names.toSet())
    }

    /**
     * \u516c\u53f8\u5185\u90e8 CA \u7b7e\u53d1\u7684\u81ea\u5efa\u7aef\u70b9(GPUStack/vLLM \u4e00\u7c7b)\u5168\u9760\u7528\u6237 CA \u8fd9\u6761:\u663e\u5f0f\u58f0\u660e\u951a\u70b9\u540e\u7cfb\u7edf\u9ed8\u8ba4
     * \u4e0d\u518d\u63a5\u53d7\u7528\u6237\u8bc1\u4e66,\u666e\u901a\u7528\u6237\u6ca1\u6709 root \u88c5\u4e0d\u8fdb\u7cfb\u7edf\u4fe1\u4efb\u533a\u3002\u88c5 CA \u9700\u7528\u6237\u5728\u7cfb\u7edf\u8bbe\u7f6e\u91cc\u4e3b\u52a8\u64cd\u4f5c\u3002
     */
    @Test
    fun trustAnchorsUseSystemCertificatesOnly() {
        val anchors = baseConfig().getElementsByTagName("certificates")
        val sources = (0 until anchors.length).map { (anchors.item(it) as Element).getAttribute("src") }
        assertEquals(setOf("system"), sources.toSet())
    }
}
