@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package dev.leakcode.ui.chat

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import dev.chrisbanes.haze.HazeState
import dev.leakcode.core.compact.TokenEstimator
import dev.leakcode.core.egress.TermuxScripts
import dev.leakcode.core.provider.ChatMessage
import dev.leakcode.core.provider.FreeModels
import dev.leakcode.core.provider.ModelInfo
import dev.leakcode.core.provider.OpenAiCompatAdapter
import dev.leakcode.core.provider.ProviderProfile
import dev.leakcode.core.provider.Role as ChatRole
import dev.leakcode.core.qr.QrSharing
import dev.leakcode.ui.EngineSetupScreen
import dev.leakcode.ui.EngineSplashScreen
import dev.leakcode.ui.WelcomeScreen
import dev.leakcode.ui.appVersionName
import dev.leakcode.ui.effects.SendSparkle
import dev.leakcode.ui.effects.Snowdrift
import dev.leakcode.ui.effects.Snowfall
import dev.leakcode.ui.effects.StatusLight
import dev.leakcode.ui.effects.StringLights
import dev.leakcode.ui.effects.ThinkingLights
import dev.leakcode.ui.search.SearchScreen
import dev.leakcode.ui.settings.SettingsScreen
import dev.leakcode.ui.theme.LeakButton
import dev.leakcode.ui.theme.LeakButtonStyle
import dev.leakcode.ui.theme.LeakColors
import dev.leakcode.ui.theme.LeakDialog
import dev.leakcode.ui.theme.LeakFontFamily
import dev.leakcode.ui.theme.LeakIcon
import dev.leakcode.ui.theme.LeakIconButton
import dev.leakcode.ui.theme.LeakIcons
import dev.leakcode.ui.theme.LeakRadius
import dev.leakcode.ui.theme.LeakRadiusNav
import dev.leakcode.ui.theme.LeakRadiusRow
import dev.leakcode.ui.theme.LeakRadiusTab
import dev.leakcode.ui.theme.LeakSpinner
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.LeakTextField
import dev.leakcode.ui.theme.LeakWordmark
import dev.leakcode.ui.theme.LocalLeakTextSizes
import dev.leakcode.ui.theme.LocalReduceMotion
import dev.leakcode.ui.theme.SectionLabel
import dev.leakcode.ui.theme.glassBorder
import dev.leakcode.ui.theme.glassPanel
import dev.leakcode.ui.theme.leakBackdrop
import dev.leakcode.ui.theme.leakHazeSource
import dev.leakcode.ui.theme.leakPressable
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class ClosedTab(val id: String, val title: String, val index: Int, val wasActive: Boolean)

private data class SlashCommand(val command: String, val description: String, val icon: Int)

private val SLASH_COMMANDS = listOf(
    SlashCommand("/new", "Start a new chat", LeakIcons.Plus),
    SlashCommand("/sessions", "Open sessions", LeakIcons.PanelLeft),
    SlashCommand("/models", "Switch model", LeakIcons.Boxes),
    SlashCommand("/providers", "Edit primary provider", LeakIcons.Server),
    SlashCommand("/settings", "Open settings", LeakIcons.Settings),
    SlashCommand("/share", "Share this chat", LeakIcons.Share2),
    SlashCommand("/clear", "Clear this chat", LeakIcons.Trash2),
)

private val STARTER_PROMPTS = listOf(
    "Explain what this project does and where to start",
    "Write a focused unit test for a Kotlin function",
    "Help me debug a failing build step",
    "Summarize our conversation so far",
)

private data class ProviderGroup(
    val name: String,
    val baseUrl: String,
    val models: List<ModelInfo>,
)

