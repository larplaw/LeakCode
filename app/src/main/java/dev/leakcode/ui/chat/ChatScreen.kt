package dev.leakcode.ui.chat

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.leakcode.R
import dev.leakcode.core.compact.TokenEstimator
import dev.leakcode.core.provider.ChatMessage
import dev.leakcode.core.provider.OpenAiCompatAdapter
import dev.leakcode.core.provider.Role
import dev.leakcode.ui.appVersionName
import dev.leakcode.ui.effects.Holiday
import dev.leakcode.ui.effects.SendSparkle
import dev.leakcode.ui.effects.ShimmerBlock
import dev.leakcode.ui.effects.Snowdrift
import dev.leakcode.ui.effects.Snowfall
import dev.leakcode.ui.effects.StatusLight
import dev.leakcode.ui.effects.StringLights
import dev.leakcode.ui.effects.ThinkingLights
import dev.leakcode.ui.search.SearchScreen
import dev.leakcode.ui.settings.SettingsScreen
import dev.leakcode.ui.theme.GlassTextField
import dev.leakcode.ui.theme.LeakIcons
import dev.leakcode.ui.theme.LeakRadius
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.LocalPerformanceMode
import dev.leakcode.ui.theme.glassBorder
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class AppTab(val label: String) {
    CHAT("Chat"),
    SETTINGS("Settings"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(vm: ChatViewModel = viewModel()) {
    val welcomeSeen by vm.welcomeSeen.collectAsState()
    val messages by vm.items.collectAsState()
    val status by vm.status.collectAsState()
    val busy by vm.busy.collectAsState()
    val form by vm.form.collectAsState()
    val rotationOn by vm.rotationEnabled.collectAsState()
    val settings by vm.settings.collectAsState()
    val latency by vm.latencyMs.collectAsState()
    val recentSearches by vm.recentSearches.collectAsState()
    val favoriteModels by vm.favoriteModels.collectAsState()

    var selectedTab by remember { mutableStateOf(AppTab.CHAT) }
    var input by remember { mutableStateOf("") }
    var showProvider by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var sparkleTrigger by remember { mutableStateOf(0) }
    var showModelSheet by remember { mutableStateOf(false) }
    val imeVisible = WindowInsets.isImeVisible
    val listState = rememberLazyListState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val version = remember(context) { appVersionName(context) }
    val online = rememberOnline()
    val haptics = LocalHapticFeedback.current

    val snow = settings.holiday && settings.snow && !settings.performanceMode
    val lights = settings.holiday && settings.lights

    BackHandler(enabled = showSearch) { showSearch = false }

    if (!welcomeSeen) {
        WelcomeGate(vm)
        return
    }

    if (showSearch) {
        SearchScreen(
            messages = messages,
            recentSearches = recentSearches,
            onAddRecent = vm::addRecentSearch,
            onClearRecent = vm::clearRecentSearches,
            onClose = { showSearch = false },
        )
        return
    }

    CompositionLocalProvider(LocalPerformanceMode provides settings.performanceMode) {
    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = selectedTab == AppTab.CHAT,
        drawerContent = {
            AppDrawer(
                version = version,
                onClose = { scope.launch { drawerState.close() } },
                onOpenChat = { selectedTab = AppTab.CHAT },
                onOpenSettings = { selectedTab = AppTab.SETTINGS },
                onOpenSearch = { showSearch = true },
            )
        },
    ) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (!imeVisible) {
                BottomTabBar(
                    selected = selectedTab,
                    onSelect = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedTab = it
                    },
                )
            }
        },
    ) { outerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(outerPadding),
        ) {
            when (selectedTab) {
                AppTab.CHAT -> {
                    ChatContent(
                        messages = messages,
                        status = status,
                        busy = busy,
                        form = form,
                        latency = latency,
                        rotationOn = rotationOn,
                        hideStatus = imeVisible,
                        online = online,
                        soundOn = settings.holiday && settings.sounds,
                        snow = snow,
                        lights = lights,
                        holiday = settings.holiday,
                        performanceMode = settings.performanceMode,
                        favorites = favoriteModels,
                        input = input,
                        onInputChange = { input = it },
                        listState = listState,
                        sparkleTrigger = sparkleTrigger,
                        onOpenModelSheet = { showModelSheet = true },
                        onAddFavorite = vm::addFavoriteModel,
                        onRemoveFavorite = vm::removeFavoriteModel,
                        onMenu = { scope.launch { drawerState.open() } },
                        onSearch = { showSearch = true },
                        onRotate = { vm.rotateNow() },
                        onRetry = { vm.retry() },
                        onStarter = { prompt ->
                            if (!busy) {
                                input = ""
                                if (settings.holiday) sparkleTrigger++
                                vm.send(prompt)
                            }
                        },
                        onSend = {
                            val text = input
                            input = ""
                            if (settings.holiday) sparkleTrigger++
                            vm.send(text)
                        },
                    )
                }

                AppTab.SETTINGS -> Column(modifier = Modifier.fillMaxSize()) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = MaterialTheme.colorScheme.onBackground,
                        ),
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("L", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black, fontSize = 24.sp)
                                Spacer(Modifier.width(8.dp))
                                Text("LeakCode", fontWeight = FontWeight.Black, fontSize = 20.sp)
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { showSearch = true },
                                modifier = Modifier.size(LeakTapTarget),
                            ) {
                                Icon(Icons.Default.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                    )
                    if (lights) {
                        StringLights(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            enabled = !settings.performanceMode,
                        )
                    }
                    SettingsScreen(
                        settings = settings,
                        onHoliday = vm::setHoliday,
                        onSnow = vm::setSnow,
                        onLights = vm::setLights,
                        onSounds = vm::setSounds,
                        onPerformance = vm::setPerformanceMode,
                        onOpenProvider = { showProvider = true },
                    )
                }
            }
        }
    }
    }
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

    if (showModelSheet) {
        ModelSheet(
            initial = form.modelId,
            favorites = favoriteModels,
            onSelect = { modelId ->
                vm.setModel(modelId)
                showModelSheet = false
            },
            onAddFavorite = vm::addFavoriteModel,
            onRemoveFavorite = vm::removeFavoriteModel,
            onDismiss = { showModelSheet = false },
        )
    }
}

