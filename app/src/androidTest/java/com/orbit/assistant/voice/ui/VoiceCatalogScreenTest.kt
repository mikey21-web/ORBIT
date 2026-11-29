package com.orbit.assistant.voice.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.orbit.assistant.ChineseUi
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.voice.model.VoiceAccountResolver
import com.orbit.assistant.voice.model.VoiceAdapterRegistry
import com.orbit.assistant.voice.model.VoiceCatalogBackend
import com.orbit.assistant.voice.model.VoiceCatalogStore
import com.orbit.assistant.voice.model.VoiceCredentialStore
import com.orbit.assistant.voice.model.VoiceModelEnvironment
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import com.orbit.assistant.settings.ui.models.edit

/** \u8bed\u97f3\u6a21\u578b\u76ee\u5f55\u9875:\u7cfb\u7edf\u6a21\u578b\u548c\u80fd\u529b\u5fbd\u7ae0\u53ef\u89c1,\u6dfb\u52a0/\u7f16\u8f91/\u5220\u9664\u81ea\u5df1\u7684\u6a21\u578b\u53ef\u7528\u3002 */
@RunWith(AndroidJUnit4::class)
class VoiceCatalogScreenTest {
    @get:Rule(order = Int.MIN_VALUE) val chinese = ChineseUi()

    @get:Rule val compose = createComposeRule()

    private fun show(): VoiceModelEnvironment {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val catalog = VoiceCatalogStore(
            object : VoiceCatalogBackend {
                override fun read(): String? = null
                override fun write(value: String): Boolean = true
            },
            migrated = true,
        )
        val credentials = VoiceCredentialStore.create(context)
        val environment = VoiceModelEnvironment(
            catalog = catalog,
            accountResolver = VoiceAccountResolver(ProviderStore.get(context), credentials),
            registry = VoiceAdapterRegistry(),
            credentials = credentials,
            credentialStore = credentials,
        )
        compose.setContent { VoiceCatalogScreen(environment, onBack = {}) }
        return environment
    }

    @Test fun catalogListsSystemModelWithCapabilityBadge() {
        show()
        compose.onNodeWithTag("voice-model-system-stt").assertExists()
        compose.onNodeWithTag("voice-cap-stt-system-stt").assertExists()
    }

    @Test fun addEditAndDeleteSelfHostedModel() {
        show()
        val modelId = "test-" + UUID.randomUUID().toString().substring(0, 8)

        // Add
        compose.onNodeWithTag("voice-catalog-add").performClick()
        compose.onNodeWithTag("voice-catalog-service-name").performTextInput("\u672c\u5730\u670d\u52a1")
        compose.onNodeWithTag("voice-catalog-model-id").performTextInput(modelId)
        compose.onNodeWithTag("voice-catalog-display-name").performTextInput("\u6d4b\u8bd5\u6a21\u578b")
        compose.onNodeWithTag("voice-catalog-cap-stt").performClick()
        compose.onNodeWithTag("voice-catalog-save-unverified").performClick()
        compose.onNodeWithTag("voice-model-$modelId").assertExists()
        compose.onNodeWithTag("voice-cap-stt-$modelId").assertExists()

        // Edit
        compose.onNodeWithTag("voice-model-edit-$modelId").performClick()
        compose.onNodeWithTag("voice-catalog-display-name").performTextClearance()
        compose.onNodeWithTag("voice-catalog-display-name").performTextInput("\u6d4b\u8bd5\u6a21\u578bX")
        compose.onNodeWithTag("voice-catalog-save-unverified").performClick()
        compose.onNodeWithText("\u6d4b\u8bd5\u6a21\u578bX").assertExists()

        // Delete
        compose.onNodeWithTag("voice-model-delete-$modelId").performClick()
        compose.onNodeWithTag("voice-catalog-delete-confirm").performClick()
        compose.onNodeWithTag("voice-model-$modelId").assertDoesNotExist()
    }
}