@Composable
fun ChatScreen(vm: ChatViewModel = viewModel()) {
    val welcomeSeen by vm.welcomeSeen.collectAsState()
    val enginePaired by vm.enginePaired.collectAsState()
    val messages by vm.items.collectAsState()
    val status by vm.status.collectAsState()
    val busy by vm.busy.collectAsState()
    val form by vm.form.collectAsState()
    val rotationOn by vm.rotationEnabled.collectAsState()
    val settings by vm.settings.collectAsState()
    val latency by vm.latencyMs.collectAsState()
    val recentSearches by vm.recentSearches.collectAsState()
    val favoriteModels by vm.favoriteModels.collectAsState()
    val sessions by vm.sessions.collectAsState()
    val providers by vm.providers.collectAsState()
    val unlimited by vm.unlimited.collectAsState()
    val connection by vm.connection.collectAsState()
    val installEvent by vm.installEvent.collectAsState()
    val vpnConsentEvent by vm.vpnConsentEvent.collectAsState()
    val guard by vm.guard.collectAsState()
    val webUi by vm.webUi.collectAsState()
    val updateState by vm.update.collectAsState()
    val qrMessage by vm.qrMessage.collectAsState()
    val uiPrefs by vm.uiPrefs.collectAsState()
    val openTabs by vm.openTabs.collectAsState()
    val pinnedSessions by vm.pinnedSessions.collectAsState()
    val drafts by vm.drafts.collectAsState()
    val recentModels by vm.recentModels.collectAsState()
    val disabledModels by vm.disabledModels.collectAsState()

    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val hazeState = remember { HazeState() }
    val version = remember(context) { appVersionName(context) }
    val online = rememberOnline()
    val reduceMotion = LocalReduceMotion.current

    var showSettings by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showProvider by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var drawerOpen by remember { mutableStateOf(false) }
    var statusExpanded by remember { mutableStateOf(false) }
    var actionItem by remember { mutableStateOf<ChatViewModel.Item?>(null) }
    var menuSession by remember { mutableStateOf<ChatViewModel.SessionSummary?>(null) }
    var renameTarget by remember { mutableStateOf<ChatViewModel.SessionSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<ChatViewModel.SessionSummary?>(null) }
    var sparkleTrigger by remember { mutableStateOf(0) }
    var closedTab by remember { mutableStateOf<ClosedTab?>(null) }
    var composerHeightPx by remember { mutableStateOf(0) }
    var unreadIds by remember { mutableStateOf(setOf<String>()) }
    var slashIndex by remember { mutableStateOf(0) }
    val seenUpdatedAt = remember { mutableMapOf<String, Long>() }

    val activeSession = sessions.firstOrNull { it.active }
    val activeId = activeSession?.id.orEmpty()
    var input by remember(activeId) { mutableStateOf(drafts[activeId].orEmpty()) }

    val termuxPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> vm.termuxPermissionResult(granted) }
    val webUiNotifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { vm.startWebUi() }
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (contents.isNullOrBlank()) {
            vm.setQrMessage("Scan cancelled.")
        } else {
            vm.importSetupQr(contents)
        }
    }
    val vpnConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        vm.vpnConsentResult(result.resultCode == Activity.RESULT_OK)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.refreshConnectionStatus()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(installEvent) {
        val intent = installEvent ?: return@LaunchedEffect
        runCatching { context.startActivity(intent) }
        vm.consumeInstallEvent()
    }
    LaunchedEffect(vpnConsentEvent) {
        val intent = vpnConsentEvent ?: return@LaunchedEffect
        vm.consumeVpnConsentEvent()
        runCatching { vpnConsentLauncher.launch(intent) }
            .onFailure { vm.vpnConsentLaunchFailed(it.message ?: it.javaClass.simpleName) }
    }
    LaunchedEffect(showSettings, enginePaired) {
        if (!enginePaired || !showSettings) return@LaunchedEffect
        while (true) {
            delay(1500)
            vm.refreshConnectionStatus()
        }
    }
    LaunchedEffect(closedTab) {
        if (closedTab != null) {
            delay(4500)
            closedTab = null
        }
    }
    LaunchedEffect(sessions, activeId) {
        val live = sessions.map { it.id }.toSet()
        var next = unreadIds.intersect(live)
        sessions.forEach { session ->
            val known = seenUpdatedAt[session.id]
            if (session.id == activeId) {
                seenUpdatedAt[session.id] = session.updatedAt
                next = next - session.id
            } else if (known == null) {
                seenUpdatedAt[session.id] = session.updatedAt
            } else if (session.updatedAt > known) {
                seenUpdatedAt[session.id] = session.updatedAt
                next = next + session.id
            }
        }
        if (next != unreadIds) unreadIds = next
    }

    BackHandler(enabled = drawerOpen) { drawerOpen = false }
    BackHandler(enabled = showSettings) {
        showSettings = false
        showProvider = false
    }
    BackHandler(enabled = showSearch) { showSearch = false }

    if (!welcomeSeen) {
        WelcomeGate(vm)
        return
    }
    if (!connection.checked) {
        EngineSplashScreen()
        return
    }
    if (!enginePaired) {
        EngineSetupGate(vm)
        return
    }

    if (showSearch) {
        SearchScreen(
            recentSearches = recentSearches,
            onSearch = vm::searchSessions,
            onAddRecent = vm::addRecentSearch,
            onClearRecent = vm::clearRecentSearches,
            onOpenSession = { id ->
                vm.selectSession(id)
                showSearch = false
                showSettings = false
            },
            onClose = { showSearch = false },
        )
        return
    }

    if (showSettings) {
        SettingsScreen(
            settings = settings,
            providers = providers,
            onHoliday = vm::setHoliday,
            onSnow = vm::setSnow,
            onLights = vm::setLights,
            onSounds = vm::setSounds,
            onPerformance = vm::setPerformanceMode,
            onOpenProvider = { showProvider = true },
            onAddProvider = vm::addProvider,
            onUpdateProvider = vm::updateProvider,
            onRemoveProvider = vm::removeProvider,
            onMoveProvider = vm::moveProvider,
            unlimited = unlimited,
            connection = connection,
            onUnlimited = vm::setUnlimited,
            onRefreshConnection = vm::refreshConnectionStatus,
            onInstallTermux = vm::installTermux,
            onEnableExternalApps = vm::enableTermuxExternalApps,
            onRequestTermuxPermission = {
                termuxPermissionLauncher.launch(TermuxScripts.RUN_COMMAND_PERMISSION)
            },
            onStartLane = vm::startLane,
            onRequestVpnConsent = vm::requestVpnConsent,
            onOpenVpnSettings = vm::openVpnSettings,
            onShizukuPermission = vm::requestShizukuPermission,
            onOpenShizuku = vm::openShizuku,
            onProtect = vm::protectDevice,
            onClearLockout = vm::clearLockout,
            onRotateNow = vm::rotateNow,
            display = vm.display.collectAsState().value,
            onAmoled = vm::setAmoledBlack,
            onUiScale = vm::setUiScale,
            guard = guard,
            webUi = webUi,
            onStartWebUi = {
                val needsNotification = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    androidx.core.content.ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                if (needsNotification) {
                    webUiNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    vm.startWebUi()
                }
            },
            onStopWebUi = vm::stopWebUi,
            updateState = updateState,
            onCheckUpdates = vm::checkForUpdates,
            qrMessage = qrMessage,
            onShareQr = {
                val shared = QrSharing.share(context, vm.setupQrPayload())
                vm.setQrMessage(
                    if (shared) {
                        "Setup QR ready to share (names, endpoints and models only; no API keys)."
                    } else {
                        "Could not create the setup QR image."
                    },
                )
            },
            onScanQr = {
                vm.setQrMessage("")
                val options = ScanOptions()
                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setPrompt("Scan LeakCode setup QR")
                    .setBeepEnabled(false)
                    .setOrientationLocked(true)
                    .setBarcodeImageEnabled(false)
                runCatching { scanLauncher.launch(options) }
                    .onFailure { vm.setQrMessage("No camera scanner is available on this device.") }
            },
            onInstallCompanion = vm::installCompanion,
            onBack = {
                showSettings = false
                showProvider = false
            },
            onOpenSearch = { showSearch = true },
            hazeState = hazeState,
            uiPrefs = uiPrefs,
            onUiPrefs = vm::setUiPrefs,
            favoriteModels = favoriteModels,
            recentModels = recentModels,
            disabledModels = disabledModels,
            onModelEnabled = vm::setModelEnabled,
        )
        if (showProvider) {
            ProviderDialog(
                title = "Primary provider",
                initialName = providers.firstOrNull()?.name ?: "Free",
                initialBaseUrl = form.baseUrl,
                initialModelId = form.modelId,
                initialApiKey = form.apiKey,
                showName = false,
                rotationOn = rotationOn,
                onRotationChange = { vm.setRotationEnabled(it) },
                showCredits = true,
                onDismiss = { showProvider = false },
                onSave = { _, base, model, key ->
                    vm.saveProvider(base, model, key)
                    showProvider = false
                },
                hazeState = hazeState,
            )
        }
        return
    }

    // ----- Chat workspace -----
    val tone = remember { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 25) }.getOrNull() }
    DisposableEffect(Unit) {
        onDispose { runCatching { tone?.release() } }
    }
    val soundOn = settings.holiday && settings.sounds
    fun chime(type: Int) {
        if (!soundOn) return
        if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        runCatching { tone?.startTone(type, 60) }
    }
    var wasBusy by remember { mutableStateOf(false) }
    LaunchedEffect(busy) {
        if (wasBusy && !busy) chime(ToneGenerator.TONE_PROP_ACK)
        wasBusy = busy
    }

    val snow = settings.holiday && settings.snow && !settings.performanceMode
    val lights = settings.holiday && settings.lights
    val holiday = settings.holiday
    val performanceMode = settings.performanceMode
    val listState = rememberLazyListState()
    val imeVisible = WindowInsets.isImeVisible
    val density = LocalDensity.current
    val statusBars = WindowInsets.statusBars
    val navigationBars = WindowInsets.navigationBars
    val ime = WindowInsets.ime
    val statusTop = with(density) { statusBars.getTop(this).toDp() }
    val navBottom = with(density) { navigationBars.getBottom(this).toDp() }
    val imeBottom = with(density) { ime.getBottom(this).toDp() }

    val atBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount == 0 || last >= info.totalItemsCount - 1
        }
    }
    // Follow the tail only while the reader was already at the bottom. Manual
    // drags/flings update followTail; programmatic scrolls do not clear it.
    var followTail by remember { mutableStateOf(true) }
    var autoScrolling by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            Triple(listState.isScrollInProgress, info.totalItemsCount, last)
        }.collect { (scrolling, total, last) ->
            if (scrolling && total > 0 && !autoScrolling) {
                followTail = last >= total - 1
            }
        }
    }
    LaunchedEffect(activeId) { followTail = true }
    LaunchedEffect(messages.size, messages.lastOrNull()?.text, messages.lastOrNull()?.kind) {
        if (messages.isNotEmpty() && followTail) {
            autoScrolling = true
            try {
                if (reduceMotion) {
                    listState.scrollToItem(messages.lastIndex)
                } else {
                    listState.animateScrollToItem(messages.lastIndex)
                }
            } finally {
                autoScrolling = false
            }
        }
    }

    val estimator = remember { TokenEstimator() }
    val usedTokens = remember(messages) {
        estimator.estimate(
            messages
                .filter {
                    it.text.isNotBlank() &&
                        (it.kind == ChatViewModel.Kind.USER || it.kind == ChatViewModel.Kind.ASSISTANT)
                }
                .map {
                    ChatMessage(
                        role = if (it.kind == ChatViewModel.Kind.USER) ChatRole.USER else ChatRole.ASSISTANT,
                        content = it.text,
                    )
                },
        )
    }

    val sessionsById = remember(sessions) { sessions.associateBy { it.id } }
    val tabs = remember(openTabs, sessionsById) { openTabs.mapNotNull { sessionsById[it] } }
    val pinnedSet = remember(pinnedSessions) { pinnedSessions.toSet() }
    val isTabsLayout = uiPrefs.layout == ChatViewModel.LAYOUT_TABS
    val stripAtTop = !isTabsLayout || uiPrefs.tabPosition == ChatViewModel.TAB_POSITION_TOP
    val topPad = if (stripAtTop) statusTop + 48.dp + 12.dp else statusTop + 12.dp
    val composerHeight = with(density) { composerHeightPx.toDp() }
    val bottomPad = maxOf(imeBottom, navBottom) + composerHeight + 12.dp
    val providerName = providers.firstOrNull()?.name ?: "Provider"
    val statusLine = status ?: if (busy) "Working…" else null

    fun shareSession(id: String) {
        val text = vm.sessionTranscript(id)
        if (text.isBlank()) return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching { context.startActivity(Intent.createChooser(send, "Share chat")) }
    }

    fun closeTabWithUndo(id: String) {
        val index = openTabs.indexOf(id)
        if (index < 0) return
        val wasActive = id == activeId
        val title = sessionsById[id]?.title ?: "Chat"
        vm.closeTab(id)
        closedTab = ClosedTab(id, title, index, wasActive)
    }

    fun submitInput() {
        val text = input
        if (text.isBlank() || busy) return
        input = ""
        vm.setDraft(activeId, "")
        if (holiday) sparkleTrigger++
        chime(ToneGenerator.TONE_PROP_BEEP)
        vm.send(text)
    }

    fun sendStarter(prompt: String) {
        if (busy) return
        input = ""
        vm.setDraft(activeId, "")
        if (holiday) sparkleTrigger++
        chime(ToneGenerator.TONE_PROP_BEEP)
        vm.send(prompt)
    }

    fun runCommand(command: String) {
        input = ""
        vm.setDraft(activeId, "")
        when (command) {
            "/new" -> vm.newChat()
            "/sessions" -> drawerOpen = true
            "/models" -> showModelSheet = true
            "/providers" -> showProvider = true
            "/settings" -> showSettings = true
            "/share" -> shareSession(activeId)
            "/clear" -> vm.clearCurrent()
        }
    }

    val slashActive = input.startsWith("/") && input.length <= 10 && input.none { it.isWhitespace() }
    val slashMatches = if (slashActive) {
        SLASH_COMMANDS.filter { it.command.startsWith(input, ignoreCase = true) }
    } else {
        emptyList()
    }
    LaunchedEffect(slashMatches.size, input) {
        if (slashIndex !in slashMatches.indices) slashIndex = 0
    }

    Box(modifier = Modifier.fillMaxSize().leakBackdrop()) {
        Box(modifier = Modifier.fillMaxSize().leakHazeSource(hazeState)) {
            if (messages.isEmpty() && snow) {
                Snowfall(modifier = Modifier.matchParentSize(), enabled = true)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPad, bottom = bottomPad),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (messages.isEmpty()) {
                    item(key = "empty") {
                        EmptyChat(
                            form = form,
                            busy = busy,
                            onStarter = { prompt -> sendStarter(prompt) },
                        )
                    }
                }
                items(messages, key = { it.id }) { item ->
                    when (item.kind) {
                        ChatViewModel.Kind.USER -> UserBubble(
                            item = item,
                            onLongPress = { actionItem = item },
                        )

                        ChatViewModel.Kind.ASSISTANT -> if (busy && item.text.isBlank()) {
                            ScannerRow(enabled = !performanceMode)
                        } else {
                            AssistantReply(
                                item = item,
                                wrapCode = uiPrefs.wrapCode,
                                showFooter = uiPrefs.showModelFooter,
                                onLongPress = { actionItem = item },
                            )
                        }

                        ChatViewModel.Kind.THINKING -> if (uiPrefs.showThinking) {
                            ThinkingRow(
                                item = item,
                                live = busy && item.durationMs == null,
                                showLights = lights && !performanceMode,
                            )
                        }

                        ChatViewModel.Kind.ERROR -> ErrorRow(
                            item = item,
                            busy = busy,
                            onRetry = { vm.retry() },
                        )
                    }
                }
                val lastMessage = messages.lastOrNull()
                if (busy &&
                    !(lastMessage?.kind == ChatViewModel.Kind.ASSISTANT && lastMessage.text.isBlank())
                ) {
                    item(key = "scanner") {
                        ScannerRow(enabled = !performanceMode)
                    }
                }
            }
            // Opaque system bars keep the #0A0A0A edge-to-edge frame clean over scrolling content.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(statusTop)
                    .background(LeakColors.Background),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(navBottom)
                    .background(LeakColors.Background),
            )
        }

        if (stripAtTop) {
            Column(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                TabStrip(
                    hazeState = hazeState,
                    isTop = true,
                    sidebarLayout = !isTabsLayout,
                    tabs = tabs,
                    activeId = activeId,
                    busy = busy,
                    unreadIds = unreadIds,
                    onOpenDrawer = { drawerOpen = true },
                    onNewChat = { vm.newChat() },
                    onSelectTab = { vm.selectSession(it) },
                    onCloseTab = { closeTabWithUndo(it) },
                    onLongPressTab = { menuSession = it },
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = maxOf(imeBottom, navBottom)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { composerHeightPx = it.height },
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (slashMatches.isNotEmpty()) {
                    SlashPanel(
                        hazeState = hazeState,
                        commands = slashMatches,
                        selectedIndex = slashIndex.coerceIn(slashMatches.indices),
                        onCommand = { runCommand(it) },
                    )
                }
                closedTab?.let { closed ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(
                                hazeState = hazeState,
                                shape = RoundedCornerShape(LeakRadiusRow),
                                cornerRadius = LeakRadiusRow,
                            )
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Tab closed",
                            style = MaterialTheme.typography.bodySmall,
                            color = LeakColors.Text,
                            modifier = Modifier.weight(1f),
                        )
                        LeakButton(
                            text = "Undo",
                            onClick = {
                                vm.restoreTab(closed.id, closed.index)
                                if (closed.wasActive) vm.selectSession(closed.id)
                                closedTab = null
                            },
                            style = LeakButtonStyle.Ghost,
                            compact = true,
                        )
                    }
                }
                if (messages.isNotEmpty() && !atBottom) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        JumpToLatest(
                            hazeState = hazeState,
                            onClick = {
                                followTail = true
                                scope.launch {
                                    autoScrolling = true
                                    try {
                                        if (reduceMotion) {
                                            listState.scrollToItem(messages.lastIndex)
                                        } else {
                                            listState.animateScrollToItem(messages.lastIndex)
                                        }
                                    } finally {
                                        autoScrolling = false
                                    }
                                }
                            },
                        )
                    }
                }
                if (!online) {
                    OfflineBanner()
                }

                val sizes = LocalLeakTextSizes.current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .glassPanel(
                            hazeState = hazeState,
                            shape = RoundedCornerShape(LeakRadius),
                            cornerRadius = LeakRadius,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(LeakColors.Red),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    ) {
                        if (!imeVisible && statusLine != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = LeakTapTarget)
                                    .leakPressable(onClick = { statusExpanded = !statusExpanded })
                                    .padding(horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (lights) {
                                    StatusLight(
                                        latencyMs = latency,
                                        online = online,
                                        enabled = !performanceMode,
                                    )
                                }
                                Text(
                                    text = statusLine,
                                    color = LeakColors.Muted,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = if (statusExpanded) 3 else 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                latency?.let { ms ->
                                    Text(
                                        text = "$ms ms",
                                        color = LeakColors.Muted,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                LeakIcon(
                                    icon = if (statusExpanded) LeakIcons.ChevronUp else LeakIcons.ChevronDown,
                                    contentDescription = if (statusExpanded) "Hide details" else "Show details",
                                    tint = LeakColors.Muted,
                                    size = 16.dp,
                                )
                            }
                            if (statusExpanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 2.dp, vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = "Model: ${form.modelId} · ${form.contextWindow} tokens" +
                                            if (form.isFree) " · Free (no key)" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LeakColors.Muted,
                                    )
                                    Text(
                                        text = "Endpoint: ${form.baseUrl}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LeakColors.Muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Exit rotation: ${if (rotationOn) "On" else "Off"} · " +
                                            "Latency: ${latency?.let { "$it ms" } ?: "not measured yet"} · " +
                                            "context ≈ $usedTokens tokens",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LeakColors.Muted,
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(LeakColors.Border.copy(alpha = 0.6f)),
                            )
                        }

                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (input.isEmpty()) {
                                Text(
                                    text = "Ask anything, or type /",
                                    color = LeakColors.Muted,
                                    fontFamily = LeakFontFamily,
                                    fontSize = sizes.body,
                                    lineHeight = (sizes.body.value * 1.45f).sp,
                                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 10.dp),
                                )
                            }
                            BasicTextField(
                                value = input,
                                onValueChange = { next ->
                                    input = next
                                    vm.setDraft(activeId, next)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp)
                                    .onPreviewKeyEvent { event ->
                                        val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                                        if (slashMatches.isNotEmpty()) {
                                            val count = slashMatches.size
                                            when {
                                                event.key == Key.DirectionDown &&
                                                    event.type == KeyEventType.KeyDown -> {
                                                    slashIndex = (slashIndex.coerceIn(0, count - 1) + 1) % count
                                                    true
                                                }

                                                event.key == Key.DirectionUp &&
                                                    event.type == KeyEventType.KeyDown -> {
                                                    slashIndex =
                                                        (slashIndex.coerceIn(0, count - 1) - 1 + count) % count
                                                    true
                                                }

                                                enter && !event.isShiftPressed -> {
                                                    if (event.type == KeyEventType.KeyDown) {
                                                        val chosen = slashMatches[slashIndex.coerceIn(0, count - 1)]
                                                        runCommand(chosen.command)
                                                    }
                                                    true
                                                }

                                                else -> false
                                            }
                                        } else if (uiPrefs.enterToSend && enter && !event.isShiftPressed) {
                                            if (event.type == KeyEventType.KeyDown) submitInput()
                                            true
                                        } else {
                                            false
                                        }
                                    },
                                textStyle = TextStyle(
                                    color = LeakColors.Text,
                                    fontFamily = LeakFontFamily,
                                    fontSize = sizes.body,
                                    lineHeight = (sizes.body.value * 1.45f).sp,
                                ),
                                cursorBrush = SolidColor(LeakColors.Red),
                                minLines = 1,
                                maxLines = 6,
                                keyboardOptions = KeyboardOptions(
                                    imeAction = if (uiPrefs.enterToSend) ImeAction.Send else ImeAction.Default,
                                ),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (slashMatches.isNotEmpty()) {
                                            val chosen = slashMatches[slashIndex.coerceIn(0, slashMatches.lastIndex)]
                                            runCommand(chosen.command)
                                        } else {
                                            submitInput()
                                        }
                                    },
                                ),
                            )
                            if (snow) {
                                Snowdrift(
                                    modifier = Modifier.matchParentSize(),
                                    enabled = true,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = LeakTapTarget)
                                    .leakPressable(
                                        onClick = { showModelSheet = true },
                                        role = Role.Button,
                                        onClickLabel = "Choose model",
                                        shape = RoundedCornerShape(LeakRadiusRow),
                                    )
                                    .padding(horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                LeakIcon(
                                    icon = LeakIcons.Boxes,
                                    contentDescription = null,
                                    tint = LeakColors.Muted,
                                    size = 16.dp,
                                )
                                Text(
                                    text = if (form.isFree) {
                                        FreeModels.label(form.modelId)
                                    } else {
                                        form.modelId
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LeakColors.RedText,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Text(
                                    text = providerName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LeakColors.Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (form.isFree) FreeTag()
                                LeakIcon(
                                    icon = LeakIcons.ChevronDown,
                                    contentDescription = "Choose model",
                                    tint = LeakColors.Muted,
                                    size = 14.dp,
                                )
                            }
                            val canAct = busy || input.isNotBlank()
                            val sendShape = RoundedCornerShape(LeakRadiusRow)
                            Box(
                                modifier = Modifier
                                    .size(LeakTapTarget)
                                    .alpha(if (canAct) 1f else 0.5f)
                                    .clip(sendShape)
                                    .background(if (canAct) LeakColors.Red else LeakColors.SurfaceRaised)
                                    .border(1.dp, if (canAct) LeakColors.Red else LeakColors.Border, sendShape)
                                    .leakPressable(
                                        onClick = {
                                            if (busy) {
                                                vm.stop()
                                            } else {
                                                submitInput()
                                            }
                                        },
                                        enabled = canAct,
                                        role = Role.Button,
                                        shape = sendShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                LeakIcon(
                                    icon = if (busy) LeakIcons.Square else LeakIcons.ArrowUp,
                                    contentDescription = if (busy) "Stop generating" else "Send",
                                    tint = if (canAct) LeakColors.White else LeakColors.Muted,
                                    size = 20.dp,
                                )
                                SendSparkle(
                                    trigger = sparkleTrigger,
                                    modifier = Modifier.matchParentSize(),
                                    enabled = holiday && !performanceMode,
                                )
                            }
                        }
                    }
                }
            }
            if (!stripAtTop) {
                Spacer(Modifier.height(4.dp))
                TabStrip(
                    hazeState = hazeState,
                    isTop = false,
                    sidebarLayout = false,
                    tabs = tabs,
                    activeId = activeId,
                    busy = busy,
                    unreadIds = unreadIds,
                    onOpenDrawer = { drawerOpen = true },
                    onNewChat = { vm.newChat() },
                    onSelectTab = { vm.selectSession(it) },
                    onCloseTab = { closeTabWithUndo(it) },
                    onLongPressTab = { menuSession = it },
                )
            }
            }
        }

        if (drawerOpen) {
            SessionDrawer(
                hazeState = hazeState,
                sessions = sessions,
                pinnedIds = pinnedSessions,
                unreadIds = unreadIds,
                version = version,
                lights = lights && !performanceMode,
                onClose = { drawerOpen = false },
                onNewChat = {
                    vm.newChat()
                    drawerOpen = false
                },
                onSelectSession = { id ->
                    vm.selectSession(id)
                    drawerOpen = false
                },
                onSessionMenu = { session -> menuSession = session },
                onOpenSearch = {
                    drawerOpen = false
                    showSearch = true
                },
                onOpenSettings = {
                    drawerOpen = false
                    showSettings = true
                },
            )
        }

        if (showModelSheet) {
            ModelSheet(
                hazeState = hazeState,
                initial = form,
                favorites = favoriteModels,
                recent = recentModels,
                disabled = disabledModels,
                usedTokens = usedTokens,
                onSelect = { baseUrl, modelId ->
                    vm.selectModel(baseUrl, modelId)
                    showModelSheet = false
                },
                onAddFavorite = { id -> vm.addFavoriteModel(id) },
                onRemoveFavorite = { id -> vm.removeFavoriteModel(id) },
                onDismiss = { showModelSheet = false },
            )
        }

        menuSession?.let { session ->
            SessionActionSheet(
                hazeState = hazeState,
                session = session,
                pinned = session.id in pinnedSet,
                isOpenTab = session.id in openTabs,
                onDismiss = { menuSession = null },
                onPin = {
                    vm.togglePinnedSession(session.id)
                    menuSession = null
                },
                onRename = {
                    menuSession = null
                    renameTarget = session
                },
                onShare = {
                    menuSession = null
                    shareSession(session.id)
                },
                onCloseOthers = {
                    menuSession = null
                    vm.closeOtherTabs(session.id)
                },
                onClear = {
                    menuSession = null
                    if (session.id != activeId) vm.selectSession(session.id)
                    vm.clearCurrent()
                },
                onDelete = {
                    menuSession = null
                    deleteTarget = session
                },
                onCloseTab = {
                    menuSession = null
                    closeTabWithUndo(session.id)
                },
            )
        }

        deleteTarget?.let { session ->
            DeleteSessionDialog(
                hazeState = hazeState,
                session = session,
                onDismiss = { deleteTarget = null },
                onConfirm = {
                    vm.deleteSession(session.id)
                    deleteTarget = null
                },
            )
        }

        renameTarget?.let { session ->
            RenameDialog(
                hazeState = hazeState,
                session = session,
                onDismiss = { renameTarget = null },
                onSave = { title ->
                    vm.renameSession(session.id, title)
                    renameTarget = null
                },
            )
        }

        actionItem?.let { item ->
            MessageActionDialog(
                hazeState = hazeState,
                item = item,
                onDismiss = { actionItem = null },
                onCopy = {
                    clipboard.setText(AnnotatedString(item.text))
                    actionItem = null
                },
                onShare = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, item.text)
                    }
                    runCatching { context.startActivity(Intent.createChooser(send, "Share message")) }
                    actionItem = null
                },
            )
        }

        if (showProvider) {
            ProviderDialog(
                title = "Primary provider",
                initialName = providers.firstOrNull()?.name ?: "Free",
                initialBaseUrl = form.baseUrl,
                initialModelId = form.modelId,
                initialApiKey = form.apiKey,
                showName = false,
                rotationOn = rotationOn,
                onRotationChange = { vm.setRotationEnabled(it) },
                showCredits = true,
                onDismiss = { showProvider = false },
                onSave = { _, base, model, key ->
                    vm.saveProvider(base, model, key)
                    showProvider = false
                },
                hazeState = hazeState,
            )
        }
    }
}

