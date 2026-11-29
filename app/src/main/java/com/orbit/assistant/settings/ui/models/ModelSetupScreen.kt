package com.orbit.assistant.settings.ui.models

import com.orbit.assistant.R
import com.orbit.assistant.core.model.chatgpt.ChatGptAuth
import com.orbit.assistant.core.model.oauth.OpenRouterAuth
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.voice.SystemSpeech
import com.orbit.assistant.settings.ChatGptSignIns
import com.orbit.assistant.i18n.tr
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.orbit.assistant.core.model.ModelRole
import com.orbit.assistant.settings.ModelContextSettings
import com.orbit.assistant.settings.DecisionSettings
import com.orbit.assistant.settings.ModelOption
import com.orbit.assistant.settings.ModelOptions
import com.orbit.assistant.settings.ProviderConfig
import com.orbit.assistant.settings.ProviderStore
import com.orbit.assistant.settings.VoiceChoice
import com.orbit.assistant.voice.model.VoiceCatalogSnapshot
import com.orbit.assistant.settings.VoiceSettings
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.PageBackground
import com.orbit.assistant.ui.components.ProgressDots
import com.orbit.assistant.ui.components.TopBar
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.settings.ui.JevSettingsScreen
import com.orbit.assistant.settings.ui.UsageAllowanceCard
import com.orbit.assistant.settings.ui.UsageCopy
import com.orbit.assistant.setup.ui.Onboarding
import com.orbit.assistant.setup.ui.OnboardingStep
import com.orbit.assistant.ui.NavSlide
import com.orbit.assistant.ui.rememberPageStates
import com.orbit.assistant.ui.Route
import com.orbit.assistant.ui.openInBrowser
import com.orbit.assistant.voice.ui.VoiceHubSection
import com.orbit.assistant.voice.ui.voiceState

/**
 * \u914d\u7f6e\u6a21\u578b:\u7528\u9014(\u4e3b\u6a21\u578b\u3001\u770b\u56fe\u6a21\u578b\u3001\u8f7b\u91cf\u6a21\u578b)\u548c\u670d\u52a1\u5546\u4e24\u5757\u3002\u9996\u6b21\u4e0a\u624b\u65f6 [onboarding] \u4e3a\u771f
 * (\u670d\u52a1\u5546\u5728\u524d,\u5e95\u90e8\u6709\u5206\u9875\u70b9\u548c\u300c\u4e0b\u4e00\u6b65\u300d);\u8bbe\u7f6e › \u6a21\u578b([ModelsScreen])\u4e5f\u662f\u8fd9\u4e00\u9875,\u6807\u9898\u548c\u5f15\u5bfc\u8bed\u4e0d\u540c,\u6ca1\u6709\u5e95\u90e8\u6309\u94ae\u3002
 * \u9009\u7528\u9014\u3001\u670d\u52a1\u5546\u8be6\u60c5\u3001\u670d\u52a1\u5546\u7684\u5168\u90e8\u6a21\u578b\u662f\u8fd9\u4e00\u9875\u91cc\u7684\u5b50\u9875\u9762\u3002\u4e0a\u624b\u65f6\u300c\u4e0b\u4e00\u6b65\u300d\u9009\u597d\u4e3b\u6a21\u578b\u624d\u53ef\u70b9,\u70b9\u4e86\u8c03 [onDone]\u3002
 */
