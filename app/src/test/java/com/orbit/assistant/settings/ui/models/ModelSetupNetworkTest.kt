package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.core.model.ListFailure
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.i18n.ChineseTexts
import com.orbit.assistant.settings.AesGcmKeyCipher
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderPresets
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.configFor
import com.orbit.assistant.settings.connect
import javax.crypto.KeyGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** \u5bf9\u7740\u672c\u5730\u670d\u52a1\u6838\u5bf9\u76ee\u5f55\u8bf7\u6c42\u4e0e\u7528\u6237\u5355\u72ec\u786e\u8ba4\u7684\u6a21\u578b\u8bd5\u8c03\u7528\u3002 */
class ModelSetupNetworkTest {
    @get:Rule val texts = ChineseTexts()
    @get:Rule val tmp = TemporaryFolder()

    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val server = MockWebServer().also { it.start() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After fun stop() {
        scope.cancel()
        server.shutdown()
    }

    private fun modelList(vararg ids: String): MockResponse {
        val models = ids.joinToString(",") { """{"id":"$it"}""" }
        return MockResponse().setHeader("Content-Type", "application/json")
            .setBody("""{"object":"list","data":[$models]}""")
    }

    private fun setUp(kind: ProviderConfig.Kind = ProviderConfig.Kind.OpenAiCompat): Pair<ProviderStore, ModelSetupViewModel> {
        val store = ProviderStore(tmp.root, AesGcmKeyCipher { key }, userAgent = "Orbit/1.2.3")
        val vm = ModelSetupViewModel(store, scope, io = Dispatchers.IO)
        vm.selectPreset(ProviderPresets.custom.label)
        vm.setKind(kind)
        vm.setBaseUrl(server.url("/").toString().trimEnd('/'))
        vm.setApiKey("sk")
        return store to vm
    }

    private fun ModelSetupViewModel.testAndWait() = runBlocking {
        testAndSave()
        withTimeout(15_000) { state.first { it.form.test != ListState.Running } }
    }

    @Test fun missingCatalogNeverFallsBackToAChatRequest() {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(404))
        val (store, vm) = setUp()
        vm.testAndWait()
        assertTrue(vm.state.value.form.noList)
        assertTrue(store.providers.value.isEmpty())
        vm.setModel("manual-model")
        vm.testAndWait()
        assertTrue(vm.state.value.form.noList)
        assertTrue(store.providers.value.isEmpty())
        assertTrue(store.list().isEmpty())

        runBlocking {
            vm.saveWithoutTest()
            // \u7b2c\u4e00\u5bb6\u670d\u52a1\u5546\u4e00\u51fa\u73b0\uff0c\u8868\u5355\u5c31\u53ef\u80fd\u9690\u85cf\uff1b\u4fdd\u5b58\u624b\u586b\u6a21\u578b\u5e76\u91cd\u7f6e\u8868\u5355\u540e\u624d\u56de\u5230 Idle\u3002
            withTimeout(15_000) { vm.state.first { !it.showForm && it.form.test == ListState.Idle } }
        }
        val saved = store.providers.value.single()
        assertEquals(setOf("manual-model"), saved.typedModels)
        assertTrue(saved.verifiedModels.isEmpty())
        assertNull(store.roles.value.main)
        assertEquals(listOf("/models", "/models"), List(server.requestCount) { server.takeRequest().path })
    }

