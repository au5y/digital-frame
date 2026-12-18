package com.pictureframe.ui.picker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pictureframe.container
import com.pictureframe.data.dropbox.FolderListing
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PickerState(
    val path: String = "",
    val display: String = "",
    val listing: FolderListing? = null,
    val loading: Boolean = true,
    val error: String? = null,
) {
    val isRoot get() = path.isEmpty()
    val title get() = if (isRoot) "Dropbox" else display.substringAfterLast('/')
}

class FolderPickerViewModel(app: Application) : AndroidViewModel(app) {
    private val dropbox = app.container.dropbox
    private val _state = MutableStateFlow(PickerState())
    val state: StateFlow<PickerState> = _state.asStateFlow()
    private val stack = ArrayDeque<Pair<String, String>>()
    private var job: Job? = null

    init {
        load("", "")
    }

    fun open(path: String, display: String) {
        stack.addLast(_state.value.path to _state.value.display)
        load(path, display)
    }

    /** Returns false when already at the root. */
    fun up(): Boolean {
        val (path, display) = stack.removeLastOrNull() ?: return false
        load(path, display)
        return true
    }

    fun retry() = load(_state.value.path, _state.value.display)

    private fun load(path: String, display: String) {
        job?.cancel()
        _state.value = PickerState(path, display, loading = true)
        job = viewModelScope.launch {
            _state.value = try {
                PickerState(path, display, dropbox.listFolder(path), loading = false)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                PickerState(path, display, loading = false, error = e.message ?: "Couldn't load folder")
            }
        }
    }
}
