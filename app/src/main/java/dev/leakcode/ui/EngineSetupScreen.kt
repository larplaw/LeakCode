@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.leakcode.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.leakcode.core.egress.EngineGate
import dev.leakcode.core.egress.TermuxScripts
import dev.leakcode.core.shizuku.ShizukuShell
import dev.leakcode.ui.chat.ChatViewModel
import dev.leakcode.ui.theme.LeakButton
import dev.leakcode.ui.theme.LeakButtonStyle
import dev.leakcode.ui.theme.LeakColors
import dev.leakcode.ui.theme.LeakIcon
import dev.leakcode.ui.theme.LeakIcons
import dev.leakcode.ui.theme.LeakRadius
import dev.leakcode.ui.theme.LeakSpinner
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.LeakWordmark
import dev.leakcode.ui.theme.SectionLabel
import dev.leakcode.ui.theme.glassBorder
import dev.leakcode.ui.theme.leakBackdrop
import kotlinx.coroutines.delay

/**
 * Shown after the standard-user card while the saved engine state is probed.
 */
@Composable
fun EngineSplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .leakBackdrop()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(LeakColors.Red, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                LeakIcon(
                    icon = LeakIcons.Terminal,
                    contentDescription = null,
                    tint = LeakColors.White,
                    size = 28.dp,
                )
            }
            Spacer(Modifier.height(16.dp))
            LeakWordmark(size = 34.sp)
            Spacer(Modifier.height(18.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LeakSpinner(
                    tint = LeakColors.Red,
                    size = 16.dp,
                    contentDescription = "Starting the engine",
                )
                Text(
                    text = "Starting the engine",
                    style = MaterialTheme.typography.bodySmall,
                    color = LeakColors.Muted,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Optional first-run engine setup. Chat is always one tap away: the lane
 * companion, embedded Termux fallback, Shizuku Protect and WARP VPN consent
 * are all optional best-effort steps and can be finished later in Settings.
 * Nothing here blocks chat, and Shizuku is never required.
 */
@Composable
fun EngineSetupScreen(
    connection: ChatViewModel.ConnectionStatus,
    unlimited: ChatViewModel.UnlimitedSettings,
    onRefresh: () -> Unit,
    onInstallTermux: () -> Unit,
    onEnableExternalApps: () -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onRequestVpnConsent: () -> Unit,
    onStartEngine: () -> Unit,
    onShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onGetShizuku: () -> Unit,
    onProtect: () -> Unit,
    onOpenChat: () -> Unit,
    onInstallCompanion: () -> Unit = {},
    onOpenVpnSettings: () -> Unit = {},
) {
    val companionAvailable = connection.companionAvailable
    val lanePaired = companionAvailable || (connection.termuxInstalled && connection.termuxPermission)
    val needsVpn = EngineGate.needsVpn(
        unlimited.master,
        unlimited.rotateOnLimit,
        unlimited.egressMode,
    )
    val shizukuReady = connection.shizukuState == ShizukuShell.State.READY.name

    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
                onRefresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1500)
            onRefresh()
        }
    }

    var elapsed by remember { mutableStateOf(0) }
    LaunchedEffect(connection.busy, connection.engineReady) {
        elapsed = 0
        if (connection.busy && !connection.engineReady) {
            while (true) {
                delay(1000)
                elapsed++
            }
        }
    }

    // Start or retry the optional lane when lane pairing is done and any
    // needed VPN consent is present. Nothing here blocks opening chat.
    val canStart = lanePaired &&
        (!needsVpn || connection.vpnConsent) &&
        !connection.laneOk
    val startKey = "$resumeTick:$companionAvailable:${connection.termuxInstalled}:${connection.termuxPermission}:${connection.vpnConsent}"
    var lastStartKey by remember { mutableStateOf("") }
    LaunchedEffect(
        resumeTick,
        connection.checked,
        companionAvailable,
        connection.termuxInstalled,
        connection.termuxPermission,
        connection.vpnConsent,
        connection.laneOk,
        connection.busy,
        connection.engineReady,
    ) {
        if (canStart && !connection.busy && !connection.engineReady && lastStartKey != startKey) {
            lastStartKey = startKey
            onStartEngine()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .leakBackdrop()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(LeakColors.Red, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    LeakIcon(
                        icon = LeakIcons.Terminal,
                        contentDescription = null,
                        tint = LeakColors.White,
                        size = 22.dp,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    LeakWordmark(size = 28.sp)
                    Text(
                        text = "your models, your rotation, one phone",
                        style = MaterialTheme.typography.labelSmall,
                        color = LeakColors.Muted,
                    )
                }
            }

            EngineCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (connection.busy) {
                        LeakSpinner(
                            tint = LeakColors.Red,
                            size = 20.dp,
                            contentDescription = "Starting the engine",
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(
                                    if (connection.engineReady) LeakColors.Success else LeakColors.Muted,
                                    CircleShape,
                                ),
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                connection.engineReady -> "Engine ready"
                                connection.busy -> "Starting the engine"
                                else -> "Engine not running"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = LeakColors.Text,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = when {
                                connection.engineReady -> {
                                    val exit = connection.exitIp?.let { "exit $it" } ?: "exit proven"
                                    val mode = connection.laneMode.ifBlank { "lane" }
                                    "Lane 127.0.0.1:${TermuxScripts.LANE_PORT} · $mode · $exit"
                                }
                                connection.busy -> "Starting the engine ${elapsed}s"
                                else -> "Optional. Chat works directly without it."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = LeakColors.Muted,
                        )
                    }
                }
            }

            EngineCard {
                SectionLabel(text = "Optional engine setup")
                Text(
                    text = "Chat works right away through your selected provider. Pairing the lane enables exit rotation; Shizuku Protect is optional and only helps keep the app alive in the background. Skip now and finish later in Settings > Engine & recovery.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LeakColors.Muted,
                )
                Spacer(Modifier.height(2.dp))

                SetupStep(
                    number = 1,
                    title = "Install lane companion",
                    detail = when {
                        companionAvailable ->
                            "Companion lane is installed and signature-authorized (dev.leakcode.lane)."
                        connection.companionInstalled ->
                            "Companion is installed but its signature permission is missing. Reinstall LeakCode and the companion from the same signed release."
                        else ->
                            "Bundled small APK. The companion runs the lane in its own UID so WARP can cover it while LeakCode's sockets stay direct."
                    },
                    done = companionAvailable,
                    actionLabel = if (companionAvailable) null else {
                        if (connection.busy) "Unpacking…" else "Install lane companion"
                    },
                    actionEnabled = !connection.busy,
                    onAction = onInstallCompanion,
                )

                if (!companionAvailable) {
                    SetupStep(
                        number = 1,
                        title = "Fallback: embedded Termux",
                        detail = if (connection.termuxInstalled) {
                            "Embedded universal Termux is installed."
                        } else {
                            "Optional full Termux APK (113.9 MB, SHA-256 checked) if the companion cannot be installed. Uninstall any other Termux first."
                        },
                        done = connection.termuxInstalled,
                        actionLabel = if (connection.termuxInstalled) null else {
                            if (connection.busy) "Unpacking…" else "Install Termux fallback"
                        },
                        actionEnabled = !connection.busy,
                        onAction = onInstallTermux,
                    )
                }

                SetupStep(
                    number = 2,
                    title = "Allow lane pairing",
                    detail = when {
                        companionAvailable ->
                            "Handled by the companion lane; Termux is not needed."
                        connection.termuxPermission ->
                            "RUN_COMMAND permission granted."
                        else ->
                            "Termux only accepts commands from another app after one Android permission. The dialog appears once."
                    },
                    done = lanePaired,
                    actionLabel = if (lanePaired || !connection.termuxInstalled) null else "Allow",
                    actionEnabled = !connection.busy,
                    onAction = onRequestTermuxPermission,
                )

                SetupStep(
                    number = 3,
                    title = "Start the lane",
                    detail = when {
                        connection.laneOk ->
                            "The lane is running on 127.0.0.1:41988."
                        companionAvailable ->
                            "The companion starts automatically once VPN consent (when needed) is granted."
                        else ->
                            "Copies allow-external-apps=true and opens Termux. Paste it, press enter, then come back. The engine starts automatically."
                    },
                    done = connection.laneOk,
                    actionLabel = if (connection.laneOk || companionAvailable || !connection.termuxPermission) null else "Copy & open Termux",
                    actionEnabled = !connection.busy,
                    onAction = onEnableExternalApps,
                )

                val shizukuDetail = when {
                    connection.shizukuState == ShizukuShell.State.NO_SHIZUKU.name ->
                        "Optional. Shizuku is not installed. Install it only if you want Protect's background keep-alive; chat does not need it."
                    connection.shizukuState == ShizukuShell.State.SERVER_DOWN.name ->
                        "Optional. Shizuku is installed but its server is not running. Start it only if you want Protect."
                    connection.shizukuState == ShizukuShell.State.NO_PERMISSION.name ->
                        "Optional. Shizuku is running. Allow LeakCode once only if you want Protect."
                    shizukuReady && connection.protectApplied ->
                        if (connection.protectSummary.isNotBlank()) {
                            "Protect applied: ${connection.protectSummary}"
                        } else {
                            "Protect applied. LeakCode and the lane stay alive in the background."
                        }
                    shizukuReady ->
                        "Optional. Shizuku is ready. Apply Protect to whitelist LeakCode and the lane engine and turn off Transsion power killers (RMS only with Shield)."
                    else -> connection.shizuku.ifBlank { "Checking Shizuku…" }
                }
                val shizukuAction: Pair<String, () -> Unit>? = when {
                    connection.shizukuState == ShizukuShell.State.NO_SHIZUKU.name -> "Get Shizuku" to onGetShizuku
                    connection.shizukuState == ShizukuShell.State.SERVER_DOWN.name -> "Open Shizuku" to onOpenShizuku
                    connection.shizukuState == ShizukuShell.State.NO_PERMISSION.name -> "Allow Shizuku" to onShizukuPermission
                    shizukuReady && !connection.protectApplied -> "Apply Protect" to onProtect
                    else -> null
                }
                SetupStep(
                    number = 4,
                    title = "Shizuku Protect (optional)",
                    detail = shizukuDetail,
                    done = shizukuReady && connection.protectApplied,
                    actionLabel = shizukuAction?.first,
                    actionEnabled = !connection.busy,
                    onAction = shizukuAction?.second,
                )

                if (needsVpn) {
                    SetupStep(
                        number = 5,
                        title = "Allow WARP VPN (for rotation)",
                        detail = if (connection.vpnConsent) {
                            "VPN consent granted. Fresh Cloudflare WARP tunnels cover the lane UID only and are proved through the lane before use."
                        } else {
                            "Required only for WARP exit rotation. The button opens Android's system VPN 'Connection request' dialog; tap OK to allow LeakCode's WARP tunnel for the lane UID only. Chat works without it."
                        },
                        done = connection.vpnConsent,
                        actionLabel = if (connection.vpnConsent) null else "Allow WARP VPN (system prompt)",
                        actionEnabled = !connection.busy,
                        onAction = onRequestVpnConsent,
                        secondaryActionLabel = if (connection.vpnConsent) null else "Open VPN settings",
                        onSecondaryAction = onOpenVpnSettings,
                    )
                }
            }

            EngineCard {
                SectionLabel(text = "Engine")
                EngineStatusRow(
                    label = "Lane engine",
                    value = when {
                        companionAvailable -> "companion (preferred)"
                        connection.termuxInstalled && connection.termuxPermission -> "Termux fallback"
                        connection.termuxInstalled -> "Termux installed, permission needed"
                        connection.companionInstalled -> "companion permission missing"
                        else -> "not installed"
                    },
                )
                EngineStatusRow(
                    label = "Lane",
                    value = if (connection.laneOk) {
                        "running on 127.0.0.1:${TermuxScripts.LANE_PORT} · ${connection.laneMode}/${connection.laneScope}"
                    } else {
                        "offline"
                    },
                )
                EngineStatusRow(
                    label = "Exit",
                    value = connection.exitIp ?: "not proven yet",
                )
                EngineStatusRow(
                    label = "WARP tunnel",
                    value = if (connection.warpTunnelUp) "up (lane UID only)" else "down",
                )
                EngineStatusRow(
                    label = "Shizuku",
                    value = when {
                        shizukuReady && connection.protectApplied -> "paired, Protect applied"
                        shizukuReady -> "paired, Protect pending"
                        connection.shizukuState.isBlank() -> "checking"
                        else -> connection.shizukuState.lowercase().replace('_', ' ')
                    },
                )
                if (connection.message.isNotBlank()) {
                    Text(
                        text = connection.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = LeakColors.RedText,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LeakButton(
                        text = "Check again",
                        onClick = onRefresh,
                        enabled = !connection.busy,
                        style = LeakButtonStyle.Secondary,
                        icon = LeakIcons.RefreshCw,
                        modifier = Modifier.weight(1f),
                        compact = true,
                    )
                    LeakButton(
                        text = if (connection.busy) "Working…" else "Start / restart engine",
                        onClick = onStartEngine,
                        enabled = lanePaired &&
                            (!needsVpn || connection.vpnConsent) &&
                            !connection.busy,
                        style = LeakButtonStyle.Primary,
                        modifier = Modifier.weight(1f),
                        compact = true,
                    )
                }
            }

            LeakButton(
                text = if (connection.engineReady) {
                    "Continue to chat"
                } else {
                    "Continue to chat without engine"
                },
                onClick = onOpenChat,
                style = LeakButtonStyle.Primary,
                icon = LeakIcons.ArrowRight,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = LeakTapTarget),
            )

            if (!connection.engineReady) {
                Text(
                    text = "Skipping is safe. Chat uses your selected provider directly and you can pair the optional engine any time from Settings.",
                    style = MaterialTheme.typography.labelSmall,
                    color = LeakColors.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun EngineCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(LeakRadius)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LeakColors.Surface)
            .glassBorder(cornerRadius = LeakRadius)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
private fun SetupStep(
    number: Int,
    title: String,
    detail: String,
    done: Boolean,
    actionLabel: String?,
    actionEnabled: Boolean,
    onAction: (() -> Unit)?,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .background(
                    if (done) LeakColors.Red else LeakColors.SurfaceRaised,
                    CircleShape,
                )
                .then(
                    if (done) {
                        Modifier
                    } else {
                        Modifier.border(1.dp, LeakColors.Border, CircleShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (done) {
                LeakIcon(
                    icon = LeakIcons.Check,
                    contentDescription = "Done",
                    tint = LeakColors.White,
                    size = 14.dp,
                )
            } else {
                Text(
                    text = number.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = LeakColors.Text,
                )
            }
        }
        Spacer(Modifier.size(10.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (done) LeakColors.RedText else LeakColors.Text,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = LeakColors.Muted,
            )
            if ((actionLabel != null && onAction != null) || (secondaryActionLabel != null && onSecondaryAction != null)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (actionLabel != null && onAction != null) {
                        LeakButton(
                            text = actionLabel,
                            onClick = onAction,
                            enabled = actionEnabled,
                            style = LeakButtonStyle.Secondary,
                            compact = true,
                        )
                    }
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        LeakButton(
                            text = secondaryActionLabel,
                            onClick = onSecondaryAction,
                            enabled = actionEnabled,
                            style = LeakButtonStyle.Ghost,
                            compact = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineStatusRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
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
            textAlign = TextAlign.End,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.6f),
        )
    }
}