@Composable
private fun WelcomeGate(vm: ChatViewModel) {
    val uriHandler = LocalUriHandler.current
    WelcomeScreen(
        onContinue = vm::completeWelcome,
        onOpenCommunity = {
            runCatching { uriHandler.openUri("https://github.com/larplaw/LeakCode") }
        },
    )
}

@Composable
private fun EngineSetupGate(vm: ChatViewModel) {
    val connection by vm.connection.collectAsState()
    val unlimited by vm.unlimited.collectAsState()
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> vm.termuxPermissionResult(granted) }
    EngineSetupScreen(
        connection = connection,
        unlimited = unlimited,
        onRefresh = vm::refreshConnectionStatus,
        onInstallTermux = vm::installTermux,
        onEnableExternalApps = vm::enableTermuxExternalApps,
        onRequestTermuxPermission = {
            permissionLauncher.launch(TermuxScripts.RUN_COMMAND_PERMISSION)
        },
        onRequestVpnConsent = vm::requestVpnConsent,
        onStartEngine = vm::startEngineSetup,
        onShizukuPermission = vm::requestShizukuPermission,
        onOpenShizuku = vm::openShizuku,
        onGetShizuku = vm::openShizukuDownload,
        onProtect = vm::protectDevice,
        onOpenChat = vm::completeEngineSetup,
        onInstallCompanion = vm::installCompanion,
        onOpenVpnSettings = vm::openVpnSettings,
    )
}

