package com.aureo.player.ui.browser

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aureo.player.data.AppPreferences
import com.aureo.player.data.BrowserEntry
import com.aureo.player.data.DirectFolderRepository
import com.aureo.player.data.FolderRepository
import com.aureo.player.data.SafFolderRepository
import com.aureo.player.data.SortOrder
import com.aureo.player.data.comparatorFor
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
 * Owns the folder navigation stack and current listing. Uses [AndroidViewModel] so the
 * default factory supplies the [Application] context — no custom factory needed.
 */
class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val saf = SafFolderRepository(application)
    private val direct = DirectFolderRepository(application)
    private val prefs = AppPreferences(application)
    private var repo: FolderRepository = saf

    private var rootUri: Uri? = null
    private var loadToken = 0
    private var rawEntries: List<BrowserEntry> = emptyList()

    var state by mutableStateOf(BrowserUiState())
        private set

    init {
        viewModelScope.launch {
            prefs.sortOrder.collect { order ->
                if (order != state.sortOrder) {
                    state = state.copy(sortOrder = order, entries = rawEntries.sortedWith(comparatorFor(order)))
                }
            }
        }
    }

    /** Point the browser at [uri]; [isDirect] selects the file:// vs SAF backend. */
    fun setRoot(uri: Uri, isDirect: Boolean) {
        if (uri == rootUri && state.stack.isNotEmpty()) return
        repo = if (isDirect) direct else saf
        rootUri = uri
        loadInto(listOf(FolderRef(uri, repo.displayName(uri))))
    }

    fun enter(entry: BrowserEntry) {
        if (!entry.isDirectory) return
        loadInto(state.stack + FolderRef(entry.uri, entry.name))
    }

    fun navigateTo(index: Int) {
        if (index in state.stack.indices && index != state.stack.lastIndex) {
            loadInto(state.stack.subList(0, index + 1))
        }
    }

    /** @return true if it moved up a level, false if already at the root. */
    fun goUp(): Boolean {
        if (!state.canGoUp) return false
        loadInto(state.stack.dropLast(1))
        return true
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch { prefs.setSortOrder(order) }
    }

    private fun loadInto(stack: List<FolderRef>) {
        val folder = stack.last().uri
        val token = ++loadToken
        state = state.copy(loading = true, stack = stack)
        viewModelScope.launch {
            val entries = repo.list(folder)
            val cover = repo.findCover(folder)
            if (token == loadToken) {
                rawEntries = entries
                state = state.copy(
                    loading = false,
                    entries = entries.sortedWith(comparatorFor(state.sortOrder)),
                    coverUri = cover,
                )
            }
        }
    }
}