@Composable
fun ModelSetupScreen(
    store: ProviderStore, onboarding: Boolean, onBack: () -> Unit, onDone: () -> Unit,
    /** \u8bbe\u7f6e\u91cc\u70b9\u300c\u8bed\u97f3\u8f6c\u6587\u5b57\u300d\u5361\u7247\u53bb\u9009\u62e9\u9875;\u4e0a\u624b\u6d41\u7a0b\u4e0d\u4f20,\u5361\u7247\u5c31\u4e0d\u51fa\u73b0\u3002 */
    onOpenSpeech: (() -> Unit)? = null,
    /** \u8bbe\u7f6e\u91cc\u70b9\u300c\u58f0\u97f3\u6a21\u578b\u300d\u5361\u7247\u53bb\u8bbe\u7f6e\u9875;\u4e0a\u624b\u6d41\u7a0b\u4e0d\u4f20,\u5361\u7247\u5c31\u4e0d\u51fa\u73b0\u3002 */
    onOpenVoice: (() -> Unit)? = null,
    /** \u8bbe\u7f6e\u91cc\u70b9\u300c\u56fe\u7247\u6a21\u578b\u300d\u5361\u7247\u53bb\u8bbe\u7f6e\u9875;\u4e0a\u624b\u6d41\u7a0b\u4e0d\u4f20,\u5361\u7247\u5c31\u4e0d\u51fa\u73b0\u3002 */
    onOpenImage: (() -> Unit)? = null,
    /** \u8bbe\u7f6e\u91cc\u70b9\u300c\u89c6\u9891\u6a21\u578b\u300d\u5361\u7247\u53bb\u8bbe\u7f6e\u9875;\u4e0a\u624b\u6d41\u7a0b\u4e0d\u4f20,\u5361\u7247\u5c31\u4e0d\u51fa\u73b0\u3002 */
    onOpenVideo: (() -> Unit)? = null,
    /** \u8bbe\u7f6e\u91cc\u67e5\u770b Token \u7528\u91cf;\u4e0a\u624b\u6d41\u7a0b\u4e0d\u4f20\u3002 */
    onOpenUsage: (() -> Unit)? = null,
    /** \u8bbe\u7f6e\u91cc\u6253\u5f00\u7edf\u4e00\u8bed\u97f3\u6a21\u578b\u76ee\u5f55;\u4e0a\u624b\u6d41\u7a0b\u4e0d\u4f20\u3002 */
    onOpenVoiceCatalog: (() -> Unit)? = null,
    /** \u8bbe\u7f6e\u91cc\u6253\u5f00\u300c\u8bed\u97f3\u901a\u8bdd\u300d\u9009\u62e9\u9875;\u4e0a\u624b\u6d41\u7a0b\u4e0d\u4f20\u3002 */
    onOpenCallMode: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val vm = remember {
        val signIns = (context.applicationContext as? OrbitApp)?.chatGptSignIn ?: ChatGptSignIns(scope)
        val voiceModels = com.orbit.assistant.voice.model.VoiceModelEnvironment.get(context.applicationContext)
        val voiceAccounts = voiceModels.credentialStore?.let {
            com.orbit.assistant.voice.model.VoiceAccountManager(voiceModels.catalog, it)
        }
        ModelSetupViewModel(
            store, scope, browser = AndroidSignInBrowser(context.applicationContext), signIns = signIns,
            speech = (context.applicationContext as? OrbitApp)?.speech,
            systemSpeech = {
                val silent = (context.applicationContext as? OrbitApp)?.speech?.systemSilent?.value ?: false
                SystemSpeech.capability(context.applicationContext, silent)
            },
            voiceAccounts = voiceAccounts,
        )
    }
    val ui by vm.state.collectAsState()
    val voiceSettings = if (onOpenVoice != null) (context.applicationContext as? VoiceSettings.Owner)?.voiceSettings else null
    val voiceState = voiceSettings?.state?.collectAsState()?.value
    val voiceChoice = voiceState?.choice
    // \u5b50\u9875\u91cc\u6539\u4e86\u6717\u8bfb/\u901a\u8bdd\u7684\u9009\u62e9,\u56de\u5230\u8fd9\u9875\u8981\u9a6c\u4e0a\u770b\u5230,\u6240\u4ee5\u76f4\u63a5\u8ddf\u76ee\u5f55\u8d70,\u4e0d\u7b49 vm \u4e0b\u6b21\u540c\u6b65
    val liveVoiceCatalog = if (onOpenCallMode != null) {
        remember { com.orbit.assistant.voice.model.VoiceModelEnvironment.get(context) }.catalog.state.collectAsState().value
    } else null
    var picking by rememberSaveable { mutableStateOf<ModelRole?>(null) }
    var pickingFallbackRole by rememberSaveable { mutableStateOf<ModelRole?>(null) }
    var pickingFallbackSlot by rememberSaveable { mutableStateOf<Int?>(null) }
    var groupsOpen by rememberSaveable { mutableStateOf(false) }
    // "" \u8868\u793a\u65b0\u5efa,null \u8868\u793a\u4e0d\u5728\u7f16\u8f91\u7ec4
    var groupEditing by rememberSaveable { mutableStateOf<String?>(null) }
    var openProvider by rememberSaveable { mutableStateOf<String?>(null) }
    var allModels by rememberSaveable { mutableStateOf(false) }
    var openDecision by rememberSaveable { mutableStateOf(false) }
    var showProviders by rememberSaveable { mutableStateOf(false) }
    // \u8d26\u53f7\u767b\u5f55\u7684\u9762\u677f:\u5728\u6dfb\u52a0\u8868\u5355\u548c\u670d\u52a1\u5546\u8be6\u60c5\u91cc\u90fd\u80fd\u6253\u5f00,\u767b\u5f55\u4e2d\u5173\u6389\u4e5f\u4e0d\u6253\u65ad\u767b\u5f55
    var signInSheet by rememberSaveable { mutableStateOf<SignInKind?>(null) }

    // \u7528\u8d26\u53f7\u767b\u5f55\u6210\u529f:\u6536\u8d77\u9762\u677f,\u6253\u5f00\u8fd9\u4e00\u5bb6\u7684\u8be6\u60c5(\u770b\u8d26\u53f7\u548c\u6a21\u578b\u3001\u8bbe\u4e3b\u6a21\u578b)
    LaunchedEffect(ui.signedInProvider) {
        val id = ui.signedInProvider ?: return@LaunchedEffect
        signInSheet = null
        if (picking == null && pickingFallbackSlot == null) {
            openProvider = id
            allModels = false
            showProviders = false
        }
        vm.signedInShown()
    }
    // ChatGPT \u767b\u5f55\u6210\u529f\u7167\u65e7\u7559\u5728\u8fd9\u4e00\u9875(\u7b2c\u4e00\u6b21\u4f1a\u8bf4\u660e\u5728\u7528\u5957\u9910\u989d\u5ea6),\u9762\u677f\u6536\u8d77
    LaunchedEffect(ui.chatGptAccount?.signedIn, ui.chatGptSignIn) {
        if (signInSheet == SignInKind.ChatGpt && ui.chatGptAccount?.signedIn == true && ui.chatGptSignIn == ListState.Idle) signInSheet = null
    }

    val provider = openProvider?.let { id -> ui.providers.firstOrNull { it.id == id } }
    val role = picking
    val actions = ModelSetupActions(
        selectPreset = vm::selectPreset, setKind = vm::setKind, setBaseUrl = vm::setBaseUrl, setAccountId = vm::setAccountId, setApiKey = vm::setApiKey,
        setModel = vm::setModel, setManual = vm::setManual, setName = vm::setName, setNickname = vm::setNickname,
        testAndSave = vm::testAndSave,
        saveUntested = vm::saveWithoutTest,
        openForm = vm::openForm, closeForm = vm::closeForm,
        // \u4ece\u670d\u52a1\u5546\u9875\u9762\u8fdb\u8be6\u60c5\u65f6\u7559\u7740 showProviders:\u8fd4\u56de\u843d\u56de\u670d\u52a1\u5546\u9875\u9762,\u4e0d\u662f\u6a21\u578b\u9875
        openProvider = {
            if (ui.formOpen) vm.closeForm()
            openProvider = it
            allModels = false
        }, pickRole = { picking = it },
        pickFallback = { pickingFallbackRole = ModelRole.Main; pickingFallbackSlot = it },
        pickRoleFallback = { r, s -> pickingFallbackRole = r; pickingFallbackSlot = s },
        clearFallback = vm::clearFallback,
        moveFallback = vm::moveFallback,
        openProviders = { showProviders = true },
        openGroups = { groupsOpen = true },
        next = onDone, openSpeech = onOpenSpeech,
        openVoice = onOpenVoice, openImage = onOpenImage, openVideo = onOpenVideo, openUsage = onOpenUsage,
        openVoiceCatalog = onOpenVoiceCatalog, openCallMode = onOpenCallMode,
        openDecision = { openDecision = true }, openSignIn = { signInSheet = it },
        setReasoningEffort = vm::setReasoningEffort, setModelContext = vm::setModelContext,
    )
    // \u5185\u90e8\u5b50\u9875:\u6807\u8bc6\u7a33\u5b9a(\u6362\u6570\u636e\u4e0d\u91cd\u6f14\u52a8\u753b)\u3001\u5e26\u7740\u5c42\u7ea7(\u51b3\u5b9a\u6ed1\u52a8\u65b9\u5411)
    val origin: ModelSubPage = when {
        openDecision -> ModelSubPage.Decision
        groupEditing != null -> ModelSubPage.GroupEdit(groupEditing ?: "")
        groupsOpen -> ModelSubPage.Groups
        provider != null && allModels -> ModelSubPage.AllModels(provider.id, showProviders)
        provider != null -> ModelSubPage.Detail(provider.id, showProviders)
        showProviders -> ModelSubPage.Providers
        pickingFallbackSlot != null -> ModelSubPage.FallbackPick(pickingFallbackRole ?: ModelRole.Main, pickingFallbackSlot!!)
        role != null -> ModelSubPage.RolePick(role)
        else -> ModelSubPage.Main
    }
    val subPage = if (ui.formOpen) ModelSubPage.AddProvider(origin.depth + 1) else origin
    // \u6362\u9875\u52a8\u753b\u671f\u95f4\u65e7\u9875\u8fd8\u5728\u6e32\u67d3:\u670d\u52a1\u5546\u521a\u5220\u6389\u65f6\u8be6\u60c5\u9875\u4e5f\u80fd\u4ece\u7f13\u5b58\u91cc\u62ff\u5230\u6570\u636e\u753b\u5b8c\u9000\u51fa
    var heldProviders by remember { mutableStateOf(ui.providers) }
    if (ui.providers.isNotEmpty()) heldProviders = ui.providers
    // \u5b50\u9875\u7684\u6eda\u52a8\u4f4d\u7f6e\u7b49:\u8fd4\u56de\u5230\u4e0a\u4e00\u5c42\u65f6\u539f\u6837\u6062\u590d,\u9000\u51fa\u7684\u5b50\u9875\u4e22\u6389(\u89c4\u5219\u89c1 PageStates)
    val pageStates = rememberPageStates()
    NavSlide(subPage, depth = { it.depth }, states = pageStates) { page ->
    when (page) {
        is ModelSubPage.AddProvider -> {
            BackHandler(onBack = vm::closeForm)
            Page(ModelsCopy.ADD_PROVIDER, onBack = vm::closeForm) {
                AddProviderForm(ui, actions, standalone = true)
            }
        }
        is ModelSubPage.Decision -> JevSettingsScreen(remember { DecisionSettings.get(context) }, onBack = { openDecision = false })
        is ModelSubPage.Detail, is ModelSubPage.AllModels -> {
            val pid = if (page is ModelSubPage.Detail) page.id else (page as ModelSubPage.AllModels).id
            val p = ui.providers.firstOrNull { it.id == pid } ?: heldProviders.firstOrNull { it.id == pid }
            if (p != null) {
                LaunchedEffect(p.id) { vm.ensureListed() }
                val accountKind = when {
                    p.kind == ProviderConfig.Kind.Xai -> SignInKind.Xai
                    p.signIn == ProviderStore.OPENROUTER_SIGN_IN -> SignInKind.OpenRouter
                    else -> null
                }
                val detailActions = ProviderDetailActions(
                    refresh = { vm.refresh(p.id) }, changeKey = { vm.changeKey(p.id, it) },
                    addKey = { vm.addProviderKey(p.id, it) },
                    removeKey = { vm.removeProviderKey(p.id, it) },
                    remove = { vm.removeProvider(p.id); openProvider = null; allModels = false },
                    use = { r, model, done -> vm.useFromProvider(r, p.id, model, done) },
                    clearPick = vm::clearManualPick,
                    setVision = { model, sees -> vm.setModelVision(p.id, model, sees) },
                    setServiceTier = { model, tier -> vm.setModelServiceTier(p.id, model, tier) },
                    showAll = { allModels = true },
                    retestModel = { model -> vm.retestModel(p.id, model) },
                    voiceUsage = vm::providerVoiceUsage,
                    // ChatGPT \u7167\u65e7\u76f4\u63a5\u53bb\u6d4f\u89c8\u5668\u767b\u5f55;xAI\u3001OpenRouter \u5148\u6253\u5f00\u8bf4\u660e\u9762\u677f
                    signIn = { if (accountKind != null) signInSheet = accountKind else vm.signInWithChatGpt() },
                    signOut = { if (accountKind != null) vm.signOutAccount(p.id) else vm.signOutChatGpt(p.id) },
                    manageUsage = {
                        openInBrowser(context, when (accountKind) {
                            SignInKind.Xai -> ModelsCopy.ACCOUNT_MANAGE_URL
                            SignInKind.OpenRouter -> OpenRouterAuth.KEYS_PAGE
                            else -> ChatGptAuth.USAGE_URL
                        })
                    },
                    useAsMain = { vm.useAsMain(p.id) },
                    setDailyBudget = { vm.setDailyTokenBudget(p.id, it) },
                    rename = { vm.renameProvider(p.id, it) },
                )
                if (page is ModelSubPage.AllModels) {
                    BackHandler { allModels = false }
                    AllModelsContent(ui, p, detailActions, onBack = { allModels = false })
                } else {
                    BackHandler { openProvider = null }
                    ProviderDetailContent(ui, p, detailActions, onBack = { openProvider = null })
                }
            }
        }
        is ModelSubPage.Groups -> {
            BackHandler { groupsOpen = false }
            ModelGroupsScreen(
                ui, onBack = { groupsOpen = false },
                onNew = { groupEditing = "" },
                onEdit = { groupEditing = it },
            )
        }
        is ModelSubPage.GroupEdit -> {
            BackHandler { groupEditing = null }
            ModelGroupEditorScreen(
                ui, page.id.takeIf { it.isNotEmpty() },
                onBack = { groupEditing = null },
                onSave = { vm.saveGroup(it) },
                onDelete = { vm.deleteGroup(it) },
                ensureConfig = { p, m -> vm.ensureConfig(p, m) },
                onSetContext = vm::setModelContext,
            )
        }
        is ModelSubPage.Providers -> {
            BackHandler { showProviders = false }
            Page(ModelsCopy.PROVIDERS, onBack = { showProviders = false }) {
                ProvidersSection(ui, actions)
                // \u5404\u670d\u52a1\u5546\u7684\u5f53\u524d\u989d\u5ea6\u8ddf\u7740\u670d\u52a1\u5546\u8d70,\u4e0d\u653e\u5728 Token \u7528\u91cf\u9875
                UsageAllowanceCard(ui.providers, store, onOpenUrl = { openInBrowser(context, it) })
            }
        }
        is ModelSubPage.FallbackPick -> {
            val role = page.role
            val slot = page.slot
            BackHandler { pickingFallbackSlot = null; pickingFallbackRole = null }
            LaunchedEffect(role, slot) { vm.ensureListed(); vm.clearManualPick() }
            RolePickerContent(
                ui, role,
                RolePickerActions(
                    pick = { pid, model ->
                        vm.pickFallback(role, slot, pid, model) {
                            pickingFallbackSlot = null
                            pickingFallbackRole = null
                        }
                    },
                    pickManual = { pid, model ->
                        vm.pickFallbackManual(role, slot, pid, model) {
                            pickingFallbackSlot = null
                            pickingFallbackRole = null
                        }
                    },
                    addProvider = vm::openForm,
                ),
                onBack = { pickingFallbackSlot = null; pickingFallbackRole = null },
                titleOverride = ModelsCopy.fallbackLabel(role, slot),
                hintOverride = "",
                pickedOverride = { pid, model ->
                    ui.roles.fallbacks(role).getOrNull(slot)?.let { id -> ui.configs.firstOrNull { it.id == id } }
                        ?.let { it.providerId == pid && it.model == model } == true
                },
                exclude = { pid, model ->
                    val primaryCfg = ui.configs.firstOrNull { it.id == ui.roles.resolve(role) }
                    primaryCfg != null && primaryCfg.providerId == pid && primaryCfg.model == model
                },
                clearAction = { vm.clearFallback(role, slot); pickingFallbackSlot = null; pickingFallbackRole = null },
                clearSelected = ui.roles.fallbacks(role).getOrNull(slot) == null,
            )
        }
        is ModelSubPage.RolePick -> {
            val role = page.role
            BackHandler { picking = null }
            LaunchedEffect(role) { vm.ensureListed(); vm.clearManualPick() }
            RolePickerContent(
                ui, role,
                RolePickerActions(
                    pick = { pid, model -> vm.pick(role, pid, model) { picking = null } },
                    pickManual = { pid, model -> vm.pickManual(role, pid, model) { picking = null } },
                    choose = { vm.choose(role, it); picking = null },
                    chooseGroup = { vm.chooseGroup(role, it); picking = null },
                    manageGroups = { picking = null; groupsOpen = true },
                    addProvider = vm::openForm,
                ),
                onBack = { picking = null },
            )
        }
        is ModelSubPage.Main -> {
            if (ui.chatGptWelcome) ChatGptWelcome(vm::dismissChatGptWelcome)
            BackHandler(onBack = onBack)
            ModelSetupContent(ui, onboarding, actions, voiceChoice = voiceChoice, readAloudOn = voiceState?.enabled ?: false,
                liveVoiceCatalog = liveVoiceCatalog, onBack = onBack)
        }
    }
    }

    signInSheet?.let { kind ->
        SignInSheet(
            ui, kind,
            SignInSheetActions(
                start = { k -> k.account?.let(vm::signInWithAccount) ?: vm.signInWithChatGpt() },
                cancel = { k -> if (k.account != null) vm.cancelAccountSignIn() else vm.cancelChatGptSignIn() },
                useApiKey = { k ->
                    signInSheet = null
                    vm.openForm()
                    k.keyPreset?.let(vm::selectPreset)
                },
                dismiss = {
                    signInSheet = null
                    // \u5931\u8d25\u7684\u539f\u56e0\u770b\u8fc7\u4e86;\u8fd8\u5728\u767b\u5f55\u7684\u4e0d\u6253\u65ad
                    if (!ui.accountSignIn.running) vm.dismissAccountFailure()
                },
            ),
        )
    }
}