@Composable
private fun WelcomeGate(vm: ChatViewModel) {
    dev.leakcode.ui.WelcomeScreen(onContinue = vm::completeWelcome)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatContent(
    messages: List<ChatViewModel.Item>,
    status: String?,
    busy: Boolean,
    form: ChatViewModel.ProviderForm,
    latency: Int?,
    rotationOn: Boolean,
    hideStatus: Boolean,
    online: Boolean,
    soundOn: Boolean,
    snow: Boolean,
    lights: Boolean,
    holiday: Boolean,
    performanceMode: Boolean,
    favorites: List<String>,
    input: String,
    onInputChange: (String) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState,
    sparkleTrigger: Int,
    onOpenModelSheet: () -> Unit,
    onAddFavorite: (String) -> Unit,
    onRemoveFavorite: (String) -> Unit,
    onMenu: () -> Unit,
    onSearch: () -> Unit,
    onRotate: () -> Unit,
    onRetry: () -> Unit,
    onStarter: (String) -> Unit,
    onSend: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tone = remember { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 25) }.getOrNull() }
    DisposableEffect(Unit) {
        onDispose { runCatching { tone?.release() } }
    }
    fun chime(type: Int) {
        if (!soundOn) return
        if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        runCatching { tone?.startTone(type, 60) }
    }
    var wasBusy by remember { mutableStateOf(false) }
    LaunchedEffect(busy) {
        if (wasBusy && !busy) chime(ToneGenerator.TONE_PROP_ACK)
        wasBusy = busy
    }
    val atBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount == 0 || last >= info.totalItemsCount - 1
        }
    }
    LaunchedEffect(messages.size, messages.lastOrNull()?.text) {
        if (messages.isNotEmpty() && (messages.last().kind == ChatViewModel.Kind.USER || atBottom)) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var actionItem by remember { mutableStateOf<ChatViewModel.Item?>(null) }
    var statusExpanded by remember { mutableStateOf(false) }

    val estimator = remember { TokenEstimator() }
    val usedTokens = remember(messages) {
        estimator.estimate(
            messages
                .filter { it.text.isNotBlank() && (it.kind == ChatViewModel.Kind.USER || it.kind == ChatViewModel.Kind.ASSISTANT) }
                .map {
                    ChatMessage(
                        role = if (it.kind == ChatViewModel.Kind.USER) Role.USER else Role.ASSISTANT,
                        content = it.text,
                    )
                },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
            navigationIcon = {
                IconButton(
                    onClick = onMenu,
                    modifier = Modifier.size(LeakTapTarget),
                ) {
                    Icon(Icons.Default.Menu, contentDescription = "Menu", tint = MaterialTheme.colorScheme.onBackground)
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "local",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        " / ",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 14.sp,
                    )
                    Text("LeakCode", fontWeight = FontWeight.Black, fontSize = 18.sp, color = MaterialTheme.colorScheme.onBackground)
                }
            },
            actions = {
                TokenRing(
                    usedTokens = usedTokens,
                    contextWindow = OpenAiCompatAdapter.CUSTOM_MODEL_CONTEXT_WINDOW,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                IconButton(
                    onClick = onSearch,
                    modifier = Modifier.size(LeakTapTarget),
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.primary)
                }
                TextButton(
                    onClick = onRotate,
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = LeakTapTarget),
                ) {
                    Text("Rotate", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            },
        )
        if (lights) {
            StringLights(
                modifier = Modifier.padding(horizontal = 16.dp),
                enabled = !performanceMode,
            )
        }
        if (!online) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .glassBorder(cornerRadius = LeakRadius, shine = !performanceMode),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Text(
                    "Offline — your draft is kept. Sending will fail until you reconnect.",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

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
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "LeakCode · ${form.modelId}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Text(
                                "Your keys. Your providers. Your agent.",
                                color = MaterialTheme.colorScheme.onBackground,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(Modifier.height(8.dp))
                            STARTER_PROMPTS.forEach { prompt ->
                                Card(
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = LeakTapTarget)
                                        .glassBorder(cornerRadius = LeakRadius, shine = !performanceMode)
                                        .clickable(enabled = !busy) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            chime(ToneGenerator.TONE_PROP_BEEP)
                                            onStarter(prompt)
                                        },
                                ) {
                                    Text(
                                        prompt,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                items(messages, key = { it.id }) { item ->
                    when (item.kind) {
                        ChatViewModel.Kind.USER -> MessageBubble(item, onLongPress = { actionItem = item })
                        ChatViewModel.Kind.ASSISTANT -> if (busy && item.text.isBlank()) {
                            ShimmerBlock(
                                modifier = Modifier
                                    .fillMaxWidth(0.7f)
                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                                enabled = holiday && !performanceMode,
                            )
                        } else {
                            MessageBubble(item, onLongPress = { actionItem = item })
                        }
                        ChatViewModel.Kind.THINKING -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 8.dp),
                        ) {
                            if (lights) {
                                ThinkingLights(enabled = !performanceMode)
                            }
                            Text(
                                item.text.ifBlank { "Thinking" },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                            )
                        }
                        ChatViewModel.Kind.ERROR -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                        ) {
                            Text(
                                item.text,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = onRetry,
                                enabled = !busy,
                                modifier = Modifier.heightIn(min = LeakTapTarget),
                            ) {
                                Text("Retry", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            if (!atBottom && messages.isNotEmpty()) {
                FloatingActionButton(
                    onClick = {
                        scope.launch {
                            listState.animateScrollToItem(messages.lastIndex)
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                    shape = MaterialTheme.shapes.medium,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Jump to bottom")
                }
            }
        }

        val statusLine = status ?: if (busy) "Working…" else null
        if (!hideStatus) {
            statusLine?.let { line ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .glassBorder(cornerRadius = LeakRadius, shine = !performanceMode)
                        .clickable { statusExpanded = !statusExpanded },
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (lights) {
                                StatusLight(latencyMs = latency, online = online, enabled = !performanceMode)
                            }
                            Text(
                                line,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                latency?.let { "$it ms" } ?: "—",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        if (statusExpanded) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Model: ${form.modelId}",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Text(
                                "Endpoint: ${form.baseUrl}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "Exit rotation: ${if (rotationOn) "On" else "Off"}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Text(
                                "Latency: ${latency?.let { "$it ms" } ?: "not measured yet"} · context ≈ $usedTokens tokens",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    GlassTextField(
                        value = input,
                        onValueChange = onInputChange,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = "Spill it…",
                        maxLines = 5,
                    )
                    if (snow) {
                        Snowdrift(
                            modifier = Modifier.matchParentSize(),
                            enabled = true,
                        )
                    }
                }
                Box(contentAlignment = Alignment.Center) {
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            chime(ToneGenerator.TONE_PROP_BEEP)
                            onSend()
                        },
                        enabled = !busy && input.isNotBlank(),
                        shape = MaterialTheme.shapes.medium,
                        contentPadding = PaddingValues(0.dp),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .size(LeakTapTarget)
                            .glassBorder(cornerRadius = LeakRadius, shine = !performanceMode),
                    ) {
                        if (busy) {
                            Text("…", fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(
                                imageVector = LeakIcons.SendArrow,
                                contentDescription = "Send",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    SendSparkle(
                        trigger = sparkleTrigger,
                        modifier = Modifier.matchParentSize(),
                        enabled = holiday && !performanceMode,
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InputChip(
                    label = "Model: ${form.modelId}",
                    onClick = onOpenModelSheet,
                    shine = !performanceMode,
                )
            }
        }
    }

    actionItem?.let { item ->
        AlertDialog(
            onDismissRequest = { actionItem = null },
            modifier = Modifier.glassBorder(cornerRadius = LeakRadius, shine = false),
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Message", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    item.text.ifBlank { "(empty)" },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 6,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(item.text))
                        actionItem = null
                    },
                    modifier = Modifier.heightIn(min = LeakTapTarget),
                ) {
                    Text("Copy", color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, item.text)
                            }
                            context.startActivity(Intent.createChooser(send, "Share message"))
                            actionItem = null
                        },
                        modifier = Modifier.heightIn(min = LeakTapTarget),
                    ) {
                        Text("Share", color = MaterialTheme.colorScheme.primary)
                    }
                    TextButton(
                        onClick = { actionItem = null },
                        modifier = Modifier.heightIn(min = LeakTapTarget),
                    ) {
                        Text("Close", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppDrawer(
    version: String,
    onClose: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    val today = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date()) }
    ModalDrawerSheet(
        drawerContainerColor = Color.Black,
        drawerContentColor = MaterialTheme.colorScheme.onSurface,
        drawerShape = RoundedCornerShape(topEnd = LeakRadius, bottomEnd = LeakRadius),
        modifier = Modifier.glassBorder(cornerRadius = LeakRadius, shine = false),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(R.drawable.banner),
                contentDescription = "LeakCode banner",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2.4f),
            )
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(
                    "App by @smugglingbitcoins · @larplaw",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            NavigationDrawerItem(
                label = { Text("Chat") },
                selected = false,
                onClick = {
                    onOpenChat()
                    onClose()
                },
                icon = { Icon(LeakIcons.ChatBubble, contentDescription = null) },
                modifier = Modifier.heightIn(min = LeakTapTarget),
            )
            NavigationDrawerItem(
                label = { Text("Search") },
                selected = false,
                onClick = {
                    onOpenSearch()
                    onClose()
                },
                icon = { Icon(Icons.Default.Search, contentDescription = null) },
                modifier = Modifier.heightIn(min = LeakTapTarget),
            )
            NavigationDrawerItem(
                label = { Text("Settings") },
                selected = false,
                onClick = {
                    onOpenSettings()
                    onClose()
                },
                icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                modifier = Modifier.heightIn(min = LeakTapTarget),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Sessions",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    today,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Current chat",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
                        .glassBorder(cornerRadius = LeakRadius, shine = false)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                "Version $version",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun BottomTabBar(
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(64.dp),
        ) {
            listOf(AppTab.CHAT, AppTab.SETTINGS).forEach { tab ->
                val active = tab == selected
                val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(64.dp)
                                .height(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (active) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                            RoundedCornerShape(50),
                                        ),
                                )
                            }
                            Icon(
                                imageVector = if (tab == AppTab.CHAT) LeakIcons.ChatBubble else Icons.Default.Settings,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier.size(20.dp),
                            )
                            if (active) {
                                OrnamentBadge(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 2.dp, end = 8.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = tint,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                    if (active) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .width(24.dp)
                                .height(2.dp)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OrnamentBadge(modifier: Modifier = Modifier) {
    Canvas(modifier.size(10.dp)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f
        val star = Path().apply {
            moveTo(c.x, c.y - r)
            quadraticBezierTo(c.x, c.y, c.x + r, c.y)
            quadraticBezierTo(c.x, c.y, c.x, c.y + r)
            quadraticBezierTo(c.x, c.y, c.x - r, c.y)
            quadraticBezierTo(c.x, c.y, c.x, c.y - r)
            close()
        }
        drawPath(star, Holiday.Gold)
    }
}

/** Wreath-style context ring: estimated transcript tokens / model window. */
@Composable
private fun TokenRing(
    usedTokens: Int,
    contextWindow: Int,
    modifier: Modifier = Modifier,
) {
    val fraction = if (contextWindow <= 0) 0f else (usedTokens.toFloat() / contextWindow).coerceIn(0f, 1f)
    val color = when {
        fraction > 0.85f -> MaterialTheme.colorScheme.tertiary
        fraction > 0.6f -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.secondary
    }
    val track = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier = modifier.size(36.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 2.dp.toPx()
            val d = size.minDimension
            val inset = stroke * 2.5f
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(d - inset * 2, d - inset * 2),
                style = Stroke(stroke),
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * fraction,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(d - inset * 2, d - inset * 2),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            // wreath leaves around the ring
            val center = Offset(d / 2f, d / 2f)
            val leafR = d / 2f - stroke * 0.5f
            repeat(12) { i ->
                val a = (i * 30f) * PI.toFloat() / 180f
                drawCircle(
                    color = Holiday.Pine.copy(alpha = if (i / 12f <= fraction) 1f else 0.45f),
                    radius = 1.2.dp.toPx(),
                    center = Offset(center.x + cos(a) * leafR, center.y + sin(a) * leafR),
                )
            }
        }
        Text(
            "${(fraction * 100).toInt()}%",
            fontSize = 8.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InputChip(
    label: String,
    onClick: () -> Unit,
    shine: Boolean = true,
) {
    Box(
        modifier = Modifier
            .heightIn(min = LeakTapTarget)
            .glassBorder(cornerRadius = LeakRadius, shine = shine)
            .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelSheet(
    initial: String,
    favorites: List<String>,
    onSelect: (String) -> Unit,
    onAddFavorite: (String) -> Unit,
    onRemoveFavorite: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var custom by remember { mutableStateOf(initial) }
    val isFavorite = favorites.any { it.equals(initial, ignoreCase = true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.glassBorder(cornerRadius = LeakRadius, shine = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Model",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "Current: $initial",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            GlassTextField(
                value = custom,
                onValueChange = { custom = it },
                modifier = Modifier.fillMaxWidth(),
                label = "Model ID",
                singleLine = true,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        val m = custom.trim()
                        if (m.isNotEmpty()) {
                            onAddFavorite(m)
                            onSelect(m)
                        }
                    },
                    enabled = custom.isNotBlank(),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.heightIn(min = LeakTapTarget),
                ) {
                    Text("Use")
                }
                TextButton(
                    onClick = {
                        if (isFavorite) onRemoveFavorite(initial) else onAddFavorite(initial)
                    },
                    modifier = Modifier.heightIn(min = LeakTapTarget),
                ) {
                    Text(
                        if (isFavorite) "Remove favorite" else "Favorite current",
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Favorites",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (favorites.isEmpty()) {
                Text(
                    "No favorites yet. Favorite a model to pin it here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                favorites.forEach { fav ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = LeakTapTarget)
                            .clickable { onSelect(fav) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Default.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            fav,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { onRemoveFavorite(fav) },
                            modifier = Modifier.size(LeakTapTarget),
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Remove favorite",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberOnline(): Boolean {
    val context = LocalContext.current
    var online by remember { mutableStateOf(true) }
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            onDispose { }
        } else {
            val handler = Handler(Looper.getMainLooper())
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    online = true
                }

                override fun onLost(network: Network) {
                    online = false
                }

                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    online = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }
            }
            val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val registered = runCatching { cm.registerDefaultNetworkCallback(callback, handler) }.isSuccess
            onDispose {
                if (registered) runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }
    return online
}

private val STARTER_PROMPTS = listOf(
    "Review my latest change for bugs",
    "Write a focused unit test",
    "Explain an error I'm debugging",
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    item: ChatViewModel.Item,
    onLongPress: () -> Unit,
) {
    if (item.kind == ChatViewModel.Kind.USER) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .glassBorder(cornerRadius = LeakRadius, shine = false)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f), MaterialTheme.shapes.medium)
                    .combinedClickable(onClick = {}, onLongClick = onLongPress)
                    .padding(16.dp),
            ) {
                RichMessage(item.text)
            }
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = {}, onLongClick = onLongPress)
                .padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            RichMessage(item.text, modifier = Modifier.fillMaxWidth())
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
        modifier = Modifier.glassBorder(cornerRadius = LeakRadius, shine = false),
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
                GlassTextField(base, { base = it }, modifier = Modifier.fillMaxWidth(), label = "Base URL", singleLine = true)
                GlassTextField(model, { model = it }, modifier = Modifier.fillMaxWidth(), label = "Model ID (curated or custom)", singleLine = true)
                GlassTextField(key, { key = it }, modifier = Modifier.fillMaxWidth(), label = "API key", singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Rotate exit on a metered wall",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = rotationOn, onCheckedChange = onRotationChange)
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
