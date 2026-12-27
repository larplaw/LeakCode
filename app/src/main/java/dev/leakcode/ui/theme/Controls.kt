package dev.leakcode.ui.theme

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState

/** Lowercase wordmark: red "leak" plus the text colour "code". */
@Composable
fun LeakWordmark(
    modifier: Modifier = Modifier,
    size: TextUnit = 22.sp,
    restColor: Color = LeakColors.Text,
) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = LeakColors.Red)) { append("leak") }
            withStyle(SpanStyle(color = restColor)) { append("code") }
        },
        modifier = modifier,
        fontFamily = LeakFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = size,
        lineHeight = (size.value * 1.25f).sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Haptic tap feedback that respects the Preferences toggle. */
@Composable
fun rememberTapHaptic(): () -> Unit {
    val haptics = LocalHapticFeedback.current
    val enabled = LocalHapticsEnabled.current
    return remember(haptics, enabled) {
        { if (enabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }
}

/** Flat token-coloured text field with focus/error border and red cursor. */
@Composable
fun LeakTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    label: String? = null,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else 6,
    minLines: Int = 1,
    enabled: Boolean = true,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: String? = null,
    textStyle: TextStyle? = null,
    containerColor: Color = LeakColors.SurfaceRaised,
    focusRequester: FocusRequester? = null,
    onPreviewKeyEvent: ((KeyEvent) -> Boolean)? = null,
) {
    val sizes = LocalLeakTextSizes.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(LeakRadiusRow)
    val borderColor = when {
        isError -> LeakColors.RedText.copy(alpha = 0.85f)
        focused -> LeakColors.Red.copy(alpha = 0.60f)
        else -> LeakColors.Border
    }
    val baseStyle = (textStyle ?: TextStyle()).copy(
        color = if (enabled) LeakColors.Text else LeakColors.Muted,
        fontFamily = LeakFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = textStyle?.fontSize ?: sizes.body,
        lineHeight = textStyle?.lineHeight ?: (sizes.body.value * 1.45f).sp,
    )
    val hasIcon = leadingIcon != null || trailingIcon != null
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (label != null) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    isError -> LeakColors.RedText
                    focused -> LeakColors.RedText
                    else -> LeakColors.Muted
                },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = LeakTapTarget)
                .background(containerColor, shape)
                .border(1.dp, borderColor, shape)
                .padding(horizontal = 12.dp, vertical = if (hasIcon) 0.dp else 10.dp),
            verticalAlignment = if (singleLine || hasIcon) Alignment.CenterVertically else Alignment.Top,
        ) {
            if (leadingIcon != null) {
                Box(Modifier.padding(end = 6.dp), contentAlignment = Alignment.Center) { leadingIcon() }
            }
            Box(Modifier.weight(1f)) {
                if (value.isEmpty() && placeholder != null) {
                    Text(
                        text = placeholder,
                        style = baseStyle.copy(color = LeakColors.Muted),
                        maxLines = if (singleLine) 1 else 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                        .onFocusChanged { focused = it.isFocused }
                        .then(
                            onPreviewKeyEvent?.let { handler -> Modifier.onPreviewKeyEvent(handler) } ?: Modifier,
                        ),
                    enabled = enabled,
                    textStyle = baseStyle,
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    singleLine = singleLine,
                    maxLines = maxLines,
                    minLines = if (singleLine) 1 else minLines,
                    visualTransformation = visualTransformation,
                    cursorBrush = SolidColor(LeakColors.Red),
                )
            }
            if (trailingIcon != null) {
                Box(Modifier.padding(start = 2.dp), contentAlignment = Alignment.Center) { trailingIcon() }
            }
        }
        if (supportingText != null) {
            Text(
                supportingText,
                style = MaterialTheme.typography.labelSmall,
                color = if (isError) LeakColors.RedText else LeakColors.Muted,
            )
        }
    }
}