/**
 * \u6a21\u578b\u9875\u5185\u90e8\u7684\u5b50\u9875:\u6807\u8bc6\u7528\u7a33\u5b9a\u503c(\u670d\u52a1\u5546 id\u3001\u7528\u9014\u3001\u69fd\u4f4d),\u6570\u636e\u53d8\u4e86\u4e0d\u91cd\u6f14\u6362\u9875\u52a8\u753b;
 * [depth] \u51b3\u5b9a\u6ed1\u52a8\u65b9\u5411——\u4e3b\u9875 0,\u670d\u52a1\u5546\u5217\u8868\u548c\u5404\u9009\u62e9\u9875 1,\u8be6\u60c5 1(\u4e3b\u9875\u76f4\u8fdb)\u6216 2(\u4ece\u670d\u52a1\u5546\u5217\u8868\u8fdb),\u5168\u90e8\u6a21\u578b\u518d\u6df1\u4e00\u5c42\u3002
 */
private sealed class ModelSubPage(val depth: Int) {
    data object Main : ModelSubPage(0)
    data object Decision : ModelSubPage(1)
    data object Providers : ModelSubPage(1)
    data object Groups : ModelSubPage(1)
    /** id \u4e3a\u7a7a\u4e32\u8868\u793a\u65b0\u5efa\u7ec4\u3002 */
    data class GroupEdit(val id: String) : ModelSubPage(2)
    data class AddProvider(val level: Int) : ModelSubPage(level)
    data class Detail(val id: String, val fromProviders: Boolean) : ModelSubPage(if (fromProviders) 2 else 1)
    data class AllModels(val id: String, val fromProviders: Boolean) : ModelSubPage(if (fromProviders) 3 else 2)
    data class FallbackPick(val role: ModelRole, val slot: Int) : ModelSubPage(1)
    data class RolePick(val role: ModelRole) : ModelSubPage(1)
}