@Composable
private fun TabStrip(
    hazeState: HazeState,
    isTop: Boolean,
    sidebarLayout: Boolean,
    tabs: List<ChatViewModel.SessionSummary>,
    activeId: String,
    busy: Boolean,
    unreadIds: Set<String>,
    onOpenDrawer: () -> Unit,
    onNewChat: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onLongPressTab: (ChatViewModel.SessionSummary) -> Unit,
) {
    val stripShape = RoundedCornerShape(0.dp)
    val reduceMotion = LocalReduceMotion.current
    val tabListState = rememberLazyListState()
    LaunchedEffect(activeId, tabs.size) {
        val index = tabs.indexOfFirst { it.id == activeId }
        if (index >= 0) {
            if (reduceMotion) {
                tabListState.scrollToItem(index)
            } else {
                tabListState.animateScrollToItem(index)
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (isTop) Modifier.statusBarsPadding() else Modifier)
            .glassPanel(
                hazeState = hazeState,
                shape = stripShape,
                cornerRadius = 0.dp,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LeakIconButton(
                icon = LeakIcons.PanelLeft,
                contentDescription = "Sessions",
                onClick = onOpenDrawer,
                tint = LeakColors.Text,
            )
            if (sidebarLayout) {
                val activeTitle = tabs.firstOrNull { it.id == activeId }?.title ?: "leakcode"
                Text(
                    text = activeTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = LeakColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                )
                if (busy) {
                    LeakSpinner(
                        modifier = Modifier.padding(end = 4.dp),
                        contentDescription = "Generating",
                        tint = LeakColors.Red,
                        size = 16.dp,
                    )
                }
                LeakIconButton(
                    icon = LeakIcons.Plus,
                    contentDescription = "New chat",
                    onClick = onNewChat,
                    tint = LeakColors.Text,
                )
            } else {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(24.dp)
                        .background(LeakColors.Border),
                )
                LazyRow(
                    state = tabListState,
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    itemsIndexed(tabs, key = { _, session -> session.id }) { index, session ->
                        Row(
                            modifier = Modifier.animateItem(
                                fadeInSpec = if (reduceMotion) null else tween(80),
                                placementSpec = if (reduceMotion) null else spring(
                                    dampingRatio = 0.9f,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                                fadeOutSpec = if (reduceMotion) null else tween(80),
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (index > 0) {
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(18.dp)
                                        .background(LeakColors.Border.copy(alpha = 0.45f)),
                                )
                            }
                            SessionTab(
                                session = session,
                                active = session.id == activeId,
                                busy = busy,
                                unread = session.id in unreadIds,
                                roundTop = isTop,
                                onClick = {
                                    if (session.id == activeId) {
                                        onLongPressTab(session)
                                    } else {
                                        onSelectTab(session.id)
                                    }
                                },
                                onLongPress = { onLongPressTab(session) },
                                onClose = { onCloseTab(session.id) },
                            )
                        }
                    }
                }
                LeakIconButton(
                    icon = LeakIcons.Plus,
                    contentDescription = "New chat",
                    onClick = onNewChat,
                    tint = LeakColors.Text,
                )
            }
        }
    }
}

@Composable
private fun SessionTab(
    session: ChatViewModel.SessionSummary,
    active: Boolean,
    busy: Boolean,
    unread: Boolean,
    roundTop: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onClose: () -> Unit,
) {
    val shape = if (roundTop) {
        RoundedCornerShape(topStart = LeakRadiusNav, topEnd = LeakRadiusNav)
    } else {
        RoundedCornerShape(bottomStart = LeakRadiusNav, bottomEnd = LeakRadiusNav)
    }
    val title = session.title.trim().ifBlank { "New chat" }
    val closeShape = RoundedCornerShape(LeakRadiusNav)
    Box(
        modifier = Modifier
            .height(LeakTapTarget)
            .widthIn(max = 280.dp)
            .clip(shape)
            .background(Color.Transparent),
    ) {
        Row(
            modifier = Modifier.height(LeakTapTarget),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Trigger and close are siblings, not nested pressables: the 14dp X
            // stays a separate hit target, as in OpenCode's tab strip.
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .height(LeakTapTarget)
                    .leakPressable(
                        onClick = onClick,
                        onLongClick = onLongPress,
                        role = Role.Button,
                        onClickLabel = if (active) "Chat actions" else "Open chat",
                        onLongClickLabel = "Chat actions",
                        shape = shape,
                    )
                    .padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val lastAssistantFailed = session.hasError
                if (active && busy) {
                    LeakSpinner(
                        contentDescription = "Generating",
                        tint = LeakColors.Red,
                        size = 13.dp,
                    )
                } else if (lastAssistantFailed) {
                    LeakIcon(
                        icon = LeakIcons.CircleX,
                        contentDescription = "Last reply failed",
                        tint = LeakColors.RedText,
                        size = 14.dp,
                    )
                } else if (unread) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(LeakColors.Red, CircleShape),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) LeakColors.Text else LeakColors.Muted,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .fillMaxHeight()
                    .clip(closeShape)
                    .leakPressable(
                        onClick = onClose,
                        role = Role.Button,
                        onClickLabel = "Close tab ${session.title}",
                        shape = closeShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                LeakIcon(
                    icon = LeakIcons.X,
                    contentDescription = "Close tab ${session.title}",
                    tint = if (active) LeakColors.RedText else LeakColors.Muted,
                    size = 14.dp,
                )
            }
        }
        if (active) {
            Box(
                modifier = Modifier
                    .align(if (roundTop) Alignment.TopStart else Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(LeakColors.Red),
            )
        }
    }
}

@Composable
private fun SessionDrawer(
    hazeState: HazeState,
    sessions: List<ChatViewModel.SessionSummary>,
    pinnedIds: List<String>,
    unreadIds: Set<String>,
    version: String,
    lights: Boolean,
    onClose: () -> Unit,
    onNewChat: () -> Unit,
    onSelectSession: (String) -> Unit,
    onSessionMenu: (ChatViewModel.SessionSummary) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val shape = RoundedCornerShape(topEnd = LeakRadius, bottomEnd = LeakRadius)
    val pinnedSet = remember(pinnedIds) { pinnedIds.toSet() }
    val pinned = remember(sessions, pinnedIds) {
        pinnedIds.mapNotNull { id -> sessions.firstOrNull { it.id == id } }
    }
    val others = remember(sessions, pinnedSet) { sessions.filterNot { it.id in pinnedSet } }
    val grouped = remember(others) {
        val out = mutableListOf<Pair<String, List<ChatViewModel.SessionSummary>>>()
        val current = mutableListOf<ChatViewModel.SessionSummary>()
        var label = ""
        for (session in others) {
            val next = dayLabel(session.updatedAt)
            if (next != label && current.isNotEmpty()) {
                out += label to current.toList()
                current.clear()
            }
            label = next
            current += session
        }
        if (current.isNotEmpty()) out += label to current.toList()
        out
    }
    val now = remember { System.currentTimeMillis() }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LeakColors.Scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose,
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.86f)
                .glassPanel(
                    hazeState = hazeState,
                    shape = shape,
                    cornerRadius = LeakRadius,
                )
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LeakWordmark(
                    size = 22.sp,
                    modifier = Modifier.weight(1f),
                )
                LeakIconButton(
                    icon = LeakIcons.X,
                    contentDescription = "Close sessions",
                    onClick = onClose,
                    tint = LeakColors.Muted,
                )
            }
            val searchShape = RoundedCornerShape(LeakRadiusRow)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .heightIn(min = LeakTapTarget)
                    .clip(searchShape)
                    .background(LeakColors.SurfaceRaised, searchShape)
                    .border(1.dp, LeakColors.Border, searchShape)
                    .leakPressable(
                        onClick = onOpenSearch,
                        role = Role.Button,
                        shape = searchShape,
                    )
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LeakIcon(
                    icon = LeakIcons.Search,
                    contentDescription = null,
                    tint = LeakColors.Muted,
                    size = 18.dp,
                )
                Text(
                    text = "Search chats",
                    style = MaterialTheme.typography.bodySmall,
                    color = LeakColors.Muted,
                )
            }
            if (lights) {
                StringLights(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    enabled = true,
                )
            }
            LeakButton(
                text = "New chat",
                onClick = onNewChat,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                style = LeakButtonStyle.Primary,
                icon = LeakIcons.Plus,
            )
            SectionLabel(
                text = "Sessions",
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                if (pinned.isNotEmpty()) {
                    SectionLabel(
                        text = "Pinned",
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
                    )
                    pinned.forEach { session ->
                        DrawerSessionRow(
                            session = session,
                            pinned = true,
                            unread = session.id in unreadIds,
                            time = sessionTimeLabel(session.updatedAt, now),
                            onSelect = { onSelectSession(session.id) },
                            onMenu = { onSessionMenu(session) },
                        )
                    }
                }
                grouped.forEach { (label, list) ->
                    SectionLabel(
                        text = label,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
                    )
                    list.forEach { session ->
                        DrawerSessionRow(
                            session = session,
                            pinned = false,
                            unread = session.id in unreadIds,
                            time = sessionTimeLabel(session.updatedAt, now),
                            onSelect = { onSelectSession(session.id) },
                            onMenu = { onSessionMenu(session) },
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(LeakColors.Border),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = LeakTapTarget)
                    .leakPressable(onClick = onOpenSettings, role = Role.Button)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LeakIcon(
                    icon = LeakIcons.Settings,
                    contentDescription = null,
                    tint = LeakColors.Text,
                    size = 18.dp,
                )
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LeakColors.Text,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "v$version",
                    style = MaterialTheme.typography.labelSmall,
                    color = LeakColors.Muted,
                )
            }
        }
    }
}

