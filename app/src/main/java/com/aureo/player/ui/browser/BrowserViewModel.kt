package com.aureo.player.ui.browser

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aureo.player.data.BrowserEntry
import com.aureo.player.data.FolderRepository
import com.aureo.player.data.SortOrder
import com.aureo.player.data.SortPreferences
import com.aureo.player.data.comparatorFor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** One folder on the navigation stack. */
data class FolderRef(val uri: Uri, val name: String)

data class BrowserUiState(
    val loading: Boolean = false,
    val stack: List<FolderRef> = emptyList(),
    val entries: List<BrowserEntry> = emptyList(),
    val coverUri: Uri? = null,
    val sortOrder: SortOrder = SortOrder.NAME_ASC,
) {
    val currentFolder: Uri? get() = stack.lastOrNull()?.uri
    val canGoUp: Boolean get() = stack.size > 1
}

/**
 * Owns the folder navigation stack and current listing. Dependencies are injected (see the
 * `viewModel { }` initializer in MainScreen) so the class is unit-testable on the JVM.
 */
class BrowserViewModel(
    private val saf: FolderRepository,
    private val direct: FolderRepository,
    private val prefs: SortPreferences,
) : ViewModel() {

    private var repo: FolderRepository = saf
    private var rootUri: Uri? = null
    private var loadToken = 0
    private var rawEntries: List<BrowserEntry> = emptyList()

    private val _state = MutableStateFlow(BrowserUiState())
    val state: StateFlow<BrowserUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            prefs.sortOrder.collect { order ->
                if (order != _state.value.sortOrder) {
                    _state.value = _state.value.copy(
                        sortOrder = order,
                        entries = rawEntries.sortedWith(comparatorFor(order)),
                    )
                }
            }
        }
    }

    /** Point the browser at [uri]; [isDirect] selects the file:// vs SAF backend. */
    fun setRoot(uri: Uri, isDirect: Boolean) {
        if (uri == rootUri && _state.value.stack.isNotEmpty()) return
        repo = if (isDirect) direct else saf
        rootUri = uri
        loadInto(listOf(FolderRef(uri, repo.displayName(uri))))
    }

    fun enter(entry: BrowserEntry) {
        if (!entry.isDirectory) return
        loadInto(_state.value.stack + FolderRef(entry.uri, entry.name))
    }

    fun navigateTo(index: Int) {
        val stack = _state.value.stack
        if (index in stack.indices && index != stack.lastIndex) {
            loadInto(stack.subList(0, index + 1))
        }
    }

    /** @return true if it moved up a level, false if already at the root. */
    fun goUp(): Boolean {
        if (!_state.value.canGoUp) return false
        loadInto(_state.value.stack.dropLast(1))
        return true
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch { prefs.setSortOrder(order) }
    }

    private fun loadInto(stack: List<FolderRef>) {
        val folder = stack.last().uri
        val token = ++loadToken
        _state.value = _state.value.copy(loading = true, stack = stack)
        viewModelScope.launch {
            val entries = repo.list(folder)
            val cover = repo.findCover(folder)
            if (token == loadToken) {
                rawEntries = entries
                _state.value = _state.value.copy(
                    loading = false,
                    entries = entries.sortedWith(comparatorFor(_state.value.sortOrder)),
                    coverUri = cover,
                )
            }
        }
    }
}
