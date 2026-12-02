package com.yuns.play.android

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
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
    OutlinedButton(
        onClick = onClick, enabled = enabled, shape = shape,
        modifier = modifier.onFocusChanged { focused = it.hasFocus }
            .border(if (focused || selected) 2.dp else 1.dp, color, shape),
    ) { Text(title) }
}

@Composable
internal fun VideoTile(
    video: Video, watch: Watch?, modifier: Modifier, playable: Boolean, inList: Boolean,
    play: () -> Unit, save: () -> Unit, move: () -> Unit, remove: () -> Unit,
    browseChannel: (() -> Unit)? = null,
) {
    Card(modifier) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            YouTubeThumbnail(video.thumbnail)
            Text(video.title, style = MaterialTheme.typography.titleMedium)
            val category = video.category.takeIf { video.youtubeId == null }.orEmpty()
            val metadata = listOf(video.channel, category).filter(String::isNotBlank).joinToString(" · ")
            if (metadata.isNotEmpty()) Text(metadata, style = MaterialTheme.typography.bodySmall)
            if (video.publishedAt.length >= 10) {
                Text(video.publishedAt.take(10), style = MaterialTheme.typography.bodySmall)
            }
            if (watch != null && watch.duration > 0) {
                LinearProgressIndicator(
                    progress = { (watch.position.toFloat() / watch.duration).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            FocusButton(
                stringResource(if ((watch?.resumePosition ?: 0) > 0) R.string.resume else R.string.play),
                enabled = playable, onClick = play
            )
            FocusButton(stringResource(R.string.save_to), onClick = save)
            if (browseChannel != null) {
                FocusButton(stringResource(R.string.youtube_channel), onClick = browseChannel)
            }
            if (inList) {
                FocusButton(stringResource(R.string.move), onClick = move)
                FocusButton(stringResource(R.string.remove), onClick = remove)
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
