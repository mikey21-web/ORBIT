package com.orbit.assistant.core.model.oauth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** OauthUrls \u7684\u6ce8\u91ca\u8bf4 userinfo \u4e00\u5f8b\u62d2\u7edd;\u53ea\u5199\u4e86\u5bc6\u7801\u3001\u6ca1\u5199\u7528\u6237\u540d\u65f6\u4e5f\u4e0d\u80fd\u4f8b\u5916\u3002 */
class OauthUrlsUserinfoTest {
    private val hosts = setOf("auth.x.ai")

    @Test fun passwordOnlyUserInfoIsRejected() {
        assertFalse(OauthUrls.allowed("https://:secret@auth.x.ai/token", hosts))
        assertFalse(OauthUrls.allowed("https://user:@auth.x.ai/token", hosts))
        assertFalse(OauthUrls.allowed("https://user:pw@auth.x.ai/token", hosts))
    }

    @Test fun aPlainHttpsUrlOnAnAllowedHostStillPasses() {
        assertTrue(OauthUrls.allowed("https://auth.x.ai/oauth2/token", hosts))
        assertFalse(OauthUrls.allowed("http://auth.x.ai/oauth2/token", hosts))
        assertFalse(OauthUrls.allowed("https://evil.example/token", hosts))
    }
}
