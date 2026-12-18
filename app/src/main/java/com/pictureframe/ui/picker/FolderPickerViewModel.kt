package com.pictureframe.ui.picker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pictureframe.container
import com.pictureframe.data.dropbox.FolderEntry
import com.pictureframe.data.dropbox.FolderListing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Folder search. [query] null = search closed; [results] null = nothing searched yet. */
data class SearchState(
    val query: String = "",
    val results: List<FolderEntry>? = null,
    val running: Boolean = false,
    val error: String? = null,
)

data class PickerState(
    val path: String = "",
    val display: String = "",
    val listing: FolderListing? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val search: SearchState? = null,
    val service: String = "Dropbox",
) {
    val isRoot get() = path.isEmpty()
    val title get() = if (isRoot) service else display.substringAfterLast('/')
}

class FolderPickerViewModel(app: Application) : AndroidViewModel(app) {
    private val dropbox = app.container.source
    private val _state = MutableStateFlow(PickerState(service = dropbox.serviceName))
    val state: StateFlow<PickerState> = _state.asStateFlow()
    private val stack = ArrayDeque<Pair<String, String>>()
    private var job: Job? = null
    private var searchJob: Job? = null

    init {
        load("", "")
    }

    fun open(path: String, display: String) {
        stack.addLast(_state.value.path to _state.value.display)
        closeSearch()
        load(path, display)
    }

    /** Closes search first; otherwise goes up a level. Returns false at the root. */
    fun up(): Boolean {
        if (_state.value.search != null) {
            closeSearch()
            return true
        }
        val (path, display) = stack.removeLastOrNull() ?: return false
        load(path, display)
        return true
    }

    fun retry() = load(_state.value.path, _state.value.display)

    fun openSearch() {
        _state.update { it.copy(search = SearchState()) }
    }

    fun closeSearch() {
        searchJob?.cancel()
        _state.update { it.copy(search = null) }
    }

    fun setQuery(query: String) {
        _state.update { it.copy(search = SearchState(query = query)) }
        searchJob?.cancel()
        val q = query.trim()
        if (q.length < MIN_QUERY) return
        val under = _state.value.path
        searchJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            _state.update { s -> s.copy(search = s.search?.copy(running = true)) }
            val next = try {
                SearchState(query, results = dropbox.searchFolders(q, under))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SearchState(query, error = e.message ?: "Search failed")
            }
            _state.update { s -> if (s.search?.query == query) s.copy(search = next) else s }
        }
    }

    private fun load(path: String, display: String) {
        job?.cancel()
        _state.update { PickerState(path, display, loading = true, search = it.search, service = it.service) }
        job = viewModelScope.launch {
            val listing = try {
                dropbox.listFolder(path)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Couldn't load folder") }
                return@launch
            }
            _state.update { it.copy(listing = listing, loading = false, error = null) }
        }
    }

    private companion object {
        const val MIN_QUERY = 2
        const val DEBOUNCE_MS = 350L
    }
}