/** \u4e3b\u9875\u9762\u4e0a\u7684\u5168\u90e8\u52a8\u4f5c\u3002 */
class ModelSetupActions(
    val selectPreset: (String) -> Unit = {},
    val setKind: (ProviderConfig.Kind) -> Unit = {},
    val setBaseUrl: (String) -> Unit = {},
    val setAccountId: (String) -> Unit = {},
    val setApiKey: (String) -> Unit = {},
    val setModel: (String) -> Unit = {},
    /** \u300c\u624b\u52a8\u586b\u5199\u6a21\u578b\u540d\u300d\u7684\u5f00\u548c\u6536\u3002 */
    val setManual: (Boolean) -> Unit = {},
    val setName: (String) -> Unit = {},
    /** \u6dfb\u52a0\u65f6\u586b\u7684\u8d26\u53f7\u5907\u6ce8(\u89c1 [com.orbit.assistant.settings.Provider.nickname])\u3002 */
    val setNickname: (String) -> Unit = {},
    val testAndSave: () -> Unit = {},
    /** \u4e0d\u6d4b\u8bd5,\u76f4\u63a5\u4fdd\u5b58(\u89c1 [ModelSetupViewModel.saveWithoutTest])\u3002 */
    val saveUntested: () -> Unit = {},
    val openForm: () -> Unit = {},
    val closeForm: () -> Unit = {},
    val openProvider: (String) -> Unit = {},
    val pickRole: (ModelRole) -> Unit = {},
    val pickFallback: (Int) -> Unit = {},
    val pickRoleFallback: (ModelRole, Int) -> Unit = { _, _ -> },
    val clearFallback: (ModelRole, Int) -> Unit = { _, _ -> },
    val moveFallback: (ModelRole, Int, Int) -> Unit = { _, _, _ -> },
    /** \u6253\u5f00\u300c\u670d\u52a1\u5546\u300d\u9875(\u5df2\u8fde\u63a5\u7684\u670d\u52a1\u5546 + \u6dfb\u52a0\u8868\u5355)\u3002 */
    val openProviders: () -> Unit = {},
    /** \u6253\u5f00\u300c\u8bed\u97f3\u8f6c\u6587\u5b57\u300d\u7684\u9009\u62e9\u9875;\u4e3a null \u65f6\u4e0d\u663e\u793a\u8fd9\u5f20\u5361(\u4e0a\u624b\u6d41\u7a0b)\u3002 */
    val openSpeech: (() -> Unit)? = null,
    /** \u6253\u5f00\u300c\u58f0\u97f3\u6a21\u578b\u300d\u8bbe\u7f6e\u9875;\u4e3a null \u65f6\u4e0d\u663e\u793a\u8fd9\u5f20\u5361(\u4e0a\u624b\u6d41\u7a0b)\u3002 */
    val openVoice: (() -> Unit)? = null,
    /** \u6253\u5f00\u300c\u56fe\u7247\u6a21\u578b\u300d\u8bbe\u7f6e\u9875;\u4e3a null \u65f6\u4e0d\u663e\u793a\u8fd9\u5f20\u5361(\u4e0a\u624b\u6d41\u7a0b)\u3002 */
    val openImage: (() -> Unit)? = null,
    /** \u6253\u5f00\u300c\u89c6\u9891\u6a21\u578b\u300d\u8bbe\u7f6e\u9875;\u4e3a null \u65f6\u4e0d\u663e\u793a\u8fd9\u5f20\u5361(\u4e0a\u624b\u6d41\u7a0b)\u3002 */
    val openVideo: (() -> Unit)? = null,
    /** \u6253\u5f00 Token \u7528\u91cf;\u4e3a null \u65f6\u4e0d\u663e\u793a\u5165\u53e3(\u4e0a\u624b\u6d41\u7a0b)\u3002 */
    val openUsage: (() -> Unit)? = null,
    /** \u6253\u5f00\u7edf\u4e00\u8bed\u97f3\u6a21\u578b\u76ee\u5f55;\u4e3a null \u65f6\u4e0d\u663e\u793a\u5165\u53e3(\u4e0a\u624b\u6d41\u7a0b)\u3002 */
    val openVoiceCatalog: (() -> Unit)? = null,
    /** \u6253\u5f00\u300c\u8bed\u97f3\u901a\u8bdd\u300d\u9009\u62e9\u9875;\u4e3a null \u65f6\u4e0d\u663e\u793a(\u4e0a\u624b\u6d41\u7a0b)\u3002 */
    val openCallMode: (() -> Unit)? = null,
    /** Independent opt-in decision service; the three model roles remain unchanged. */
    val openDecision: (() -> Unit)? = null,
    val next: () -> Unit = {},
    /** \u6253\u5f00\u4e00\u5bb6\u8d26\u53f7\u767b\u5f55\u7684\u8bf4\u660e\u9762\u677f\u3002 */
    val openSignIn: (SignInKind) -> Unit = {},
    /** \u6253\u5f00\u6a21\u578b\u7ec4\u7ba1\u7406\u9875;\u4e0a\u624b\u6d41\u7a0b\u4e0d\u663e\u793a\u5165\u53e3\u3002 */
    val openGroups: () -> Unit = {},
    val setReasoningEffort: (ModelRole, String?) -> Unit = { _, _ -> },
    val setModelContext: (String, ModelContextSettings) -> Boolean = { _, _ -> false },
)