    private fun toolCall(): MockResponse = MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
        "data: {\"type\":\"response.output_item.done\",\"item\":{\"type\":\"function_call\",\"call_id\":\"c1\",\"name\":\"get_time\",\"arguments\":\"{}\"}}\n\n" +
            "data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\"}}\n\n",
    )

    private fun rejected(): MockResponse = MockResponse().setResponseCode(400)
        .setHeader("Content-Type", "application/json").setBody("""{"error":{"message":"bad request"}}""")

    private fun ModelSetupViewModel.pickAndWait(role: ModelRole, providerId: String, model: String) = runBlocking {
        pick(role, providerId, model)
        withTimeout(15_000) { state.first { it.manualPick[providerId] != ListState.Running } }
    }

    /**
     * \u5df2\u7ecf\u6709\u4e3b\u6a21\u578b\u65f6\u4fdd\u5b58\u670d\u52a1\u5546\u53ea\u53d1\u4e00\u6b21 GET;\u4e4b\u540e\u6bcf\u6b21\u6362\u4e3b\u6a21\u578b\u53ea\u5bf9\u90a3\u4e00\u4e2a\u6a21\u578b\u53d1\u4e00\u6b21\u8bf7\u6c42,\u6ca1\u901a\u8fc7\u539f\u6765\u7684\u4e3b\u6a21\u578b\u4e0d\u53d8;
     * \u6838\u5b9e\u8fc7\u7684\u6a21\u578b\u4e0d\u518d\u53d1\u8bf7\u6c42\u3002
     */
    @Test fun savingWithAMainSendsOnlyTheCatalogRequestAndEachMainChoiceProbesOnce() {
        server.enqueue(modelList("gpt-x", "gpt-y", "tts-z"))
        server.enqueue(toolCall())
        server.enqueue(rejected())
        val (store, vm) = setUp(ProviderConfig.Kind.OpenAiResponses)
        val other = store.connect("Other", ProviderConfig.Kind.OpenAiCompat, "https://other.test/v1", "k", emptyList())
        assertTrue(store.use(ModelRole.Main, other.id, "old-main", ProviderPresets.custom.capabilities))
        vm.testAndWait()
        val saved = store.providers.value.first { it.id != other.id }
        assertEquals(listOf("gpt-x", "gpt-y", "tts-z"), saved.models.orEmpty().map { it.id })
        assertEquals("old-main", store.configFor(ModelRole.Main)?.model)
        assertEquals(1, server.requestCount)

        vm.pickAndWait(ModelRole.Main, saved.id, "gpt-y")
        assertEquals("gpt-y", store.configFor(ModelRole.Main)?.model)
        assertEquals(setOf("gpt-y"), store.provider(saved.id)?.verifiedModels)
        vm.pickAndWait(ModelRole.Main, saved.id, "gpt-x")
        assertTrue(vm.state.value.manualPick[saved.id] is ListState.Failed)
        assertEquals("\u6ca1\u901a\u8fc7\u4e0d\u6362", "gpt-y", store.configFor(ModelRole.Main)?.model)

        val requests = List(server.requestCount) { server.takeRequest() }
        assertEquals(listOf("GET /models", "POST /responses", "POST /responses"), requests.map { "${it.method} ${it.path}" })
        assertTrue(requests.all { it.getHeader("Authorization") == "Bearer sk" })
        assertTrue(requests[1].body.readUtf8().contains("\"model\":\"gpt-y\""))
        assertTrue(requests[2].body.readUtf8().contains("\"model\":\"gpt-x\""))
    }

    /** \u624b\u586b\u7684\u8f7b\u91cf\u6a21\u578b\u5bf9\u90a3\u4e00\u4e2a\u6a21\u578b\u53d1\u4e00\u6b21\u8bd5\u8c03\u7528;\u6ca1\u901a\u8fc7,\u539f\u6765\u7684\u8f7b\u91cf\u4e0d\u52a8\u3002 */
    @Test fun typedLightModelIsProbedOnceAndRejectedOnFailure() {
        server.enqueue(modelList("gpt-x"))
        server.enqueue(rejected())
        val (store, vm) = setUp(ProviderConfig.Kind.OpenAiResponses)
        val other = store.connect("Other", ProviderConfig.Kind.OpenAiCompat, "https://other.test/v1", "k", emptyList())
        assertTrue(store.use(ModelRole.Main, other.id, "old-main", ProviderPresets.custom.capabilities))
        assertTrue(store.use(ModelRole.Light, other.id, "old-light", ProviderPresets.custom.capabilities))
        vm.testAndWait()
        val saved = store.providers.value.first { it.id != other.id }
        runBlocking {
            vm.pickManual(ModelRole.Light, saved.id, "gpt-typo")
            withTimeout(15_000) { vm.state.first { it.manualPick[saved.id] is ListState.Failed } }
        }
        assertEquals("old-light", store.configFor(ModelRole.Light)?.model)
        val requests = List(server.requestCount) { server.takeRequest() }
        assertEquals(listOf("GET /models", "POST /responses"), requests.map { "${it.method} ${it.path}" })
        assertTrue(requests.last().body.readUtf8().contains("\"model\":\"gpt-typo\""))
    }

    /** \u7b2c\u4e00\u5bb6\u3001\u8fd8\u6ca1\u6709\u4e3b\u6a21\u578b:\u63a8\u8350\u7684\u6a21\u578b\u6ca1\u901a\u8fc7\u65f6\u670d\u52a1\u5546\u7167\u6837\u5b58\u4e0b\u3001\u4e0d\u5b9a\u4e3b\u6a21\u578b,\u53ea\u53d1\u4e86\u4e00\u6b21\u8bd5\u8c03\u7528\u3002 */
    @Test fun failedFirstProbeKeepsTheProviderWithoutAMain() {
        server.enqueue(modelList("gpt-x", "gpt-y"))
        server.enqueue(rejected())
        val (store, vm) = setUp(ProviderConfig.Kind.OpenAiResponses)
        vm.testAndWait()
        val saved = store.providers.value.single()
        assertNull(store.roles.value.main)
        assertTrue(saved.verifiedModels.isEmpty())
        assertEquals(saved.id, vm.state.value.pickToProbe)
        assertTrue(vm.state.value.probeNote.orEmpty().isNotEmpty())
        val requests = List(server.requestCount) { server.takeRequest() }
        assertEquals(listOf("GET /models", "POST /responses"), requests.map { "${it.method} ${it.path}" })
        assertTrue(requests.last().body.readUtf8().contains("\"model\":\"gpt-x\""))
    }

    @Test fun badKeyIsAKeyErrorAndNothingIsSaved() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"invalid api key"}}"""))
        val (store, vm) = setUp()
        vm.testAndWait()
        assertEquals(ListState.Failed(ListFailure.Auth.text), vm.state.value.form.test)
        assertFalse(vm.state.value.form.noList)
        assertTrue(store.providers.value.isEmpty())
        assertEquals(listOf("/models"), List(server.requestCount) { server.takeRequest().path })
    }

    /** \u7b2c\u4e00\u5bb6\u3001\u8fd8\u6ca1\u6709\u4e3b\u6a21\u578b:\u53ea\u5bf9\u63a8\u8350\u7684\u90a3\u4e00\u4e2a\u6a21\u578b\u53d1\u4e00\u6b21\u8bd5\u8c03\u7528(\u8d70\u5b83\u81ea\u5df1\u7684\u63a5\u53e3),\u901a\u4e86\u5f53\u4e3b\u6a21\u578b;\u518d\u6d4b\u8bd5\u53ea\u6d4b\u786e\u8ba4\u7684\u90a3\u4e2a\u3002 */
    @Test fun firstProviderProbesOnlyTheRecommendedResponsesModel() {
        server.enqueue(modelList("gpt-x", "gpt-y"))
        server.enqueue(toolCall())
        server.enqueue(toolCall())
        val (store, vm) = setUp(ProviderConfig.Kind.OpenAiResponses)
        vm.testAndWait()
        val saved = store.providers.value.single()
        assertEquals("gpt-x", store.configFor(ModelRole.Main)?.model)
        assertEquals(ProviderConfig.Kind.OpenAiResponses, store.configFor(ModelRole.Main)?.kind)
        assertEquals(setOf("gpt-x"), saved.verifiedModels)
        assertEquals(2, server.requestCount)
        runBlocking {
            vm.retestModel(saved.id, "gpt-x")
            withTimeout(15_000) { vm.state.first { it.retest.isEmpty() && server.requestCount == 3 } }
        }

        val requests = List(server.requestCount) { server.takeRequest() }
        assertEquals(listOf("/models", "/responses", "/responses"), requests.map { it.path })
        assertTrue(requests.all { it.getHeader("Authorization") == "Bearer sk" })
        val bodies = requests.drop(1).map { it.body.readUtf8() }
        assertTrue(bodies.all { it.contains("\"model\":\"gpt-x\"") && it.contains("\"name\":\"get_time\"") })
    }
}
