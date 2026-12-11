package com.custom.teldrive.nativeapp.ui.gallery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.custom.teldrive.nativeapp.data.net.FileEntry
import com.custom.teldrive.nativeapp.data.net.TeldriveApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Date-grouped media timeline backed by the engine's category queries. */
class GalleryViewModel(
    private val apiFactory: () -> TeldriveApi
) : ViewModel() {

    data class MediaSection(val label: String, val items: List<FileEntry>)

    data class GalleryUiState(
        val sections: List<MediaSection> = emptyList(),
        val loading: Boolean = true,
        val error: String? = null
    )

    private val _ui = MutableStateFlow(GalleryUiState())
    val ui: StateFlow<GalleryUiState> = _ui.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(loading = true, error = null)
            runCatching {
                val photos = apiFactory().listFiles(category = "photo", limit = 200).items
                val videos = apiFactory().listFiles(category = "video", limit = 200).items
                (photos + videos).sortedByDescending { it.modTime }
            }.onSuccess { media ->
                _ui.value = GalleryUiState(
                    sections = groupByDate(media),
                    loading = false
                )
            }.onFailure { e ->
                _ui.value = GalleryUiState(loading = false, error = e.message ?: "gallery failed")
            }
        }
    }

    private fun groupByDate(media: List<FileEntry>): List<MediaSection> {
        val grouped = LinkedHashMap<String, MutableList<FileEntry>>()
        for (entry in media) {
            val day = entry.modTime.take(10).ifBlank { "Unknown date" }
            grouped.getOrPut(day) { mutableListOf() }.add(entry)
        }
        return grouped.map { (day, items) -> MediaSection(day, items) }
    }
}
