package dev.leakcode.ui.settings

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.leakcode.ui.chat.ChatViewModel
import dev.leakcode.ui.theme.LeakRadius
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.glassBorder

/** The Settings tab: holiday switches, provider entry point, credits. */
@Composable
fun SettingsScreen(
    settings: ChatViewModel.UiSettings,
    onHoliday: (Boolean) -> Unit,
    onSnow: (Boolean) -> Unit,
    onLights: (Boolean) -> Unit,
    onSounds: (Boolean) -> Unit,
    onPerformance: (Boolean) -> Unit,
    onOpenProvider: () -> Unit,
) {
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
                "Built-in Free models work with no API key. Or connect your own OpenAI-compatible endpoint; keys stay in Android Keystore-backed encrypted preferences on this device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = onOpenProvider,
                modifier = Modifier.heightIn(min = LeakTapTarget),
            ) {
                Text("Provider settings", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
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
                "LeakCode rotates providers, never identities. It ships no keys.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
