@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.leakcode.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.leakcode.core.egress.EgressMode
import dev.leakcode.core.provider.FreeModels
import dev.leakcode.core.provider.OpenAiCompatAdapter
import dev.leakcode.core.provider.ProviderProfile
import dev.leakcode.core.webui.WebUiState
import dev.leakcode.ui.appVersionName
import dev.leakcode.ui.chat.ChatViewModel
import dev.leakcode.ui.chat.ProviderDialog
import dev.leakcode.ui.theme.LeakButton
import dev.leakcode.ui.theme.LeakButtonStyle
import dev.leakcode.ui.theme.LeakColors
import dev.leakcode.ui.theme.LeakHairline
import dev.leakcode.ui.theme.LeakIcon
import dev.leakcode.ui.theme.LeakIconButton
import dev.leakcode.ui.theme.LeakIcons
import dev.leakcode.ui.theme.LeakRadius
import dev.leakcode.ui.theme.LeakRadiusNav
import dev.leakcode.ui.theme.LeakRadiusRow
import dev.leakcode.ui.theme.LeakSwitch
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.LeakTextField
import dev.leakcode.ui.theme.LeakWordmark
import dev.leakcode.ui.theme.SectionLabel
import dev.leakcode.ui.theme.glassBorder
import dev.leakcode.ui.theme.leakBackdrop
import dev.leakcode.ui.theme.leakHazeSource
import dev.leakcode.ui.theme.leakPressable
import kotlinx.coroutines.delay
import kotlin.math.abs

private enum class SettingsPage {
    Root,
    Preferences,
    Appearance,
    Providers,
    Models,
    Commands,
    SetupQr,
    WebUi,
    Performance,
    Access,
    Engine,
    About,
}

private data class ModelEntry(
    val id: String,
    val label: String,
    val source: String,
)

private data class ChoiceOption(val value: String, val label: String)

private val FONT_SIZE_OPTIONS = (12..16).map { ChoiceOption(it.toString(), "${it}sp") }
private val UI_SCALE_OPTIONS = listOf(85, 90, 100, 110, 120).map {
    ChoiceOption(it.toString(), "$it%")
}

/**
 * Full-screen settings with grouped section cards on the root page and one
 * page per section, using the same compact card rows and hairline edges inside
 * each page. Every original action keeps its ViewModel wiring; new UI
 * preferences persist locally.
 */
