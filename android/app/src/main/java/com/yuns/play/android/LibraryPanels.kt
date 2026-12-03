package com.yuns.play.android

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
internal fun FocusButton(
    title: String, modifier: Modifier = Modifier, enabled: Boolean = true,
    selected: Boolean = false, onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val color = when {
        focused -> MaterialTheme.colorScheme.primary
        selected -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val focusModifier = modifier.onFocusChanged { focused = it.hasFocus }
        .border(if (focused || selected) 2.dp else 1.dp, color, shape)
    val television = (LocalConfiguration.current.uiMode and Configuration.UI_MODE_TYPE_MASK) ==
        Configuration.UI_MODE_TYPE_TELEVISION
    if (television) {
        val palette = MaterialTheme.colorScheme
        androidx.tv.material3.Button(
            onClick = onClick, enabled = enabled, modifier = focusModifier,
            colors = androidx.tv.material3.ButtonDefaults.colors(
                containerColor = palette.surface, contentColor = palette.onSurface,
                focusedContainerColor = palette.primary, focusedContentColor = palette.onPrimary,
            ),
        ) {
            androidx.tv.material3.Text(title)
        }
        return
    }
    OutlinedButton(
        onClick = onClick, enabled = enabled, shape = shape,
        modifier = focusModifier,
    ) { Text(title) }
}

@Composable
internal fun VideoTile(
    video: Video, watch: Watch?, modifier: Modifier, playable: Boolean, inList: Boolean,
    play: () -> Unit, save: () -> Unit, move: () -> Unit, remove: () -> Unit,
    browseChannel: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val outline = if (focused) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier
    val action = stringResource(if ((watch?.resumePosition ?: 0) > 0) R.string.resume else R.string.play)
    Card(modifier.then(outline), shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().onFocusChanged { focused = it.hasFocus }.clickable(
            enabled = playable, onClickLabel = action, role = Role.Button, onClick = play,
        )) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_play), contentDescription = null, modifier = Modifier.size(36.dp))
                YouTubeThumbnail(video.thumbnail, Modifier.fillMaxSize())
            }
            if (watch != null && watch.duration > 0) {
                LinearProgressIndicator(
                    progress = { (watch.position.toFloat() / watch.duration).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(video.title, Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center) {
                Text(video.channel.ifBlank { video.title }.take(1).uppercase(),
                    style = MaterialTheme.typography.labelLarge)
                YouTubeThumbnail(video.channelAvatar, Modifier.fillMaxSize())
            }
            val category = video.category.takeIf { video.youtubeId == null }.orEmpty()
            val metadata = listOf(video.channel, category, video.publishedAt.take(10))
                .filter(String::isNotBlank).joinToString(" · ")
            Text(metadata, Modifier.weight(1f).padding(start = 8.dp), maxLines = 2,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box {
                ActionIcon(R.drawable.ic_more, R.string.video_actions, { menu = true })
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.save_to)) },
                        onClick = { menu = false; save() })
                    if (browseChannel != null) DropdownMenuItem(
                        text = { Text(stringResource(R.string.youtube_channel)) },
                        onClick = { menu = false; browseChannel() },
                    )
                    if (inList) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.move)) },
                            onClick = { menu = false; move() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.remove)) },
                            onClick = { menu = false; remove() })
                    }
                }
            }
        }
    }
}

@Composable
internal fun FolderRow(folder: Folder, open: () -> Unit, rename: () -> Unit, delete: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        FocusButton(folder.name, Modifier.fillMaxWidth(), onClick = open)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FocusButton(stringResource(R.string.rename), onClick = rename)
            FocusButton(stringResource(R.string.delete), onClick = delete)
        }
    }
}

@Composable
internal fun AddMediaDialog(dismiss: () -> Unit, save: (Video) -> Unit) {
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.add_media)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text(stringResource(R.string.authorized_media)) }
                item {
                    OutlinedTextField(
                        url, { url = it; invalid = false }, label = { Text(stringResource(R.string.media_url)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        singleLine = true, isError = invalid,
                        supportingText = if (invalid) {
                            { Text(stringResource(R.string.invalid_url)) }
                        } else null,
                    )
                }
                item { OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.title)) }, singleLine = true) }
                item { OutlinedTextField(channel, { channel = it }, label = { Text(stringResource(R.string.channel)) }, singleLine = true) }
                item { OutlinedTextField(category, { category = it }, label = { Text(stringResource(R.string.category)) }, singleLine = true) }
            }
        },
        confirmButton = {
            FocusButton(stringResource(R.string.save)) {
                val video = Video.fromUrl(url, title, channel, category)
                if (video == null) invalid = true else { save(video); dismiss() }
            }
        },
        dismissButton = { FocusButton(stringResource(R.string.cancel), onClick = dismiss) },
    )
}

@Composable
internal fun FolderDialog(folder: Folder, dismiss: () -> Unit, save: (String) -> Unit) {
    var name by remember(folder.id) { mutableStateOf(folder.name) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(if (folder.id == 0L) R.string.new_folder else R.string.rename)) },
        text = { OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.folder_name)) }, singleLine = true) },
        confirmButton = {
            FocusButton(stringResource(R.string.save), enabled = name.isNotBlank()) { save(name); dismiss() }
        },
        dismissButton = { FocusButton(stringResource(R.string.cancel), onClick = dismiss) },
    )
}

@Composable
internal fun DestinationDialog(folders: List<Folder>, source: Long?, dismiss: () -> Unit, save: (Long) -> Unit) {
    var parent by remember { mutableStateOf(LibraryStore.ROOT) }
    val current = folders.firstOrNull { it.id == parent }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(current?.name?.takeIf(String::isNotBlank) ?: stringResource(R.string.my_list)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (parent != LibraryStore.ROOT) item {
                    FocusButton(stringResource(R.string.up)) { parent = current?.parent ?: LibraryStore.ROOT }
                }
                items(folders.filter { it.parent == parent }, key = Folder::id) { folder ->
                    FocusButton(folder.name, Modifier.fillMaxWidth()) { parent = folder.id }
                }
            }
        },
        confirmButton = {
            FocusButton(
                stringResource(if (source == null) R.string.save_here else R.string.move_here),
                enabled = parent != source,
            ) { save(parent); dismiss() }
        },
        dismissButton = { FocusButton(stringResource(R.string.cancel), onClick = dismiss) },
    )
}

@Composable
internal fun Confirm(@StringRes title: Int, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(if (title == R.string.delete_folder) R.string.delete_folder_detail else R.string.clear_history_detail)) },
        confirmButton = { FocusButton(stringResource(R.string.confirm)) { confirm(); dismiss() } },
        dismissButton = { FocusButton(stringResource(R.string.cancel), onClick = dismiss) },
    )
}
