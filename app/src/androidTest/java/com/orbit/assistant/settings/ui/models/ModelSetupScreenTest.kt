package com.orbit.assistant.settings.ui.models

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.R
import com.orbit.assistant.core.model.Capabilities
import com.orbit.assistant.core.model.ListedModel
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.core.model.OpenAiServiceTier
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.settings.AesGcmKeyCipher
import com.orbit.assistant.settings.ModelContextSettings
import com.orbit.assistant.settings.Provider
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderPresets
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.RoleChoice
import com.orbit.assistant.settings.RoleChoices
import com.orbit.assistant.settings.TtsProtocol
import com.orbit.assistant.settings.VoiceChoice
import com.orbit.assistant.settings.VoiceSettings
import com.orbit.assistant.settings.connect
import com.orbit.assistant.settings.modelFor
import com.orbit.assistant.ui.theme.OrbitTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import com.orbit.assistant.settings.ui.UsageCopy
import com.orbit.assistant.setup.ui.WelcomeCopy
import com.orbit.assistant.setup.ui.WelcomeScreen
import com.orbit.assistant.ui.appString
import com.orbit.assistant.ui.awaitOne
import com.orbit.assistant.voice.ui.VoiceModelContent

/** \u6b22\u8fce\u9875\u3001\u914d\u7f6e\u6a21\u578b\u4e00\u9875(\u4e0a\u624b\u548c\u8bbe\u7f6e\u5171\u7528)\u3001\u9009\u7528\u9014\u9875\u3001\u670d\u52a1\u5546\u8be6\u60c5\u3001\u5168\u90e8\u6a21\u578b\u548c\u300c\u7528\u4f5c\u300d\u9762\u677f(\u53ea\u7528\u5047\u6570\u636e,\u4e0d\u8054\u7f51)\u3002 */
@RunWith(AndroidJUnit4::class)
class ModelSetupScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()
    private val calls = mutableListOf<String>()
    private val caps = Capabilities(toolCalls = true, vision = false, contextTokens = 64_000, reasoning = false)

    private val actions = ModelSetupActions(
        selectPreset = { calls += "preset $it" }, testAndSave = { calls += "test" }, openForm = { calls += "open form" },
        saveUntested = { calls += "save untested" },
        openProvider = { calls += "provider $it" }, pickRole = { calls += "role $it" }, next = { calls += "next" },
        openUsage = { calls += "usage" }, openDecision = { calls += "decision" }, openSignIn = { calls += "signin $it" },
    )

    private val form = AddForm.of(ProviderPresets.all.first()).copy(apiKey = "sk")
    private val deepseek = Provider("p1", "DeepSeek", ProviderConfig.Kind.OpenAiCompat, "https://api.deepseek.com",
        listOf(ListedModel("deepseek-chat"), ListedModel("deepseek-coder", toolCalls = false)))
    private val qwen = Provider("p2", "\u901a\u4e49\u5343\u95ee", ProviderConfig.Kind.OpenAiCompat, "https://dashscope.aliyuncs.com/compatible-mode/v1",
        listOf("qwen-max", "qwen-plus", "qwen-turbo", "qwen-vl-max", "qwen-long").map { ListedModel(it) })
    private val main = ProviderConfig("c1", deepseek.kind, deepseek.baseUrl, "deepseek-chat", caps, deepseek.name, deepseek.id)
    private val vision = ProviderConfig("c2", qwen.kind, qwen.baseUrl, "qwen-vl-max", caps, qwen.name, qwen.id)

    private fun connected(roles: RoleChoices = RoleChoices(main = "c1")) = ModelSetupUi(
        form, providers = listOf(deepseek, qwen), configs = listOf(main, vision), roles = roles, keyed = setOf(deepseek.id, qwen.id),
    )

    private fun show(ui: ModelSetupUi, onboarding: Boolean = true) =
        compose.setContent { OrbitTheme { ModelSetupContent(ui, onboarding = onboarding, actions = actions, onBack = {}) } }

    @Test fun welcomeStarts() {
        compose.setContent { OrbitTheme { WelcomeScreen { calls += "start" } } }
        compose.onNodeWithText(WelcomeCopy.TITLE).assertIsDisplayed()
        compose.onNodeWithTag("welcome-start").performClick()
        assertEquals(listOf("start"), calls)
    }

    @Test fun firstVisitShowsFormAndNextIsDisabled() {
        show(ModelSetupUi(form))
        compose.onNodeWithTag("setup-next").assertIsNotEnabled()
        // \u4e0a\u9762\u591a\u4e86\u300c\u7528\u8d26\u53f7\u767b\u5f55\u300d\u4e00\u7ec4,\u6309\u94ae\u53ef\u80fd\u5728\u5c4f\u5e55\u5916:\u5148\u6eda\u5230\u518d\u70b9
        compose.onNodeWithTag("setup-test").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("preset-DeepSeek").performScrollTo().performClick()
        assertEquals(listOf("test", "preset Kimi"), calls)
    }

    /** \u300c\u4e0d\u6d4b\u8bd5,\u76f4\u63a5\u4fdd\u5b58\u300d\u5148\u95ee\u4e00\u6b21:\u8bf4\u6e05\u540e\u679c,\u53d6\u6d88\u4e86\u5c31\u4ec0\u4e48\u90fd\u4e0d\u505a,\u786e\u8ba4\u4e86\u624d\u5b58\u3002 */
    @Test fun saveWithoutTestAsksBeforeSaving() {
        show(ModelSetupUi(form))
        compose.onNodeWithTag("setup-save-untested").performScrollTo().performClick()
        compose.onNodeWithText(ModelSetupCopy.SAVE_UNTESTED_TITLE).assertIsDisplayed()
        compose.onNodeWithText(ModelSetupCopy.SAVE_UNTESTED_BODY).assertIsDisplayed()
        // \u53d6\u6d88:\u4ec0\u4e48\u90fd\u6ca1\u5b58
        compose.onNodeWithText("\u53d6\u6d88").performClick()
        assertTrue(calls.isEmpty())
        // \u786e\u8ba4:\u5b58
        compose.onNodeWithTag("setup-save-untested").performScrollTo().performClick()
        compose.onNodeWithText(ModelSetupCopy.SAVE_UNTESTED_CONFIRM).performClick()
        assertEquals(listOf("save untested"), calls)
    }

    @Test fun connectedProvidersAreListedAndNextEnables() {
        show(connected())
        compose.onNodeWithTag("context-main").assertDoesNotExist()
        // \u670d\u52a1\u5546\u4e00\u7ec4\u4e0d\u518d\u6709\u5c0f\u6807\u9898(b8d40cd4),\u76f4\u63a5\u770b\u6bcf\u5bb6\u4e00\u884c
        compose.onNodeWithTag("provider-DeepSeek").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("\u5df2\u8fde\u63a5 · 2 \u4e2a\u6a21\u578b · \u4e3b\u6a21\u578b\u3001\u8f7b\u91cf\u6a21\u578b\u5728\u7528").performScrollTo().assertIsDisplayed()
        // \u8f7b\u91cf\u5361\u300c\u7528\u4e3b\u6a21\u578b\u300d\u4e0b\u9762\u4e5f\u5199\u7740\u4e3b\u6a21\u578b\u540d,\u6240\u4ee5\u53ea\u5728\u4e3b\u6a21\u578b\u5361\u91cc\u627e
        compose.onNodeWithTag("role-main").performScrollTo().assertTextContains("deepseek-chat", substring = true)
        // \u8868\u5355\u6536\u8d77,\u7559\u4e00\u4e2a\u5165\u53e3
        compose.onNodeWithTag("setup-test").assertDoesNotExist()
        compose.onNodeWithText(ModelsCopy.ADD_PROVIDER).performScrollTo().performClick()
        compose.onNodeWithTag("provider-\u901a\u4e49\u5343\u95ee").performScrollTo().performClick()
        compose.onNodeWithTag("role-vision").performScrollTo().performClick()
        compose.onNodeWithTag("setup-next").assertIsEnabled().performClick()
        assertEquals(listOf("open form", "provider p2", "role Vision", "next"), calls)
    }

    @Test fun settingsPageShowsAllThreeRolesWithoutBottomButton() {
        show(connected(RoleChoices(main = "c1", vision = RoleChoice.Off, light = RoleChoice.SameAsMain)), onboarding = false)
        compose.onNodeWithText(ModelsCopy.TITLE).assertIsDisplayed()
        compose.onNodeWithText(ModelsCopy.LEAD).assertDoesNotExist()
        // \u6539\u52a8\u5f53\u573a\u751f\u6548,\u5de6\u4e0a\u89d2\u8fd4\u56de\u5c31\u884c
        compose.onNodeWithTag("setup-next").assertDoesNotExist()
        ModelRole.entries.forEach { compose.onNodeWithText(ModelsCopy.roleLabel(it)).assertIsDisplayed() }
        compose.onNodeWithText(ModelsCopy.OFF).assertIsDisplayed()
        compose.onNodeWithText(ModelsCopy.OFF_NOTE).assertIsDisplayed()
        compose.onNodeWithText(ModelsCopy.SAME_AS_MAIN).assertIsDisplayed()
        compose.onNodeWithTag("role-light").performClick()
        assertEquals(listOf("role Light"), calls)
    }

    @Test fun settingsShowsSelectedTtsModelInTheSameRoleCardStyle() {
        val provider = deepseek
        val ui = connected().copy(providers = listOf(provider, qwen))
        compose.setContent {
            OrbitTheme {
                ModelSetupContent(
                    ui, onboarding = false, actions = ModelSetupActions(openVoice = { calls += "voice" }),
                    voiceChoice = VoiceChoice(provider.id, "tts-a", TtsProtocol.OpenAiSpeech), onBack = {},
                )
            }
        }
        compose.onNodeWithTag("role-voice").performScrollTo()
            .assertTextContains("tts-a").assertTextContains("DeepSeek").performClick()
        assertEquals(listOf("voice"), calls)
    }

    @Test fun liveMigratedCatalogShowsVoiceGroupWithoutViewModelCatalog() {
        // \u8bbe\u7f6e\u9875\u7684 vm \u4e0d\u5e26\u8bed\u97f3\u63a7\u5236\u5668(sttCatalog \u4e3a\u7a7a),\u53ea\u9760\u9875\u9762\u6536\u96c6\u7684\u76ee\u5f55\u5224\u65ad\u662f\u5426\u8fc1\u79fb
        val snapshot = com.orbit.assistant.voice.model.VoiceCatalogSnapshot(
            services = listOf(com.orbit.assistant.voice.model.SttSelectionController.SYSTEM_STT_SERVICE),
            models = listOf(com.orbit.assistant.voice.model.SttSelectionController.SYSTEM_STT_MODEL),
            legacyMigrationComplete = true,
        )
        compose.setContent {
            OrbitTheme {
                ModelSetupContent(
                    connected(), onboarding = false,
                    actions = ModelSetupActions(
                        openSpeech = {}, openVoice = {}, openCallMode = {}, openVoiceCatalog = {},
                    ),
                    liveVoiceCatalog = snapshot,
                    onBack = {},
                )
            }
        }
        compose.onNodeWithTag("role-voice").assertDoesNotExist()
        compose.onNodeWithTag("voice-hub-call-mode").performScrollTo().assertExists()
    }

    @Test fun migratedCatalogShowsOneVoiceGroupWithThreeUses() {
        val snapshot = com.orbit.assistant.voice.model.VoiceCatalogSnapshot(
            services = listOf(com.orbit.assistant.voice.model.SttSelectionController.SYSTEM_STT_SERVICE),
            models = listOf(com.orbit.assistant.voice.model.SttSelectionController.SYSTEM_STT_MODEL),
            legacyMigrationComplete = true,
        )
        val ui = connected().copy(sttCatalog = snapshot)
        compose.setContent {
            OrbitTheme {
                ModelSetupContent(
                    ui, onboarding = false,
                    actions = ModelSetupActions(
                        openSpeech = { calls += "stt" }, openVoice = { calls += "tts" },
                        openCallMode = { calls += "callMode" }, openVoiceCatalog = { calls += "services" },
                    ),
                    onBack = {},
                )
            }
        }
        compose.onNodeWithTag("role-voice").assertDoesNotExist()
        compose.onNodeWithTag("voice-hub-stt").performScrollTo().performClick()
        compose.onNodeWithTag("voice-hub-tts").performScrollTo().performClick()
        compose.onNodeWithTag("voice-hub-call-mode").performScrollTo().performClick()
        compose.onNodeWithTag("voice-hub-services").performScrollTo().performClick()
        assertEquals(listOf("stt", "tts", "callMode", "services"), calls)
    }

    @Test fun voiceSettingsShowsSavedChoiceWithoutModelList() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsName = "voice-inline-${tmp.root.name}"
        val prefs = context.getSharedPreferences(prefsName, android.content.Context.MODE_PRIVATE)
        val settings = VoiceSettings(prefs)
        val store = navStore()
        val p = store.connect("Mixed", deepseek.kind, "https://mixed.test/v1", null,
            listOf(ListedModel("speech-a"), ListedModel("speech-b"), ListedModel("chat-only")))
        val choice = VoiceChoice(p.id, "speech-a", TtsProtocol.OpenAiSpeech, "voice-a", speed = 1.25f)
        settings.setChoice(choice)
        var backs = 0
        try {
            compose.setContent { OrbitTheme { VoiceModelContent(store, settings) { backs++ } } }
            compose.onNodeWithText("voice-a").performScrollTo().assertIsDisplayed()
            assertEquals(0, backs)
            compose.onNodeWithContentDescription("\u8fd4\u56de").performClick()
            assertEquals(1, backs)
        } finally {
            context.deleteSharedPreferences(prefsName)
        }
    }

    @Test fun settingsPageOpensTokenUsageButOnboardingDoesNotShowIt() {
        // \u4e00\u4e2a\u6d4b\u8bd5\u53ea\u80fd setContent \u4e00\u6b21:\u540c\u4e00\u4efd\u5185\u5bb9\u5207\u6362\u4e0a\u624b / \u8bbe\u7f6e
        var onboarding by mutableStateOf(false)
        compose.setContent { OrbitTheme { ModelSetupContent(connected(), onboarding = onboarding, actions = actions, onBack = {}) } }
        compose.onNodeWithText(UsageCopy.TITLE).performScrollTo().performClick()
        assertEquals(listOf("usage"), calls)
        onboarding = true
        compose.waitForIdle()
        compose.onNodeWithText(UsageCopy.TITLE).assertDoesNotExist()
    }

    @Test fun decisionModelHasAnIndependentSettingsEntry() {
        show(connected(), onboarding = false)
        compose.onNodeWithText("\u51b3\u7b56\u6a21\u578b · Jev").performScrollTo().performClick()
        assertEquals(listOf("decision"), calls)
    }

    @Test fun decisionModelIsNotAnOnboardingRequirement() {
        show(connected(), onboarding = true)
        compose.onNodeWithText("\u51b3\u7b56\u6a21\u578b · Jev").assertDoesNotExist()
        compose.onNodeWithTag("setup-next").assertIsEnabled()
    }

    private fun navStore() = ProviderStore(tmp.root, AesGcmKeyCipher { error("No key in this fixture") },
        modelLister = { _, _, _, _ -> error("Navigation must not query the fixture provider") },
        modelFactory = { _, _, _, _ -> error("Navigation must not run inference") },
    )

    private fun openFormAndGoBack(pickerTitle: String) {
        compose.awaitOne(ModelsCopy.ADD_PROVIDER).performScrollTo().performClick()
        compose.onNodeWithTag("setup-test").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("\u8fd4\u56de").performClick()
        compose.awaitOne(pickerTitle).assertIsDisplayed()
        compose.onNodeWithTag("setup-test").assertDoesNotExist()
    }

    @Test fun addProviderReturnsToEachRole() {
        val store = navStore()
        val id = "local-model"
        val p = store.connect("Local", deepseek.kind, "https://local.test/v1", null, listOf(ListedModel(id)))
        assertTrue(store.use(ModelRole.Main, p.id, id, caps))
        compose.setContent { OrbitTheme { ModelSetupScreen(store, onboarding = false, onBack = {}, onDone = {}) } }
        for (role in ModelRole.entries) {
            compose.onNodeWithTag("role-${role.name.lowercase()}").performScrollTo().performClick()
            openFormAndGoBack(ModelsCopy.roleName(role))
            compose.onNodeWithContentDescription("\u8fd4\u56de").performClick()
        }
    }

    @Test fun addingProviderFromFallbackReturnsToItsRoleAndSlot() {
        val store = navStore()
        val id = "local-model"
        val p = store.connect("Local", deepseek.kind, "https://local.test/v1", null, listOf(ListedModel(id)))
        for (role in ModelRole.entries) assertTrue(store.use(role, p.id, id, caps))
        compose.setContent { OrbitTheme { ModelSetupScreen(store, onboarding = false, onBack = {}, onDone = {}) } }
        for (role in ModelRole.entries) {
            compose.onNodeWithText("${ModelsCopy.roleName(role)} \u6545\u969c\u8f6c\u79fb\u94fe").performScrollTo().performClick()
            compose.onNodeWithTag("role-fallback-${role.name.lowercase()}-0").performScrollTo().performClick()
            openFormAndGoBack(ModelsCopy.fallbackLabel(role, 0))
            compose.onNodeWithContentDescription("\u8fd4\u56de").performClick()
        }
    }

    @Test fun contextFormValidatesPreviewsAndSavesTheModelUsedForNewTasks() {
        val store = ProviderStore(tmp.root, AesGcmKeyCipher { error("Fixture has no API key") })
        val provider = store.connect("Test", deepseek.kind, "https://example.test/v1", null, listOf(ListedModel("m")))
        store.use(ModelRole.Main, provider.id, "m", caps.copy(contextTokens = 32_000))
        compose.setContent { OrbitTheme { ModelSetupScreen(store, onboarding = false, onBack = {}, onDone = {}) } }
        val open = compose.onNodeWithTag("context-main")
        val window = compose.onNodeWithTag("context-window")
        val trigger = compose.onNodeWithTag("context-trigger")
        val readTimeout = compose.onNodeWithTag("context-read-timeout")
        val save = compose.onNodeWithTag("context-save")
        val preview = compose.onNodeWithTag("context-effective")
        compose.onNodeWithTag("context-light").assertDoesNotExist()
        open.performScrollTo().performClick()
        preview.assertTextContains("18000", substring = true)
        for (invalid in listOf("0", "-1", "1e6", "2147483648")) {
            window.performTextReplacement(invalid)
            save.assertIsNotEnabled()
        }
        window.performTextReplacement("1000000")
        preview.assertTextContains("967000", substring = true)
        for (invalid in listOf("499999", "980001", "+600000")) {
            trigger.performTextReplacement(invalid)
            save.assertIsNotEnabled()
        }
        trigger.performTextReplacement("600000")
        for (invalid in listOf("0", "-1", "1e6", "2147484", "2147483648")) {
            readTimeout.performTextReplacement(invalid)
            save.assertIsNotEnabled()
        }
        readTimeout.performTextReplacement("600")
        save.assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1_000_000, store.modelFor(ModelRole.Main)!!.capabilities.contextTokens)
            assertEquals(600_000, store.modelFor(ModelRole.Light)!!.capabilities.compactionTriggerTokens)
        }
        open.performScrollTo().performClick()
        trigger.assertTextContains("600000")
        readTimeout.assertTextContains("600")
        compose.onNodeWithText("\u91cd\u7f6e").performScrollTo().performClick()
        preview.assertTextContains("18000", substring = true)
        compose.onNodeWithText("\u53d6\u6d88").performClick()
        assertEquals(ModelContextSettings(1_000_000, 600_000, 600), store.provider(provider.id)!!.contextSettings["m"])
        open.performScrollTo().performClick()
        compose.onNodeWithText("\u91cd\u7f6e").performScrollTo().performClick()
        save.performClick()
        compose.runOnIdle { assertEquals(null, store.provider(provider.id)!!.contextSettings["m"]) }
    }

    @Test fun visionPickerOffersSameAsMainAndOffAndListsEveryModel() {
        val picked = mutableListOf<String>()
        compose.setContent {
            OrbitTheme {
                RolePickerContent(
                    connected(RoleChoices(main = "c1", vision = RoleChoice.Off)), ModelRole.Vision,
                    RolePickerActions(pick = { p, m -> picked += "$p $m" }, choose = { picked += "$it" }),
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText(ModelsCopy.VISION_SAME_NOTE).assertIsDisplayed()
        compose.onNodeWithText(ModelsCopy.SAME_AS_MAIN).performClick()
        compose.onNodeWithText(ModelsCopy.OFF).performClick()
        compose.onNodeWithText("DeepSeek").assertIsDisplayed()
        // \u4e0d\u6309\u80fd\u529b\u7f6e\u7070
        compose.onNodeWithText("deepseek-coder").assertIsEnabled().performClick()
        compose.onNodeWithText("qwen-long").performScrollTo().performClick()
        assertEquals(listOf("${RoleChoice.SameAsMain}", "${RoleChoice.Off}", "p1 deepseek-coder", "p2 qwen-long"), picked)
    }

    @Test fun chatPickerShowsAllModelsRegardlessOfTtsMarks() {
        val mixed = deepseek.copy(
            models = deepseek.models.orEmpty() + ListedModel("speech-mixed"),
            ttsModels = setOf("speech-mixed"),
        )
        val speechOnly = deepseek.copy(
            id = "speech-only",
            name = "Local Voice",
            models = listOf(ListedModel("fishaudio/drama-3-int4")),
            ttsModels = setOf("fishaudio/drama-3-int4"),
        )
        val ui = connected().copy(providers = listOf(mixed, speechOnly))
        compose.setContent {
            OrbitTheme {
                RolePickerContent(ui, ModelRole.Main, RolePickerActions(), onBack = {})
            }
        }
        compose.onNodeWithText("DeepSeek").assertIsDisplayed()
        compose.onNodeWithText("deepseek-chat").assertIsDisplayed()
        // \u4e0d\u518d\u6309 ttsModels \u9690\u85cf\u6a21\u578b\u6216\u670d\u52a1\u5546
        compose.onNodeWithText("speech-mixed").assertIsDisplayed()
        compose.onNodeWithText("Local Voice").assertIsDisplayed()
        compose.onNodeWithText("fishaudio/drama-3-int4").assertIsDisplayed()
    }

    @Test fun lightPickerOffersOnlySameAsMain() {
        compose.setContent { OrbitTheme { RolePickerContent(connected(), ModelRole.Light, RolePickerActions(), onBack = {}) } }
        compose.onNodeWithText(ModelsCopy.LIGHT_SAME_NOTE).assertIsDisplayed()
        compose.onNodeWithText(ModelsCopy.OFF).assertDoesNotExist()
        compose.onNodeWithText(ModelsCopy.roleHint(ModelRole.Light)).assertIsDisplayed()
    }

    @Test fun pickerFiltersWhenThereAreManyModels() {
        val many = qwen.copy(models = (1..9).map { ListedModel("qwen-$it") })
        val ui = ModelSetupUi(form, providers = listOf(deepseek, many), configs = listOf(main), roles = RoleChoices(main = "c1"))
        compose.setContent { OrbitTheme { RolePickerContent(ui, ModelRole.Main, RolePickerActions(), onBack = {}) } }
        compose.onNodeWithTag("model-filter").performTextInput("qwen-9")
        // \u7b5b\u9009\u6846\u91cc\u4e5f\u6709\u8fd9\u51e0\u4e2a\u5b57,\u53ea\u770b\u4e0d\u662f\u8f93\u5165\u6846\u7684\u90a3\u4e00\u884c
        compose.onNode(hasText("qwen-9") and !hasSetTextAction()).assertIsDisplayed()
        compose.onNodeWithText("qwen-1").assertDoesNotExist()
        compose.onNodeWithText("DeepSeek").assertDoesNotExist()
    }

    @Test fun providerDetailPreviewsInUseModelsFirstAndLinksToAll() {
        val got = mutableListOf<String>()
        compose.setContent {
            OrbitTheme {
                ProviderDetailContent(
                    connected(RoleChoices(main = "c1", vision = RoleChoice.Model("c2")))
                        .copy(providerKeyMap = mapOf(qwen.id to listOf("sk-qwen-0123456789"))),
                    qwen, ProviderDetailActions(showAll = { got += "all" }), onBack = {},
                )
            }
        }
        compose.onNodeWithText(ModelsCopy.CONNECTED).assertIsDisplayed()
        // Key \u5728\u300cAPI Key\u300d\u5361\u91cc\u6309\u6761\u5217\u51fa,\u9ed8\u8ba4\u906e\u4f4f\u4e2d\u95f4
        compose.onNodeWithText("sk-qwen-…6789").performScrollTo().assertIsDisplayed()
        // \u5728\u7528\u7684\u6392\u6700\u524d,\u53ea\u653e 3 \u4e2a;Key \u5361\u548c\u7528\u91cf\u5361\u5728\u4e0a\u9762,\u6a21\u578b\u8981\u5148\u6eda\u5230
        compose.onNodeWithTag("model-qwen-vl-max").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(ModelsCopy.roleName(ModelRole.Vision)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("model-qwen-max").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("model-qwen-plus").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("model-qwen-turbo").assertDoesNotExist()
        compose.onNodeWithText(ModelsCopy.viewAll(5)).performScrollTo().performClick()
        assertEquals(listOf("all"), got)
        // \u5220\u9664\u524d\u8bf4\u6e05\u4f1a\u5f71\u54cd\u54ea\u4e2a\u7528\u9014
        compose.onNodeWithText(ModelsCopy.DELETE).performScrollTo().performClick()
        compose.awaitOne(ModelsCopy.deleteBody(listOf(ModelRole.Vision)), inDialog = true).assertIsDisplayed()
    }

    @Test fun providerRetestConfirmsOneNamedModelBeforeCallingIt() {
        val provider = deepseek.copy(models = emptyList())
        val second = main.copy(id = "c3", model = "deepseek-other")
        val ui = connected(RoleChoices(main = main.id, light = RoleChoice.Model(second.id))).copy(
            providers = listOf(provider, qwen), configs = listOf(main, second),
        )
        val tested = mutableListOf<String>()
        compose.setContent {
            OrbitTheme {
                ProviderDetailContent(ui, provider, ProviderDetailActions(retestModel = { tested += it }), onBack = {})
            }
        }
        val model = main.model
        val action = compose.onNodeWithTag("provider-retest-$model").performScrollTo()
        action.performClick()
        compose.awaitOne(appString(R.string.models_retest_confirm_title), inDialog = true).assertIsDisplayed()
        compose.onNode(hasText(model, substring = true) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        assertTrue(tested.isEmpty())
        compose.awaitOne(ModelSetupCopy.CANCEL, inDialog = true).performClick()
        assertTrue(tested.isEmpty())
        action.performClick()
        compose.onNodeWithTag("provider-confirm-retest").performClick()
        assertEquals(listOf(model), tested)
    }

    @Test fun tappingAModelOpensUseAsSheetAndAssigns() {
        val used = mutableListOf<String>()
        compose.setContent {
            OrbitTheme {
                ProviderDetailContent(connected(), deepseek, ProviderDetailActions(use = { role, m, done -> used.add("$role $m"); done() }), onBack = {})
            }
        }
        compose.onNodeWithTag("model-deepseek-coder").performClick()
        compose.awaitOne(ModelsCopy.useAsSubtitle("DeepSeek")).assertIsDisplayed()
        compose.awaitOne(ModelsCopy.roleName(ModelRole.Vision)).performClick()
        compose.waitForIdle()
        assertEquals(listOf("Vision deepseek-coder"), used)
    }

    @Test fun useAsSheetMarksTheCurrentRole() {
        compose.setContent { OrbitTheme { ProviderDetailContent(connected(), deepseek, ProviderDetailActions(), onBack = {}) } }
        compose.onNodeWithTag("model-deepseek-chat").performClick()
        compose.awaitOne(ModelsCopy.IN_USE).assertIsDisplayed()
        compose.awaitOne(ModelSetupCopy.CANCEL).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(ModelsCopy.IN_USE).assertDoesNotExist()
    }

    @Test fun openAiModelSheetSavesTheSelectedSpeedForThatModel() {
        val model = "gpt-test"
        var provider by mutableStateOf(Provider(
            "openai", "OpenAI", ProviderConfig.Kind.OpenAiResponses, "https://api.openai.com/v1",
            models = listOf(ListedModel(model)),
        ))
        compose.setContent {
            OrbitTheme {
                ProviderDetailContent(
                    ModelSetupUi(form, providers = listOf(provider)), provider,
                    ProviderDetailActions(setServiceTier = { modelId, tier ->
                        if (modelId != model || tier == null) false else {
                            provider = provider.copy(serviceTiers = mapOf(modelId to tier))
                            true
                        }
                    }),
                    onBack = {},
                )
            }
        }
        compose.onNodeWithTag("model-$model").performScrollTo().performClick()
        compose.onNodeWithTag("model-response-speed").performScrollTo().performClick()
        compose.awaitOne("Ultrafast", inDialog = true).performClick()
        compose.runOnIdle { assertEquals(OpenAiServiceTier.Ultrafast, provider.serviceTiers[model]) }
        compose.onNodeWithTag("model-response-speed").assertTextContains("Ultrafast")
    }

    @Test fun allModelsSearchesAndRefreshes() {
        val got = mutableListOf<String>()
        compose.setContent {
            OrbitTheme {
                AllModelsContent(
                    connected(RoleChoices(main = "c1", vision = RoleChoice.Model("c2"))), qwen,
                    ProviderDetailActions(refresh = { got += "refresh" }), onBack = {},
                )
            }
        }
        compose.onNodeWithText(ModelsCopy.allModelsTitle("\u901a\u4e49\u5343\u95ee")).assertIsDisplayed()
        compose.onNodeWithTag("model-qwen-long").assertIsDisplayed()
        compose.onNodeWithTag("all-models-filter").performTextInput("plus")
        compose.onNodeWithTag("model-qwen-plus").assertIsDisplayed()
        compose.onNodeWithTag("model-qwen-long").assertDoesNotExist()
        compose.onNodeWithContentDescription(ModelsCopy.REFRESH).performClick()
        assertEquals(listOf("refresh"), got)
    }

    @Test fun allModelsShowsRefreshInProgress() {
        val running = connected().copy(listing = mapOf(qwen.id to ListState.Running))
        compose.setContent { OrbitTheme { AllModelsContent(running, qwen, ProviderDetailActions(), onBack = {}) } }
        compose.onNodeWithText(ModelsCopy.LISTING).assertIsDisplayed()
        compose.onNodeWithContentDescription(ModelsCopy.REFRESH).assertIsNotEnabled()
    }

    // ---------- \u7528\u8d26\u53f7\u767b\u5f55 ----------

    private val grok = Provider("p3", "xAI / Grok", ProviderConfig.Kind.Xai, "https://api.x.ai/v1", listOf(ListedModel("grok-4"), ListedModel("grok-4-fast")))

    @Test fun addFormListsAccountSignInsAboveApiKeys() {
        show(ModelSetupUi(form))
        compose.onNodeWithText(ModelsCopy.SIGN_IN_GROUP).assertIsDisplayed()
        compose.onNodeWithText(ModelsCopy.KEY_GROUP).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("signin-chatgpt").performScrollTo().performClick()
        compose.onNodeWithTag("signin-xai").performScrollTo().performClick()
        compose.onNodeWithTag("signin-openrouter").performScrollTo().performClick()
        assertEquals(listOf("signin ChatGpt", "signin Xai", "signin OpenRouter"), calls)
    }

    @Test fun signedInAccountRowOpensTheProvider() {
        // \u5df2\u6709\u670d\u52a1\u5546\u65f6\u300c\u6dfb\u52a0\u670d\u52a1\u5546\u300d\u662f\u5355\u72ec\u7684\u5b50\u9875(\u89c1 ModelSetupScreen \u7684 ModelSubPage.AddProvider),\u7167\u5b83\u7684\u6837\u5b50\u6e32\u67d3
        val ui = ModelSetupUi(form, formOpen = true, providers = listOf(grok), xaiAccount = SubscriptionAccount("me@example.com", signedIn = true))
        compose.setContent { OrbitTheme { Page(ModelsCopy.ADD_PROVIDER, onBack = {}) { AddProviderForm(ui, actions, standalone = true) } } }
        compose.onNodeWithTag("signin-xai-signed-in", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("signin-openrouter-signed-in", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("signin-xai").performScrollTo().performClick()
        assertEquals(listOf("provider p3"), calls)
    }

    @Test fun xaiSheetWarnsFirstThenShowsTheCode() {
        val started = mutableListOf<String>()
        val actions = SignInSheetActions(start = { started += "start $it" }, cancel = { started += "cancel $it" }, useApiKey = { started += "key $it" })
        var ui by mutableStateOf(ModelSetupUi(form))
        compose.setContent { OrbitTheme { SignInSheetBody(ui, SignInKind.Xai, actions) } }
        compose.onNodeWithText(ModelsCopy.signInTitle(SignInKind.Xai)).assertIsDisplayed()
        compose.onNodeWithTag("signin-risk").assertIsDisplayed()
        compose.onNodeWithTag("signin-start").performClick()
        compose.onNodeWithTag("signin-use-key").performClick()
        ui = ui.copy(accountSignIn = AccountSignInUi(AccountProvider.Xai, running = true, userCode = "KQ7M-P2XD", openUrl = "https://accounts.x.ai/device",
            expiresAtMs = System.currentTimeMillis() + 600_000))
        compose.onNodeWithTag("signin-code").assertTextContains("KQ7M-P2XD")
        compose.onNodeWithText(ModelsCopy.XAI_CODE_COPY_REOPEN).assertIsDisplayed()
        compose.onNodeWithTag("signin-cancel").performClick()
        assertEquals(listOf("start Xai", "key Xai", "cancel Xai"), started)
    }

    @Test fun openRouterSheetShowsFailureAndCanRetry() {
        val started = mutableListOf<String>()
        val ui = ModelSetupUi(form, accountSignIn = AccountSignInUi(AccountProvider.OpenRouter, failure = "\u5df2\u53d6\u6d88\u767b\u5f55\u3002"))
        compose.setContent { OrbitTheme { SignInSheetBody(ui, SignInKind.OpenRouter, SignInSheetActions(start = { started += "$it" })) } }
        compose.onNodeWithText(ModelsCopy.signInStart(SignInKind.OpenRouter)).assertIsDisplayed()
        compose.onNodeWithTag("signin-risk").assertDoesNotExist()
        compose.onNodeWithTag("signin-failed").assertTextContains("\u5df2\u53d6\u6d88\u767b\u5f55\u3002")
        compose.onNodeWithTag("signin-start").performClick()
        assertEquals(listOf("OpenRouter"), started)
    }

    @Test fun signedInXaiDetailShowsAccountSetMainAndThe403Note() {
        val got = mutableListOf<String>()
        val ui = ModelSetupUi(form, providers = listOf(deepseek, grok), configs = listOf(main), roles = RoleChoices(main = "c1"),
            xaiAccount = SubscriptionAccount("me@example.com", signedIn = true))
        compose.setContent {
            OrbitTheme {
                ProviderDetailContent(ui, grok, ProviderDetailActions(useAsMain = { got += "main" }, signOut = { got += "out" }), onBack = {})
            }
        }
        compose.onNodeWithText("me@example.com").assertIsDisplayed()
        compose.onNodeWithTag("account-403-note").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(ModelsCopy.SET_MAIN).performScrollTo().performClick()
        compose.onNodeWithText(ModelsCopy.CHATGPT_SIGN_OUT).performScrollTo().performClick()
        assertEquals(listOf("main", "out"), got)
    }
}