/**
 * \u4e0d\u5e26\u72b6\u6001\u7684\u4e3b\u9875\u9762,\u4fbf\u4e8e\u6d4b\u8bd5\u3002\u6539\u52a8\u5f53\u573a\u751f\u6548(\u6d4b\u8bd5\u901a\u8fc7\u5c31\u5b58\u4e0b\u670d\u52a1\u5546,\u7528\u9014\u9009\u5b8c\u5c31\u7528),
 * \u6240\u4ee5\u8bbe\u7f6e\u91cc\u8fdb\u6765\u53ea\u6709\u8fd4\u56de;\u4e0a\u624b\u65f6\u5e95\u90e8\u7559\u300c\u4e0b\u4e00\u6b65\u300d,\u952e\u76d8\u5f39\u51fa\u65f6\u85cf\u8d77\u6765,\u628a\u5730\u65b9\u8ba9\u7ed9\u8868\u5355\u3002
 */
@Composable
fun ModelSetupContent(
    ui: ModelSetupUi, onboarding: Boolean, actions: ModelSetupActions,
    voiceChoice: VoiceChoice? = null, readAloudOn: Boolean = false,
    liveVoiceCatalog: VoiceCatalogSnapshot? = null, onBack: () -> Unit,
) {
    val c = OrbitTheme.colors
    // \u8868\u5355\u6536\u8d77(\u6d4b\u8bd5\u901a\u8fc7\u5b58\u597d\u4e86,\u6216\u53d6\u6d88)\u540e\u9875\u9762\u4e0a\u6ca1\u6709\u8981\u6253\u5b57\u7684\u5730\u65b9,\u987a\u624b\u6536\u8d77\u952e\u76d8
    val focus = LocalFocusManager.current
    LaunchedEffect(ui.showForm) { if (!ui.showForm) focus.clearFocus() }
    val onPick = actions.pickRole
    val scrollState = rememberSaveable(saver = androidx.compose.foundation.ScrollState.Saver) {
        androidx.compose.foundation.ScrollState(initial = 0)
    }
    PageBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).windowInsetsPadding(WindowInsets.ime)) {
            TopBar(if (onboarding) ModelSetupCopy.TITLE else ModelsCopy.TITLE, OrbitIcons.Back, onBack, stringResource(R.string.back))
            Column(Modifier.weight(1f).verticalScroll(scrollState).padding(horizontal = 16.dp)) {
                if (onboarding) {
                    Text(
                        ModelSetupCopy.LEAD, Modifier.padding(top = 4.dp, bottom = 12.dp),
                        style = OrbitType.Body, color = c.ink2,
                    )
                }
                // \u4e0a\u624b\u65f6\u5148\u8fde\u670d\u52a1\u5546\u518d\u9009\u6a21\u578b;\u8bbe\u7f6e\u91cc\u5148\u770b\u7528\u9014
                if (onboarding) {
                    ProvidersSection(ui, actions)
                    // \u4e0a\u624b\u65f6\u4e0d\u653e\u300c\u4e0a\u4e0b\u6587\u4e0e\u538b\u7f29\u300d,\u8bbe\u7f6e\u91cc\u518d\u8c03
                    RolesSection(ui, onPick, actions.setReasoningEffort)
                    FooterNote(ModelSetupCopy.ONBOARDING_NOTE)
                } else {
                    // \u670d\u52a1\u5546\u5165\u53e3\u7684\u526f\u6807\u9898:\u5199\u670d\u52a1\u5546\u6570,\u6c60\u91cc\u6709\u591a\u628a Key \u65f6\u518d\u5e26\u4e0a Key \u6570
                    val providerSubtitle = KeyPoolCopy.providersSubtitle(
                        ui.providers.size,
                        ui.providers.sumOf { p -> ui.providerKeyMap[p.id]?.size ?: 0 },
                    )
                    GroupCard {
                        ListRow(OrbitIcons.Key, ModelsCopy.PROVIDERS, providerSubtitle, first = true, onClick = actions.openProviders) {
                            RowChevron()
                        }
                    }
                    actions.openUsage?.let { openUsage ->
                        GroupCard {
                            ListRow(OrbitIcons.Chart, UsageCopy.TITLE, first = true, onClick = openUsage) { RowChevron() }
                        }
                    }
                    // \u5b58\u4e0b\u670d\u52a1\u5546\u3001\u63a8\u8350\u7684\u6a21\u578b\u6ca1\u8bd5\u901a\u8fc7\u65f6\u7684\u8bf4\u660e\u548c\u300c\u9009\u4e3b\u6a21\u578b\u300d(\u4e0a\u624b\u65f6\u5728\u670d\u52a1\u5546\u4e00\u7ec4\u4e0b\u9762)
                    ProbeNote(ui, actions)
                    // \u8fc1\u79fb\u5230\u8bed\u97f3\u76ee\u5f55\u540e,\u4e09\u79cd\u7528\u9014\u548c\u6765\u6e90\u8d26\u53f7\u6536\u6210\u4e00\u7ec4\u300c\u8bed\u97f3\u300d;\u8fc1\u79fb\u524d\u4ecd\u662f\u65e7\u7684\u5206\u6563\u5165\u53e3
                    // \u8bbe\u7f6e\u9875\u7684 vm \u4e0d\u5e26\u8bed\u97f3\u63a7\u5236\u5668,\u8fc1\u79fb\u4e0e\u5426\u76f4\u63a5\u770b\u76ee\u5f55\u672c\u8eab
                    val voiceCatalog = liveVoiceCatalog?.takeIf { it.legacyMigrationComplete } ?: ui.sttCatalog
                    val hubOpen = voiceCatalog != null && actions.openSpeech != null && actions.openVoice != null &&
                        actions.openCallMode != null && actions.openVoiceCatalog != null
                    if (voiceCatalog != null && hubOpen) {
                        RolesSection(ui, onPick, actions.setReasoningEffort, actions.setModelContext)
                        ImageModelSection(ui, actions.openImage)
                        VideoModelSection(actions.openVideo)
                        VoiceHubSection(
                            voiceCatalog, ui.providers, readAloudOn,
                            onStt = actions.openSpeech!!, onTts = actions.openVoice!!,
                            onCallMode = actions.openCallMode!!, onServices = actions.openVoiceCatalog!!,
                        )
                    } else {
                        RolesSection(ui, onPick, actions.setReasoningEffort, actions.setModelContext, actions.openVoice, voiceChoice)
                        SpeechSection(ui, actions.openSpeech)
                        ImageModelSection(ui, actions.openImage)
                        VideoModelSection(actions.openVideo)
                        VoiceCatalogSection(actions.openVoiceCatalog)
                    }
                    GroupCard(Modifier.padding(top = 8.dp)) {
                        ListRow(OrbitIcons.Leaf, ModelsCopy.GROUPS, first = true, onClick = actions.openGroups) { RowChevron() }
                    }
                    actions.openDecision?.let { openDecision ->
                        GroupCard {
                            ListRow(OrbitIcons.Route, stringResource(R.string.jev_title),
                                first = true, onClick = openDecision) { RowChevron() }
                        }
                    }
                    FallbackSection(ui, ModelRole.Main, actions.pickRoleFallback, actions.clearFallback, actions.moveFallback)
                    FallbackSection(ui, ModelRole.Vision, actions.pickRoleFallback, actions.clearFallback, actions.moveFallback)
                    FallbackSection(ui, ModelRole.Light, actions.pickRoleFallback, actions.clearFallback, actions.moveFallback)
                }
                Spacer(Modifier.height(16.dp))
            }
            // \u770b\u952e\u76d8\u5b9e\u9645\u5360\u7684\u9ad8\u5ea6;isImeVisible \u5728\u7cfb\u7edf\u7b2c\u4e00\u6b21\u62a5\u544a\u524d\u9ed8\u8ba4\u662f true,\u4f1a\u628a\u6309\u94ae\u8bef\u85cf
            if (onboarding && WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)) {
                    ProgressDots(Onboarding.DOTS, Onboarding.dot(OnboardingStep.Model), Modifier.padding(bottom = 14.dp))
                    OrbitButton(ModelSetupCopy.NEXT, actions.next, Modifier.fillMaxWidth().testTag("setup-next"), enabled = ui.canNext)
                }
            }
        }
    }
}

