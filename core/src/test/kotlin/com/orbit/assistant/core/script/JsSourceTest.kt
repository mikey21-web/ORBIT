package com.orbit.assistant.core.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JsSourceTest {
    private fun bad(code: String) = assertTrue(code, JsSource.usesImport(code))
    private fun fine(code: String) = assertFalse(code, JsSource.usesImport(code))

    @Test fun importKeywordAnywhereInCodeIsFound() {
        bad("await import('x')")
        bad("import ( u )")
        bad("import/**/('x')")
        bad("import/* a */ /* b */('x')")
        bad("import//c\n('x')")
        bad("import\n\t(\n'x')")
        bad("import.meta")
        bad("\\u0069mport('x')")
        bad("\\u{69}mport('x')")
        bad("const f = () => import('x')")
        bad("`a\${import('x')}b`")
        bad("`a\${ { k: `\${import('x')}` } }b`")
        bad("x = a\n<!-- import('x')")
    }

    @Test fun wordInsideStringsCommentsAndRegexesIsFine() {
        fine("'import(x)'")
        fine("\"import\"")
        fine("// import('x')\nreturn 1")
        fine("/* import('x') */ 1")
        fine("`import \${1 + 1} import`")
        fine("/import\\(/.test(s)")
        fine("const important = 1; return important")
        fine("[...document.querySelectorAll('li')].map(e => e.textContent)")
    }

    @Test fun ambiguousSlashCannotHideImport() {
        // `)` \u4e4b\u540e\u7684 / \u82e5\u88ab\u5f53\u6210\u9664\u53f7,\u540e\u9762\u7684\u5f15\u53f7\u4f1a\u628a import \u541e\u8fdb\u300c\u5b57\u7b26\u4e32\u300d;\u4e24\u79cd\u8bfb\u6cd5\u90fd\u8d70,\u6240\u4ee5\u7167\u6837\u627e\u5230
        bad("if (a) /'/; import('x'); '/")
        bad("if (a) {} /'/; import('x'); '/")
        // \u53cd\u8fc7\u6765:\u771f\u7684\u662f\u9664\u53f7,\u82e5\u88ab\u5f53\u6210\u6b63\u5219\u4f1a\u628a import \u541e\u8fdb\u300c\u6b63\u5219\u300d
        bad("x = (a) / 2; import('x'); y = 1 / 3")
        bad("i++ /'/; import('x'); '/")
        bad("of /'/; import('x'); '/")
    }

    @Test fun ordinaryDivisionAndRegexesStillReadFine() {
        fine("const r = (a + b) / 2; return r / 3")
        fine("return /a\\/b[/]c/g.test(s) ? x / y : 0")
        fine("const s = 'a/b'; const t = s.split('/')")
    }
}