@Composable
fun SettingsScreen(
    settings: ChatViewModel.UiSettings,
    providers: List<ProviderProfile>,
    onHoliday: (Boolean) -> Unit,
    onSnow: (Boolean) -> Unit,
    onLights: (Boolean) -> Unit,
    onSounds: (Boolean) -> Unit,
    onPerformance: (Boolean) -> Unit,
    onOpenProvider: () -> Unit,
    onAddProvider: (String, String, String, String) -> Unit,
    onUpdateProvider: (String, String, String, String, String) -> Unit,
    onRemoveProvider: (String) -> Unit,
    onMoveProvider: (String, Int) -> Unit,
    unlimited: ChatViewModel.UnlimitedSettings = ChatViewModel.UnlimitedSettings(),
    connection: ChatViewModel.ConnectionStatus = ChatViewModel.ConnectionStatus(),
    onUnlimited: (ChatViewModel.UnlimitedSettings) -> Unit = {},
    onRefreshConnection: () -> Unit = {},
    onInstallTermux: () -> Unit = {},
    onEnableExternalApps: () -> Unit = {},
    onRequestTermuxPermission: () -> Unit = {},
    onStartLane: () -> Unit = {},
    onRequestVpnConsent: () -> Unit = {},
    onOpenVpnSettings: () -> Unit = {},
    onShizukuPermission: () -> Unit = {},
    onOpenShizuku: () -> Unit = {},
    onProtect: () -> Unit = {},
    onClearLockout: () -> Unit = {},
    onRotateNow: () -> Unit = {},
    display: ChatViewModel.DisplaySettings = ChatViewModel.DisplaySettings(),
    onAmoled: (Boolean) -> Unit = {},
    onUiScale: (Float) -> Unit = {},
    guard: ChatViewModel.GuardStatus = ChatViewModel.GuardStatus(),
    webUi: WebUiState = WebUiState(),
    onStartWebUi: () -> Unit = {},
    onStopWebUi: () -> Unit = {},
    updateState: ChatViewModel.UpdateUiState = ChatViewModel.UpdateUiState(),
    onCheckUpdates: () -> Unit = {},
    qrMessage: String = "",
    onShareQr: () -> Unit = {},
    onScanQr: () -> Unit = {},
    onInstallCompanion: () -> Unit = {},
    onBack: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    hazeState: HazeState? = null,
    uiPrefs: ChatViewModel.UiPrefs = ChatViewModel.UiPrefs(),
    onUiPrefs: (ChatViewModel.UiPrefs) -> Unit = {},
    favoriteModels: List<String> = emptyList(),
    recentModels: List<String> = emptyList(),
    disabledModels: List<String> = emptyList(),
    onModelEnabled: (String, Boolean) -> Unit = { _, _ -> },
) {
    var page by remember { mutableStateOf(SettingsPage.Root) }
    var editing by remember { mutableStateOf<ProviderProfile?>(null) }
    var adding by remember { mutableStateOf(false) }
    var customProxyText by remember(unlimited.customProxy) { mutableStateOf(unlimited.customProxy) }
    var showWebToken by remember { mutableStateOf(false) }
    var copiedWebToken by remember { mutableStateOf(false) }
    var modelFilter by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val version = remember(context) { appVersionName(context) }
    val scrollState = rememberScrollState()

    LaunchedEffect(page) { scrollState.scrollTo(0) }
    LaunchedEffect(copiedWebToken) {
        if (copiedWebToken) {
            delay(1600)
            copiedWebToken = false
        }
    }
    BackHandler(enabled = page != SettingsPage.Root) { page = SettingsPage.Root }

    val modelEntries = remember(favoriteModels, recentModels, disabledModels) {
        val seen = HashSet<String>()
        val out = ArrayList<ModelEntry>()
        fun add(id: String, label: String, source: String) {
            val clean = id.trim()
            if (clean.isEmpty() || !seen.add(clean.lowercase())) return
            out += ModelEntry(clean, label, source)
        }
        favoriteModels.forEach { add(it, modelLabel(it), "Favorite") }
        recentModels.forEach { add(it, modelLabel(it), "Recent") }
        disabledModels.forEach { add(it, modelLabel(it), "Hidden") }
        FreeModels.all.forEach { add(it.id, it.label, "Free") }
        OpenAiCompatAdapter.PRESETS.forEach { (name, preset) ->
            val pretty = name.replaceFirstChar { it.uppercase() }
            preset.second.forEach { add(it.id, it.label, "$pretty preset") }
        }
        out
    }
    val filteredModels = remember(modelEntries, modelFilter) {
        val q = modelFilter.trim()
        if (q.isEmpty()) {
            modelEntries
        } else {
            modelEntries.filter {
                it.id.contains(q, ignoreCase = true) ||
                    it.label.contains(q, ignoreCase = true) ||
                    it.source.contains(q, ignoreCase = true)
            }
        }
    }

    fun goBack() {
        if (page == SettingsPage.Root) onBack() else page = SettingsPage.Root
    }

    Box(modifier = Modifier.fillMaxSize().leakBackdrop()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (hazeState != null) Modifier.leakHazeSource(hazeState) else Modifier),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(LeakColors.Background)
                        .statusBarsPadding()
                        .height(LeakTapTarget)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LeakIconButton(
                        icon = LeakIcons.ArrowLeft,
                        contentDescription = if (page == SettingsPage.Root) "Back to chat" else "Back to settings",
                        onClick = { goBack() },
                        tint = LeakColors.Text,
                    )
                    Text(
                        text = pageTitle(page),
                        style = MaterialTheme.typography.titleMedium,
                        color = LeakColors.Text,
                        modifier = Modifier.weight(1f),
                    )
                    if (page == SettingsPage.Root) {
                        LeakIconButton(
                            icon = LeakIcons.Search,
                            contentDescription = "Search chats",
                            onClick = onOpenSearch,
                            tint = LeakColors.Text,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(LeakHairline)
                        .background(LeakColors.Border.copy(alpha = 0.7f)),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(scrollState)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp)
                        .padding(top = 4.dp, bottom = 32.dp),
                ) {
                    when (page) {
                        SettingsPage.Root -> RootPage(
                            page = page,
                            uiPrefs = uiPrefs,
                            display = display,
                            settings = settings,
                            providers = providers,
                            disabledModels = disabledModels,
                            modelEntriesCount = modelEntries.size,
                            webUi = webUi,
                            connection = connection,
                            unlimited = unlimited,
                            version = version,
                            onOpen = { page = it },
                        )

                        SettingsPage.Preferences -> PreferencesPage(
                            uiPrefs = uiPrefs,
                            onUiPrefs = onUiPrefs,
                            unlimited = unlimited,
                            onUnlimited = onUnlimited,
                        )

                        SettingsPage.Appearance -> AppearancePage(
                            uiPrefs = uiPrefs,
                            onUiPrefs = onUiPrefs,
                            display = display,
                            onAmoled = onAmoled,
                            onUiScale = onUiScale,
                            settings = settings,
                            onHoliday = onHoliday,
                            onSnow = onSnow,
                            onLights = onLights,
                            onSounds = onSounds,
                        )

                        SettingsPage.Providers -> ProvidersPage(
                            providers = providers,
                            onOpenProvider = onOpenProvider,
                            onEdit = { editing = it },
                            onAdd = { adding = true },
                            onMove = onMoveProvider,
                            onRemove = onRemoveProvider,
                        )

                        SettingsPage.Models -> ModelsPage(
                            disabledModels = disabledModels,
                            favoriteModels = favoriteModels,
                            modelEntries = modelEntries,
                            filteredModels = filteredModels,
                            modelFilter = modelFilter,
                            onFilterChange = { modelFilter = it },
                            onModelEnabled = onModelEnabled,
                        )

                        SettingsPage.Commands -> CommandsPage(onOpenSearch = onOpenSearch)

                        SettingsPage.SetupQr -> SetupQrPage(
                            qrMessage = qrMessage,
                            onShareQr = onShareQr,
                            onScanQr = onScanQr,
                        )

                        SettingsPage.WebUi -> WebUiPage(
                            webUi = webUi,
                            showToken = showWebToken,
                            copiedToken = copiedWebToken,
                            onToggleToken = { showWebToken = !showWebToken },
                            onCopyToken = {
                                clipboard.setText(AnnotatedString(webUi.token))
                                copiedWebToken = true
                            },
                            onStart = onStartWebUi,
                            onStop = onStopWebUi,
                            onOpen = {
                                runCatching {
                                    uriHandler.openUri("http://127.0.0.1:${webUi.port}/?token=${webUi.token}")
                                }
                            },
                        )

                        SettingsPage.Performance -> PerformancePage(
                            performanceMode = settings.performanceMode,
                            onPerformance = onPerformance,
                        )

                        SettingsPage.Access -> AccessPage(
                            unlimited = unlimited,
                            onUnlimited = onUnlimited,
                            connection = connection,
                            guard = guard,
                            customProxyText = customProxyText,
                            onCustomProxyText = { customProxyText = it },
                            onClearLockout = onClearLockout,
                            onRotateNow = onRotateNow,
                        )

                        SettingsPage.Engine -> EnginePage(
                            connection = connection,
                            onRefresh = onRefreshConnection,
                            onInstallCompanion = onInstallCompanion,
                            onStartLane = onStartLane,
                            onRequestVpnConsent = onRequestVpnConsent,
                            onOpenVpnSettings = onOpenVpnSettings,
                            onInstallTermux = onInstallTermux,
                            onRequestTermuxPermission = onRequestTermuxPermission,
                            onEnableExternalApps = onEnableExternalApps,
                            onShizukuPermission = onShizukuPermission,
                            onOpenShizuku = onOpenShizuku,
                            onProtect = onProtect,
                        )

                        SettingsPage.About -> AboutPage(
                            version = version,
                            updateState = updateState,
                            onCheckUpdates = onCheckUpdates,
                            onOpenReleases = {
                                runCatching { uriHandler.openUri(updateState.releaseUrl) }
                            },
                        )
                    }
                }
            }
        }

        editing?.let { profile ->
            ProviderDialog(
                title = "Edit provider",
                initialName = profile.name,
                initialBaseUrl = profile.baseUrl,
                initialModelId = profile.modelId,
                initialApiKey = profile.apiKey,
                showName = true,
                onDismiss = { editing = null },
                onSave = { name, base, model, key ->
                    onUpdateProvider(profile.id, name, base, model, key)
                    editing = null
                },
                hazeState = hazeState,
            )
        }

        if (adding) {
            ProviderDialog(
                title = "Add provider",
                initialName = "",
                initialBaseUrl = "",
                initialModelId = "",
                initialApiKey = "",
                showName = true,
                onDismiss = { adding = false },
                onSave = { name, base, model, key ->
                    onAddProvider(name, base, model, key)
                    adding = false
                },
                hazeState = hazeState,
            )
        }
    }
}

