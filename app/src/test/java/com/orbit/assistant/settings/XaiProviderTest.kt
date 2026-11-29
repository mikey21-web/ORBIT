package com.orbit.assistant.settings

import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ListedModel
import com.orbit.assistant.core.model.ModelListResult
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.oauth.AccountSession
import com.orbit.assistant.core.model.oauth.XaiAuth
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.KeyGenerator

/** \u8ba2\u9605\u767b\u5f55\u5b58\u8fdb\u548c API Key \u4e00\u6837\u7684\u52a0\u5bc6\u6587\u4ef6,\u5217\u6a21\u578b\u65f6\u7528\u8bbf\u95ee\u4ee4\u724c,\u4e0d\u628a\u4ee4\u724c\u5199\u8fdb\u914d\u7f6e\u3002 */
class XaiProviderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val caps = Capabilities(toolCalls = true, vision = false, contextTokens = 128_000, reasoning = true)

    private fun store(lister: suspend (ProviderConfig.Kind, String, String?, Map<String, String>) -> ModelListResult = { _, _, _, _ ->
        ModelListResult.Ok(emptyList())
    }) = ProviderStore(tmp.root, AesGcmKeyCipher { key }, modelLister = lister)

    @Test fun xaiSessionIsEncryptedAndListingUsesTheAccessToken() = runTest {
        val calls = mutableListOf<Triple<ProviderConfig.Kind, String, String?>>()
        val s = store { kind, url, token, _ ->
            calls += Triple(kind, url, token)
            ModelListResult.Ok(listOf(ListedModel("grok-4")))
        }
        val session = AccountSession(
            provider = XaiAuth.PROVIDER, accountId = "u", label = "a@b.test",
            accessToken = "xai-access-SECRET", refreshToken = "xai-refresh-SECRET",
            expiresAtMs = System.currentTimeMillis() + 3_600_000, apiBase = XaiAuth.API_BASE, clientId = XaiAuth.CLIENT_ID,
            issuer = XaiAuth.ISSUER,
        )
        val p = s.connectAccount(session, listOf(ListedModel("grok-4")))
        assertEquals(ProviderConfig.Kind.Xai, p.kind)
        assertEquals(ProviderStore.XAI_NAME, p.name)
        assertEquals(XaiAuth.API_BASE, p.baseUrl)
        assertEquals(session, s.accountSession(p.id))
        tmp.root.walk().filter(File::isFile).forEach { f ->
            assertFalse(f.name, f.readText().contains("SECRET"))
        }
        s.listModels(p)
        assertEquals(Triple(ProviderConfig.Kind.Xai, XaiAuth.API_BASE, "xai-access-SECRET"), calls.single())
        assertTrue(s.use(ModelRole.Main, p.id, "grok-4", caps))
        // \u518d\u767b\u5f55\u66f4\u65b0\u540c\u4e00\u5bb6
        s.connectAccount(session.copy(accessToken = "xai-access-2"), listOf(ListedModel("grok-4")))
        assertEquals(1, s.providers.value.count { it.kind == ProviderConfig.Kind.Xai })
        s.signOutAccount(p.id)
        assertFalse(s.accountSession(p.id)!!.signedIn)
        assertEquals("a@b.test", s.accountSession(p.id)!!.label)
    }
}
