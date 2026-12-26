@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.leakcode.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import dev.leakcode.ui.theme.LeakIcon
import dev.leakcode.ui.theme.LeakIconButton
import dev.leakcode.ui.theme.LeakIcons
import dev.leakcode.ui.theme.LeakRadius
import dev.leakcode.ui.theme.LeakRadiusRow
import dev.leakcode.ui.theme.LeakSwitch
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.LeakTextField
import dev.leakcode.ui.theme.LeakWordmark
import dev.leakcode.ui.theme.SectionLabel
import dev.leakcode.ui.theme.glassBorder
import dev.leakcode.ui.theme.leakBackdrop
import dev.leakcode.ui.theme.leakHazeSource
import dev.leakcode.ui.theme.rememberTapHaptic
import kotlinx.coroutines.delay
import kotlin.math.abs

private data class ModelEntry(
    val id: String,
    val label: String,
    val source: String,
)

/**
 * Full-screen settings: Preferences, Appearance, Providers, Models, Commands,
 * Setup QR, Local WebUI, Performance, engine/recovery and About. Every action
 * keeps its original ViewModel wiring; new UI preferences persist locally.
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
    val haptics = rememberTapHaptic()

    LaunchedEffect(copiedWebToken) {
        if (copiedWebToken) {
            delay(1600)
            copiedWebToken = false
        }
    }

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
                        contentDescription = "Back",
                        onClick = onBack,
                        tint = LeakColors.Text,
                    )
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleMedium,
                        color = LeakColors.Text,
                        modifier = Modifier.weight(1f),
                    )
                    LeakIconButton(
                        icon = LeakIcons.Search,
                        contentDescription = "Search chats",
                        onClick = onOpenSearch,
                        tint = LeakColors.Text,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(LeakColors.Border),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp)
                        .padding(top = 12.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // ----- Preferences -----
                    SettingsSection(title = "Preferences") {
                        ChoiceRow(
                            label = "Layout",
                            options = listOf(
                                ChoiceOption(ChatViewModel.LAYOUT_TABS, "Tabs"),
                                ChoiceOption(ChatViewModel.LAYOUT_SIDEBAR, "Sidebar"),
                            ),
                            selected = uiPrefs.layout,
                            onSelect = { onUiPrefs(uiPrefs.copy(layout = it)) },
                        )
                        Text(
                            text = if (uiPrefs.layout == ChatViewModel.LAYOUT_TABS) {
                                "Tabs shows every open chat in the top or bottom strip. Sessions stays in the drawer."
                            } else {
                                "Sidebar shows the active chat title with a sessions button instead of a tab strip."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = LeakColors.Muted,
                        )
                        if (uiPrefs.layout == ChatViewModel.LAYOUT_TABS) {
                            ChoiceRow(
                                label = "Tab strip position",
                                options = listOf(
                                    ChoiceOption(ChatViewModel.TAB_POSITION_TOP, "Top"),
                                    ChoiceOption(ChatViewModel.TAB_POSITION_BOTTOM, "Bottom"),
                                ),
                                selected = uiPrefs.tabPosition,
                                onSelect = { onUiPrefs(uiPrefs.copy(tabPosition = it)) },
                            )
                        }
                        SettingSwitch(
                            title = "Show thinking",
                            subtitle = "Keep the collapsible thinking row on finished replies (collapsed until tapped).",
                            checked = uiPrefs.showThinking,
                            onChange = { onUiPrefs(uiPrefs.copy(showThinking = it)) },
                        )
                        SettingSwitch(
                            title = "Model footer",
                            subtitle = "Show the model name and reply duration under finished answers.",
                            checked = uiPrefs.showModelFooter,
                            onChange = { onUiPrefs(uiPrefs.copy(showModelFooter = it)) },
                        )
                        SettingSwitch(
                            title = "Haptics",
                            subtitle = "Short tap feedback on buttons, tabs and sends.",
                            checked = uiPrefs.haptics,
                            onChange = { onUiPrefs(uiPrefs.copy(haptics = it)) },
                        )
                        SettingSwitch(
                            title = "Wrap code",
                            subtitle = "Wrap long lines in code blocks; turn off to scroll them horizontally.",
                            checked = uiPrefs.wrapCode,
                            onChange = { onUiPrefs(uiPrefs.copy(wrapCode = it)) },
                        )
                        SettingSwitch(
                            title = "Reduce motion",
                            subtitle = "Pause transitions, shimmer and spinners. Effects also stop when the system asks for reduced motion.",
                            checked = uiPrefs.reduceMotion,
                            onChange = { onUiPrefs(uiPrefs.copy(reduceMotion = it)) },
                        )
                        SettingSwitch(
                            title = "Glass effect",
                            subtitle = "Blur glass panels on Android 12L+. Off, on older Android, in Performance mode or on low-RAM defaults it uses a solid dark surface.",
                            checked = uiPrefs.glassEffect,
                            onChange = { onUiPrefs(uiPrefs.copy(glassEffect = it)) },
                        )
                        SettingSwitch(
                            title = "Enter to send",
                            subtitle = "Physical keyboard: Enter sends, Shift+Enter adds a new line.",
                            checked = uiPrefs.enterToSend,
                            onChange = { onUiPrefs(uiPrefs.copy(enterToSend = it)) },
                        )
                        SettingSwitch(
                            title = "Auto-continue on output limit",
                            subtitle = "When finish_reason is length, send continue automatically (up to 4 times).",
                            checked = unlimited.autoContinue,
                            onChange = { onUnlimited(unlimited.copy(autoContinue = it)) },
                            enabled = unlimited.master,
                        )
                    }

                    // ----- Appearance -----
                    SettingsSection(title = "Appearance") {
                        SettingSwitch(
                            title = "AMOLED black",
                            subtitle = "Pure black background and true-black surfaces; turn off for lifted charcoal.",
                            checked = display.amoledBlack,
                            onChange = onAmoled,
                        )
                        ChoiceRow(
                            label = "UI scale",
                            options = listOf(
                                ChoiceOption("85", "85%"),
                                ChoiceOption("90", "90%"),
                                ChoiceOption("100", "100%"),
                                ChoiceOption("110", "110%"),
                                ChoiceOption("120", "120%"),
                            ),
                            selected = listOf(0.85f, 0.9f, 1.0f, 1.1f, 1.2f)
                                .firstOrNull { abs(display.uiScale - it) < 0.001f }
                                ?.let { (it * 100).toInt().toString() }
                                ?: "100",
                            onSelect = { key -> onUiScale(key.toFloat() / 100f) },
                        )
                        Text(
                            text = "Scales text and controls across chat, setup and settings without restarting.",
                            style = MaterialTheme.typography.labelSmall,
                            color = LeakColors.Muted,
                        )
                        ChoiceRow(
                            label = "Body text size",
                            options = (12..16).map { ChoiceOption(it.toString(), "${it}sp") },
                            selected = uiPrefs.fontSize.toString(),
                            onSelect = { key -> onUiPrefs(uiPrefs.copy(fontSize = key.toInt())) },
                        )
                        SettingSwitch(
                            title = "Holiday mode",
                            subtitle = "Turns every seasonal effect on or off.",
                            checked = settings.holiday,
                            onChange = onHoliday,
                        )
                        SettingSwitch(
                            title = "Snow",
                            subtitle = "Snowfall on empty chat, snowdrift on the input.",
                            checked = settings.snow && settings.holiday,
                            onChange = onSnow,
                            enabled = settings.holiday,
                        )
                        SettingSwitch(
                            title = "Lights",
                            subtitle = "String lights, thinking lights, status light.",
                            checked = settings.lights && settings.holiday,
                            onChange = onLights,
                            enabled = settings.holiday,
                        )
                        SettingSwitch(
                            title = "Sounds",
                            subtitle = "Soft chimes on send and finish.",
                            checked = settings.sounds && settings.holiday,
                            onChange = onSounds,
                            enabled = settings.holiday,
                        )
                        Text(
                            text = "Effects pause in the background and stop when Reduce motion or Performance mode is on.",
                            style = MaterialTheme.typography.labelSmall,
                            color = LeakColors.Muted,
                        )
                    }

                    // ----- Providers -----
                    SettingsSection(title = "Providers") {
                        Text(
                            text = "Built-in Free models work with no API key. Add BYOK or local OpenAI-compatible providers below; keys stay in Android Keystore-backed encrypted preferences on this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LeakColors.Muted,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LeakButton(
                                text = "Primary provider settings",
                                onClick = onOpenProvider,
                                style = LeakButtonStyle.Secondary,
                                icon = LeakIcons.Server,
                                modifier = Modifier.weight(1f),
                                compact = true,
                            )
                        }
                        SectionLabel(text = "Failover order")
                        providers.forEachIndexed { index, profile ->
                            ProviderRow(
                                index = index,
                                profile = profile,
                                total = providers.size,
                                onEdit = { if (index == 0) onOpenProvider() else editing = profile },
                                onMove = onMoveProvider,
                                onRemove = onRemoveProvider,
                            )
                        }
                        LeakButton(
                            text = "Add provider",
                            onClick = { adding = true },
                            style = LeakButtonStyle.Secondary,
                            icon = LeakIcons.Plus,
                            compact = true,
                        )
                        Text(
                            text = "The primary provider serves new turns. On a 5xx or transport failure LeakCode fails over down this list; a 429 wall rotates the exit or holds per account.",
                            style = MaterialTheme.typography.labelSmall,
                            color = LeakColors.Muted,
                        )
                    }

                    // ----- Models -----
                    SettingsSection(title = "Models") {
                        Text(
                            text = "Favorites are starred in the model picker. Turn a model off to hide it from the picker; its provider configuration and keys stay untouched.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LeakColors.Muted,
                        )
                        LeakTextField(
                            value = modelFilter,
                            onValueChange = { modelFilter = it },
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
                                        onClick = { modelFilter = "" },
                                        tint = LeakColors.Muted,
                                        iconSize = 16.dp,
                                    )
                                }
                            } else {
                                null
                            },
                        )
                        Text(
                            text = "${disabledModels.size} hidden from picker · ${favoriteModels.size} favorite" +
                                if (favoriteModels.size == 1) "" else "s",
                            style = MaterialTheme.typography.labelSmall,
                            color = LeakColors.Muted,
                        )
                        if (filteredModels.isEmpty()) {
                            Text(
                                text = "No models match this filter.",
                                style = MaterialTheme.typography.bodySmall,
                                color = LeakColors.Muted,
                            )
                        } else {
                            filteredModels.forEach { entry ->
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

                    // ----- Commands -----
                    SettingsSection(title = "Commands") {
                        Text(
                            text = "Type a command in the composer and pick it from the slash list.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LeakColors.Muted,
                        )
                        CommandRow("/new", "Start a new chat")
                        CommandRow("/sessions", "Open the sessions drawer")
                        CommandRow("/models", "Open the model picker")
                        CommandRow("/providers", "Edit the primary provider")
                        CommandRow("/settings", "Open settings")
                        CommandRow("/share", "Share the current chat transcript")
                        CommandRow("/clear", "Clear the current chat")
                        LeakButton(
                            text = "Search chats",
                            onClick = onOpenSearch,
                            style = LeakButtonStyle.Secondary,
                            icon = LeakIcons.Search,
                            compact = true,
                        )
                    }

                    // ----- Setup QR -----
                    SettingsSection(title = "Setup QR") {
                        Text(
                            text = "Share providers or bring a setup from another device with a QR code. Payloads carry only provider name, endpoint and model id. API keys are never included.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LeakColors.Muted,
                        )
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
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(LeakRadiusRow))
                                    .background(LeakColors.SurfaceRaised)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                LeakIcon(
                                    icon = LeakIcons.Info,
                                    contentDescription = null,
                                    tint = LeakColors.RedText,
                                    size = 16.dp,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                                Text(
                                    text = qrMessage,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LeakColors.Text,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    // ----- Local WebUI -----
                    SettingsSection(title = "Local WebUI") {
                        StatusLine(
                            label = "Status",
                            value = if (webUi.running) {
                                "running on 127.0.0.1:${webUi.port}"
                            } else {
                                webUi.error ?: "stopped"
                            },
                        )
                        if (webUi.token.isNotBlank()) {
                            StatusLine(
                                label = "Token",
                                value = if (showWebToken) webUi.token else "••••••••••••••••",
                            )
                        }
                        Text(
                            text = "The dashboard is served only on the loopback interface (127.0.0.1) and requires this token. It can view the active chat, send messages, start a new chat, rotate the exit and clear lockout.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LeakColors.Muted,
                        )
                        ActionRow {
                            if (webUi.running) {
                                LeakButton(
                                    text = "Stop WebUI",
                                    onClick = onStopWebUi,
                                    style = LeakButtonStyle.Secondary,
                                    icon = LeakIcons.Square,
                                    compact = true,
                                )
                                LeakButton(
                                    text = "Open dashboard",
                                    onClick = {
                                        runCatching {
                                            uriHandler.openUri("http://127.0.0.1:${webUi.port}/?token=${webUi.token}")
                                        }
                                    },
                                    style = LeakButtonStyle.Primary,
                                    icon = LeakIcons.ExternalLink,
                                    compact = true,
                                )
                            } else {
                                LeakButton(
                                    text = "Start WebUI",
                                    onClick = onStartWebUi,
                                    style = LeakButtonStyle.Primary,
                                    icon = LeakIcons.Globe,
                                    compact = true,
                                )
                            }
                            if (webUi.token.isNotBlank()) {
                                LeakButton(
                                    text = if (showWebToken) "Hide token" else "Show token",
                                    onClick = { showWebToken = !showWebToken },
                                    style = LeakButtonStyle.Ghost,
                                    icon = if (showWebToken) LeakIcons.EyeOff else LeakIcons.Eye,
                                    compact = true,
                                )
                                LeakButton(
                                    text = if (copiedWebToken) "Copied" else "Copy token",
                                    onClick = {
                                        haptics()
                                        clipboard.setText(AnnotatedString(webUi.token))
                                        copiedWebToken = true
                                    },
                                    style = LeakButtonStyle.Secondary,
                                    icon = if (copiedWebToken) LeakIcons.Check else LeakIcons.Copy,
                                    compact = true,
                                )
                            }
                        }
                    }

                    // ----- Performance -----
                    SettingsSection(title = "Performance") {
                        SettingSwitch(
                            title = "Performance mode",
                            subtitle = "Turns off blur, snow, sparkles and shimmer; lights stay static. On by default on low-RAM devices.",
                            checked = settings.performanceMode,
                            onChange = onPerformance,
                        )
                        Text(
                            text = "With Performance mode on, glass panels use a flat #141414 surface and effects pause.",
                            style = MaterialTheme.typography.labelSmall,
                            color = LeakColors.Muted,
                        )
                    }

                    // ----- LeakCode Access -----
                    SettingsSection(title = "LeakCode Access") {
                        StatusLine("Access", "Local · unlocked on this device")
                        StatusLine("Account / payment", "none required")
                        StatusLine(
                            "Guard",
                            "${guard.strikes} strikes · ${guard.repairs} repairs · ${guard.lastDecision}",
                        )
                        SettingSwitch(
                            title = "LeakCode Access",
                            subtitle = "Local access is always on: auto-resume walls, rotate exits on 429, and continue long answers. No account, no subscription, no payment.",
                            checked = unlimited.master,
                            onChange = { onUnlimited(unlimited.copy(master = it)) },
                        )
                        SettingSwitch(
                            title = "Auto-resume after a wall",
                            subtitle = "Clear lockout state, rotate the exit, back off on the wall ladder, then send continue.",
                            checked = unlimited.autoResume,
                            onChange = { onUnlimited(unlimited.copy(autoResume = it)) },
                            enabled = unlimited.master,
                        )
                        SettingSwitch(
                            title = "Rotate exit on usage wall",
                            subtitle = "Route provider calls through the local lane and rotate on 429 or free usage limit.",
                            checked = unlimited.rotateOnLimit,
                            onChange = { onUnlimited(unlimited.copy(rotateOnLimit = it)) },
                            enabled = unlimited.master,
                        )
                        SettingSwitch(
                            title = "Fresh WARP identity first",
                            subtitle = "Register a new Cloudflare WARP peer, bring up WireGuard for the lane UID only, then prove the exit.",
                            checked = unlimited.freshWarp,
                            onChange = { onUnlimited(unlimited.copy(freshWarp = it)) },
                            enabled = unlimited.master && unlimited.rotateOnLimit,
                        )
                        SettingSwitch(
                            title = "Shield (strict Protect)",
                            subtitle = "Include the aggressive Transsion performance disable step when running Protect.",
                            checked = unlimited.shield,
                            onChange = { onUnlimited(unlimited.copy(shield = it)) },
                            enabled = unlimited.master,
                        )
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
                            LeakTextField(
                                value = customProxyText,
                                onValueChange = { customProxyText = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = "Custom proxy host:port",
                                singleLine = true,
                                enabled = unlimited.master,
                            )
                            LeakButton(
                                text = "Save custom proxy",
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

                    // ----- Engine & recovery -----
                    SettingsSection(title = "Engine & recovery") {
                        Text(
                            text = if (connection.busy) {
                                "Working…"
                            } else {
                                connection.message.ifBlank {
                                    "Lane companion, fallback Termux, WARP tunnel and Shizuku status"
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (connection.message.isNotBlank() && !connection.busy) {
                                LeakColors.Text
                            } else {
                                LeakColors.Muted
                            },
                        )
                        StatusLine(
                            "Lane",
                            if (connection.laneOk) {
                                "running on 127.0.0.1:41988 · ${connection.laneMode}/${connection.laneScope}"
                            } else {
                                "offline"
                            },
                        )
                        StatusLine("Exit", connection.exitIp ?: "direct / not measured")
                        StatusLine("WARP tunnel", if (connection.warpTunnelUp) "up (lane UID only)" else "down")
                        StatusLine("VPN consent", if (connection.vpnConsent) "granted" else "not granted")
                        StatusLine(
                            "Lane companion",
                            when {
                                connection.companionAvailable -> "installed (preferred)"
                                connection.companionInstalled -> "installed, signature permission missing"
                                else -> "not installed"
                            },
                        )
                        StatusLine("Termux fallback", if (connection.termuxInstalled) "installed" else "not installed")
                        StatusLine("RUN_COMMAND permission", if (connection.termuxPermission) "granted" else "not granted")
                        StatusLine("Shizuku", connection.shizuku.ifBlank { "checking…" })

                        SectionLabel(text = "Lane pairing")
                        ActionRow {
                            LeakButton(
                                text = "1. Install lane companion",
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
                                text = "Start / restart lane",
                                onClick = onStartLane,
                                enabled = !connection.busy,
                                style = LeakButtonStyle.Primary,
                                icon = LeakIcons.RefreshCw,
                                compact = true,
                            )
                        }

                        SectionLabel(text = "Termux fallback")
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
                                onClick = onRefreshConnection,
                                enabled = !connection.busy,
                                style = LeakButtonStyle.Ghost,
                                icon = LeakIcons.RefreshCw,
                                compact = true,
                            )
                        }

                        SectionLabel(text = "Shizuku · Protect")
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
                        Text(
                            text = "The lane companion is a small same-signature app (dev.leakcode.lane) that runs the lane in its own UID so WARP can include it while LeakCode's own sockets stay direct. Embedded Termux remains the fallback; uninstall any other Termux before installing it. Protect needs Shizuku running; it disables Transsion killers and whitelists LeakCode and the lane.",
                            style = MaterialTheme.typography.labelSmall,
                            color = LeakColors.Muted,
                        )
                        Text(
                            text = "Allow WARP VPN opens Android's own system 'Connection request' dialog. LeakCode uses that VPN permission only to build a Cloudflare WARP tunnel for the lane (exit rotation); your own provider calls stay direct and chat works without it. If the system dialog does not appear, open Android VPN settings and allow LeakCode there.",
                            style = MaterialTheme.typography.labelSmall,
                            color = LeakColors.Muted,
                        )
                    }

                    // ----- About -----
                    SettingsSection(title = "About") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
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
                        )
                        SectionLabel(text = "Updates")
                        Text(
                            text = updateState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (updateState.available) LeakColors.RedText else LeakColors.Muted,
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
                                onClick = { runCatching { uriHandler.openUri(updateState.releaseUrl) } },
                                style = LeakButtonStyle.Secondary,
                                icon = LeakIcons.ExternalLink,
                                compact = true,
                            )
                        }
                        Text(
                            text = "Updates are checked from github.com/larplaw/LeakCode releases only. LeakCode never downloads or installs an APK automatically.",
                            style = MaterialTheme.typography.labelSmall,
                            color = LeakColors.Muted,
                        )
                        SectionLabel(text = "Credits")
                        Text(
                            text = "App: @smugglingbitcoins (Discord) · @larplaw (GitHub)",
                            style = MaterialTheme.typography.bodySmall,
                            color = LeakColors.Text,
                        )
                        Text(
                            text = "Engine ideas (MIT): jeko, Richard-NDC, S1lent — opencode-infinite\nUX inspired by ZappCode (@urzappy)",
                            style = MaterialTheme.typography.bodySmall,
                            color = LeakColors.Muted,
                        )
                        Text(
                            text = "Bundled open-source: JetBrains Mono (SIL OFL 1.1), Lucide icons (ISC), Haze (Apache-2.0). Licenses are bundled in the app assets.",
                            style = MaterialTheme.typography.labelSmall,
                            color = LeakColors.Muted,
                        )
                        Text(
                            text = "Built-in Free models run on a keyless inference endpoint; BYOK endpoints are optional. LeakCode rotates providers and exits, never identities. It ships no keys.",
                            style = MaterialTheme.typography.labelSmall,
                            color = LeakColors.Muted,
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

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(LeakRadius)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LeakColors.Surface)
            .glassBorder(cornerRadius = LeakRadius, strokeWidth = 1.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(14.dp)
                    .background(LeakColors.Red, RoundedCornerShape(2.dp)),
            )
            SectionLabel(text = title)
        }
        content()
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = LeakTapTarget)
            .alpha(if (enabled) 1f else 0.5f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = LeakColors.Text,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = LeakColors.Muted,
            )
        }
        LeakSwitch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

private data class ChoiceOption(val value: String, val label: String)

@Composable
private fun ChoiceRow(
    label: String,
    options: List<ChoiceOption>,
    selected: String,
    onSelect: (String) -> Unit,
    enabled: Boolean = true,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = LeakColors.Muted,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { option ->
                val isSelected = option.value.equals(selected, ignoreCase = true)
                ChoiceChip(
                    label = option.label,
                    selected = isSelected,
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
    val haptic = rememberTapHaptic()
    val shape = RoundedCornerShape(LeakRadiusRow)
    Row(
        modifier = Modifier
            .heightIn(min = LeakTapTarget)
            .clip(shape)
            .background(if (selected) LeakColors.RedTint else LeakColors.SurfaceRaised, shape)
            .border(
                width = 1.dp,
                color = if (selected) LeakColors.Red.copy(alpha = 0.6f) else LeakColors.Border,
                shape = shape,
            )
            .clickable(enabled = enabled) {
                haptic()
                onClick()
            }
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
    val shape = RoundedCornerShape(LeakRadiusRow)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LeakColors.SurfaceRaised)
            .glassBorder(cornerRadius = LeakRadiusRow, strokeWidth = 1.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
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
                    text = "PRIMARY",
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
            modifier = Modifier.fillMaxWidth(),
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
            .heightIn(min = LeakTapTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                    modifier = Modifier.weight(1f),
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
            .heightIn(min = 32.dp),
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
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = LeakColors.Muted,
            modifier = Modifier.weight(0.42f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = LeakColors.Text,
            modifier = Modifier.weight(0.58f),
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
