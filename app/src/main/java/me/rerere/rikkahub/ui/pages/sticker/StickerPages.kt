package me.rerere.rikkahub.ui.pages.sticker

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.sticker.Sticker
import me.rerere.rikkahub.data.sticker.StickerRepository
import me.rerere.rikkahub.ui.components.nav.BackButton
import org.koin.compose.koinInject
import java.io.File

@Composable
fun StickerLibraryPage() {
    val repository: StickerRepository = koinInject()
    val library by repository.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<Sticker?>(null) }
    var removing by remember { mutableStateOf<Sticker?>(null) }

    fun save(errorMessage: Int = R.string.sticker_error, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = errorMessage
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(repository) { save { repository.refresh() } }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) save(R.string.sticker_import_error) { repository.importSticker(uri) }
    }
    Scaffold(topBar = {
        LargeFlexibleTopAppBar(
            title = { Text(stringResource(R.string.sticker_library_title)) },
            navigationIcon = { BackButton() },
        )
    }) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.sticker_ai_access)) },
                    supportingContent = { Text(stringResource(R.string.sticker_ai_explanation)) },
                    trailingContent = {
                        Switch(
                            checked = library.aiAllowed,
                            enabled = !busy,
                            onCheckedChange = { enabled -> save { repository.setAiAllowed(enabled) } },
                        )
                    },
                )
            }
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { importer.launch(arrayOf("image/jpeg", "image/png", "image/webp", "image/gif")) },
                        enabled = !busy,
                    ) {
                        Text(stringResource(R.string.sticker_import))
                    }
                    error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                    if (!busy && library.stickers.isEmpty()) Text(stringResource(R.string.sticker_empty))
                }
            }
            items(library.stickers, key = { it.id }) { sticker ->
                Column {
                    StickerItem(sticker, repository)
                    Row(Modifier.padding(start = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { editing = sticker }, enabled = !busy) {
                            Text(stringResource(R.string.sticker_edit))
                        }
                        TextButton(onClick = { removing = sticker }, enabled = !busy) {
                            Text(stringResource(R.string.sticker_delete))
                        }
                    }
                }
            }
        }
    }

    editing?.let { sticker ->
        StickerEditDialog(sticker, onDismiss = { editing = null }) { name, tags ->
            editing = null
            save { repository.updateSticker(sticker.id, name, tags) }
        }
    }
    removing?.let { sticker ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.sticker_delete)) },
            text = { Text(stringResource(R.string.sticker_delete_confirm, sticker.name)) },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    save { repository.deleteSticker(sticker.id) }
                }) { Text(stringResource(R.string.sticker_delete)) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.sticker_cancel)) } },
        )
    }
}

@Composable
fun StickerPickerDialog(onDismiss: () -> Unit, onSelect: (String) -> Unit, onManage: () -> Unit) {
    val repository: StickerRepository = koinInject()
    val library by repository.state.collectAsStateWithLifecycle()
    var loadFailed by remember { mutableStateOf(false) }
    LaunchedEffect(repository) {
        try {
            repository.refresh()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadFailed = true
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sticker_picker_title)) },
        text = {
            when {
                loadFailed -> Text(stringResource(R.string.sticker_error))
                library.stickers.isEmpty() -> Text(stringResource(R.string.sticker_empty))
                else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(library.stickers, key = { it.id }) { sticker ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StickerItem(sticker, repository, Modifier.weight(1f))
                            TextButton(onClick = { onSelect(sticker.id) }) { Text(stringResource(R.string.sticker_select)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onManage) { Text(stringResource(R.string.sticker_manage)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.sticker_cancel)) } },
    )
}

@Composable
private fun StickerItem(sticker: Sticker, repository: StickerRepository, modifier: Modifier = Modifier) {
    val file by produceState<File?>(null, repository, sticker.id) {
        try {
            value = repository.imageFile(sticker.id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            value = null
        }
    }
    ListItem(
        modifier = modifier,
        leadingContent = {
            AsyncImage(
                model = file,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                contentScale = ContentScale.Fit,
            )
        },
        headlineContent = { Text(sticker.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = if (sticker.tags.isNotEmpty()) {
            { Text(sticker.tags.joinToString(" · "), maxLines = 2, overflow = TextOverflow.Ellipsis) }
        } else {
            null
        },
    )
}

@Composable
private fun StickerEditDialog(sticker: Sticker, onDismiss: () -> Unit, onSave: (String, List<String>) -> Unit) {
    var name by remember(sticker.id) { mutableStateOf(sticker.name) }
    var tags by remember(sticker.id) { mutableStateOf(sticker.tags.joinToString(", ")) }
    val normalizedTags = tags.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    val valid = name.isNotBlank() && name.trim().length <= 80 &&
        normalizedTags.size <= 12 && normalizedTags.all { it.length <= 32 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sticker_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name,
                    { name = it.take(80) },
                    label = { Text(stringResource(R.string.sticker_name)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    tags,
                    { tags = it.take(420) },
                    label = { Text(stringResource(R.string.sticker_tags)) },
                    isError = !valid && tags.isNotBlank(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim(), normalizedTags) }, enabled = valid) {
                Text(stringResource(R.string.sticker_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.sticker_cancel)) } },
    )
}