private fun pageTitle(page: SettingsPage): String = when (page) {
    SettingsPage.Root -> "Settings"
    SettingsPage.Preferences -> "Preferences"
    SettingsPage.Appearance -> "Appearance"
    SettingsPage.Providers -> "Providers"
    SettingsPage.Models -> "Models"
    SettingsPage.Commands -> "Commands"
    SettingsPage.SetupQr -> "Setup QR"
    SettingsPage.WebUi -> "Local WebUI"
    SettingsPage.Performance -> "Performance"
    SettingsPage.Access -> "LeakCode Access"
    SettingsPage.Engine -> "Engine & recovery"
    SettingsPage.About -> "About"
}

@Composable
private fun RootPage(
    page: SettingsPage,
    uiPrefs: ChatViewModel.UiPrefs,
    display: ChatViewModel.DisplaySettings,
    settings: ChatViewModel.UiSettings,
    providers: List<ProviderProfile>,
    disabledModels: List<String>,
    modelEntriesCount: Int,
    webUi: WebUiState,
    connection: ChatViewModel.ConnectionStatus,
    unlimited: ChatViewModel.UnlimitedSettings,
    version: String,
    onOpen: (SettingsPage) -> Unit,
) {
    GroupLabel("Chat")
    SettingsGroup {
        NavRow(
            icon = LeakIcons.SlidersHorizontal,
            label = "Preferences",
            summary = "${if (uiPrefs.layout == ChatViewModel.LAYOUT_TABS) "Tabs" else "Sidebar"} · ${uiPrefs.fontSize}sp",
            onClick = { onOpen(SettingsPage.Preferences) },
        )
        SettingsDivider()
        NavRow(
            icon = LeakIcons.Palette,
            label = "Appearance",
            summary = "Glass ${if (uiPrefs.glassEffect) "on" else "off"} · ${(display.uiScale * 100).toInt()}%",
            onClick = { onOpen(SettingsPage.Appearance) },
        )
    }

    GroupLabel("Models")
    SettingsGroup {
        NavRow(
            icon = LeakIcons.Server,
            label = "Providers",
            summary = if (providers.size == 1) "1 provider" else "${providers.size} providers",
            onClick = { onOpen(SettingsPage.Providers) },
        )
        SettingsDivider()
        NavRow(
            icon = LeakIcons.Boxes,
            label = "Models",
            summary = if (disabledModels.isEmpty()) {
                "$modelEntriesCount available"
            } else {
                "${disabledModels.size} hidden"
            },
            onClick = { onOpen(SettingsPage.Models) },
        )
        SettingsDivider()
        NavRow(
            icon = LeakIcons.Terminal,
            label = "Commands",
            summary = "7 commands",
            onClick = { onOpen(SettingsPage.Commands) },
        )
    }

    GroupLabel("Local")
    SettingsGroup {
        NavRow(
            icon = LeakIcons.QrCode,
            label = "Setup QR",
            summary = "Share or scan",
            onClick = { onOpen(SettingsPage.SetupQr) },
        )
        SettingsDivider()
        NavRow(
            icon = LeakIcons.Globe,
            label = "Local WebUI",
            summary = if (webUi.running) "Running :${webUi.port}" else "Stopped",
            onClick = { onOpen(SettingsPage.WebUi) },
        )
    }

    GroupLabel("System")
    SettingsGroup {
        NavRow(
            icon = LeakIcons.Gauge,
            label = "Performance",
            summary = if (settings.performanceMode) "On" else "Off",
            onClick = { onOpen(SettingsPage.Performance) },
        )
        SettingsDivider()
        NavRow(
            icon = LeakIcons.KeyRound,
            label = "LeakCode Access",
            summary = if (unlimited.master) "Local · on" else "Local · off",
            onClick = { onOpen(SettingsPage.Access) },
        )
        SettingsDivider()
        NavRow(
            icon = LeakIcons.Shield,
            label = "Engine & recovery",
            summary = when {
                connection.laneOk -> "Lane online"
                connection.busy -> "Working…"
                else -> "Optional"
            },
            onClick = { onOpen(SettingsPage.Engine) },
        )
    }

    GroupLabel("About")
    SettingsGroup {
        NavRow(
            icon = LeakIcons.Info,
            label = "About",
            summary = if (version.isBlank()) "LeakCode" else "v$version",
            onClick = { onOpen(SettingsPage.About) },
        )
    }
}

@Composable
private fun PreferencesPage(
    uiPrefs: ChatViewModel.UiPrefs,
    onUiPrefs: (ChatViewModel.UiPrefs) -> Unit,
    unlimited: ChatViewModel.UnlimitedSettings,
    onUnlimited: (ChatViewModel.UnlimitedSettings) -> Unit,
) {
    GroupLabel("Layout")
    SettingsGroup {
        ChoiceRow(
            label = "Layout",
            options = listOf(
                ChoiceOption(ChatViewModel.LAYOUT_TABS, "Tabs"),
                ChoiceOption(ChatViewModel.LAYOUT_SIDEBAR, "Sidebar"),
            ),
            selected = uiPrefs.layout,
            onSelect = { onUiPrefs(uiPrefs.copy(layout = it)) },
            help = if (uiPrefs.layout == ChatViewModel.LAYOUT_TABS) {
                "Tabs shows every open chat in the strip; sessions stay in the drawer."
            } else {
                "Sidebar hides the tab strip and shows the active chat title with a sessions button."
            },
        )
        if (uiPrefs.layout == ChatViewModel.LAYOUT_TABS) {
            SettingsDivider()
            ChoiceRow(
                label = "Tab position",
                options = listOf(
                    ChoiceOption(ChatViewModel.TAB_POSITION_TOP, "Top"),
                    ChoiceOption(ChatViewModel.TAB_POSITION_BOTTOM, "Bottom"),
                ),
                selected = uiPrefs.tabPosition,
                onSelect = { onUiPrefs(uiPrefs.copy(tabPosition = it)) },
            )
        }
        SettingsDivider()
        ChoiceRow(
            label = "Enter key",
            options = listOf(
                ChoiceOption("send", "Send"),
                ChoiceOption("newline", "New line"),
            ),
            selected = if (uiPrefs.enterToSend) "send" else "newline",
            onSelect = { onUiPrefs(uiPrefs.copy(enterToSend = it == "send")) },
            help = "Physical keyboard: Shift+Enter always adds a new line.",
        )
    }
    GroupLabel("Conversation")
    SettingsGroup {
        ToggleRow(
            title = "Show thinking",
            help = "Collapsed on finished replies until tapped.",
            checked = uiPrefs.showThinking,
            onChange = { onUiPrefs(uiPrefs.copy(showThinking = it)) },
        )
        SettingsDivider()
        ToggleRow(
            title = "Show model footer",
            help = "Small red square, model name and reply duration under finished answers.",
            checked = uiPrefs.showModelFooter,
            onChange = { onUiPrefs(uiPrefs.copy(showModelFooter = it)) },
        )
        SettingsDivider()
        ToggleRow(
            title = "Auto-continue long answers",
            help = "When a reply hits the output limit, ask it to continue (up to 4 times).",
            checked = unlimited.autoContinue,
            onChange = { onUnlimited(unlimited.copy(autoContinue = it)) },
            enabled = unlimited.master,
        )
        SettingsDivider()
        ToggleRow(
            title = "Haptics",
            help = "Light tap feedback on tabs, long-press, switches and buttons.",
            checked = uiPrefs.haptics,
            onChange = { onUiPrefs(uiPrefs.copy(haptics = it)) },
        )
    }
    GroupLabel("Diagnostics")
    SettingsGroup {
        ToggleRow(
            title = "Diagnostic log",
            help = "Writes timestamped chat walls, response previews and rotation results to Android/media/dev.leakcode/leakcode-debug.log (also logcat tag LeakCode). Turn off after troubleshooting; previews can contain chat text.",
            checked = uiPrefs.debugLog,
            onChange = { onUiPrefs(uiPrefs.copy(debugLog = it)) },
        )
    }
}

