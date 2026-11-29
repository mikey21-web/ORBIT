package com.orbit.assistant.core.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnTextTest {
    private fun auth(s: String) = LearnText.authCode(LearnText.nfkc(s))

    @Test fun loginCodesUnderOtherNamesAreCaught() {
        listOf(
            "\u767b\u5f55\u7801 482913", "\u767b\u5f55\u7801482913", "\u767b\u5f55\u7801:482913", "\u767b\u5f55\u7801\u662f 482913", "\u4f60\u7684\u767b\u9646\u7801\u4e3a 4829",
            "482913 \u662f\u4f60\u7684\u767b\u5f55\u7801", "\u6388\u6743\u7801 A-482913", "\u786e\u8ba4\u7801 482 913", "\u767b\u5f55\u7801 4 8 2 9 1 3",
            "\u767b\u5f55\u7801 \uff14\uff18\uff12\uff19\uff11\uff13", "\u9a57\u8b49\u78bc 482913", "\u767b\u5165\u78bc\uff1a482913", "\u767b\u5f55\u7801(482913)", "\u767b\u5f55\u7801\u3010482913\u3011",
            "\u5bc6\u78bc abc12345", "パスワード: hunter2x", "비밀번호 1234", "contraseña: abc12345", "senha 482913", "пароль qwerty12",
            "\u8a8d\u8a3cコード 482913", "인증번호 482913", "인증 코드: 482913",
            "código de verificación: 482913", "Código de verificação 482913",
            "Код подтверждения: 482913", "Kode verifikasi 482913", "رمز التحقق 482913", "کد تایید ۴۸۲۹۱۳",
        ).forEach { assertTrue(it, auth(it)) }
    }

    @Test fun aBareEnglishCodeIsCaughtUnlessTheWordBeforeSaysOtherwise() {
        listOf(
            "Login code: 482913", "Your code is 482913", "Your Example ID Code is: 482913", "sign-in code 482913",
            "Your chat code: 482-913", "482913 is your login code", "482913 is your Example verification code",
            "code 482913", "Code: 4829", "code is 4829",
        ).forEach { assertTrue(it, auth(it)) }
        listOf(
            "zip code 10001", "Postal code: 100080", "error code 5001", "QR code 1234", "promo code 2024",
            "code review 2026", "barcode 12345678", "decode 12345", "10001 is your zip code",
            // \u53ea\u9694\u7740\u7a7a\u683c\u7684 4 \u4f4d\u6570\u591a\u534a\u662f\u5e74\u4efd
            "Advent of Code 2026", "Summer of Code 2026", "Code 2026 \u5927\u4f1a", "the code issue 12345",
        ).forEach { assertFalse(it, auth(it)) }
    }

    @Test fun codesThatAreNotCredentialsAndOrdinaryNumbersStay() {
        listOf(
            "\u53d6\u4ef6\u7801 482913", "\u5151\u6362\u7801 482913", "\u9080\u8bf7\u7801 482913", "\u626b\u4e8c\u7ef4\u7801\u9886 5000 \u79ef\u5206", "\u90ae\u7f16 100080", "\u9875\u7801 1024",
            "\u5230\u8d26 3500 \u5143", "\u8ba2\u5355 2026 \u5e74 11 \u6708\u53d1\u8d27", "\u9519\u8bef\u4ee3\u7801 5001", "\u7535\u8bdd\u53f7\u7801 4829", "\u767b\u5f55\u7801\u5df2\u53d1\u9001,5 \u5206\u949f\u5185\u6709\u6548",
            "\u786e\u8ba4\u7801\u5934\u7684 2026 \u73ed\u6b21", "contraseña nueva enviada", "senha incorreta", "パスワード reset", "\u5bc6\u78bc\u5df2\u66f4\u65b0",
            // \u5bc6\u7801\u8fd9\u4e2a\u8bcd\u540e\u9762\u7684\u53e5\u5b50\u91cc\u6709\u4e2a\u6570\u5b57,\u4e0d\u662f\u5bc6\u7801
            "senha alterada em 12 de novembro", "contraseña cambiada el 12 de noviembre", "kata sandi diubah pada 12 November",
        ).forEach { assertFalse(it, auth(it)) }
    }

    private fun mask(s: String) = LearnText.maskLinksAndLongNumbers(s, LearnTuning.NOTE_DIGIT_RUN_MAX)

    @Test fun datesTimesAndAmountsAreNotTakenForASplitNumber() {
        listOf(
            "2026-11-12 \u5f00\u4f1a", "2026-11-12 15:30 \u5f00\u4f1a", "2026-11-12 15 \u70b9\u5f00\u4f1a", "11-12 \u81f3 11-15 \u51fa\u5dee", "\u6bd4\u5206 3-2",
            "10-12 \u70b9\u4e4b\u95f4\u9001\u5230", "\u5230\u8d26 1 200 \u5143", "2026-11-12 2026-11-15 \u4e24\u5929", "2026-1-5 \u81f3 2026-1-9",
            "\u6bd4\u5206 3-2 1-0 2-2 4-1 0-0", "\u53f7\u7801 03 12 25 31 33 08 11", "11-12 15:30 \u5230 16:00", "3 \u53f7\u697c 2 \u5355\u5143 1201",
            "\u7b2c 12 \u671f 2026 \u5e74 11 \u6708", "100-200 \u5143,\u5171 3 \u4ef6", "2026 11 12",
            // \u4e24\u6bb5\u7684\u662f\u8303\u56f4
            "\u85aa\u8d44 15000-25000 \u5143", "10000-12000 \u6b65", "10000 12000",
            // \u65e5\u5728\u524d\u7684\u65e5\u671f\u3001\u522b\u7684\u6a2a\u7ebf
            "12-11-2026 15:30 meeting", "5-1-2026 9:00", "2026–11–12 15:30", "2026‐11‐12 15 \u70b9",
        ).forEach {
            assertEquals(it, mask(it))
            assertFalse(it, LearnText.longDigits(LearnText.nfkc(it)))
        }
        // \u516d\u4f4d\u7684\u4e00\u6bb5\u5728\u53e5\u5b50\u91cc\u7559\u7740(\u540d\u5b57\u91cc\u672c\u6765\u5c31\u4e0d\u8bb8\u6709\u516d\u4f4d\u8fde\u7740\u7684\u6570\u5b57,\u90a3\u662f\u539f\u6709\u7684\u89c4\u77e9)
        assertEquals("\u9884\u7b97 100000-200000 \u5143", mask("\u9884\u7b97 100000-200000 \u5143"))
    }

    @Test fun aNumberWrittenInGroupsIsMaskedWhole() {
        assertEquals("\u56de\u7535 …", mask("\u56de\u7535 138 1234 5678"))
        assertEquals("\u56de\u7535 … \u627e\u738b", mask("\u56de\u7535 138-1234-5678 \u627e\u738b"))
        assertEquals("\u5ea7\u673a …", mask("\u5ea7\u673a 010-12345678")) // \u540e\u4e00\u6bb5\u672c\u6765\u5c31\u591f\u957f,\u524d\u9762\u7684\u533a\u53f7\u4e00\u8d77\u906e
        assertEquals("\u5361 … \u5df2\u6263\u6b3e", mask("\u5361 6222 0212 3456 7890 \u5df2\u6263\u6b3e"))
        assertEquals("\u5ba2\u670d …", mask("\u5ba2\u670d 1-800-123-4567"))
        assertEquals("\u56de\u7535 …", mask("\u56de\u7535 \uff11\uff13\uff18 \uff11\uff12\uff13\uff14 \uff15\uff16\uff17\uff18")) // \u5168\u89d2
        // \u65e5\u671f\u7559\u7740,\u540e\u9762\u7684\u53f7\u7801\u7167\u906e
        assertEquals("2026-11-12 \u56de\u7535 …", mask("2026-11-12 \u56de\u7535 138 1234 5678"))
        assertEquals("2026-11-12 …", mask("2026-11-12 138 1234 5678"))
        listOf("138 1234 5678", "\u738b 138-1234-5678", "010-12345678").forEach {
            assertTrue(it, LearnText.longDigits(LearnText.nfkc(it)))
        }
    }

    @Test fun moreDomainEndingsAreRecognised() {
        listOf("example.dev", "\u770b campus.example.edu \u7684\u901a\u77e5", "agency.gov/notice", "news.example.uk", "shop.example.tech/abc", "a.example.jp").forEach {
            assertTrue(it, LearnText.urlLike(LearnText.nfkc(it)))
            assertFalse(it, "example" in mask(it) || "agency" in mask(it))
        }
        assertEquals("\u8be6\u60c5\u89c1 … \u548c …", mask("\u8be6\u60c5\u89c1 docs.example.dev/start \u548c example.edu"))
    }

    @Test fun ordinaryNamesWithADotAreNotTakenForAddresses() {
        listOf(
            "Node.js", "Vue.js \u548c Next.js", "README.md", "main.py", "v1.2.3", "Mr.Wang \u6765\u7535", "3.5 \u6298", "10 a.m. \u5f00\u4f1a",
            "No.1 \u4e2d\u5b66", "e.g. \u5468\u4e94", "report.pdf", "build.gradle.kts", "example.devices", "foo.community",
            "ABC Co.Ltd", "XYZ Pte.Ltd", "Dr.Au", "Mr.Page", "Mr.Art",
        ).forEach {
            assertFalse(it, LearnText.urlLike(LearnText.nfkc(it)))
            assertEquals(it, mask(it))
        }
    }

    @Test fun theWholeGateStillIncludesTheMainFilter() {
        assertTrue(LearnText.sensitive("\u9a8c\u8bc1\u7801 482913"))
        assertTrue(LearnText.sensitive("\u767b\u5f55\u7801 482913"))
        assertFalse(LearnText.sensitive("\u53d6\u4ef6\u7801 482913"))
        assertFalse(LearnText.sensitive("\u5468\u4e94 15:30 \u5f00\u4f1a"))
    }
}