@Composable
private fun DrawerSessionRow(
    session: ChatViewModel.SessionSummary,
    pinned: Boolean,
    unread: Boolean,
    time: String,
    onSelect: () -> Unit,
    onMenu: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(LeakTapTarget)
            .background(if (session.active) LeakColors.RedTint else Color.Transparent)
            .leakPressable(
                onClick = onSelect,
                onLongClick = onMenu,
                role = Role.Button,
                onClickLabel = "Open chat",
                onLongClickLabel = "Chat actions",
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(if (session.active) LeakColors.Red else Color.Transparent),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (session.hasError) {
                LeakIcon(
                    icon = LeakIcons.CircleX,
                    contentDescription = "Last reply failed",
                    tint = LeakColors.RedText,
                    size = 14.dp,
                )
            } else if (unread) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(LeakColors.Red, CircleShape),
                )
            }
            if (pinned) {
                LeakIcon(
                    icon = LeakIcons.Pin,
                    contentDescription = "Pinned",
                    tint = LeakColors.Muted,
                    size = 12.dp,
                )
            }
            Text(
                text = session.title.ifBlank { "New chat" },
                style = MaterialTheme.typography.bodyMedium,
                color = LeakColors.Text,
                fontWeight = if (session.active) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = time,
            style = MaterialTheme.typography.labelSmall,
            color = LeakColors.Muted,
            maxLines = 1,
            modifier = Modifier.padding(start = 4.dp, end = 2.dp),
        )
        LeakIconButton(
            icon = LeakIcons.Ellipsis,
            contentDescription = "Chat actions",
            onClick = onMenu,
            tint = LeakColors.Muted,
            iconSize = 18.dp,
        )
    }
}

