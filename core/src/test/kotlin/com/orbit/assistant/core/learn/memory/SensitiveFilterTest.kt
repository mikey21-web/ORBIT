package com.orbit.assistant.core.learn.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SensitiveFilterTest {
    @Test fun passwordWithDigitsHit() {
        assertEquals("password", SensitiveFilter.hit("\u652f\u4ed8\u5bc6\u7801\u662f123456"))
        assertNotNull(SensitiveFilter.hit("\u95e8\u7981\u53e3\u4ee4:8866"))
        assertNotNull(SensitiveFilter.hit("123456\u662f\u6211\u7684\u5bc6\u7801"))
        assertNull(SensitiveFilter.hit("\u7528\u6237\u5fd8\u4e86\u5bc6\u7801\u65f6\u4f1a\u627e\u5ba2\u670d")) // \u53ea\u6709\u5173\u952e\u8bcd,\u4e0d\u5e26\u6570\u5b57\u5b57\u6bcd\u4e32
    }

    @Test fun verificationCodeHit() {
        assertNotNull(SensitiveFilter.hit("\u9a8c\u8bc1\u7801 4821"))
        assertNotNull(SensitiveFilter.hit("\u4fe1\u7528\u5361 CVV \u662f 1234"))
        assertNotNull(SensitiveFilter.hit("PIN: 0000"))
    }

    @Test fun idNumberHit() {
        assertEquals("id_number", SensitiveFilter.hit("\u6211\u7684\u8eab\u4efd\u8bc1 11010519491231002X"))
        assertEquals("id_number", SensitiveFilter.hit("\u8bc1\u4ef6\u53f7440308199001011239"))
    }

    @Test fun idFormatWithBadDateOrCheckDigitNotId() {
        assertNotEquals("id_number", SensitiveFilter.hit("\u5355\u53f7 440308199001011234")) // \u6821\u9a8c\u4f4d\u4e0d\u5bf9
        assertNotEquals("id_number", SensitiveFilter.hit("\u5355\u53f7 110105194913310021")) // 13 \u6708
    }

    @Test fun fullWidthAndSpacedDigitsHit() {
        assertNotNull(SensitiveFilter.hit("\u9a8c\u8bc1\u7801 1 2 3 4"))
        assertNotNull(SensitiveFilter.hit("\u652f\u4ed8\u5bc6\u7801\u662f\uff11\uff12\uff13\uff14\uff15\uff16"))
        assertEquals("id_number", SensitiveFilter.hit("\u8eab\u4efd\u8bc1\uff11\uff11\uff10\uff11\uff10\uff15\uff11\uff19\uff14\uff19\uff11\uff12\uff13\uff11\uff10\uff10\uff12\uff38"))
    }

    @Test fun pinAndOtpNeedDigits() {
        assertNotNull(SensitiveFilter.hit("otp 552211"))
        assertNull(SensitiveFilter.hit("pin this note to the top"))
        assertNull(SensitiveFilter.hit("PIN: abcd"))
    }

    @Test fun luhnCardHit() {
        assertEquals("card_number", SensitiveFilter.hit("\u5361\u53f7 4111111111111111"))
        assertEquals("card_number", SensitiveFilter.hit("\u5361\u53f7 4111 1111 1111 1111"))
        assertEquals("card_number", SensitiveFilter.hit("\u5361\u53f76222020200112233446")) // 19 \u4f4d,\u8fc7 Luhn
    }

    @Test fun nonLuhnLongNumberNotHit() {
        assertNull(SensitiveFilter.hit("\u8ba2\u5355\u53f7 4111111111111112"))
    }

    @Test fun phoneAndAddressAllowed() {
        assertNull(SensitiveFilter.hit("\u6211\u624b\u673a\u53f7 13800138000"))
        assertNull(SensitiveFilter.hit("\u5bc4\u5230\u6d66\u4e1c\u5f20\u6c5f\u8def 100 \u53f7"))
        assertNull(SensitiveFilter.hit("\u7528\u6237\u7684\u5988\u5988\u5728\u5fae\u4fe1\u91cc\u5907\u6ce8\u4e3a\u300e\u8001\u5988\u300f,\u751f\u65e5 1960-05-01"))
        assertNull(SensitiveFilter.hit("\u7528\u6237\u628a\u4fbf\u7b7e\u7f6e\u9876 pinned \u4e86 2024 \u5e74\u7684\u8ba1\u5212")) // pin \u8981\u6574\u8bcd
    }

    @Test fun apiKeyHit() {
        assertEquals("api_key", SensitiveFilter.hit("key \u662f sk-" + "a1B2c3D4e5F6g7H8i9J0k1L2"))
    }

    @Test fun englishVariantsHit() {
        assertNotNull(SensitiveFilter.hit("my password is hunter2"))
        assertNotNull(SensitiveFilter.hit("Passcode: 7788"))
        assertNotNull(SensitiveFilter.hit("the verification code was 552211"))
        assertNotNull(SensitiveFilter.hit("security code 998"+"7"))
    }
}
