package dev.leakcode.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.leakcode.core.provider.FreeModels
import dev.leakcode.core.provider.OpenAiCompatAdapter
import dev.leakcode.core.provider.ProviderProfiles
import dev.leakcode.ui.theme.LeakButton
import dev.leakcode.ui.theme.LeakButtonStyle
import dev.leakcode.ui.theme.LeakColors
import dev.leakcode.ui.theme.LeakDialog
import dev.leakcode.ui.theme.LeakIcon
import dev.leakcode.ui.theme.LeakIconButton
import dev.leakcode.ui.theme.LeakIcons
import dev.leakcode.ui.theme.LeakRadiusRow
import dev.leakcode.ui.theme.LeakSwitch
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.LeakTextField
import dev.leakcode.ui.theme.SectionLabel
import dev.leakcode.ui.theme.leakPressable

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
    hazeState: HazeState? = null,
) {
    var name by remember { mutableStateOf(initialName) }
    var base by remember { mutableStateOf(initialBaseUrl) }
    var model by remember { mutableStateOf(initialModelId) }
    var key by remember { mutableStateOf(initialApiKey) }
    var showKey by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    val freeMode = FreeModels.isFreeBase(base)
    val curated = OpenAiCompatAdapter.curatedModelsFor(base)
    val trimmedBase = base.trim()
    val trimmedModel = model.trim()
    val baseError = when {
        trimmedBase.isEmpty() -> if (submitted) "Base URL is required." else null
        !trimmedBase.startsWith("http://") && !trimmedBase.startsWith("https://") ->
            "Base URL must start with http:// or https://."
        trimmedBase.any { it.isWhitespace() } -> "Base URL cannot contain spaces."
        else -> null
    }
    val modelError = if (trimmedModel.isEmpty() && submitted) "Model ID is required." else null

    LeakDialog(
        hazeState = hazeState,
        onDismiss = onDismiss,
        title = title,
        icon = LeakIcons.Server,
        actions = {
            LeakButton(
                text = "Cancel",
                onClick = onDismiss,
                style = LeakButtonStyle.Ghost,
                compact = true,
            )
            LeakButton(
                text = "Save",
                onClick = {
                    submitted = true
                    if (baseError == null && modelError == null && trimmedBase.isNotEmpty() && trimmedModel.isNotEmpty()) {
                        onSave(
                            name.trim(),
                            trimmedBase,
                            trimmedModel,
                            if (freeMode) "" else key.trim(),
                        )
                    }
                },
                style = LeakButtonStyle.Primary,
                compact = true,
            )
        },
    ) {
        Text(
            text = if (freeMode) {
                "Built-in free endpoint - no API key required. Everything works out of the box."
            } else {
                "OpenAI-compatible endpoint. The API key is optional for local servers and stays in Android Keystore-backed encrypted preferences on this device."
            },
            style = MaterialTheme.typography.bodySmall,
            color = LeakColors.Muted,
        )

        SectionLabel(text = "Presets")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChoiceChip(
                label = "Free",
                selected = freeMode,
                onClick = {
                    base = FreeModels.BASE_URL
                    model = FreeModels.DEFAULT_MODEL
                    key = ""
                    submitted = false
                },
            )
            OpenAiCompatAdapter.PRESETS.forEach { (presetName, preset) ->
                val presetBase = preset.first
                val presetModels = preset.second
                val selected = !freeMode && base.trimEnd('/') == presetBase.trimEnd('/')
                ChoiceChip(
                    label = presetName.replaceFirstChar { it.uppercase() },
                    selected = selected,
                    onClick = {
                        val changed = base.trimEnd('/') != presetBase.trimEnd('/')
                        base = presetBase
                        model = presetModels.firstOrNull()?.id ?: model
                        if (changed) key = ""
                        submitted = false
                    },
                )
            }
        }

        LeakTextField(
            value = base,
            onValueChange = {
                base = it
                submitted = false
            },
            modifier = Modifier.fillMaxWidth(),
            label = "Base URL",
            singleLine = true,
            isError = baseError != null,
            supportingText = baseError,
            leadingIcon = {
                LeakIcon(
                    icon = LeakIcons.Link,
                    contentDescription = null,
                    tint = if (baseError != null) LeakColors.RedText else LeakColors.Muted,
                    size = 18.dp,
                )
            },
        )
        LeakTextField(
            value = model,
            onValueChange = {
                model = it
                submitted = false
            },
            modifier = Modifier.fillMaxWidth(),
            label = "Model ID (curated or custom)",
            singleLine = true,
            isError = modelError != null,
            supportingText = modelError,
        )

        if (!freeMode && curated.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                curated.forEach { info ->
                    ChoiceChip(
                        label = info.label,
                        selected = model.trim() == info.id,
                        onClick = { model = info.id },
                    )
                }
            }
        }

        if (showName) {
            LeakTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = ProviderProfiles.nameFor(base, "Provider"),
                label = "Name (shown in failover order)",
                singleLine = true,
            )
        }

        if (!freeMode) {
            LeakTextField(
                value = key,
                onValueChange = { key = it },
                modifier = Modifier.fillMaxWidth(),
                label = "API key (optional for local)",
                singleLine = true,
                visualTransformation = if (showKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                leadingIcon = {
                    LeakIcon(
                        icon = LeakIcons.KeyRound,
                        contentDescription = null,
                        tint = LeakColors.Muted,
                        size = 18.dp,
                    )
                },
                trailingIcon = {
                    LeakIconButton(
                        icon = if (showKey) LeakIcons.EyeOff else LeakIcons.Eye,
                        contentDescription = if (showKey) "Hide API key" else "Show API key",
                        onClick = { showKey = !showKey },
                        tint = LeakColors.Muted,
                        iconSize = 18.dp,
                    )
                },
            )
        } else {
            Text(
                "Authorization header is omitted for the built-in Free endpoint.",
                style = MaterialTheme.typography.labelSmall,
                color = LeakColors.Muted,
            )
        }

        if (rotationOn != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = LeakTapTarget),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Rotate exit on a metered wall",
                    style = MaterialTheme.typography.bodySmall,
                    color = LeakColors.Text,
                    modifier = Modifier.weight(1f),
                )
                LeakSwitch(checked = rotationOn, onCheckedChange = onRotationChange)
            }
            Text(
                "Free models are limited per exit address. Rotation replaces the exit, not your identity.",
                style = MaterialTheme.typography.labelSmall,
                color = LeakColors.Muted,
            )
        }

        if (showCredits) {
            Spacer(Modifier.height(4.dp))
            Text(
                "LeakCode by @smugglingbitcoins · @larplaw\nEngine ideas (MIT): jeko, Richard-NDC, S1lent\nUX inspired by ZappCode (@urzappy)",
                style = MaterialTheme.typography.labelSmall,
                color = LeakColors.Muted,
            )
        }
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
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
            .leakPressable(
                onClick = onClick,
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
