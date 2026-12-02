package com.yuns.play.android

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BrowseSettings(
    mode: String, hasApiKey: Boolean, saving: Boolean, saveKey: (String) -> Unit,
    onMode: (String) -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    val languages = listOf("" to R.string.automatic, "en" to R.string.english, "de" to R.string.german, "ar" to R.string.arabic)
    val selected = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    LazyColumn(
        Modifier.fillMaxSize().widthIn(max = 920.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineMedium) }
        item {
            SettingsGroup(R.string.theme) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to R.string.automatic, "light" to R.string.light, "dark" to R.string.dark)
                        .forEach { (value, label) ->
                            FocusButton(stringResource(label), selected = mode == value) { onMode(value) }
                        }
                }
            }
        }
        item {
            SettingsGroup(R.string.language) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    languages.forEach { (tag, label) ->
                        FocusButton(stringResource(label), selected = tag == selected) {
                            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                        }
                    }
                }
            }
        }
        item {
            SettingsGroup(R.string.provider_settings) {
                Text(
                    stringResource(if (hasApiKey) R.string.provider_configured else R.string.provider_unconfigured),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(stringResource(R.string.youtube_api_setup), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    draft, { draft = it }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.youtube_api_key)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FocusButton(stringResource(R.string.save), enabled = !saving && draft.isNotBlank()) {
                        saveKey(draft)
                        draft = ""
                    }
                    if (hasApiKey) FocusButton(stringResource(R.string.remove_key), enabled = !saving) {
                        saveKey("")
                    }
                }
            }
        }
        item { SettingsGroup(R.string.profile) { Text(stringResource(R.string.guest)) } }
    }
}

@Composable
private fun SettingsGroup(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}
