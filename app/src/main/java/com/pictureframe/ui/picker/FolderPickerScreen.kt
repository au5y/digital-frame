package com.pictureframe.ui.picker

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pictureframe.ui.theme.FrameIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderPickerScreen(
    hasFolder: Boolean,
    initialIncludeSubfolders: Boolean,
    onChoose: (path: String, display: String, includeSubfolders: Boolean) -> Unit,
    onClose: () -> Unit,
    vm: FolderPickerViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var includeSub by rememberSaveable { mutableStateOf(initialIncludeSubfolders) }

    BackHandler(enabled = !state.isRoot || hasFolder) {
        if (!vm.up()) onClose()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.title) },
                navigationIcon = {
                    if (!state.isRoot) {
                        IconButton(onClick = { vm.up() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up")
                        }
                    }
                },
                actions = {
                    if (hasFolder) {
                        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close") }
                    }
                },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        val l = state.listing
                        Text(
                            if (l == null) "…" else "${l.imageCount} photos · ${l.videoCount} videos in this folder",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        if (includeSub) {
                            Text("Subfolders included", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text("Include subfolders")
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = includeSub, onCheckedChange = { includeSub = it })
                    Spacer(Modifier.width(24.dp))
                    Button(
                        onClick = { onChoose(state.path, state.display.ifEmpty { "Dropbox" }, includeSub) },
                        enabled = !state.loading && state.error == null,
                    ) { Text("Play this folder") }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.error != null -> Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(state.error ?: "", color = MaterialTheme.colorScheme.error)
                    Button(onClick = vm::retry) { Text("Retry") }
                }
                state.listing?.folders.isNullOrEmpty() -> Text(
                    "No subfolders",
                    Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodyLarge,
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(state.listing!!.folders, key = { it.path }) { folder ->
                        ListItem(
                            modifier = Modifier.clickable { vm.open(folder.path, folder.display) },
                            leadingContent = { Icon(FrameIcons.Folder, contentDescription = null) },
                        ) { Text(folder.name) }
                        HorizontalDivider()
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}
