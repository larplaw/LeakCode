package dev.leakcode.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.leakcode.ui.chat.ChatViewModel
import dev.leakcode.ui.theme.LeakButton
import dev.leakcode.ui.theme.LeakButtonStyle
import dev.leakcode.ui.theme.LeakColors
import dev.leakcode.ui.theme.LeakIcon
import dev.leakcode.ui.theme.LeakIconButton
import dev.leakcode.ui.theme.LeakIcons
import dev.leakcode.ui.theme.LeakRadiusRow
import dev.leakcode.ui.theme.LeakTapTarget
import dev.leakcode.ui.theme.LeakTextField
import dev.leakcode.ui.theme.SectionLabel
import dev.leakcode.ui.theme.glassBorder
import dev.leakcode.ui.theme.leakBackdrop
import dev.leakcode.ui.theme.leakPressable

/**
 * Full-screen search across the live transcript and every saved conversation.
 * Tapping a result opens the owning session.
 */
@Composable
fun SearchScreen(
    recentSearches: List<String>,
    onSearch: (String) -> List<ChatViewModel.SearchHit>,
    onAddRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
    onOpenSession: (String) -> Unit,
    onClose: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val results: List<ChatViewModel.SearchHit> = remember(query) {
        if (query.isBlank()) emptyList() else onSearch(query)
    }

    Box(modifier = Modifier.fillMaxSize().leakBackdrop()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LeakIconButton(
                    icon = LeakIcons.ArrowLeft,
                    contentDescription = "Back",
                    onClick = onClose,
                    tint = LeakColors.Text,
                )
                LeakTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = "Search conversations",
                    focusRequester = focusRequester,
                    leadingIcon = {
                        LeakIcon(
                            icon = LeakIcons.Search,
                            contentDescription = null,
                            tint = LeakColors.Muted,
                            size = 18.dp,
                        )
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            LeakIconButton(
                                icon = LeakIcons.X,
                                contentDescription = "Clear search",
                                onClick = { query = "" },
                                tint = LeakColors.Muted,
                                iconSize = 16.dp,
                            )
                        }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            if (query.isNotBlank()) onAddRecent(query.trim())
                        },
                    ),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(LeakColors.Border),
            )

            if (query.isBlank()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = LeakTapTarget),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SectionLabel(
                                text = "Recent searches",
                                modifier = Modifier.weight(1f),
                            )
                            if (recentSearches.isNotEmpty()) {
                                LeakButton(
                                    text = "Clear",
                                    onClick = onClearRecent,
                                    style = LeakButtonStyle.Ghost,
                                    icon = LeakIcons.Trash2,
                                    compact = true,
                                )
                            }
                        }
                    }
                    if (recentSearches.isEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(LeakRadiusRow))
                                    .background(LeakColors.Surface)
                                    .glassBorder(cornerRadius = LeakRadiusRow)
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                LeakIcon(
                                    icon = LeakIcons.Search,
                                    contentDescription = null,
                                    tint = LeakColors.Muted,
                                    size = 18.dp,
                                )
                                Text(
                                    text = "Type to search all saved conversations.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LeakColors.Muted,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    } else {
                        items(recentSearches, key = { it }) { term ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = LeakTapTarget)
                                    .clip(RoundedCornerShape(LeakRadiusRow))
                                    .background(LeakColors.Surface)
                                    .glassBorder(cornerRadius = LeakRadiusRow)
                                    .leakPressable(
                                        onClick = {
                                            query = term
                                            onAddRecent(term)
                                        },
                                        role = Role.Button,
                                        onClickLabel = "Search $term",
                                        shape = RoundedCornerShape(LeakRadiusRow),
                                    )
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                LeakIcon(
                                    icon = LeakIcons.Search,
                                    contentDescription = null,
                                    tint = LeakColors.Muted,
                                    size = 16.dp,
                                )
                                Text(
                                    text = term,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = LeakColors.Text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                LeakIcon(
                                    icon = LeakIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = LeakColors.Muted,
                                    size = 16.dp,
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        SectionLabel(
                            text = if (results.isEmpty()) {
                                "No matches"
                            } else {
                                "${results.size} match${if (results.size == 1) "" else "es"}"
                            },
                        )
                    }
                    if (results.isEmpty()) {
                        item {
                            Text(
                                text = "No saved conversation contains \"${query.trim()}\". Try a shorter phrase.",
                                style = MaterialTheme.typography.bodySmall,
                                color = LeakColors.Muted,
                            )
                        }
                    }
                    items(results, key = { "${it.sessionId}-${it.item.id}" }) { hit ->
                        val item = hit.item
                        val label = when (item.kind) {
                            ChatViewModel.Kind.USER -> "You"
                            ChatViewModel.Kind.ASSISTANT -> "LeakCode"
                            ChatViewModel.Kind.THINKING -> "Thinking"
                            ChatViewModel.Kind.ERROR -> "Error"
                        }
                        val shape = RoundedCornerShape(LeakRadiusRow)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(LeakColors.Surface)
                                .glassBorder(cornerRadius = LeakRadiusRow)
                                .leakPressable(
                                    onClick = {
                                        onAddRecent(query.trim())
                                        onOpenSession(hit.sessionId)
                                        onClose()
                                    },
                                    role = Role.Button,
                                    onClickLabel = "Open ${hit.sessionTitle.ifBlank { "chat" }}",
                                    shape = shape,
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(LeakColors.RedTint)
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (item.kind == ChatViewModel.Kind.ERROR) {
                                            LeakColors.RedText
                                        } else {
                                            LeakColors.Text
                                        },
                                    )
                                }
                                Text(
                                    text = hit.sessionTitle.ifBlank { "New chat" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LeakColors.RedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                LeakIcon(
                                    icon = LeakIcons.ArrowRight,
                                    contentDescription = null,
                                    tint = LeakColors.Muted,
                                    size = 14.dp,
                                )
                            }
                            Text(
                                text = item.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = LeakColors.Text,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
