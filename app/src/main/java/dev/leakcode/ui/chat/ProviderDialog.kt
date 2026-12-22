package dev.leakcode.ui.chat

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.unit.dp
import dev.leakcode.core.provider.FreeModels
import dev.leakcode.core.provider.OpenAiCompatAdapter
import dev.leakcode.core.provider.ProviderProfiles
import dev.leakcode.ui.theme.GlassTextField
import dev.leakcode.ui.theme.LeakRadius
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.glassBorder

/**
 * Add/edit one provider profile. Shared by the primary-provider dialog in Chat
 * and the provider/failover list in Settings. Presets cover the built-in
 * keyless Free endpoint and every curated BYOK base URL; Base URL and Model ID
 * remain free-text for custom/self-hosted OpenAI-compatible servers.
 */
@Composable
fun ProviderDialog(
    title: String,
    initialName: String,
    initialBaseUrl: String,
    initialModelId: String,
    initialApiKey: String,
    showName: Boolean,
    rotationOn: Boolean? = null,
    onRotationChange: (Boolean) -> Unit = {},
    showCredits: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (name: String, baseUrl: String, modelId: String, apiKey: String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var base by remember { mutableStateOf(initialBaseUrl) }
    var model by remember { mutableStateOf(initialModelId) }
    var key by remember { mutableStateOf(initialApiKey) }
    val freeMode = FreeModels.isFreeBase(base)
    val curated = OpenAiCompatAdapter.curatedModelsFor(base)

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.glassBorder(cornerRadius = LeakRadius, shine = false),
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title, color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (freeMode) {
                        "Built-in Free endpoint — no API key required. Everything works out of the box."
                    } else {
                        "OpenAI-compatible endpoint. The API key is optional for local servers and stays in Android Keystore-backed encrypted preferences on this device."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Presets",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            base = FreeModels.BASE_URL
                            model = FreeModels.DEFAULT_MODEL
                            key = ""
                        },
                        modifier = Modifier.heightIn(min = LeakTapTarget),
                    ) {
                        Text(
                            if (freeMode) "Free ✓" else "Free",
                            color = if (freeMode) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OpenAiCompatAdapter.PRESETS.forEach { (presetName, preset) ->
                        val presetBase = preset.first
                        val presetModels = preset.second
                        val selected = !freeMode && base.trimEnd('/') == presetBase.trimEnd('/')
                        TextButton(
                            onClick = {
                                val changed = base.trimEnd('/') != presetBase.trimEnd('/')
                                base = presetBase
                                model = presetModels.firstOrNull()?.id ?: model
                                if (changed) key = ""
                            },
                            modifier = Modifier.heightIn(min = LeakTapTarget),
                        ) {
                            Text(
                                if (selected) "${presetName.replaceFirstChar { it.uppercase() }} ✓"
                                else presetName.replaceFirstChar { it.uppercase() },
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                GlassTextField(
                    value = base,
                    onValueChange = { base = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = "Base URL",
                    singleLine = true,
                )
                GlassTextField(
                    value = model,
                    onValueChange = { model = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = "Model ID (curated or custom)",
                    singleLine = true,
                )
                if (!freeMode && curated.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        curated.forEach { info ->
                            val selected = model.trim() == info.id
                            TextButton(
                                onClick = { model = info.id },
                                modifier = Modifier.heightIn(min = LeakTapTarget),
                            ) {
                                Text(
                                    if (selected) "${info.label} ✓" else info.label,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
                if (showName) {
                    GlassTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = ProviderProfiles.nameFor(base, "Provider"),
                        label = "Name (shown in failover order)",
                        singleLine = true,
                    )
                }
                if (!freeMode) {
                    GlassTextField(
                        value = key,
                        onValueChange = { key = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = "API key (optional for local)",
                        singleLine = true,
                    )
                } else {
                    Text(
                        "Authorization header is omitted for the built-in Free endpoint.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (rotationOn != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Rotate exit on a metered wall",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(checked = rotationOn, onCheckedChange = onRotationChange)
                    }
                    Text(
                        "Free models are limited per exit address. Rotation replaces the exit, not your identity.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (showCredits) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "LeakCode by @smugglingbitcoins · @larplaw\nEngine ideas (MIT): jeko, Richard-NDC, S1lent\nUX inspired by ZappCode (@urzappy)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, base, model, key) },
                enabled = base.isNotBlank() && model.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
