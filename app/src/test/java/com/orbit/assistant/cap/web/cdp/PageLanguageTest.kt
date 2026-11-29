package com.orbit.assistant.cap.web.cdp

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PageLanguageTest {
    private val engine = listOf(Brand("Chromium", "152", "152.0.7977.64"), Brand("Android WebView", "152", "152.0.7977.64"))
    private val mobileUa = "Mozilla/5.0 (Linux; Android 14; K; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/152.0.7977.64 Mobile Safari/537.36"
    private val mobileMeta = DesktopProfile.metadata(engine, "152.0.7977.64", "Android", "14.0.0", "", "K", mobile = true, bitness = "", wow64 = false)

    @Test fun headerComesFromTheTag() {
        assertEquals("en-US,en", PageLanguage.acceptLanguage("en-Latn-US"))
        // \u6587\u5b57\u4f53\u7cfb\u4e0d\u5199
        assertEquals("sr-RS,sr", PageLanguage.acceptLanguage("sr-Latn-RS"))
        assertEquals("pt-BR,pt", PageLanguage.acceptLanguage("pt-BR"))
        assertEquals("id-ID,id", PageLanguage.acceptLanguage("in-ID"))
        // \u6ca1\u6709\u5730\u533a\u53ea\u5199\u8bed\u8a00
        assertEquals("fr", PageLanguage.acceptLanguage("fr"))
    }

    @Test fun desktopOverrideGetsTheLanguageOnlyWhenChosen() {
        val o = DesktopProfile.userAgentOverride("152", "152.0.7977.64", DesktopProfile.brands(engine, "152", "152.0.7977.64"))
        assertSame(o, PageLanguage.withLanguage(o, null))
        val chosen = PageLanguage.withLanguage(o, "en-US,en")
        assertEquals("en-US,en", chosen["acceptLanguage"]!!.jsonPrimitive.content)
        // \u8eab\u4efd\u5176\u4f59\u5404\u9879\u4e0d\u53d8
        assertEquals(o, chosen - "acceptLanguage")
    }

    @Test fun mobileFollowingTheSystemClearsTheOverride() {
        val o = PageLanguage.mobileOverride(mobileUa, mobileMeta, null)
        assertEquals("", o["userAgent"]!!.jsonPrimitive.content)
        assertEquals(setOf("userAgent"), o.keys)
        // \u62ff\u4e0d\u5230\u9ed8\u8ba4 UA \u65f6\u4e5f\u4e0d\u53bb\u9020\u4e00\u4e2a
        assertEquals("", PageLanguage.mobileOverride("", mobileMeta, "en-US,en")["userAgent"]!!.jsonPrimitive.content)
    }

    @Test fun mobileWithAChosenLanguageKeepsTheDefaultIdentity() {
        val o = PageLanguage.mobileOverride(mobileUa, mobileMeta, "en-US,en")
        assertEquals(mobileUa, o["userAgent"]!!.jsonPrimitive.content)
        assertEquals("en-US,en", o["acceptLanguage"]!!.jsonPrimitive.content)
        assertFalse("platform" in o)
        val meta = o["userAgentMetadata"]!!.jsonObject
        assertTrue(meta["mobile"]!!.jsonPrimitive.boolean)
        assertEquals("Android", meta["platform"]!!.jsonPrimitive.content)
        assertEquals("K", meta["model"]!!.jsonPrimitive.content)
        // \u624b\u673a\u7248\u7684\u54c1\u724c\u7167\u5185\u6838\u7ed9\u7684,Android WebView \u7559\u7740
        assertEquals(listOf("Chromium", "Android WebView"), meta["brands"]!!.jsonArray.map { it.jsonObject["brand"]!!.jsonPrimitive.content })
        // \u53d6\u4e0d\u5230\u9ed8\u8ba4 UA-CH \u65f6\u53ea\u5e26 UA \u548c\u8bed\u8a00
        assertEquals(setOf("userAgent", "acceptLanguage"), PageLanguage.mobileOverride(mobileUa, null, "fr-FR,fr").keys)
    }
}