/** \u914d\u7f6e\u6a21\u578b\u9875(\u4e0a\u624b\u65f6)\u548c\u6dfb\u52a0\u670d\u52a1\u5546\u8868\u5355\u7684\u6587\u5b57(\u7eaf\u51fd\u6570,\u4fbf\u4e8e\u6d4b\u8bd5)\u3002\u7528\u9014\u7684\u8bf4\u6cd5\u5728 [ModelsCopy]\u3002 */
object ModelSetupCopy {
    val TITLE: String get() = tr(R.string.model_setup_title)
    val LEAD: String get() = tr(R.string.model_setup_lead)
    val ONBOARDING_NOTE: String get() = tr(R.string.model_setup_onboarding_note)
    val CANCEL: String get() = tr(R.string.cancel)
    val KIND: String get() = tr(R.string.model_kind)
    val BASE_URL: String get() = tr(R.string.model_base_url)
    val NAME: String get() = tr(R.string.model_provider_name)
    val NAME_HINT: String get() = tr(R.string.model_provider_name_hint)
    const val API_KEY = "API Key"
    val KEY_HINT: String get() = tr(R.string.model_key_hint)
    val KEY_OPTIONAL: String get() = tr(R.string.model_key_optional)
    /** \u586b Key \u7684\u5927\u8f93\u5165\u6846:\u53ef\u4ee5\u4e00\u6b21\u8d34\u591a\u628a,\u9017\u53f7\u6216\u6362\u884c\u5206\u5f00,\u81ea\u52a8\u8f6e\u6362\u3002 */
    val KEY_POOL_HINT: String get() = tr(R.string.model_key_pool_hint)
    val KEY_INVISIBLE_REMOVED: String get() = tr(R.string.model_key_invisible_removed)
    val KEY_ILLEGAL: String get() = tr(R.string.model_key_illegal_chars)
    val KEY_WEBSITE: String get() = tr(R.string.model_key_website)
    val TEST_AND_SAVE: String get() = tr(R.string.model_test_save)
    val TESTING: String get() = tr(R.string.model_testing)
    val PICK_MAIN: String get() = tr(R.string.model_pick_main)
    val SELF_HOSTED_NOTE: String get() = tr(R.string.model_self_hosted_note)
    val MODEL_NAME: String get() = tr(R.string.model_manual_name)
    val MANUAL_ON: String get() = tr(R.string.model_manual_on)
    val MANUAL_OFF: String get() = tr(R.string.model_manual_off)
    val SAVE_UNTESTED: String get() = tr(R.string.model_save_untested)
    val SAVE_UNTESTED_TITLE: String get() = tr(R.string.model_save_untested_title)
    val SAVE_UNTESTED_BODY: String get() = tr(R.string.model_save_untested_body)
    val SAVE_UNTESTED_CONFIRM: String get() = tr(R.string.model_save_untested_confirm)