@Composable
private fun GlassSheet(
    hazeState: HazeState?,
    onDismiss: () -> Unit,
    title: String,
    icon: Int? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val shape = RoundedCornerShape(topStart = LeakRadius, topEnd = LeakRadius)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LeakColors.Scrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .glassPanel(
                    hazeState = hazeState,
                    shape = shape,
                    cornerRadius = LeakRadius,
                ),
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .background(LeakColors.Border, RoundedCornerShape(2.dp)),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    LeakIcon(
                        icon = icon,
                        contentDescription = null,
                        tint = LeakColors.Red,
                        size = 20.dp,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = LeakColors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                LeakIconButton(
                    icon = LeakIcons.X,
                    contentDescription = "Close",
                    onClick = onDismiss,
                    tint = LeakColors.Muted,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                content = content,
            )
        }
    }
}

@Composable
private fun ModelSheet(
    hazeState: HazeState?,
    initial: ChatViewModel.ProviderForm,
    favorites: List<String>,
    recent: List<String>,
    disabled: List<String>,
    usedTokens: Int,
    onSelect: (String, String) -> Unit,
    onAddFavorite: (String) -> Unit,
    onRemoveFavorite: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var custom by remember(initial.modelId) { mutableStateOf(initial.modelId) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    val q = query.trim()

    fun isDisabled(id: String): Boolean = disabled.any { it.equals(id, ignoreCase = true) }
    fun matches(id: String, label: String, extra: String = ""): Boolean {
        if (q.isEmpty()) return true
        return id.contains(q, ignoreCase = true) ||
            label.contains(q, ignoreCase = true) ||
            extra.contains(q, ignoreCase = true)
    }
    fun isFavorite(id: String): Boolean = favorites.any { it.equals(id, ignoreCase = true) }
    fun baseFor(id: String): String = resolveModelBase(id, initial.baseUrl)
    fun infoFor(id: String): ModelInfo = FreeModels.find(id) ?: presetModel(id)
        ?: ModelInfo(id, FreeModels.label(id), OpenAiCompatAdapter.contextWindowFor(baseFor(id), id))

    val favoritesShown = remember(q, favorites, disabled) {
        favorites.filter { fav ->
            !isDisabled(fav) && matches(fav, FreeModels.label(fav), presetModel(fav)?.label.orEmpty())
        }
    }
    val recentShown = remember(q, recent, disabled) {
        recent.filter { id ->
            !isDisabled(id) && matches(id, FreeModels.label(id), presetModel(id)?.label.orEmpty())
        }
    }
    val freeModels = remember(q, disabled) {
        FreeModels.all.filter { model ->
            !isDisabled(model.id) && matches(model.id, model.label)
        }
    }
    val providerGroups = remember(q, disabled) {
        OpenAiCompatAdapter.PRESETS.map { (name, preset) ->
            ProviderGroup(
                name = name,
                baseUrl = preset.first,
                models = preset.second.filter { model ->
                    !isDisabled(model.id) && matches(model.id, model.label, "$name ${preset.first}")
                },
            )
        }.filter { it.models.isNotEmpty() }
    }

    GlassSheet(
        hazeState = hazeState,
        onDismiss = onDismiss,
        title = "Models",
        icon = LeakIcons.Boxes,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = if (initial.isFree) {
                    "Current: ${FreeModels.label(initial.modelId)} · free, no api key"
                } else {
                    "Current: ${initial.modelId} · ${initial.baseUrl}"
                },
                style = MaterialTheme.typography.labelMedium,
                color = LeakColors.RedText,
            )
            Text(
                text = "Context ≈ $usedTokens / ${formatContextWindow(initial.contextWindow)}",
                style = MaterialTheme.typography.labelSmall,
                color = LeakColors.Muted,
            )
            LeakTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "Search models or providers",
                singleLine = true,
                focusRequester = focusRequester,
                leadingIcon = {
                    LeakIcon(
                        icon = LeakIcons.Search,
                        contentDescription = null,
                        tint = LeakColors.Muted,
                        size = 18.dp,
                    )
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        LeakIconButton(
                            icon = LeakIcons.X,
                            contentDescription = "Clear model search",
                            onClick = { query = "" },
                            tint = LeakColors.Muted,
                            iconSize = 16.dp,
                        )
                    }
                } else {
                    null
                },
            )

            if (favoritesShown.isNotEmpty()) {
                SectionLabel(text = "Favorites")
                favoritesShown.forEach { fav ->
                    val model = infoFor(fav)
                    CatalogModelRow(
                        model = model,
                        baseUrl = baseFor(fav),
                        selected = initial.modelId == fav,
                        favorite = true,
                        showFreeTag = FreeModels.find(fav) != null,
                        onSelect = onSelect,
                        onToggleFavorite = { id -> onRemoveFavorite(id) },
                    )
                }
            }

            if (recentShown.isNotEmpty()) {
                SectionLabel(text = "Recent")
                recentShown.forEach { id ->
                    val model = infoFor(id)
                    CatalogModelRow(
                        model = model,
                        baseUrl = baseFor(id),
                        selected = initial.modelId == id,
                        favorite = isFavorite(id),
                        showFreeTag = FreeModels.find(id) != null,
                        onSelect = onSelect,
                        onToggleFavorite = { target ->
                            if (isFavorite(target)) onRemoveFavorite(target) else onAddFavorite(target)
                        },
                    )
                }
            }

            SectionLabel(text = "Free models · no api key (${freeModels.size})")
            if (freeModels.isEmpty()) {
                Text(
                    text = "No free models match this search.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LeakColors.Muted,
                )
            } else {
                freeModels.forEach { model ->
                    CatalogModelRow(
                        model = model,
                        baseUrl = FreeModels.BASE_URL,
                        selected = initial.isFree && initial.modelId == model.id,
                        favorite = isFavorite(model.id),
                        showFreeTag = true,
                        onSelect = onSelect,
                        onToggleFavorite = { id ->
                            if (isFavorite(id)) onRemoveFavorite(id) else onAddFavorite(id)
                        },
                    )
                }
            }

            providerGroups.forEach { group ->
                SectionLabel(text = "${group.name} · ${group.baseUrl}")
                group.models.forEach { model ->
                    CatalogModelRow(
                        model = model,
                        baseUrl = group.baseUrl,
                        selected = !initial.isFree &&
                            initial.baseUrl.trimEnd('/') == group.baseUrl.trimEnd('/') &&
                            initial.modelId == model.id,
                        favorite = isFavorite(model.id),
                        showFreeTag = false,
                        onSelect = onSelect,
                        onToggleFavorite = { id ->
                            if (isFavorite(id)) onRemoveFavorite(id) else onAddFavorite(id)
                        },
                    )
                }
            }

            SectionLabel(text = "Custom model")
            Text(
                text = "Use any model id with the current endpoint (${initial.baseUrl}). Change the endpoint, API key or failover order in Settings > Providers.",
                style = MaterialTheme.typography.bodySmall,
                color = LeakColors.Muted,
            )
            LeakTextField(
                value = custom,
                onValueChange = { custom = it },
                modifier = Modifier.fillMaxWidth(),
                label = "Model ID",
                singleLine = true,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LeakButton(
                    text = "Use custom model",
                    onClick = {
                        val m = custom.trim()
                        if (m.isNotEmpty()) {
                            onAddFavorite(m)
                            onSelect(initial.baseUrl, m)
                        }
                    },
                    enabled = custom.isNotBlank(),
                    style = LeakButtonStyle.Primary,
                    compact = true,
                )
                LeakButton(
                    text = if (isFavorite(initial.modelId)) "Unfavorite current" else "Favorite current",
                    onClick = {
                        if (isFavorite(initial.modelId)) {
                            onRemoveFavorite(initial.modelId)
                        } else {
                            onAddFavorite(initial.modelId)
                        }
                    },
                    style = LeakButtonStyle.Ghost,
                    compact = true,
                )
            }
        }
    }
}

