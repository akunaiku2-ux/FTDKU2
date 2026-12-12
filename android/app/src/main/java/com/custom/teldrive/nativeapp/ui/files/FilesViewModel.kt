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
import com.custom.teldrive.nativeapp.service.Aria2Runtime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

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
        val errorMessage: String? = null
    )

    private val _ui = MutableStateFlow(FilesUiState())
    val ui: StateFlow<FilesUiState> = _ui.asStateFlow()

    private val parentId = MutableStateFlow<String?>(null)
    private val search = MutableStateFlow<String?>(null)

    val files: Flow<PagingData<FileEntry>> = parentId.flatMapLatest { parent ->
        Pager(
            config = PagingConfig(pageSize = 100, enablePlaceholders = false, prefetchDistance = 20),
            pagingSourceFactory = {
                FilePagingSource(
                    api = apiFactory(),
                    parentId = parent,
                    search = search.value
                )
            }
        ).flow.cachedIn(viewModelScope)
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
        parentId.value = parentId.value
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

    fun clearSelection() {
        _ui.value = _ui.value.copy(selection = emptySet())
    }

    fun openWith(entry: FileEntry) {
        Aria2Runtime.notifyActivity()
        // Deep-link to viewers is handled by navigation; record activity so the
        // engine does not idle-shutdown mid-playback.
    }

    fun deleteSelection(onDone: (String) -> Unit = {}) {
        val ids = _ui.value.selection
        viewModelScope.launch {
            ids.forEach { id ->
                runCatching { apiFactory().trash(id) }
            }
            _ui.value = _ui.value.copy(selection = emptySet())
            onDone("Moved ${ids.size} item(s) to trash")
        }
    }
}