@Composable
private fun AppearancePage(
    uiPrefs: ChatViewModel.UiPrefs,
    onUiPrefs: (ChatViewModel.UiPrefs) -> Unit,
    display: ChatViewModel.DisplaySettings,
    onAmoled: (Boolean) -> Unit,
    onUiScale: (Float) -> Unit,
    settings: ChatViewModel.UiSettings,
    onHoliday: (Boolean) -> Unit,
    onSnow: (Boolean) -> Unit,
    onLights: (Boolean) -> Unit,
    onSounds: (Boolean) -> Unit,
) {
    GroupLabel("Text and motion")
    SettingsGroup {
        ChoiceRow(
            label = "Font size",
            options = FONT_SIZE_OPTIONS,
            selected = uiPrefs.fontSize.coerceIn(ChatViewModel.MIN_FONT_SIZE, ChatViewModel.MAX_FONT_SIZE).toString(),
            onSelect = { onUiPrefs(uiPrefs.copy(fontSize = it.toIntOrNull() ?: ChatViewModel.DEFAULT_FONT_SIZE)) },
        )
        SettingsDivider()
        ToggleRow(
            title = "Wrap code",
            help = "Wrap long code lines; off scrolls them sideways.",
            checked = uiPrefs.wrapCode,
            onChange = { onUiPrefs(uiPrefs.copy(wrapCode = it)) },
        )
        SettingsDivider()
        ToggleRow(
            title = "Reduce motion",
            help = "Pause transitions, scanner and spinners. System reduced motion also applies.",
            checked = uiPrefs.reduceMotion,
            onChange = { onUiPrefs(uiPrefs.copy(reduceMotion = it)) },
        )
    }
    GroupLabel("Glass and theme")
    SettingsGroup {
        ToggleRow(
            title = "Glass effect",
            help = "See-through blur on panels (Android 12L+). Below that, when off or in Performance mode it uses a solid dark surface.",
            checked = uiPrefs.glassEffect,
            onChange = { onUiPrefs(uiPrefs.copy(glassEffect = it)) },
        )
        SettingsDivider()
        ToggleRow(
            title = "AMOLED black",
            help = "Use a pure black canvas instead of the near-black #0A0A0A background.",
            checked = display.amoledBlack,
            onChange = onAmoled,
        )
        SettingsDivider()
        ChoiceRow(
            label = "UI scale",
            options = UI_SCALE_OPTIONS,
            selected = UI_SCALE_OPTIONS
                .firstOrNull { abs(display.uiScale - it.value.toFloat() / 100f) < 0.001f }
                ?.value
                ?: "100",
            onSelect = { key -> onUiScale((key.toFloatOrNull() ?: 100f) / 100f) },
        )
    }
    GroupLabel("Seasonal")
    SettingsGroup {
        ToggleRow(
            title = "Holiday mode",
            help = "Seasonal effects; all paused in the background or when Reduce motion is on.",
            checked = settings.holiday,
            onChange = onHoliday,
        )
        SettingsDivider()
        ToggleRow(
            title = "Snow",
            help = "Snowfall on empty chat and snowdrift on the input.",
            checked = settings.snow && settings.holiday,
            onChange = onSnow,
            enabled = settings.holiday,
        )
        SettingsDivider()
        ToggleRow(
            title = "Lights",
            help = "String lights, thinking lights and status light.",
            checked = settings.lights && settings.holiday,
            onChange = onLights,
            enabled = settings.holiday,
        )
        SettingsDivider()
        ToggleRow(
            title = "Sounds",
            help = "Soft chimes on send and finish.",
            checked = settings.sounds && settings.holiday,
            onChange = onSounds,
            enabled = settings.holiday,
        )
    }
}

@Composable
private fun ProvidersPage(
    providers: List<ProviderProfile>,
    onOpenProvider: () -> Unit,
    onEdit: (ProviderProfile) -> Unit,
    onAdd: () -> Unit,
    onMove: (String, Int) -> Unit,
    onRemove: (String) -> Unit,
) {
    HelpText(
        "Built-in free models work with no API key. Add BYOK or local OpenAI-compatible providers below; keys stay in Android Keystore-backed encrypted preferences on this device.",
    )
    Box(Modifier.padding(top = 4.dp, bottom = 4.dp)) {
        LeakButton(
            text = "Primary provider settings",
            onClick = onOpenProvider,
            style = LeakButtonStyle.Secondary,
            icon = LeakIcons.Server,
            compact = true,
        )
    }
    GroupLabel("Failover order")
    SettingsGroup {
        providers.forEachIndexed { index, profile ->
            if (index > 0) SettingsDivider()
            ProviderRow(
                index = index,
                profile = profile,
                total = providers.size,
                onEdit = { if (index == 0) onOpenProvider() else onEdit(profile) },
                onMove = onMove,
                onRemove = onRemove,
            )
        }
    }
    Box(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
        LeakButton(
            text = "Add provider",
            onClick = onAdd,
            style = LeakButtonStyle.Secondary,
            icon = LeakIcons.Plus,
            compact = true,
        )
    }
    HelpText(
        "The primary provider serves new turns. On a 5xx or transport failure LeakCode fails over down this list; a 429 wall rotates the exit or holds per account.",
    )
}