@Composable
private fun CatalogModelRow(
    model: ModelInfo,
    baseUrl: String,
    selected: Boolean,
    favorite: Boolean,
    showFreeTag: Boolean,
    onSelect: (String, String) -> Unit,
    onToggleFavorite: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = LeakTapTarget),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = LeakTapTarget)
                .leakPressable(
                    onClick = { onSelect(baseUrl, model.id) },
                    role = Role.Button,
                    onClickLabel = "Select ${model.label}",
                    shape = RoundedCornerShape(LeakRadiusRow),
                )
                .padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(LeakColors.Red, CircleShape),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = model.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) LeakColors.RedText else LeakColors.Text,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (model.contextWindow > 0) {
                            "${model.id} · ${formatContextWindow(model.contextWindow)} context"
                        } else {
                            model.id
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = LeakColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (showFreeTag) FreeTag()
                }
            }
        }
        LeakIconButton(
            icon = LeakIcons.Star,
            contentDescription = if (favorite) "Remove favorite" else "Add favorite",
            onClick = { onToggleFavorite(model.id) },
            tint = if (favorite) LeakColors.Red else LeakColors.Muted,
            iconSize = 18.dp,
        )
    }
}

@Composable
private fun FreeTag() {
    Text(
        text = "free",
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = LeakColors.Success,
        modifier = Modifier
            .border(1.dp, LeakColors.Success.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}

@Composable
private fun SlashPanel(
    hazeState: HazeState?,
    commands: List<SlashCommand>,
    selectedIndex: Int,
    onCommand: (String) -> Unit,
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val reduceMotion = LocalReduceMotion.current
    LaunchedEffect(selectedIndex, commands.size) {
        val target = (26 + (selectedIndex + 1) * 48 - 288).coerceAtLeast(0)
        val px = with(density) { target.dp.roundToPx() }
        if (reduceMotion) scrollState.scrollTo(px) else scrollState.animateScrollTo(px)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                hazeState = hazeState,
                shape = RoundedCornerShape(LeakRadius),
                cornerRadius = LeakRadius,
            )
            .heightIn(max = 288.dp)
            .verticalScroll(scrollState)
            .padding(vertical = 4.dp),
    ) {
        SectionLabel(
            text = "Commands",
            modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 2.dp),
        )
        commands.forEachIndexed { index, command ->
            val selected = index == selectedIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = LeakTapTarget)
                    .background(if (selected) LeakColors.RedTint else Color.Transparent)
                    .leakPressable(
                        onClick = { onCommand(command.command) },
                        role = Role.Button,
                        onClickLabel = "${command.command} ${command.description}",
                    )
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LeakIcon(
                    icon = command.icon,
                    contentDescription = null,
                    tint = if (selected) LeakColors.RedText else LeakColors.Muted,
                    size = 16.dp,
                )
                Text(
                    text = command.command,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) LeakColors.RedText else LeakColors.Text,
                )
                Text(
                    text = command.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) LeakColors.RedText else LeakColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun JumpToLatest(
    hazeState: HazeState?,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(LeakRadius)
    Row(
        modifier = Modifier
            .clip(shape)
            .glassPanel(
                hazeState = hazeState,
                shape = shape,
                cornerRadius = LeakRadius,
            )
            .leakPressable(
                onClick = onClick,
                role = Role.Button,
                onClickLabel = "Jump to latest message",
                shape = shape,
            )
            .padding(horizontal = 12.dp)
            .heightIn(min = LeakTapTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LeakIcon(
            icon = LeakIcons.ArrowDown,
            contentDescription = null,
            tint = LeakColors.RedText,
            size = 16.dp,
        )
        Text(
            text = "Latest",
            style = MaterialTheme.typography.labelLarge,
            color = LeakColors.Text,
        )
    }
}

@Composable
private fun OfflineBanner() {
    val shape = RoundedCornerShape(LeakRadiusRow)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LeakColors.SurfaceRaised)
            .border(1.dp, LeakColors.Warning.copy(alpha = 0.5f), shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LeakIcon(
            icon = LeakIcons.WifiOff,
            contentDescription = null,
            tint = LeakColors.Warning,
            size = 16.dp,
        )
        Text(
            text = "Offline - your draft is kept. Sending will fail until you reconnect.",
            style = MaterialTheme.typography.labelSmall,
            color = LeakColors.Warning,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Five square scanner: one red filled square walks across while generating. */
@Composable
private fun ScannerRow(enabled: Boolean) {
    val reduce = LocalReduceMotion.current
    val active = enabled && !reduce
    val position = if (active) {
        val transition = rememberInfiniteTransition(label = "redScanner")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = LinearEasing),
            ),
            label = "redScannerPosition",
        )
        value
    } else {
        0f
    }
    val lit = position.toInt().coerceIn(0, 4)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(5) { index ->
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(
                            if (index == lit) LeakColors.Red else LeakColors.Border,
                            RoundedCornerShape(1.dp),
                        ),
                )
            }
        }
        Text(
            text = "Generating",
            style = MaterialTheme.typography.labelSmall,
            color = LeakColors.Muted,
        )
    }
}

@Composable
private fun EmptyChat(
    form: ChatViewModel.ProviderForm,
    busy: Boolean,
    onStarter: (String) -> Unit,
) {
    val shape = RoundedCornerShape(LeakRadiusRow)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LeakWordmark(size = 30.sp)
        Text(
            text = if (form.isFree) {
                "${FreeModels.label(form.modelId)} · free, no key"
            } else {
                form.modelId
            },
            style = MaterialTheme.typography.bodySmall,
            color = LeakColors.Muted,
        )
        Spacer(Modifier.height(4.dp))
        STARTER_PROMPTS.forEach { prompt ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = LeakTapTarget)
                    .clip(shape)
                    .background(LeakColors.Surface)
                    .glassBorder(cornerRadius = LeakRadiusRow)
                    .leakPressable(
                        onClick = { onStarter(prompt) },
                        enabled = !busy,
                        role = Role.Button,
                        onClickLabel = "Start chat: $prompt",
                        shape = shape,
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = prompt,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LeakColors.Text,
                    modifier = Modifier.weight(1f),
                )
                LeakIcon(
                    icon = LeakIcons.ChevronRight,
                    contentDescription = null,
                    tint = LeakColors.Muted,
                    size = 16.dp,
                )
            }
        }
    }
}

@Composable
private fun UserBubble(
    item: ChatViewModel.Item,
    onLongPress: () -> Unit,
) {
    val shape = RoundedCornerShape(LeakRadiusRow)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(LeakColors.UserSurface)
            .glassBorder(cornerRadius = LeakRadiusRow)
            .leakPressable(
                onClick = {},
                onLongClick = onLongPress,
                onLongClickLabel = "Message actions",
                shape = shape,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(LeakColors.Red),
        )
        RichMessage(
            text = item.text,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            wrapCode = false,
        )
    }
}

@Composable
private fun AssistantReply(
    item: ChatViewModel.Item,
    wrapCode: Boolean,
    showFooter: Boolean,
    onLongPress: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .leakPressable(
                onClick = {},
                onLongClick = onLongPress,
                onLongClickLabel = "Message actions",
            ),
    ) {
        RichMessage(
            text = item.text,
            modifier = Modifier.fillMaxWidth(),
            wrapCode = wrapCode,
        )
        if (showFooter && (item.model != null || item.durationMs != null)) {
            Row(
                modifier = Modifier.padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(LeakColors.Red, RoundedCornerShape(2.dp)),
                )
                item.model?.let { model ->
                    Text(
                        text = FreeModels.find(model)?.label ?: model,
                        style = MaterialTheme.typography.labelSmall,
                        color = LeakColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                item.durationMs?.let { ms ->
                    Text(
                        text = formatDuration(ms),
                        style = MaterialTheme.typography.labelSmall,
                        color = LeakColors.Muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ThinkingRow(
    item: ChatViewModel.Item,
    live: Boolean,
    showLights: Boolean,
) {
    var expanded by remember(item.id) { mutableStateOf(false) }
    val bodyVisible = expanded || live
    val duration = item.durationMs?.let { formatDuration(it) }
    val sizes = LocalLeakTextSizes.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = LeakTapTarget)
                .leakPressable(
                    onClick = { expanded = !expanded },
                    enabled = item.text.isNotBlank(),
                    role = Role.Button,
                    onClickLabel = if (bodyVisible) "Hide thinking" else "Show thinking",
                )
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showLights && live) {
                ThinkingLights(enabled = true)
            }
            Text(
                text = "> Thinking",
                style = MaterialTheme.typography.labelLarge,
                color = LeakColors.Muted,
            )
            if (duration != null) {
                Text(
                    text = duration,
                    style = MaterialTheme.typography.labelSmall,
                    color = LeakColors.Muted,
                )
            }
        }
        if (bodyVisible && item.text.isNotBlank()) {
            Text(
                text = item.text,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = LeakFontFamily,
                    fontSize = sizes.meta,
                ),
                color = LeakColors.Muted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 26.dp, end = 8.dp, bottom = 6.dp),
            )
        }
    }
}