    /** \u624b\u586b\u6a21\u578b\u540d\u65f6\u4e3e\u7684\u4f8b\u5b50,\u6309\u63a5\u53e3\u7c7b\u578b(\u5404\u5bb6\u6a21\u578b\u540d\u7684\u6837\u5b50\u4e0d\u540c)\u3002 */
    fun modelExample(kind: ProviderConfig.Kind): String = tr(
        when (kind) {
            ProviderConfig.Kind.Gemini -> R.string.model_example_gemini
            ProviderConfig.Kind.Anthropic -> R.string.model_example_anthropic
            ProviderConfig.Kind.OpenAiResponses, ProviderConfig.Kind.ChatGpt -> R.string.model_example_openai
            ProviderConfig.Kind.Xai -> R.string.model_example_grok
            ProviderConfig.Kind.OpenAiCompat -> R.string.model_example_compat
        },
    )

    /** \u81ea\u5b9a\u4e49\u5730\u5740\u662f\u67d0\u5bb6\u5b98\u65b9\u5730\u5740\u65f6\u7684\u5efa\u8bae;\u63a5\u53e3\u7c7b\u578b\u548c\u90a3\u5bb6\u5bf9\u4e0d\u4e0a\u65f6\u8865\u4e00\u53e5\u3002 */
    fun presetSuggestion(f: AddForm): String {
        val preset = f.suggestedPreset ?: return ""
        val match = tr(R.string.model_preset_match, preset.label)
        return if (!f.presetKindMismatch) match
        else match + tr(R.string.sentence_sep) + tr(R.string.model_preset_kind_mismatch, preset.label, ModelsCopy.kindLabel(preset.kind), ModelsCopy.kindLabel(f.kind))
    }