@Composable
private fun ModelsPage(
    disabledModels: List<String>,
    favoriteModels: List<String>,
    modelEntries: List<ModelEntry>,
    filteredModels: List<ModelEntry>,
    modelFilter: String,
    onFilterChange: (String) -> Unit,
    onModelEnabled: (String, Boolean) -> Unit,
) {
    HelpText(
        "Favorites are starred in the model picker. Turn a model off to hide it from the picker; its provider configuration and keys stay untouched.",
    )
    Spacer(Modifier.height(10.dp))
    LeakTextField(
        value = modelFilter,
        onValueChange = onFilterChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = "Filter models",
        singleLine = true,
        leadingIcon = {
            LeakIcon(
                icon = LeakIcons.Search,
                contentDescription = null,
                tint = LeakColors.Muted,
                size = 18.dp,
            )
        },
        trailingIcon = if (modelFilter.isNotEmpty()) {
            {
                LeakIconButton(
                    icon = LeakIcons.X,
                    contentDescription = "Clear model filter",
                    onClick = { onFilterChange("") },
                    tint = LeakColors.Muted,
                    iconSize = 16.dp,
                )
            }
        } else {
            null
        },
    )
    Text(
        text = "${disabledModels.size} hidden from picker · ${favoriteModels.size} " +
            (if (favoriteModels.size == 1) "favorite" else "favorites") +
            " · ${modelEntries.size} total",
        style = MaterialTheme.typography.labelSmall,
        color = LeakColors.Muted,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
    if (filteredModels.isEmpty()) {
        Text(
            text = "No models match this filter.",
            style = MaterialTheme.typography.bodySmall,
            color = LeakColors.Muted,
            modifier = Modifier.padding(vertical = 12.dp),
        )
    } else {
        GroupLabel("Models")
        SettingsGroup {
            filteredModels.forEachIndexed { index, entry ->
                if (index > 0) SettingsDivider()
                val enabled = !disabledModels.any { it.equals(entry.id, ignoreCase = true) }
                ModelToggleRow(
                    entry = entry,
                    favorite = favoriteModels.any { it.equals(entry.id, ignoreCase = true) },
                    checked = enabled,
                    onChange = { onModelEnabled(entry.id, it) },
                )
            }
        }
    }
}

@Composable
private fun CommandsPage(onOpenSearch: () -> Unit) {
    HelpText("Type / in the composer and pick a command from the list above it.")
    GroupLabel("Slash commands")
    SettingsGroup {
        listOf(
            "/new" to "Start a new chat",
            "/sessions" to "Open the sessions drawer",
            "/models" to "Open the model picker",
            "/providers" to "Edit the primary provider",
            "/settings" to "Open settings",
            "/share" to "Share the current chat transcript",
            "/clear" to "Clear the current chat",
        ).forEachIndexed { index, (command, description) ->
            if (index > 0) SettingsDivider()
            CommandRow(command = command, description = description)
        }
    }
    Box(Modifier.padding(top = 12.dp)) {
        LeakButton(
            text = "Search chats",
            onClick = onOpenSearch,
            style = LeakButtonStyle.Secondary,
            icon = LeakIcons.Search,
            compact = true,
        )
    }
}

@Composable
private fun SetupQrPage(
    qrMessage: String,
    onShareQr: () -> Unit,
    onScanQr: () -> Unit,
) {
    HelpText(
        "Share providers or bring a setup from another device with a QR code. Payloads carry only provider name, endpoint and model id. API keys are never included.",
    )
    Spacer(Modifier.height(12.dp))
    ActionRow {
        LeakButton(
            text = "Share setup QR",
            onClick = onShareQr,
            style = LeakButtonStyle.Primary,
            icon = LeakIcons.Share2,
            compact = true,
        )
        LeakButton(
            text = "Scan setup QR",
            onClick = onScanQr,
            style = LeakButtonStyle.Secondary,
            icon = LeakIcons.ScanLine,
            compact = true,
        )
    }
    if (qrMessage.isNotBlank()) {
        Spacer(Modifier.height(12.dp))
        InfoNote(text = qrMessage, tint = LeakColors.RedText, icon = LeakIcons.Info)
    }
}

@Composable
private fun WebUiPage(
    webUi: WebUiState,
    showToken: Boolean,
    copiedToken: Boolean,
    onToggleToken: () -> Unit,
    onCopyToken: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpen: () -> Unit,
) {
    SettingsGroup {
        StatusLine(
            label = "Status",
            value = if (webUi.running) {
                "Running on 127.0.0.1:${webUi.port}"
            } else {
                webUi.error ?: "Stopped"
            },
        )
        SettingsDivider()
        StatusLine(
            label = "Token",
            value = when {
                webUi.token.isBlank() -> "Not created yet"
                showToken -> webUi.token
                else -> "••••••••••••••••"
            },
        )
    }
    HelpText(
        "The dashboard is served only on the loopback interface (127.0.0.1) and requires this token. It can view the active chat, send messages, start a new chat, rotate the exit and clear lockout.",
    )
    Spacer(Modifier.height(12.dp))
    ActionRow {
        if (webUi.running) {
            LeakButton(
                text = "Stop WebUI",
                onClick = onStop,
                style = LeakButtonStyle.Secondary,
                icon = LeakIcons.Square,
                compact = true,
            )
            LeakButton(
                text = "Open dashboard",
                onClick = onOpen,
                enabled = webUi.token.isNotBlank(),
                style = LeakButtonStyle.Primary,
                icon = LeakIcons.ExternalLink,
                compact = true,
            )
        } else {
            LeakButton(
                text = "Start WebUI",
                onClick = onStart,
                style = LeakButtonStyle.Primary,
                icon = LeakIcons.Globe,
                compact = true,
            )
        }
        if (webUi.token.isNotBlank()) {
            LeakButton(
                text = if (showToken) "Hide token" else "Show token",
                onClick = onToggleToken,
                style = LeakButtonStyle.Ghost,
                icon = if (showToken) LeakIcons.EyeOff else LeakIcons.Eye,
                compact = true,
            )
            LeakButton(
                text = if (copiedToken) "Copied" else "Copy token",
                onClick = onCopyToken,
                style = LeakButtonStyle.Secondary,
                icon = if (copiedToken) LeakIcons.Check else LeakIcons.Copy,
                compact = true,
            )
        }
    }
}

@Composable
private fun PerformancePage(
    performanceMode: Boolean,
    onPerformance: (Boolean) -> Unit,
) {
    SettingsGroup {
        ToggleRow(
            title = "Performance mode",
            help = "Turns off blur, snow, sparkles and shimmer; lights stay static. On by default on low-RAM devices.",
            checked = performanceMode,
            onChange = onPerformance,
        )
    }
    HelpText(
        "With Performance mode on, glass panels use a flat solid dark surface and effects pause.",
    )
}

@Composable
private fun AccessPage(
    unlimited: ChatViewModel.UnlimitedSettings,
    onUnlimited: (ChatViewModel.UnlimitedSettings) -> Unit,
    connection: ChatViewModel.ConnectionStatus,
    guard: ChatViewModel.GuardStatus,
    customProxyText: String,
    onCustomProxyText: (String) -> Unit,
    onClearLockout: () -> Unit,
    onRotateNow: () -> Unit,
) {
    SettingsGroup {
        StatusLine("Access", if (unlimited.master) "Local · on" else "Local · off")
        SettingsDivider()
        StatusLine("Account or payment", "None required")
        SettingsDivider()
        StatusLine("Guard", "${guard.strikes} strikes · ${guard.repairs} repairs · ${guard.lastDecision}")
    }
    GroupLabel("Access")
    SettingsGroup {
        ToggleRow(
            title = "LeakCode Access",
            help = "Local access: auto-resume walls, rotate exits on 429 and continue long answers. No account or payment.",
            checked = unlimited.master,
            onChange = { onUnlimited(unlimited.copy(master = it)) },
        )
        SettingsDivider()
        ToggleRow(
            title = "Auto-resume after a wall",
            help = "Clear lockout state, rotate the exit, back off on the wall ladder, then send continue.",
            checked = unlimited.autoResume,
            onChange = { onUnlimited(unlimited.copy(autoResume = it)) },
            enabled = unlimited.master,
        )
        SettingsDivider()
        ToggleRow(
            title = "Rotate exit on usage wall",
            help = "Route provider calls through the local lane and rotate on 429 or free usage limit.",
            checked = unlimited.rotateOnLimit,
            onChange = { onUnlimited(unlimited.copy(rotateOnLimit = it)) },
            enabled = unlimited.master,
        )
        SettingsDivider()
        ToggleRow(
            title = "Fresh WARP identity first",
            help = "Register a new Cloudflare WARP peer, bring up WireGuard for the lane UID only, then prove the exit.",
            checked = unlimited.freshWarp,
            onChange = { onUnlimited(unlimited.copy(freshWarp = it)) },
            enabled = unlimited.master && unlimited.rotateOnLimit,
        )
        SettingsDivider()
        ToggleRow(
            title = "Shield (strict Protect)",
            help = "Include the aggressive Transsion performance disable step when running Protect.",
            checked = unlimited.shield,
            onChange = { onUnlimited(unlimited.copy(shield = it)) },
            enabled = unlimited.master,
        )
    }
    GroupLabel("Egress")
    SettingsGroup {
        ChoiceRow(
            label = "Egress mode",
            options = listOf(
                ChoiceOption(EgressMode.MODE_WARP, EgressMode.MODE_WARP),
                ChoiceOption(EgressMode.MODE_TOR, EgressMode.MODE_TOR),
                ChoiceOption(EgressMode.MODE_CUSTOM, EgressMode.MODE_CUSTOM),
                ChoiceOption(EgressMode.MODE_CLEAN, EgressMode.MODE_CLEAN),
            ),
            selected = unlimited.egressMode.lowercase(),
            onSelect = { onUnlimited(unlimited.copy(egressMode = it)) },
            enabled = unlimited.master,
        )
        if (unlimited.egressMode.equals(EgressMode.MODE_CUSTOM, ignoreCase = true)) {
            SettingsDivider()
            ChoiceRow(
                label = "Proxy type",
                options = listOf(
                    ChoiceOption(EgressMode.TYPE_SOCKS5, EgressMode.TYPE_SOCKS5),
                    ChoiceOption(EgressMode.TYPE_HTTP, EgressMode.TYPE_HTTP),
                ),
                selected = unlimited.customType.lowercase(),
                onSelect = { onUnlimited(unlimited.copy(customType = it)) },
                enabled = unlimited.master,
            )
            SettingsDivider()
            Column(modifier = Modifier.padding(vertical = 10.dp)) {
                Text(
                    text = "Custom proxy pool",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LeakColors.Text,
                )
                Text(
                    text = "One host:port per line, or separated by comma or semicolon. Rotation cycles the list round-robin in order.",
                    style = MaterialTheme.typography.labelSmall,
                    color = LeakColors.Muted,
                    modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
                )
                LeakTextField(
                    value = customProxyText,
                    onValueChange = onCustomProxyText,
                    modifier = Modifier.fillMaxWidth(),
                    label = "Proxy pool (host:port)",
                    singleLine = false,
                    enabled = unlimited.master,
                )
                Box(Modifier.padding(top = 8.dp)) {
                    LeakButton(
                        text = "Save proxy pool",
                        onClick = {
                            onUnlimited(
                                unlimited.copy(
                                    customProxy = customProxyText.trim(),
                                    egressMode = EgressMode.MODE_CUSTOM,
                                ),
                            )
                        },
                        enabled = unlimited.master && customProxyText.isNotBlank(),
                        style = LeakButtonStyle.Primary,
                        compact = true,
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    ActionRow {
        LeakButton(
            text = "Rotate exit now",
            onClick = onRotateNow,
            enabled = !connection.busy,
            style = LeakButtonStyle.Secondary,
            icon = LeakIcons.RefreshCw,
            compact = true,
        )
        LeakButton(
            text = "Clear lockout",
            onClick = onClearLockout,
            style = LeakButtonStyle.Ghost,
            icon = LeakIcons.RotateCcw,
            compact = true,
        )
    }
}

@Composable
private fun EnginePage(
    connection: ChatViewModel.ConnectionStatus,
    onRefresh: () -> Unit,
    onInstallCompanion: () -> Unit,
    onStartLane: () -> Unit,
    onRequestVpnConsent: () -> Unit,
    onOpenVpnSettings: () -> Unit,
    onInstallTermux: () -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onEnableExternalApps: () -> Unit,
    onShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onProtect: () -> Unit,
) {
    Text(
        text = if (connection.busy) {
            "Working…"
        } else {
            connection.message.ifBlank {
                "The lane companion, fallback Termux, WARP tunnel and Shizuku status. Chat works without any of it."
            }
        },
        style = MaterialTheme.typography.bodySmall,
        color = if (connection.message.isNotBlank() && !connection.busy) {
            LeakColors.Text
        } else {
            LeakColors.Muted
        },
        modifier = Modifier.padding(vertical = 8.dp),
    )
    SettingsGroup {
        StatusLine(
            label = "Lane",
            value = if (connection.laneOk) {
                "Running on 127.0.0.1:41988 · ${connection.laneMode}/${connection.laneScope}"
            } else {
                "Offline"
            },
        )
        SettingsDivider()
        StatusLine("Exit", connection.exitIp ?: "Direct / not measured")
        SettingsDivider()
        StatusLine("WARP tunnel", if (connection.warpTunnelUp) "Up (lane UID only)" else "Down")
        SettingsDivider()
        StatusLine("VPN consent", if (connection.vpnConsent) "Granted" else "Not granted")
        SettingsDivider()
        StatusLine(
            "Lane companion",
            when {
                connection.companionAvailable -> "Installed (preferred)"
                connection.companionInstalled -> "Installed, signature permission missing"
                else -> "Not installed"
            },
        )
        SettingsDivider()
        StatusLine("Termux fallback", if (connection.termuxInstalled) "Installed" else "Not installed")
        SettingsDivider()
        StatusLine("RUN_COMMAND permission", if (connection.termuxPermission) "Granted" else "Not granted")
        SettingsDivider()
        StatusLine("Shizuku", connection.shizuku.ifBlank { "Checking…" })
    }

    GroupLabel("Lane pairing")
    ActionRow {
        LeakButton(
            text = "Install lane companion",
            onClick = onInstallCompanion,
            enabled = !connection.busy,
            style = LeakButtonStyle.Primary,
            icon = LeakIcons.Download,
            compact = true,
        )
        LeakButton(
            text = "Allow WARP VPN (system prompt)",
            onClick = onRequestVpnConsent,
            enabled = !connection.busy,
            style = LeakButtonStyle.Secondary,
            icon = LeakIcons.Shield,
            compact = true,
        )
        LeakButton(
            text = "Open VPN settings",
            onClick = onOpenVpnSettings,
            enabled = !connection.busy,
            style = LeakButtonStyle.Ghost,
            compact = true,
        )
        LeakButton(
            text = "Start or restart lane",
            onClick = onStartLane,
            enabled = !connection.busy,
            style = LeakButtonStyle.Primary,
            icon = LeakIcons.RefreshCw,
            compact = true,
        )
    }

    GroupLabel("Termux fallback")
    ActionRow {
        LeakButton(
            text = "Install Termux",
            onClick = onInstallTermux,
            enabled = !connection.busy,
            style = LeakButtonStyle.Secondary,
            icon = LeakIcons.Terminal,
            compact = true,
        )
        LeakButton(
            text = "Allow relay",
            onClick = onRequestTermuxPermission,
            enabled = !connection.busy,
            style = LeakButtonStyle.Secondary,
            compact = true,
        )
        LeakButton(
            text = "Enable external apps",
            onClick = onEnableExternalApps,
            enabled = !connection.busy,
            style = LeakButtonStyle.Ghost,
            compact = true,
        )
        LeakButton(
            text = "Refresh",
            onClick = onRefresh,
            enabled = !connection.busy,
            style = LeakButtonStyle.Ghost,
            icon = LeakIcons.RefreshCw,
            compact = true,
        )
    }

    GroupLabel("Shizuku and Protect")
    ActionRow {
        LeakButton(
            text = "Allow Shizuku",
            onClick = onShizukuPermission,
            enabled = !connection.busy,
            style = LeakButtonStyle.Secondary,
            icon = LeakIcons.Shield,
            compact = true,
        )
        LeakButton(
            text = "Open Shizuku",
            onClick = onOpenShizuku,
            enabled = !connection.busy,
            style = LeakButtonStyle.Ghost,
            compact = true,
        )
        LeakButton(
            text = "Protect device",
            onClick = onProtect,
            enabled = !connection.busy,
            style = LeakButtonStyle.Primary,
            icon = LeakIcons.Shield,
            compact = true,
        )
    }
    Spacer(Modifier.height(12.dp))
    HelpText(
        "The lane companion is a small same-signature app (dev.leakcode.lane) that runs the lane in its own UID so WARP can include it while LeakCode's own sockets stay direct. Embedded Termux remains the fallback; uninstall any other Termux before installing it. Protect needs Shizuku running; it disables Transsion killers and whitelists LeakCode and the lane.",
    )
    Spacer(Modifier.height(8.dp))
    HelpText(
        "Allow WARP VPN opens Android's own system Connection request dialog. LeakCode uses that VPN permission only to build a Cloudflare WARP tunnel for the lane (exit rotation); your own provider calls stay direct and chat works without it. If the system dialog does not appear, open Android VPN settings and allow LeakCode there.",
    )
}

@Composable
private fun AboutPage(
    version: String,
    updateState: ChatViewModel.UpdateUiState,
    onCheckUpdates: () -> Unit,
    onOpenReleases: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LeakWordmark(size = 24.sp)
        Spacer(Modifier.weight(1f))
        Text(
            text = if (version.isBlank()) "LeakCode" else "v$version",
            style = MaterialTheme.typography.labelSmall,
            color = LeakColors.Muted,
        )
    }
    Text(
        text = "Your keys. Your providers. Your agent.",
        style = MaterialTheme.typography.bodySmall,
        color = LeakColors.Muted,
        modifier = Modifier.padding(bottom = 8.dp),
    )
    SettingsDivider()

    GroupLabel("Updates")
    Text(
        text = updateState.message,
        style = MaterialTheme.typography.bodySmall,
        color = if (updateState.available) LeakColors.RedText else LeakColors.Muted,
        modifier = Modifier.padding(vertical = 6.dp),
    )
    ActionRow {
        LeakButton(
            text = if (updateState.checking) "Checking…" else "Check for updates",
            onClick = onCheckUpdates,
            enabled = !updateState.checking,
            style = LeakButtonStyle.Primary,
            icon = LeakIcons.RefreshCw,
            compact = true,
        )
        LeakButton(
            text = "Open releases",
            onClick = onOpenReleases,
            style = LeakButtonStyle.Secondary,
            icon = LeakIcons.ExternalLink,
            compact = true,
        )
    }
    Spacer(Modifier.height(8.dp))
    HelpText(
        "Updates are checked from github.com/larplaw/LeakCode releases only. LeakCode never downloads or installs an APK automatically.",
    )

    GroupLabel("Credits")
    Text(
        text = "App: @smugglingbitcoins (Discord) · @larplaw (GitHub)",
        style = MaterialTheme.typography.bodySmall,
        color = LeakColors.Text,
        modifier = Modifier.padding(top = 4.dp),
    )
    Text(
        text = "Engine ideas (MIT): jeko, Richard-NDC, S1lent - opencode-infinite\nUX inspired by ZappCode (@urzappy)",
        style = MaterialTheme.typography.bodySmall,
        color = LeakColors.Muted,
        modifier = Modifier.padding(top = 4.dp),
    )
    Spacer(Modifier.height(8.dp))
    HelpText(
        "Bundled open-source: JetBrains Mono (SIL OFL 1.1), Lucide icons (ISC), Haze (Apache-2.0). Licenses are bundled in the app assets.",
    )
    Spacer(Modifier.height(8.dp))
    HelpText(
        "Built-in free models run on a keyless inference endpoint; BYOK endpoints are optional. LeakCode rotates providers and exits, never identities. It ships no keys.",
    )
}

// ----- shared flat rows -----

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(LeakRadius)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LeakColors.Surface.copy(alpha = 0.58f), shape)
            .glassBorder(cornerRadius = LeakRadius, strokeWidth = LeakHairline)
            .padding(horizontal = 12.dp, vertical = 2.dp),
        content = { content() },
    )
}

@Composable
private fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(LeakHairline)
            .background(LeakColors.Border.copy(alpha = 0.55f)),
    )
}