@Composable
private fun ErrorRow(
    item: ChatViewModel.Item,
    busy: Boolean,
    onRetry: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LeakIcon(
            icon = LeakIcons.CircleX,
            contentDescription = null,
            tint = LeakColors.RedText,
            size = 18.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Error",
                style = MaterialTheme.typography.labelLarge,
                color = LeakColors.RedText,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = item.text,
                style = MaterialTheme.typography.bodySmall,
                color = LeakColors.Text,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        LeakButton(
            text = "Retry",
            onClick = onRetry,
            enabled = !busy,
            style = LeakButtonStyle.Ghost,
            compact = true,
        )
    }
}

@Composable
private fun SessionActionSheet(
    hazeState: HazeState?,
    session: ChatViewModel.SessionSummary,
    pinned: Boolean,
    isOpenTab: Boolean,
    onDismiss: () -> Unit,
    onPin: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onCloseOthers: () -> Unit,
    onClear: () -> Unit,
    onDelete: () -> Unit,
    onCloseTab: () -> Unit,
) {
    GlassSheet(
        hazeState = hazeState,
        onDismiss = onDismiss,
        title = session.title.ifBlank { "New chat" },
        icon = LeakIcons.Ellipsis,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
        ) {
            SheetAction(
                icon = LeakIcons.Pin,
                label = if (pinned) "Unpin" else "Pin",
                onClick = onPin,
            )
            SheetAction(
                icon = LeakIcons.X,
                label = "Close others",
                onClick = onCloseOthers,
            )
            SheetAction(
                icon = LeakIcons.Share2,
                label = "Share",
                onClick = onShare,
            )
            SheetAction(
                icon = LeakIcons.RotateCcw,
                label = "Clear",
                tint = LeakColors.Warning,
                onClick = onClear,
            )
            SheetAction(
                icon = LeakIcons.Trash2,
                label = "Delete",
                tint = LeakColors.RedText,
                onClick = onDelete,
            )
            SheetAction(
                icon = LeakIcons.Pencil,
                label = "Rename",
                onClick = onRename,
            )
            if (isOpenTab) {
                SheetAction(
                    icon = LeakIcons.X,
                    label = "Close tab",
                    onClick = onCloseTab,
                )
            }
        }
    }
}

@Composable
private fun SheetAction(
    icon: Int,
    label: String,
    onClick: () -> Unit,
    tint: Color = LeakColors.Text,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = LeakTapTarget)
            .leakPressable(
                onClick = onClick,
                role = Role.Button,
                shape = RoundedCornerShape(LeakRadiusRow),
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LeakIcon(
            icon = icon,
            contentDescription = null,
            tint = tint,
            size = 18.dp,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = tint,
        )
    }
}

@Composable
private fun DeleteSessionDialog(
    hazeState: HazeState?,
    session: ChatViewModel.SessionSummary,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    LeakDialog(
        hazeState = hazeState,
        onDismiss = onDismiss,
        title = "Delete chat",
        icon = LeakIcons.Trash2,
        actions = {
            LeakButton(
                text = "Cancel",
                onClick = onDismiss,
                style = LeakButtonStyle.Ghost,
                compact = true,
            )
            LeakButton(
                text = "Delete",
                onClick = onConfirm,
                style = LeakButtonStyle.Danger,
                compact = true,
            )
        },
    ) {
        Text(
            text = "Delete \"${session.title.ifBlank { "New chat" }}\" and its messages? This cannot be undone.",
            style = MaterialTheme.typography.bodyMedium,
            color = LeakColors.Text,
        )
    }
}

@Composable
private fun RenameDialog(
    hazeState: HazeState?,
    session: ChatViewModel.SessionSummary,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember(session.id) { mutableStateOf(session.title) }
    LeakDialog(
        hazeState = hazeState,
        onDismiss = onDismiss,
        title = "Rename chat",
        icon = LeakIcons.Pencil,
        actions = {
            LeakButton(
                text = "Cancel",
                onClick = onDismiss,
                style = LeakButtonStyle.Ghost,
                compact = true,
            )
            LeakButton(
                text = "Save",
                onClick = { onSave(text) },
                enabled = text.isNotBlank(),
                style = LeakButtonStyle.Primary,
                compact = true,
            )
        },
    ) {
        LeakTextField(
            value = text,
            onValueChange = { if (it.length <= 80) text = it },
            modifier = Modifier.fillMaxWidth(),
            label = "Chat name",
            singleLine = true,
        )
    }
}

@Composable
private fun MessageActionDialog(
    hazeState: HazeState?,
    item: ChatViewModel.Item,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
) {
    LeakDialog(
        hazeState = hazeState,
        onDismiss = onDismiss,
        title = "Message",
        icon = LeakIcons.FileText,
        actions = {
            LeakButton(
                text = "Close",
                onClick = onDismiss,
                style = LeakButtonStyle.Ghost,
                compact = true,
            )
            LeakButton(
                text = "Share",
                onClick = onShare,
                style = LeakButtonStyle.Secondary,
                icon = LeakIcons.Share2,
                compact = true,
            )
            LeakButton(
                text = "Copy",
                onClick = onCopy,
                style = LeakButtonStyle.Primary,
                icon = LeakIcons.Copy,
                compact = true,
            )
        },
    ) {
        Text(
            text = item.text.ifBlank { "(empty)" },
            style = MaterialTheme.typography.bodySmall,
            color = LeakColors.Muted,
            maxLines = 8,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun presetModel(modelId: String): ModelInfo? =
    OpenAiCompatAdapter.PRESETS.values.asSequence()
        .flatMap { it.second.asSequence() }
        .firstOrNull { it.id == modelId }

private fun resolveModelBase(modelId: String, fallback: String): String {
    if (FreeModels.find(modelId) != null) return FreeModels.BASE_URL
    val preset = OpenAiCompatAdapter.PRESETS.values.firstOrNull { (_, models) ->
        models.any { it.id == modelId }
    }
    return preset?.first ?: fallback
}

private fun formatContextWindow(tokens: Int): String = when {
    tokens >= 1_000_000 -> String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
    tokens >= 1_000 -> "${tokens / 1_000}k"
    else -> "$tokens"
}

private fun formatDuration(ms: Long): String = if (ms < 1000L) {
    "$ms ms"
} else {
    String.format(Locale.US, "%.1fs", ms / 1000.0)
}

private fun dayLabel(timestamp: Long): String {
    val day = Calendar.getInstance().apply {
        timeInMillis = timestamp
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val today = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val diffDays = (today.timeInMillis - day.timeInMillis) / 86_400_000L
    return when {
        diffDays == 0L -> "Today"
        diffDays == 1L -> "Yesterday"
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(timestamp))
    }
}

private fun sessionTimeLabel(timestamp: Long, now: Long): String {
    val day = Calendar.getInstance().apply {
        timeInMillis = timestamp
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val today = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val diffDays = (today.timeInMillis - day.timeInMillis) / 86_400_000L
    val diff = now - timestamp
    return when {
        diff in 0 until 60_000L -> "now"
        diff in 60_000L until 3_600_000L -> "${diff / 60_000L}m"
        diffDays == 0L -> "${(diff / 3_600_000L).coerceAtLeast(1L)}h"
        diffDays == 1L -> "Yesterday"
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(timestamp))
    }
}

@Composable
private fun rememberOnline(): Boolean {
    val context = LocalContext.current
    var online by remember { mutableStateOf(true) }
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            onDispose { }
        } else {
            val handler = Handler(Looper.getMainLooper())
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    online = true
                }

                override fun onLost(network: Network) {
                    online = false
                }

                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    online = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }
            }
            val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val registered = runCatching { cm.registerDefaultNetworkCallback(callback, handler) }.isSuccess
            onDispose {
                if (registered) runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }
    return online
}
