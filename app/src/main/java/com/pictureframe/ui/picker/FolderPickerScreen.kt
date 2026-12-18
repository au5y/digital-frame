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
import com.pictureframe.data.dropbox.RemoteFile
import com.pictureframe.data.dropbox.MediaKind
import com.pictureframe.container
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.produceState
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextField
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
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

@Composable
fun FolderPickerScreen(
    hasFolder: Boolean,
    initialIncludeSubfolders: Boolean,
    onChoose: (path: String, display: String, includeSubfolders: Boolean) -> Unit,
    onClose: () -> Unit,
    onHome: () -> Unit = {},
    vm: FolderPickerViewModel = viewModel(key = LocalContext.current.container.source.serviceName),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var includeSub by rememberSaveable { mutableStateOf(initialIncludeSubfolders) }

    BackHandler {
        if (!vm.up()) { if (hasFolder) onClose() else onHome() }
    }

    FolderPickerContent(
        state = state,
        hasFolder = hasFolder,
        includeSub = includeSub,
        onIncludeSubChange = { includeSub = it },
        onOpen = vm::open,
        onUp = { vm.up() },
        onRetry = vm::retry,
        onOpenSearch = vm::openSearch,
        onCloseSearch = vm::closeSearch,
        onQueryChange = vm::setQuery,
        onChoose = { onChoose(state.path, state.display.ifEmpty { state.service }, includeSub) },
        onClose = onClose,
        onHome = onHome,
        thumbnail = LocalContext.current.container.previews::load,
    )
}

/** Stateless picker UI, driven by [state]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderPickerContent(
    state: PickerState,
    hasFolder: Boolean,
    includeSub: Boolean,
    onIncludeSubChange: (Boolean) -> Unit,
    onOpen: (path: String, display: String) -> Unit,
    onUp: () -> Unit,
    onRetry: () -> Unit,
    onChoose: () -> Unit,
    onClose: () -> Unit,
    onHome: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onCloseSearch: () -> Unit = {},
    onQueryChange: (String) -> Unit = {},
    thumbnail: suspend (path: String) -> ImageBitmap? = { null },
) {
    val search = state.search
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (search != null) {
                        SearchField(search.query, state, onQueryChange)
                    } else {
                        Text(state.title)
                    }
                },
                navigationIcon = {
                    if (search != null) {
                        IconButton(onClick = onCloseSearch) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search")
                        }
                    } else if (!state.isRoot) {
                        IconButton(onClick = onUp) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up")
                        }
                    }
                },
                actions = {
                    if (search == null) {
                        IconButton(onClick = onOpenSearch) {
                            Icon(Icons.Filled.Search, contentDescription = "Search folders")
                        }
                    }
                    IconButton(onClick = onHome) { Icon(Icons.Filled.Home, contentDescription = "Home") }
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
                    Switch(checked = includeSub, onCheckedChange = onIncludeSubChange)
                    Spacer(Modifier.width(24.dp))
                    Button(
                        onClick = onChoose,
                        enabled = !state.loading && state.error == null,
                    ) { Text("Play this folder") }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            // Read once: the lazy list below may run after state has changed.
            val folders = state.listing?.folders.orEmpty()
            val media = state.listing?.media.orEmpty()
            if (search != null && search.query.isNotBlank()) {
                SearchResults(search, onOpen)
                return@Box
            }
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.error != null -> Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(state.error ?: "", color = MaterialTheme.colorScheme.error)
                    Button(onClick = onRetry) { Text("Retry") }
                }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    if (media.isNotEmpty()) {
                        item(key = "previews") { PreviewStrip(media, thumbnail) }
                    }
                    if (folders.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                "No subfolders",
                                Modifier.fillMaxWidth().padding(24.dp),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                    items(folders, key = { it.path }) { folder ->
                        ListItem(
                            modifier = Modifier.clickable { onOpen(folder.path, folder.display) },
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

@Composable
private fun SearchField(query: String, state: PickerState, onQueryChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text(if (state.isRoot) "Search all folders" else "Search in ${state.title}") },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

@Composable
private fun SearchResults(search: SearchState, onOpen: (path: String, display: String) -> Unit) {
    val results = search.results
    Box(Modifier.fillMaxSize()) {
        when {
            search.error != null -> Text(
                search.error, Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.error,
            )
            results == null && search.query.trim().length < 2 -> Text(
                "Type at least 2 letters", Modifier.align(Alignment.Center),
            )
            results == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            results.isEmpty() -> Text("No folders found", Modifier.align(Alignment.Center))
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(results, key = { it.path }) { folder ->
                    ListItem(
                        modifier = Modifier.clickable { onOpen(folder.path, folder.display) },
                        leadingContent = { Icon(FrameIcons.Folder, contentDescription = null) },
                        supportingContent = {
                            Text(folder.display.substringBeforeLast('/', "").ifEmpty { "/" })
                        },
                    ) { Text(folder.name) }
                    HorizontalDivider()
                }
            }
        }
    }
}

private const val MAX_PREVIEWS = 60

/** Horizontal row of thumbnails for the photos and videos directly in this folder. */
@Composable
private fun PreviewStrip(media: List<RemoteFile>, thumbnail: suspend (String) -> ImageBitmap?) {
    Column(Modifier.padding(top = 12.dp, bottom = 8.dp)) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(media.take(MAX_PREVIEWS), key = { it.path }) { file -> PreviewTile(file, thumbnail) }
            if (media.size > MAX_PREVIEWS) {
                item(key = "more") {
                    Box(
                        Modifier.size(PREVIEW_SIZE).clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) { Text("+${media.size - MAX_PREVIEWS}", style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
        HorizontalDivider(Modifier.padding(top = 12.dp))
    }
}

private val PREVIEW_SIZE = 128.dp

@Composable
private fun PreviewTile(file: RemoteFile, thumbnail: suspend (String) -> ImageBitmap?) {
    val image by produceState<ImageBitmap?>(null, file.path) { value = thumbnail(file.path) }
    Box(
        Modifier.size(PREVIEW_SIZE).clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        image?.let {
            Image(
                bitmap = it,
                contentDescription = "Preview ${file.name}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (file.kind == MediaKind.VIDEO) {
            Icon(
                Icons.Filled.PlayArrow, contentDescription = "Video",
                tint = Color.White,
                modifier = Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)),
            )
        }
    }
}
