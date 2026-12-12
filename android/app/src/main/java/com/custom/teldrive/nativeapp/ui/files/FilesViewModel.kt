package com.custom.teldrive.nativeapp.ui.files

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.cachedIn
import com.custom.teldrive.nativeapp.data.net.FileEntry
import com.custom.teldrive.nativeapp.data.net.TeldriveApi
import com.custom.teldrive.nativeapp.data.net.ViewerKind
import com.custom.teldrive.nativeapp.data.net.ViewerRouting
import com.custom.teldrive.nativeapp.service.Aria2Runtime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import java.io.File

/**
 * Paging 3 source over the engine's cursor pagination (`nextCursor`) so
 * 50,000+ item folders scroll smoothly without ever loading the whole list.
 */
class FilePagingSource(
    private val api: TeldriveApi,
    private val parentId: String?,
    private val search: String? = null,
    private val kind: String? = null
) : PagingSource<String, FileEntry>() {

    override fun getRefreshKey(state: PagingState<String, FileEntry>): String? = null

    override suspend fun load(params: LoadParams<String>): LoadResult<String, FileEntry> {
        return try {
            val response = api.listFiles(
                parentId = parentId,
                search = search,
                kind = kind,
                cursor = params.key,
                limit = params.loadSize.coerceAtMost(200)
            )
            LoadResult.Page(
                data = response.items,
                prevKey = null,
                nextKey = response.nextCursor
            )
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class FilesViewModel(
    private val apiFactory: () -> TeldriveApi
) : ViewModel() {

    data class FilesUiState(
        val breadcrumbs: List<Pair<String, String?>> = listOf("Drive" to null),
        val search: String = "",
        val gridMode: Boolean = false,
        val sort: String = "name",
        val order: String = "asc",
        val selection: Set<String> = emptySet(),
        val errorMessage: String? = null,
        val message: String? = null
    )

    private val _ui = MutableStateFlow(FilesUiState())
    val ui: StateFlow<FilesUiState> = _ui.asStateFlow()

    private val parentId = MutableStateFlow<String?>(null)
    private val search = MutableStateFlow<String?>(null)

    private val refreshTick = MutableStateFlow(0)

    val files: Flow<PagingData<FileEntry>> =
        combine(parentId, search, refreshTick) { parent, query, _ -> parent to query }
            .flatMapLatest { (parent, query) ->
                Pager(
                    config = PagingConfig(pageSize = 100, enablePlaceholders = false, prefetchDistance = 20),
                    pagingSourceFactory = {
                        FilePagingSource(api = apiFactory(), parentId = parent, search = query)
                    }
                ).flow.cachedIn(viewModelScope)
            }

    /** Re-read the current folder after a mutation (create/delete). */
    private fun refresh() {
        refreshTick.value = refreshTick.value + 1
    }

    private fun notify(text: String) {
        _ui.value = _ui.value.copy(message = text)
    }

    fun showMessage(text: String) = notify(text)

    fun consumeMessage() {
        if (_ui.value.message != null) _ui.value = _ui.value.copy(message = null)
    }

    fun openFolder(entry: FileEntry) {
        if (!entry.isDirectory) return
        _ui.value = _ui.value.copy(
            breadcrumbs = _ui.value.breadcrumbs + (entry.name to entry.id),
            selection = emptySet()
        )
        parentId.value = entry.id
    }

    fun navigateTo(crumbIndex: Int) {
        val crumbs = _ui.value.breadcrumbs
        if (crumbIndex !in crumbs.indices) return
        _ui.value = _ui.value.copy(
            breadcrumbs = crumbs.subList(0, crumbIndex + 1),
            selection = emptySet()
        )
        parentId.value = crumbs[crumbIndex].second
    }

    fun updateSearch(value: String) {
        _ui.value = _ui.value.copy(search = value)
        search.value = value.ifBlank { null }
    }

    fun toggleView() {
        _ui.value = _ui.value.copy(gridMode = !_ui.value.gridMode)
    }

    fun toggleSort() {
        val next = when (_ui.value.sort to _ui.value.order) {
            "name" to "asc" -> "name" to "desc"
            "name" to "desc" -> "modTime" to "desc"
            else -> "name" to "asc"
        }
        _ui.value = _ui.value.copy(sort = next.first, order = next.second)
    }

    fun toggleSelection(id: String) {
        val current = _ui.value.selection
        _ui.value = _ui.value.copy(
            selection = if (id in current) current - id else current + id
        )
    }


    /**
     * Prepares playback for an entry and keeps the engine awake. The composable
     * picks the viewer from [ViewerRouting.kindOf] and uses [streamSource] for
     * media or [fetchFile]/[fetchText] for local rendering.
     */
    fun openWith(entry: FileEntry): Boolean {
        if (ViewerRouting.kindOf(entry) == ViewerKind.UNSUPPORTED) return false
        Aria2Runtime.notifyActivity()
        return true
    }

    /** URL + Authorization header for Media3 (it does not share this client). */
    fun streamSource(entry: FileEntry): Pair<String, String?> =
        apiFactory().contentUrl(entry.id, entry.name) to apiFactory().bearerHeader()

    suspend fun fetchFile(cacheDir: File, entry: FileEntry): File = apiFactory().downloadContent(
        entry,
        File(cacheDir, "viewer-${entry.id}.${ViewerRouting.extension(entry.name)}")
    )

    suspend fun fetchText(entry: FileEntry): String = apiFactory().textContent(entry)

    /** Trash exactly the tapped entry — never the whole multi-select set. */
    fun deleteEntry(entry: FileEntry) {
        viewModelScope.launch {
            runCatching { apiFactory().trash(entry.id) }
                .onSuccess { notify("Moved \"${entry.name}\" to trash") }
                .onFailure { notify("Delete failed: ${it.message ?: "unknown error"}") }
            refresh()
        }
    }

    fun createFolder(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            runCatching { apiFactory().createFolder(clean, parentId.value) }
                .onSuccess { notify("Folder \"$clean\" created") }
                .onFailure { notify("Create folder failed: ${it.message ?: "unknown error"}") }
            refresh()
        }
    }

    /** Hands a URL/magnet/torrent to the embedded aria2 engine. */
    fun addDownloadUrl(url: String) {
        val clean = url.trim()
        if (clean.isBlank()) return
        val client = Aria2Runtime.client
        if (client == null) {
            notify("Download engine is not running yet — open Transfers and retry")
            return
        }
        viewModelScope.launch {
            runCatching { client.addUri(listOf(clean)) }
                .onSuccess { notify("Queued in Transfers") }
                .onFailure { notify("Could not queue download: ${it.message ?: "unknown error"}") }
        }
    }

    /** Bulk delete for the multi-select bar. Per-entry deletes use [deleteEntry]. */
    fun deleteSelection(onDone: (String) -> Unit = {}) {
        val ids = _ui.value.selection
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { id ->
                runCatching { apiFactory().trash(id) }
            }
            _ui.value = _ui.value.copy(selection = emptySet())
            val text = "Moved ${ids.size} item(s) to trash"
            notify(text)
            onDone(text)
            refresh()
        }
    }

    fun clearSelection() {
        _ui.value = _ui.value.copy(selection = emptySet())
    }
}