/**
 * Tap/long-press surface with no ripple. While pressed, a flat surfaceRaised
 * layer fades in over the existing background (110ms, skipped with Reduce
 * motion) and a light haptic fires unless disabled in Preferences.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.leakPressable(
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role? = null,
    onClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    shape: Shape = RectangleShape,
    pressedColor: Color = LeakColors.SurfaceRaised,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduce = LocalReduceMotion.current
    val strength by animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = tween(durationMillis = if (reduce) 0 else 110),
        label = "leakPressed",
    )
    val haptic = rememberTapHaptic()
    val base = this
        .clip(shape)
        .drawBehind {
            if (strength > 0f) {
                drawRect(pressedColor.copy(alpha = pressedColor.alpha * strength))
            }
        }
    return if (onLongClick != null) {
        base.combinedClickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onLongClickLabel = onLongClickLabel,
            onLongClick = {
                haptic()
                onLongClick()
            },
            onClick = {
                haptic()
                onClick()
            },
        )
    } else {
        base.clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = {
                haptic()
                onClick()
            },
        )
    }
}

@Composable
fun LeakSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptic = rememberTapHaptic()
    val reduce = LocalReduceMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 21.dp else 3.dp,
        animationSpec = tween(durationMillis = if (reduce) 0 else 120),
        label = "leakSwitchThumb",
    )
    val trackShape = RoundedCornerShape(6.dp)
    val thumbShape = RoundedCornerShape(3.dp)
    Box(
        modifier = modifier
            .size(LeakTapTarget)
            .alpha(if (enabled) 1f else 0.45f)
            .toggleable(
                value = checked,
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = {
                    haptic()
                    onCheckedChange(it)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 40.dp, height = 24.dp)
                .background(if (checked) LeakColors.Red else LeakColors.SurfaceRaised, trackShape)
                .border(
                    1.dp,
                    when {
                        checked -> LeakColors.Red
                        pressed -> LeakColors.Muted
                        else -> LeakColors.Border
                    },
                    trackShape,
                ),
        ) {
            Box(
                modifier = Modifier
                    .padding(start = thumbOffset, top = 3.dp)
                    .size(16.dp)
                    .background(if (checked) LeakColors.White else LeakColors.Muted, thumbShape),
            )
        }
    }
}

enum class LeakButtonStyle { Primary, Secondary, Ghost, Danger }

@Composable
fun LeakButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: LeakButtonStyle = LeakButtonStyle.Primary,
    icon: Int? = null,
    compact: Boolean = false,
) {
    val shape = RoundedCornerShape(LeakRadiusRow)
    val bg = when (style) {
        LeakButtonStyle.Primary -> LeakColors.Red
        LeakButtonStyle.Secondary -> LeakColors.SurfaceRaised
        LeakButtonStyle.Ghost -> Color.Transparent
        LeakButtonStyle.Danger -> LeakColors.SurfaceRaised
    }
    val fg = when (style) {
        LeakButtonStyle.Primary -> LeakColors.White
        LeakButtonStyle.Secondary -> LeakColors.Text
        LeakButtonStyle.Ghost -> LeakColors.RedText
        LeakButtonStyle.Danger -> LeakColors.RedText
    }
    val bordered = style == LeakButtonStyle.Secondary || style == LeakButtonStyle.Danger
    Row(
        modifier = modifier
            .heightIn(min = LeakTapTarget)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(bg, shape)
            .then(if (bordered) Modifier.border(1.dp, LeakColors.Border, shape) else Modifier)
            .leakPressable(
                onClick = onClick,
                enabled = enabled,
                role = Role.Button,
                shape = shape,
            )
            .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            LeakIcon(
                icon = icon,
                contentDescription = null,
                tint = fg,
                size = 18.dp,
                modifier = Modifier.padding(end = 6.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun LeakIconButton(
    icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LeakColors.Text,
    enabled: Boolean = true,
    size: Dp = LeakTapTarget,
    iconSize: Dp = 20.dp,
    background: Color = Color.Transparent,
    shape: Shape = RoundedCornerShape(LeakRadiusRow),
) {
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(background)
            .leakPressable(
                onClick = onClick,
                enabled = enabled,
                role = Role.Button,
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        LeakIcon(
            icon = icon,
            contentDescription = contentDescription,
            tint = tint,
            size = iconSize,
        )
    }
}

/** Small muted section label used inside sheets and settings pages. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = LeakColors.Muted,
        modifier = modifier,
    )
}

/** Thin 2dp vertical scrollbar for a verticalScroll container. */
@Composable
fun LeakVerticalScrollbar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
    color: Color = LeakColors.Muted.copy(alpha = 0.55f),
) {
    if (scrollState.maxValue <= 0) return
    val fraction = (scrollState.value.toFloat() / scrollState.maxValue.toFloat()).coerceIn(0f, 1f)
    val visibleFraction = (
        scrollState.viewportSize.toFloat() /
            (scrollState.viewportSize + scrollState.maxValue).coerceAtLeast(1).toFloat()
        ).coerceIn(0f, 1f)
    Canvas(modifier = modifier.width(2.dp).fillMaxHeight()) {
        val thumbHeight = (size.height * visibleFraction).coerceIn(18.dp.toPx(), size.height)
        val top = (size.height - thumbHeight) * fraction
        drawRoundRect(
            color = color,
            topLeft = Offset(0f, top),
            size = Size(size.width, thumbHeight),
            cornerRadius = CornerRadius(size.width / 2f, size.width / 2f),
        )
    }
}

/** Thin 2dp vertical scrollbar for a LazyColumn/LazyRow-style list. */
@Composable
fun LeakLazyScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    color: Color = LeakColors.Muted.copy(alpha = 0.55f),
) {
    val metrics by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val visible = info.visibleItemsInfo.size
            val first = info.visibleItemsInfo.firstOrNull()?.index ?: 0
            if (total <= 1 || visible == 0 || visible >= total) {
                null
            } else {
                val scrollable = (total - visible).coerceAtLeast(1)
                Triple(
                    visible.toFloat() / total.toFloat(),
                    (first.toFloat() / scrollable.toFloat()).coerceIn(0f, 1f),
                    total,
                )
            }
        }
    }
    val current = metrics ?: return
    Canvas(modifier = modifier.width(2.dp).fillMaxHeight()) {
        val thumbHeight = (size.height * current.first).coerceIn(18.dp.toPx(), size.height)
        val top = (size.height - thumbHeight) * current.second
        drawRoundRect(
            color = color,
            topLeft = Offset(0f, top),
            size = Size(size.width, thumbHeight),
            cornerRadius = CornerRadius(size.width / 2f, size.width / 2f),
        )
    }
}

/**
 * In-window glass dialog so Haze can blur the app content behind it. The panel
 * scrolls when content is taller than the viewport and stays above the IME.
 */
@Composable
fun LeakDialog(
    hazeState: HazeState?,
    onDismiss: () -> Unit,
    title: String,
    icon: Int? = null,
    actions: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val panelShape = RoundedCornerShape(LeakRadius)
    val swallow = remember { MutableInteractionSource() }
    BackHandler(onBack = onDismiss)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LeakColors.Scrim)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() },
        )
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .glassPanel(hazeState = hazeState, shape = panelShape, cornerRadius = LeakRadius),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .clickable(interactionSource = swallow, indication = null) {}
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        LeakIcon(
                            icon = icon,
                            contentDescription = null,
                            tint = LeakColors.Red,
                            size = 20.dp,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = LeakColors.Text,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actions()
            }
        }
    }
}
