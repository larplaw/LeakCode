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
import dev.leakcode.core.provider.FreeModels
import dev.leakcode.core.provider.ProviderProfile
import dev.leakcode.ui.chat.ChatViewModel
import dev.leakcode.ui.chat.ProviderDialog
import dev.leakcode.ui.theme.LeakRadius
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.glassBorder

/** The Settings tab: effects, provider/failover order, and credits. */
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
) {
    var editing by remember { mutableStateOf<ProviderProfile?>(null) }
    var adding by remember { mutableStateOf(false) }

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