    fun usePreset(label: String) = tr(R.string.model_use_preset, label)
    val NEXT: String get() = tr(R.string.next)

    fun failed(reason: String) = tr(R.string.model_failed, reason)

    /** \u6a21\u578b\u7684\u80fd\u529b\u6807\u7b7e:(\u6587\u5b57, \u662f\u5426\u5f3a\u8c03\u8272)\u3002\u63a5\u53e3\u6ca1\u7ed9\u3001\u7528\u6237\u4e5f\u6ca1\u8bf4\u3001\u6309\u9884\u8bbe\u63a8\u65ad\u7684\u6807\u300c\u672a\u786e\u8ba4\u300d\u3002\u53ea\u4f5c\u53c2\u8003,\u4e0d\u62e6\u9009\u62e9\u3002 */
    fun tags(o: ModelOption, forVision: Boolean = false): List<Pair<String, Boolean>> = buildList {
        val caps = o.capabilities
        val visionKnown = o.visionKnown || o.visionByUser != null
        if (o.typed) add(tr(R.string.cap_typed) to false)
        if (forVision) {
            add((if (visionKnown) tr(R.string.cap_vision) else tr(R.string.cap_vision_unconfirmed)) to false)
        } else {
            when {
                !caps.toolCalls -> add(tr(R.string.cap_no_tools) to false)
                o.toolCallsKnown -> add(tr(R.string.cap_tools) to true)
                else -> add(tr(R.string.cap_tools_unconfirmed) to false)
            }
            if (caps.vision && visionKnown) add(tr(R.string.cap_vision) to false)
        }
        if (caps.reasoning) add(tr(R.string.cap_reasoning) to false)
        if (o.contextKnown) add(ModelOptions.contextLabel(caps.contextTokens) to false)
    }
}
