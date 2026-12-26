package dev.leakcode.ui.theme

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalHapticFeedback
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

@Composable
fun LeakSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptic = rememberTapHaptic()
    Switch(
        checked = checked,
        onCheckedChange = {
            haptic()
            onCheckedChange(it)
        },
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = LeakColors.White,
            checkedTrackColor = LeakColors.Red,
            checkedBorderColor = LeakColors.Red,
            uncheckedThumbColor = LeakColors.Muted,
            uncheckedTrackColor = LeakColors.SurfaceRaised,
            uncheckedBorderColor = LeakColors.Border,
        ),
    )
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
    val haptic = rememberTapHaptic()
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
            .clickable(enabled = enabled) {
                haptic()
                onClick()
            }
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
    val haptic = rememberTapHaptic()
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(background)
            .clickable(enabled = enabled) {
                haptic()
                onClick()
            },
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

/** Small uppercase section label used inside sheets and settings pages. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
        fontWeight = FontWeight.Bold,
        color = LeakColors.Muted,
        modifier = modifier,
    )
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
    content: @Composable ColumnScope.() -> Unit,
    actions: @Composable () -> Unit,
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
