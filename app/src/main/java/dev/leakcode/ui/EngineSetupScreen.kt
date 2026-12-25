package dev.leakcode.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.leakcode.core.egress.EngineGate
import dev.leakcode.core.egress.TermuxScripts
import dev.leakcode.core.shizuku.ShizukuShell
import dev.leakcode.ui.chat.ChatViewModel
import dev.leakcode.ui.theme.LeakRadius
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.LocalPerformanceMode
import dev.leakcode.ui.theme.glassBorder
import kotlinx.coroutines.delay

/**
 * Shown after the standard-user card while the saved engine state is probed.
 * Mirrors ZappCode's "Starting the engine" splash.
 */
@Composable
fun EngineSplashScreen() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "LeakCode",
                    fontSize = 34.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(18.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.16f)),
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "Starting the engine",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * First-run pairing gate. Chat is not reachable until the embedded Termux
 * install is paired (RUN_COMMAND permission plus the one-line external-apps
 * setup), the lane is running and proven, Shizuku is allowed and Protect has
 * been applied, and WARP VPN consent is granted while WARP rotation is on.
 *
 * Every step auto-fires once when its prerequisite is met, re-checks on
 * resume, and can still be driven by its button. The engine start retries on
 * each resume after the Termux setup is done, so returning from Termux or the
 * VPN dialog continues the flow.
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
) {
    val performance = LocalPerformanceMode.current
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
    LaunchedEffect(connection.engineReady) {
        if (!connection.engineReady) {
            while (true) {
                delay(1000)
                elapsed++
            }
        }
    }

    // Stage the bundled lane companion once when the gate first opens.
    var autoCompanionFired by remember { mutableStateOf(false) }
    LaunchedEffect(connection.companionInstalled, connection.companionAvailable) {
        if (!companionAvailable && !connection.companionInstalled && !connection.busy && !autoCompanionFired) {
            autoCompanionFired = true
            onInstallCompanion()
        }
    }

    // Ask for Termux RUN_COMMAND permission once only when using the fallback.
    var autoPermissionFired by remember { mutableStateOf(false) }
    LaunchedEffect(companionAvailable, connection.termuxInstalled, connection.termuxPermission) {
        if (!companionAvailable && connection.termuxInstalled && !connection.termuxPermission && !autoPermissionFired) {
            autoPermissionFired = true
            onRequestTermuxPermission()
        }
    }

    // Start or retry the engine when lane pairing is done and VPN is allowed.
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

    // Prompt Shizuku permission once per resume when the server is already up.
    val shizukuKey = "$resumeTick:${connection.shizukuState}"
    var lastShizukuKey by remember { mutableStateOf("") }
    LaunchedEffect(resumeTick, connection.shizukuState, connection.busy) {
        if (connection.shizukuState == ShizukuShell.State.NO_PERMISSION.name &&
            !connection.busy &&
            lastShizukuKey != shizukuKey
        ) {
            lastShizukuKey = shizukuKey
            onShizukuPermission()
        }
    }

    // Apply Protect automatically once Shizuku is granted.
    val protectKey = "$resumeTick:${connection.shizukuState}:${connection.protectApplied}"
    var lastProtectKey by remember { mutableStateOf("") }
    LaunchedEffect(resumeTick, connection.shizukuState, connection.protectApplied, connection.busy) {
        if (shizukuReady && !connection.protectApplied && !connection.busy &&
            lastProtectKey != protectKey
        ) {
            lastProtectKey = protectKey
            onProtect()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "LeakCode",
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "your models, your rotation, one phone",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassBorder(cornerRadius = LeakRadius, shine = !performance),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (connection.busy || !connection.engineReady) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(Color.White, CircleShape),
                        )
                    }
                    Spacer(Modifier.size(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                connection.engineReady -> "Engine ready"
                                connection.busy -> "Starting the engine"
                                else -> "Engine starting"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (connection.engineReady) {
                                val exit = connection.exitIp?.let { "exit $it" } ?: "exit proven"
                                val mode = connection.laneMode.ifBlank { "lane" }
                                "Lane 127.0.0.1:${TermuxScripts.LANE_PORT} · $mode · $exit"
                            } else {
                                "Starting the engine ${elapsed}s"
                            },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassBorder(cornerRadius = LeakRadius, shine = !performance),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "PAIR LANE & SHIZUKU",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Two pairings, once, before chat. LeakCode runs its lane in a small same-signature companion app (with embedded Termux as fallback) and asks Shizuku to keep both alive, so Free models, rotation and auto-resume work from the first message.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))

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
                            "Shizuku is not installed. Install it once, start its server, then come back. LeakCode never bundles Shizuku."
                        connection.shizukuState == ShizukuShell.State.SERVER_DOWN.name ->
                            "Shizuku is installed but its server is not running. Open Shizuku and start it, then come back."
                        connection.shizukuState == ShizukuShell.State.NO_PERMISSION.name ->
                            "Shizuku is running. Allow LeakCode once."
                        shizukuReady && connection.protectApplied ->
                            if (connection.protectSummary.isNotBlank()) {
                                "Protect applied: ${connection.protectSummary}"
                            } else {
                                "Protect applied. LeakCode and the lane stay alive in the background."
                            }
                        shizukuReady ->
                            "Shizuku is ready. Protect whitelists LeakCode and the lane engine and turns off Transsion power killers (RMS only with Shield)."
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
                        title = "Pair Shizuku and Protect",
                        detail = shizukuDetail,
                        done = shizukuReady && connection.protectApplied,
                        actionLabel = shizukuAction?.first,
                        actionEnabled = !connection.busy,
                        onAction = shizukuAction?.second,
                    )

                    if (needsVpn) {
                        SetupStep(
                            number = 5,
                            title = "Allow WARP VPN",
                            detail = if (connection.vpnConsent) {
                                "VPN consent granted. Fresh Cloudflare WARP tunnels cover the lane UID only and are proved through the lane before use."
                            } else {
                                "Android asks once. LeakCode builds fresh Cloudflare WARP identities for the lane UID only; old registrations are deleted after the new exit is proved."
                            },
                            done = connection.vpnConsent,
                            actionLabel = if (connection.vpnConsent) null else "Allow WARP VPN",
                            actionEnabled = !connection.busy,
                            onAction = onRequestVpnConsent,
                        )
                    }
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassBorder(cornerRadius = LeakRadius, shine = !performance),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "ENGINE",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.primary,
                    )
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
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = onRefresh,
                            enabled = !connection.busy,
                            modifier = Modifier.heightIn(min = LeakTapTarget),
                        ) {
                            Text("Check again", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = onStartEngine,
                            enabled = lanePaired &&
                                (!needsVpn || connection.vpnConsent) &&
                                !connection.busy,
                            modifier = Modifier.heightIn(min = LeakTapTarget),
                        ) {
                            Text(
                                if (connection.busy) "Working…" else "Start / restart engine",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onOpenChat,
                enabled = connection.engineReady,
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = LeakTapTarget)
                    .glassBorder(cornerRadius = LeakRadius, shine = !performance),
            ) {
                Text(
                    text = if (connection.engineReady) {
                        "Continue to chat"
                    } else {
                        "Pair the lane and Shizuku to continue"
                    },
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (!connection.engineReady) {
                Text(
                    text = "Chat unlocks after the lane, WARP VPN and Shizuku Protect are all paired. That is what keeps Free models, rotation and auto-resume working.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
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
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .background(
                    if (done) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.08f),
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (done) "✓" else number.toString(),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (done) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.size(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    enabled = actionEnabled,
                    modifier = Modifier.heightIn(min = LeakTapTarget),
                ) {
                    Text(
                        text = actionLabel,
                        color = if (actionEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = FontWeight.SemiBold,
                    )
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
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
        )
    }
}
