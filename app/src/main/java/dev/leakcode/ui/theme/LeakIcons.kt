package dev.leakcode.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.leakcode.R

/** Lucide 1.96.0 line icons (ISC), bundled as vector drawables. */
object LeakIcons {
    val ArrowDown = R.drawable.ic_arrow_down
    val ArrowLeft = R.drawable.ic_arrow_left
    val ArrowRight = R.drawable.ic_arrow_right
    val ArrowUp = R.drawable.ic_arrow_up
    val Boxes = R.drawable.ic_boxes
    val Check = R.drawable.ic_check
    val ChevronDown = R.drawable.ic_chevron_down
    val ChevronLeft = R.drawable.ic_chevron_left
    val ChevronRight = R.drawable.ic_chevron_right
    val ChevronUp = R.drawable.ic_chevron_up
    val Circle = R.drawable.ic_circle
    val CircleCheck = R.drawable.ic_circle_check
    val CircleX = R.drawable.ic_circle_x
    val Copy = R.drawable.ic_copy
    val CopyCheck = R.drawable.ic_copy_check
    val CornerDownLeft = R.drawable.ic_corner_down_left
    val Download = R.drawable.ic_download
    val Ellipsis = R.drawable.ic_ellipsis
    val ExternalLink = R.drawable.ic_external_link
    val Eye = R.drawable.ic_eye
    val EyeOff = R.drawable.ic_eye_off
    val FileText = R.drawable.ic_file_text
    val Gauge = R.drawable.ic_gauge
    val Globe = R.drawable.ic_globe
    val Info = R.drawable.ic_info
    val KeyRound = R.drawable.ic_key_round
    val Link = R.drawable.ic_link
    val LoaderCircle = R.drawable.ic_loader_circle
    val Palette = R.drawable.ic_palette
    val PanelLeft = R.drawable.ic_panel_left
    val Pencil = R.drawable.ic_pencil
    val Pin = R.drawable.ic_pin
    val Plus = R.drawable.ic_plus
    val QrCode = R.drawable.ic_qr_code
    val RefreshCw = R.drawable.ic_refresh_cw
    val RotateCcw = R.drawable.ic_rotate_ccw
    val ScanLine = R.drawable.ic_scan_line
    val Search = R.drawable.ic_search
    val Send = R.drawable.ic_send
    val Server = R.drawable.ic_server
    val Settings = R.drawable.ic_settings
    val Share2 = R.drawable.ic_share_2
    val Shield = R.drawable.ic_shield
    val SlidersHorizontal = R.drawable.ic_sliders_horizontal
    val Smartphone = R.drawable.ic_smartphone
    val Square = R.drawable.ic_square
    val Star = R.drawable.ic_star
    val Terminal = R.drawable.ic_terminal
    val Trash2 = R.drawable.ic_trash_2
    val TriangleAlert = R.drawable.ic_triangle_alert
    val Wifi = R.drawable.ic_wifi
    val WifiOff = R.drawable.ic_wifi_off
    val WrapText = R.drawable.ic_wrap_text
    val X = R.drawable.ic_x
}

/** Line icon with a required description unless explicitly decorative. */
@Composable
fun LeakIcon(
    icon: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LeakColors.Text,
    size: Dp = 20.dp,
) {
    Icon(
        painter = painterResource(id = icon),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        tint = tint,
    )
}

/** Lucide loader-circle that spins unless Reduce motion is on. */
@Composable
fun LeakSpinner(
    modifier: Modifier = Modifier,
    contentDescription: String? = "Loading",
    tint: Color = LeakColors.Red,
    size: Dp = 16.dp,
) {
    val reduce = LocalReduceMotion.current
    val rotation = if (reduce) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "leakSpinner")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(animation = tween(900, easing = LinearEasing)),
            label = "leakSpinnerAngle",
        )
        angle
    }
    LeakIcon(
        icon = LeakIcons.LoaderCircle,
        contentDescription = contentDescription,
        modifier = modifier.graphicsLayer { rotationZ = rotation },
        tint = tint,
        size = size,
    )
}
