package dev.leakcode.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.leakcode.ui.effects.SendSparkle
import dev.leakcode.ui.effects.Snowdrift
import dev.leakcode.ui.effects.Snowfall
import dev.leakcode.ui.effects.StatusLight
import dev.leakcode.ui.effects.StringLights
import dev.leakcode.ui.effects.ThinkingLights
import dev.leakcode.ui.theme.LeakTapTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: ChatViewModel = viewModel()) {
    val messages by vm.items.collectAsState()
    val status by vm.status.collectAsState()
    val busy by vm.busy.collectAsState()
    val form by vm.form.collectAsState()
    val rotationOn by vm.rotationEnabled.collectAsState()
    val settings by vm.settings.collectAsState()
    val latency by vm.latencyMs.collectAsState()

    var input by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var showProvider by remember { mutableStateOf(false) }
    var sparkleTrigger by remember { mutableStateOf(0) }
    val listState = rememberLazyListState()

    val snow = settings.holiday && settings.snow
    val lights = settings.holiday && settings.lights

    LaunchedEffect(messages.size, messages.lastOrNull()?.text) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("L", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black, fontSize = 24.sp)
                            Spacer(Modifier.width(8.dp))
                            Text("LeakCode", fontWeight = FontWeight.Black, fontSize = 20.sp, color = MaterialTheme.colorScheme.onBackground)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                form.modelId,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = { vm.rotateNow() },
                            enabled = !busy,
                            modifier = Modifier.heightIn(min = LeakTapTarget),
                        ) {
                            Text("Rotate", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(
                            onClick = { showSettings = true },
                            modifier = Modifier.size(LeakTapTarget),
                        ) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = "Settings",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                )
                if (lights) {
                    StringLights(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        enabled = true,
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                if (messages.isEmpty() && snow) {
                    Snowfall(
                        modifier = Modifier.matchParentSize(),
                        enabled = true,
                    )
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (messages.isEmpty()) {
                        item {
                            Text(
                                "Your keys. Your providers. Your agent.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    items(messages, key = { it.id }) { item ->
                        when (item.kind) {
                            ChatViewModel.Kind.USER -> Bubble(item.text, user = true)
                            ChatViewModel.Kind.ASSISTANT -> Bubble(item.text, user = false)
                            ChatViewModel.Kind.THINKING -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 8.dp),
                            ) {
                                if (lights) {
                                    ThinkingLights(enabled = true)
                                }
                                Text(
                                    item.text.ifBlank { "Thinking" },
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                )
                            }
                            ChatViewModel.Kind.ERROR -> Text(
                                item.text,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }
                }
            }

            val statusLine = status ?: if (busy) "Working…" else null
            statusLine?.let { line ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        if (lights) {
                            StatusLight(latencyMs = latency, online = true, enabled = true)
                        }
                        Text(
                            line,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                if (snow) {
                    Snowdrift(
                        modifier = Modifier.align(Alignment.TopCenter),
                        enabled = true,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                        placeholder = { Text("Message LeakCode…") },
                        maxLines = 5,
                    )
                    Box(contentAlignment = Alignment.Center) {
                        Button(
                            onClick = {
                                val text = input
                                input = ""
                                if (settings.holiday) sparkleTrigger++
                                vm.send(text)
                            },
                            enabled = !busy && input.isNotBlank(),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.heightIn(min = LeakTapTarget),
                        ) {
                            Text(if (busy) "…" else "Send")
                        }
                        SendSparkle(
                            trigger = sparkleTrigger,
                            modifier = Modifier.matchParentSize(),
                            enabled = settings.holiday,
                        )
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            settings = settings,
            onHoliday = vm::setHoliday,
            onSnow = vm::setSnow,
            onLights = vm::setLights,
            onSounds = vm::setSounds,
            onOpenProvider = {
                showSettings = false
                showProvider = true
            },
            onDismiss = { showSettings = false },
        )
    }

    if (showProvider) {
        ProviderDialog(
            initial = form,
            onDismiss = { showProvider = false },
            rotationOn = rotationOn,
            onRotationChange = { vm.setRotationEnabled(it) },
            onSave = { base, model, key ->
                vm.saveProvider(base, model, key)
                showProvider = false
            },
        )
    }
}

@Composable
private fun SettingsDialog(
    settings: ChatViewModel.UiSettings,
    onHoliday: (Boolean) -> Unit,
    onSnow: (Boolean) -> Unit,
    onLights: (Boolean) -> Unit,
    onSounds: (Boolean) -> Unit,
    onOpenProvider: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Settings", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingSwitch("Holiday mode", "Snow, lights and sounds", settings.holiday, onHoliday)
                SettingSwitch("Snow", "Snowfall and input snowdrift", settings.snow && settings.holiday, onSnow, enabled = settings.holiday)
                SettingSwitch("Lights", "Header string lights and status lights", settings.lights && settings.holiday, onLights, enabled = settings.holiday)
                SettingSwitch("Sounds", "Soft chimes on send and finish", settings.sounds && settings.holiday, onSounds, enabled = settings.holiday)
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = onOpenProvider,
                    modifier = Modifier.heightIn(min = LeakTapTarget),
                ) {
                    Text("Provider settings", color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = LeakTapTarget)) {
                Text("Done", color = MaterialTheme.colorScheme.primary)
            }
        },
    )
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
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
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

@Composable
private fun Bubble(text: String, user: Boolean) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (user) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(
                containerColor = if (user) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
            ),
            modifier = Modifier.fillMaxWidth(0.88f),
        ) {
            Text(
                text.ifEmpty { "…" },
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun ProviderDialog(
    initial: ChatViewModel.ProviderForm,
    rotationOn: Boolean,
    onRotationChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var base by remember { mutableStateOf(initial.baseUrl) }
    var model by remember { mutableStateOf(initial.modelId) }
    var key by remember { mutableStateOf(initial.apiKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Provider", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "OpenAI-compatible endpoint. Key is stored in Android Keystore (encrypted prefs) and never leaves the device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(base, { base = it }, label = { Text("Base URL") }, singleLine = true, shape = MaterialTheme.shapes.medium)
                OutlinedTextField(model, { model = it }, label = { Text("Model ID (curated or custom)") }, singleLine = true, shape = MaterialTheme.shapes.medium)
                OutlinedTextField(key, { key = it }, label = { Text("API key") }, singleLine = true, shape = MaterialTheme.shapes.medium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Rotate exit on a metered wall",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    androidx.compose.material3.Switch(checked = rotationOn, onCheckedChange = onRotationChange)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "LeakCode by @smugglingbitcoins · @larplaw\nEngine ideas (MIT): jeko, Richard-NDC, S1lent",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(base, model, key) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
