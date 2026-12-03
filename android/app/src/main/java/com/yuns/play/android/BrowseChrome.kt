package com.yuns.play.android

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowseHeader(
    dark: Boolean, unread: Boolean, search: () -> Unit, settings: () -> Unit,
    notifications: () -> Unit, profile: () -> Unit,
) {
    TopAppBar(
        title = { BrandLogo(dark) },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        actions = {
            ActionIcon(R.drawable.ic_notifications, R.string.notifications, notifications, unread)
            ActionIcon(R.drawable.ic_search, R.string.search_videos, search)
            ActionIcon(R.drawable.ic_settings, R.string.settings, settings)
            ActionIcon(R.drawable.ic_profile, R.string.profile, profile)
        },
    )
}

@Composable
private fun BrandLogo(dark: Boolean) {
    val logo = painterResource(R.drawable.yuns_logo)
    Box(Modifier.width(112.dp).height(42.dp), contentAlignment = Alignment.Center) {
        if (!dark) {
            for ((x, y) in listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
                Image(
                    logo, null, Modifier.fillMaxSize().absoluteOffset(x.dp, y.dp),
                    colorFilter = ColorFilter.tint(darkLogoEdge),
                )
            }
        }
        Image(logo, stringResource(R.string.app_name), Modifier.fillMaxSize())
    }
}

private val darkLogoEdge = androidx.compose.ui.graphics.Color(0xB0101426)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun ActionIcon(
    @DrawableRes icon: Int, @StringRes label: Int, action: () -> Unit, badge: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val border = if (focused) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
        else Modifier
    IconButton(
        onClick = action,
        modifier = Modifier.size(48.dp).onFocusChanged { focused = it.hasFocus }.then(border),
    ) {
        BadgedBox(badge = { if (badge) Badge() }) {
            Icon(painterResource(icon), stringResource(label))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun HomeChips(selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(R.string.all_videos, R.string.recommendations, R.string.youtube_popular, R.string.history)
            .forEach { label ->
                var focused by remember { mutableStateOf(false) }
                val focusBorder = if (focused) Modifier.border(
                    2.dp, MaterialTheme.colorScheme.primary, CircleShape,
                ) else Modifier
                FilterChip(
                    selected = selected == label, onClick = { onSelect(label) },
                    label = { Text(stringResource(label)) },
                    modifier = Modifier.onFocusChanged { focused = it.hasFocus }.then(focusBorder),
                )
            }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BrowseSearch(
    query: String, onQuery: (String) -> Unit, suggestions: List<String>, hasHistory: Boolean,
    choose: (String) -> Unit, clearHistory: () -> Unit, searchLocal: () -> Unit,
    searchYouTube: () -> Unit, close: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    OutlinedTextField(
        query, onQuery, Modifier.fillMaxWidth().focusRequester(focus),
        label = { Text(stringResource(R.string.search)) }, singleLine = true,
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) searchLocal() }),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FocusButton(stringResource(R.string.search), enabled = query.isNotBlank(), onClick = searchLocal)
        FocusButton(stringResource(R.string.youtube_search), enabled = query.isNotBlank(), onClick = searchYouTube)
        FocusButton(stringResource(R.string.close), onClick = close)
        if (hasHistory) FocusButton(stringResource(R.string.clear_search_history), onClick = clearHistory)
    }
    if (suggestions.isNotEmpty()) {
        Text(stringResource(if (query.isBlank()) R.string.recent_searches else R.string.local_suggestions),
            style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), maxLines = 2) {
            suggestions.forEach { suggestion -> FocusButton(suggestion.take(60)) { choose(suggestion) } }
        }
    }
}

@Composable
internal fun ChannelHeader(profile: ChannelProfile) {
    Card {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            YouTubeThumbnail(profile.avatar, Modifier.size(56.dp))
            Column(Modifier.weight(1f)) {
                Text(profile.title, style = MaterialTheme.typography.headlineSmall)
                if (profile.description.isNotBlank()) Text(profile.description, maxLines = 4)
            }
        }
    }
}

@Composable
internal fun AccountPanel(
    notifications: Boolean, connected: Boolean, notices: List<String>, close: () -> Unit, settings: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(if (notifications) R.string.notifications else R.string.profile)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (notifications) {
                    if (notices.isEmpty()) Text(stringResource(R.string.notifications_empty))
                    else notices.forEach { Text(it) }
                } else {
                    Text(stringResource(R.string.guest))
                    Text(stringResource(if (connected) R.string.provider_configured else R.string.provider_unconfigured))
                }
            }
        },
        confirmButton = { FocusButton(stringResource(R.string.close), onClick = close) },
        dismissButton = if (!notifications) {
            { FocusButton(stringResource(R.string.settings), onClick = settings) }
        } else null,
    )
}
