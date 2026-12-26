package dev.leakcode.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.leakcode.ui.theme.LeakButton
import dev.leakcode.ui.theme.LeakButtonStyle
import dev.leakcode.ui.theme.LeakColors
import dev.leakcode.ui.theme.LeakIcon
import dev.leakcode.ui.theme.LeakIcons
import dev.leakcode.ui.theme.LeakRadius
import dev.leakcode.ui.theme.LeakRadiusRow
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.LeakWordmark
import dev.leakcode.ui.theme.SectionLabel
import dev.leakcode.ui.theme.glassBorder
import dev.leakcode.ui.theme.leakBackdrop
import dev.leakcode.ui.theme.rememberTapHaptic

/**
 * First-launch card. Dark canvas with static red glows, the lowercase
 * leakcode wordmark, the local/free promise, one way forward and a community
 * link. No account or subscription is requested.
 */
@Composable
fun WelcomeScreen(
    onContinue: () -> Unit,
    onOpenCommunity: () -> Unit = {},
) {
    val haptic = rememberTapHaptic()
    val panelShape = RoundedCornerShape(LeakRadius)
    val linkShape = RoundedCornerShape(LeakRadiusRow)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .leakBackdrop()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(panelShape)
                    .background(LeakColors.Surface)
                    .glassBorder(cornerRadius = LeakRadius)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(LeakColors.Red, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    LeakIcon(
                        icon = LeakIcons.Terminal,
                        contentDescription = null,
                        tint = LeakColors.White,
                        size = 22.dp,
                    )
                }
                Spacer(Modifier.height(14.dp))
                LeakWordmark(size = 32.sp)
                Spacer(Modifier.height(6.dp))
                SectionLabel(text = "Local access · no account · no payment")
                Spacer(Modifier.height(20.dp))

                WelcomeBullet("LeakCode Access unlocked on this phone")
                WelcomeBullet("Your models, your rotation, one phone")
                WelcomeBullet("Nothing leaves this device without your action")

                Spacer(Modifier.height(22.dp))
                LeakButton(
                    text = "Continue",
                    onClick = {
                        haptic()
                        onContinue()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    style = LeakButtonStyle.Primary,
                    icon = LeakIcons.ArrowRight,
                )

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = LeakTapTarget)
                        .clip(linkShape)
                        .background(LeakColors.SurfaceRaised, linkShape)
                        .border(1.dp, LeakColors.Border, linkShape)
                        .clickable {
                            haptic()
                            onOpenCommunity()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LeakIcon(
                        icon = LeakIcons.Globe,
                        contentDescription = null,
                        tint = LeakColors.RedText,
                        size = 20.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "LeakCode on GitHub",
                            style = MaterialTheme.typography.labelLarge,
                            color = LeakColors.Text,
                        )
                        Text(
                            text = "updates · guides · new builds",
                            style = MaterialTheme.typography.labelSmall,
                            color = LeakColors.Muted,
                        )
                    }
                    LeakIcon(
                        icon = LeakIcons.ChevronRight,
                        contentDescription = null,
                        tint = LeakColors.Muted,
                        size = 18.dp,
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Built by @smugglingbitcoins (Discord) and @larplaw (GitHub)",
                    style = MaterialTheme.typography.labelSmall,
                    color = LeakColors.Muted,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun WelcomeBullet(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .background(LeakColors.RedTint, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            LeakIcon(
                icon = LeakIcons.Check,
                contentDescription = null,
                tint = LeakColors.RedText,
                size = 12.dp,
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Normal,
            color = LeakColors.Text,
            modifier = Modifier.weight(1f),
        )
    }
}