@Composable
private fun GroupLabel(text: String) {
    SectionLabel(
        text = text,
        modifier = Modifier.padding(start = 2.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun NavRow(
    label: String,
    summary: String,
    icon: Int,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .leakPressable(
                onClick = onClick,
                role = androidx.compose.ui.semantics.Role.Button,
                shape = RoundedCornerShape(LeakRadiusNav),
            )
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LeakIcon(
            icon = icon,
            contentDescription = null,
            tint = LeakColors.Muted,
            size = 18.dp,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = LeakColors.Text,
            modifier = Modifier.weight(1f),
        )
        if (summary.isNotBlank()) {
            Text(
                text = summary,
                style = MaterialTheme.typography.labelSmall,
                color = LeakColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(0.55f, fill = false),
            )
        }
        LeakIcon(
            icon = LeakIcons.ChevronRight,
            contentDescription = null,
            tint = LeakColors.Muted,
            size = 16.dp,
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    help: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = LeakColors.Text,
            )
            Text(
                text = help,
                style = MaterialTheme.typography.labelSmall,
                color = LeakColors.Muted,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        LeakSwitch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun ChoiceRow(
    label: String,
    options: List<ChoiceOption>,
    selected: String,
    onSelect: (String) -> Unit,
    enabled: Boolean = true,
    help: String? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .padding(top = 8.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = LeakColors.Text,
        )
        if (!help.isNullOrBlank()) {
            Text(
                text = help,
                style = MaterialTheme.typography.labelSmall,
                color = LeakColors.Muted,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { option ->
                ChoiceChip(
                    label = option.label,
                    selected = option.value.equals(selected, ignoreCase = true),
                    enabled = enabled,
                    onClick = { onSelect(option.value) },
                )
            }
        }
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(LeakRadiusRow)
    Row(
        modifier = Modifier
            .heightIn(min = LeakTapTarget)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .background(if (selected) LeakColors.RedTint else LeakColors.SurfaceRaised, shape)
            .border(
                width = LeakHairline,
                color = if (selected) LeakColors.Red.copy(alpha = 0.6f) else LeakColors.Border,
                shape = shape,
            )
            .leakPressable(
                onClick = onClick,
                enabled = enabled,
                role = androidx.compose.ui.semantics.Role.Button,
                shape = shape,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (selected) {
            LeakIcon(
                icon = LeakIcons.Check,
                contentDescription = null,
                tint = LeakColors.RedText,
                size = 14.dp,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) LeakColors.RedText else LeakColors.Text,
            maxLines = 1,
        )
    }
}

@Composable
private fun ProviderRow(
    index: Int,
    profile: ProviderProfile,
    total: Int,
    onEdit: () -> Unit,
    onMove: (String, Int) -> Unit,
    onRemove: (String) -> Unit,
) {
    val primary = index == 0
    val free = FreeModels.isFreeBase(profile.baseUrl)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "${index + 1}. ${profile.name}",
                style = MaterialTheme.typography.bodyMedium,
                color = if (primary) LeakColors.RedText else LeakColors.Text,
                fontWeight = if (primary) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (primary) {
                Text(
                    text = "Primary",
                    style = MaterialTheme.typography.labelSmall,
                    color = LeakColors.RedText,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .border(1.dp, LeakColors.Red.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
        Text(
            text = if (free) "Free · ${profile.modelId} · no key" else "${profile.baseUrl} · ${profile.modelId}",
            style = MaterialTheme.typography.labelSmall,
            color = LeakColors.Muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LeakButton(
                text = "Edit",
                onClick = onEdit,
                style = LeakButtonStyle.Ghost,
                icon = LeakIcons.Pencil,
                compact = true,
            )
            if (index > 0) {
                LeakButton(
                    text = "Up",
                    onClick = { onMove(profile.id, -1) },
                    style = LeakButtonStyle.Ghost,
                    icon = LeakIcons.ArrowUp,
                    compact = true,
                )
            }
            if (index < total - 1) {
                LeakButton(
                    text = "Down",
                    onClick = { onMove(profile.id, 1) },
                    style = LeakButtonStyle.Ghost,
                    icon = LeakIcons.ArrowDown,
                    compact = true,
                )
            }
            if (index > 1) {
                LeakButton(
                    text = "Make primary",
                    onClick = { onMove(profile.id, -index) },
                    style = LeakButtonStyle.Ghost,
                    compact = true,
                )
            }
            if (total > 1) {
                LeakButton(
                    text = "Remove",
                    onClick = { onRemove(profile.id) },
                    style = LeakButtonStyle.Danger,
                    compact = true,
                )
            }
        }
    }
}

@Composable
private fun ModelToggleRow(
    entry: ModelEntry,
    favorite: Boolean,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (favorite) {
                    LeakIcon(
                        icon = LeakIcons.Star,
                        contentDescription = "Favorite",
                        tint = LeakColors.Red,
                        size = 13.dp,
                    )
                }
                Text(
                    text = entry.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (checked) LeakColors.Text else LeakColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Text(
                text = "${entry.id} · ${entry.source}",
                style = MaterialTheme.typography.labelSmall,
                color = LeakColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LeakSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun CommandRow(command: String, description: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = command,
            style = MaterialTheme.typography.labelLarge,
            color = LeakColors.RedText,
            modifier = Modifier.width(88.dp),
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = LeakColors.Muted,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = LeakColors.Muted,
            modifier = Modifier.weight(0.4f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = LeakColors.Text,
            modifier = Modifier.weight(0.6f),
        )
    }
}

@Composable
private fun HelpText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = LeakColors.Muted,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
    )
}

@Composable
private fun InfoNote(text: String, tint: Color, icon: Int? = null) {
    val shape = RoundedCornerShape(LeakRadiusRow)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LeakColors.SurfaceRaised, shape)
            .glassBorder(cornerRadius = LeakRadiusRow, strokeWidth = LeakHairline)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) {
            LeakIcon(
                icon = icon,
                contentDescription = null,
                tint = tint,
                size = 16.dp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = LeakColors.Text,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ActionRow(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        content()
    }
}

private fun modelLabel(id: String): String =
    FreeModels.all.firstOrNull { it.id == id }?.label
        ?: OpenAiCompatAdapter.PRESETS.values.asSequence()
            .flatMap { it.second.asSequence() }
            .firstOrNull { it.id == id }?.label
        ?: id
