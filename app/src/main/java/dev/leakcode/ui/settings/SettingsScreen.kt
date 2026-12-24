package dev.leakcode.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.leakcode.core.egress.EgressMode
import dev.leakcode.core.provider.FreeModels
import dev.leakcode.core.provider.ProviderProfile
import dev.leakcode.ui.chat.ChatViewModel
import dev.leakcode.ui.chat.ProviderDialog
import dev.leakcode.ui.theme.GlassTextField
import dev.leakcode.ui.theme.LeakRadius
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.glassBorder

/** The Settings tab: effects, OpenCode Unlimited recovery, embedding, providers, credits. */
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
    onShizukuPermission: () -> Unit = {},
    onOpenShizuku: () -> Unit = {},
    onProtect: () -> Unit = {},
    onClearLockout: () -> Unit = {},
    onRotateNow: () -> Unit = {},
) {
    var editing by remember { mutableStateOf<ProviderProfile?>(null) }
    var adding by remember { mutableStateOf(false) }
    var customProxyText by remember(unlimited.customProxy) { mutableStateOf(unlimited.customProxy) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "Settings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onBackground,
        )

        SettingsCard(title = "Performance") {
            SettingSwitch(
                title = "Performance mode",
                subtitle = "Turns off shine, snow, sparkles and shimmer; lights stay static. On by default on low-RAM devices.",
                checked = settings.performanceMode,
                onChange = onPerformance,
            )
        }

        SettingsCard(title = "OpenCode Unlimited") {
            SettingSwitch(
                title = "OpenCode Unlimited",
                subtitle = "Auto-resume walls, rotate exits on 429, and keep long answers going across token limits",
                checked = unlimited.master,
                onChange = { onUnlimited(unlimited.copy(master = it)) },
            )
            SettingSwitch(
                title = "Auto-continue on output limit",
                subtitle = "When finish_reason is length, send continue automatically (up to 4 times)",
                checked = unlimited.autoContinue,
                onChange = { onUnlimited(unlimited.copy(autoContinue = it)) },
                enabled = unlimited.master,
            )
            SettingSwitch(
                title = "Auto-resume after a wall",
                subtitle = "Clear lockout state, rotate the exit, back off on the wall ladder, then send continue",
                checked = unlimited.autoResume,
                onChange = { onUnlimited(unlimited.copy(autoResume = it)) },
                enabled = unlimited.master,
            )
            SettingSwitch(
                title = "Rotate exit on usage wall",
                subtitle = "Route provider calls through the Termux lane and rotate on 429 or free usage limit",
                checked = unlimited.rotateOnLimit,
                onChange = { onUnlimited(unlimited.copy(rotateOnLimit = it)) },
                enabled = unlimited.master,
            )
            SettingSwitch(
                title = "Fresh WARP identity first",
                subtitle = "Register a new Cloudflare WARP peer, bring up WireGuard for Termux only, then prove the exit",
                checked = unlimited.freshWarp,
                onChange = { onUnlimited(unlimited.copy(freshWarp = it)) },
                enabled = unlimited.master && unlimited.rotateOnLimit,
            )
            SettingSwitch(
                title = "Shield (strict Protect)",
                subtitle = "Include the aggressive Transsion performance disable step when running Protect",
                checked = unlimited.shield,
                onChange = { onUnlimited(unlimited.copy(shield = it)) },
                enabled = unlimited.master,
            )
            Text(
                "EGRESS MODE",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(
                    EgressMode.MODE_WARP,
                    EgressMode.MODE_TOR,
                    EgressMode.MODE_CUSTOM,
                    EgressMode.MODE_CLEAN,
                ).forEach { mode ->
                    val selected = unlimited.egressMode.equals(mode, ignoreCase = true)
                    TextButton(
                        onClick = { onUnlimited(unlimited.copy(egressMode = mode)) },
                        enabled = unlimited.master,
                        modifier = Modifier.heightIn(min = LeakTapTarget),
                    ) {
                        Text(
                            if (selected) "[$mode]" else mode,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
            if (unlimited.egressMode.equals(EgressMode.MODE_CUSTOM, ignoreCase = true)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(EgressMode.TYPE_SOCKS5, EgressMode.TYPE_HTTP).forEach { type ->
                        val selected = unlimited.customType.equals(type, ignoreCase = true)
                        TextButton(
                            onClick = { onUnlimited(unlimited.copy(customType = type)) },
                            enabled = unlimited.master,
                            modifier = Modifier.heightIn(min = LeakTapTarget),
                        ) {
                            Text(
                                if (selected) "[$type]" else type,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                GlassTextField(
                    value = customProxyText,
                    onValueChange = { customProxyText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = "Custom proxy host:port",
                    singleLine = true,
                    enabled = unlimited.master,
                )
                TextButton(
                    onClick = { onUnlimited(unlimited.copy(customProxy = customProxyText.trim(), egressMode = EgressMode.MODE_CUSTOM)) },
                    enabled = unlimited.master && customProxyText.isNotBlank(),
                    modifier = Modifier.heightIn(min = LeakTapTarget),
                ) {
                    Text("Save custom proxy", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(
                    onClick = onRotateNow,
                    enabled = !connection.busy,
                    modifier = Modifier.heightIn(min = LeakTapTarget),
                ) {
                    Text("Rotate exit now", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
                TextButton(
                    onClick = onClearLockout,
                    modifier = Modifier.heightIn(min = LeakTapTarget),
                ) {
                    Text("Clear lockout", color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        SettingsCard(title = "Connection & recovery") {
            Text(
                if (connection.busy) "Working…" else (connection.message.ifBlank { "Embedded Termux lane, WARP tunnel and Shizuku status" }),
                style = MaterialTheme.typography.bodySmall,
                color = if (connection.message.isNotBlank() && !connection.busy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StatusLine("Lane", if (connection.laneOk) "running on 127.0.0.1:41988 · ${connection.laneMode}/${connection.laneScope}" else "offline")
            StatusLine("Exit", connection.exitIp ?: "direct / not measured")
            StatusLine("WARP tunnel", if (connection.warpTunnelUp) "up (Termux only)" else "down")
            StatusLine("VPN consent", if (connection.vpnConsent) "granted" else "not granted")
            StatusLine("Termux", if (connection.termuxInstalled) "installed" else "not installed")
            StatusLine("RUN_COMMAND permission", if (connection.termuxPermission) "granted" else "not granted")
            Text(
                "Shizuku: ${connection.shizuku.ifBlank { "checking…" }}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "SETUP",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            ActionRow {
                TextButton(onClick = onInstallTermux, enabled = !connection.busy, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                    Text("1. Install Termux", color = MaterialTheme.colorScheme.primary)
                }
                TextButton(onClick = onRequestTermuxPermission, enabled = !connection.busy, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                    Text("2. Allow relay", color = MaterialTheme.colorScheme.primary)
                }
                TextButton(onClick = onEnableExternalApps, enabled = !connection.busy, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                    Text("3. Enable external apps", color = MaterialTheme.colorScheme.primary)
                }
            }
            ActionRow {
                TextButton(onClick = onRequestVpnConsent, enabled = !connection.busy, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                    Text("Allow WARP VPN", color = MaterialTheme.colorScheme.primary)
                }
                TextButton(onClick = onStartLane, enabled = !connection.busy, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                    Text("Start / restart lane", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = onRefreshConnection, enabled = !connection.busy, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                    Text("Refresh", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                "SHIZUKU · PROTECT",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            ActionRow {
                TextButton(onClick = onShizukuPermission, enabled = !connection.busy, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                    Text("Allow Shizuku", color = MaterialTheme.colorScheme.primary)
                }
                TextButton(onClick = onOpenShizuku, enabled = !connection.busy, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                    Text("Open Shizuku", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onProtect, enabled = !connection.busy, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                    Text("Protect device", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            }
            Text(
                "Termux and the lane are embedded (no Play Store needed). If a different Termux is already installed, uninstall it before step 1. Protect needs Shizuku running; it disables Transsion killers and whitelists LeakCode and Termux.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SettingsCard(title = "Holiday") {
            SettingSwitch(
                title = "Holiday mode",
                subtitle = "Turns every seasonal effect on or off",
                checked = settings.holiday,
                onChange = onHoliday,
            )
            SettingSwitch(
                title = "Snow",
                subtitle = "Snowfall on empty chat, snowdrift on the input",
                checked = settings.snow && settings.holiday,
                onChange = onSnow,
                enabled = settings.holiday,
            )
            SettingSwitch(
                title = "Lights",
                subtitle = "String lights, thinking lights, status light",
                checked = settings.lights && settings.holiday,
                onChange = onLights,
                enabled = settings.holiday,
            )
            SettingSwitch(
                title = "Sounds",
                subtitle = "Soft chimes on send and finish",
                checked = settings.sounds && settings.holiday,
                onChange = onSounds,
                enabled = settings.holiday,
            )
            Text(
                "Effects also pause in the background and stop when the system asks for reduced motion.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SettingsCard(title = "Models & provider") {
            Text(
                "Built-in Free models work with no API key. Add BYOK or local OpenAI-compatible providers below; keys stay in Android Keystore-backed encrypted preferences on this device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = onOpenProvider,
                modifier = Modifier.heightIn(min = LeakTapTarget),
            ) {
                Text("Primary provider settings", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
            Text(
                "FAILOVER ORDER",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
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
            TextButton(
                onClick = { adding = true },
                modifier = Modifier.heightIn(min = LeakTapTarget),
            ) {
                Text("Add provider", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
            Text(
                "The primary provider serves new turns. On a 5xx or transport failure LeakCode fails over down this list; a 429 wall rotates the exit or holds per account.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SettingsCard(title = "About") {
            Text(
                "LeakCode",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "Your keys. Your providers. Your agent.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "App: @smugglingbitcoins (Discord) · @larplaw (GitHub)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "Engine ideas (MIT): jeko, Richard-NDC, S1lent — opencode-infinite\nUX inspired by ZappCode (@urzappy)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Built-in Free models run on OpenCode's keyless inference endpoint; BYOK endpoints are optional.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "LeakCode rotates providers and exits, never identities. It ships no keys.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
            .glassBorder(cornerRadius = LeakRadius, shine = false)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "${index + 1}. ${profile.name}",
                style = MaterialTheme.typography.bodyMedium,
                color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (primary) {
                Text(
                    "PRIMARY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Text(
            if (free) "Free · ${profile.modelId} · no key"
            else "${profile.baseUrl} · ${profile.modelId}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TextButton(onClick = onEdit, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                Text("Edit", color = MaterialTheme.colorScheme.primary)
            }
            if (index > 0) {
                TextButton(onClick = { onMove(profile.id, -1) }, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                    Text("Up", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (index < total - 1) {
                TextButton(onClick = { onMove(profile.id, 1) }, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                    Text("Down", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (index > 1) {
                TextButton(onClick = { onMove(profile.id, -index) }, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                    Text("Make primary", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (total > 1) {
                TextButton(onClick = { onRemove(profile.id) }, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                    Text("Remove", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ActionRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        content()
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .glassBorder(cornerRadius = LeakRadius, shine = false),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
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
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                },
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
