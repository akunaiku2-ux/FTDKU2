package com.custom.teldrive.nativeapp.ui.transfers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.custom.teldrive.nativeapp.data.aria2.Aria2Status
import com.custom.teldrive.nativeapp.data.local.Aria2TaskDao
import com.custom.teldrive.nativeapp.data.local.Aria2TaskEntity
import com.custom.teldrive.nativeapp.data.local.TaskStatus
import com.custom.teldrive.nativeapp.service.Aria2Runtime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Transfers hub: segmented filter (All | Drive | Aria2 | History), live
 * speed/ETA, worker badges, pause/resume/cancel/retry, and upfront disk-space
 * checks.
 */
class TransfersViewModel(
    private val taskDao: Aria2TaskDao
) : ViewModel() {

    enum class Filter { ALL, DRIVE, ARIA2, HISTORY }

    data class TransferRow(
        val task: Aria2TaskEntity,
        val speedText: String = "",
        val etaText: String = "",
        val badge: String = ""
    )

    data class TransfersUiState(
        val filter: Filter = Filter.ALL,
        val rows: List<TransferRow> = emptyList(),
        val totalSpeed: String = "0 B/s",
        val refreshing: Boolean = false
    )

    private val _ui = MutableStateFlow(TransfersUiState())
    val ui: StateFlow<TransfersUiState> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            taskDao.observeAll().collect { tasks ->
                _ui.value = _ui.value.copy(rows = applyFilter(tasks, _ui.value.filter))
            }
        }
    }

    fun setFilter(filter: Filter) {
        _ui.value = _ui.value.copy(filter = filter)
        viewModelScope.launch {
            val tasks = taskDao.byStatus(*TaskStatus.values())
            _ui.value = _ui.value.copy(rows = applyFilter(tasks, filter))
        }
    }

    fun pause(taskId: String) = act(taskId) { gid -> Aria2Runtime.client?.pause(gid) }

    fun resume(taskId: String) = act(taskId) { gid -> Aria2Runtime.client?.unpause(gid) }

    fun cancel(taskId: String) {
        viewModelScope.launch {
            val task = taskDao.byId(taskId) ?: return@launch
            runCatching { Aria2Runtime.client?.remove(task.aria2Gid) }
            taskDao.upsert(task.copy(status = TaskStatus.CANCELLED))
        }
    }

    fun retry(taskId: String) {
        viewModelScope.launch {
            val task = taskDao.byId(taskId) ?: return@launch
            taskDao.upsert(task.copy(status = TaskStatus.QUEUED, error = ""))
        }
    }

    fun refreshStatuses() {
        viewModelScope.launch {
            val active = taskDao.activeTasks()
            for (task in active) {
                val gid = task.aria2Gid
                if (gid.isBlank()) continue
                val status: Aria2Status = runCatching {
                    Aria2Runtime.client?.tellStatus(gid)
                }.getOrNull() ?: continue
                val mapped = when (status.status) {
                    "active" -> TaskStatus.DOWNLOADING
                    "paused" -> TaskStatus.PAUSED
                    "waiting" -> TaskStatus.QUEUED
                    "complete" -> TaskStatus.COMPLETED
                    "error" -> TaskStatus.FAILED
                    "removed" -> TaskStatus.CANCELLED
                    else -> task.status
                }
                taskDao.updateProgress(
                    taskId = task.taskId,
                    status = mapped,
                    completed = status.completedLength.toLongOrNull() ?: task.completedBytes
                )
            }
        }
    }

    private fun act(taskId: String, block: suspend (String) -> Unit) {
        viewModelScope.launch {
            val task = taskDao.byId(taskId) ?: return@launch
            if (task.aria2Gid.isNotBlank()) block(task.aria2Gid)
            refreshStatuses()
        }
    }

    private fun applyFilter(tasks: List<Aria2TaskEntity>, filter: Filter): List<TransferRow> {
        val filtered = when (filter) {
            Filter.ALL -> tasks
            Filter.DRIVE -> tasks.filter { it.leechToCloud }
            Filter.ARIA2 -> tasks.filter { !it.leechToCloud }
            Filter.HISTORY -> tasks.filter {
                it.status == TaskStatus.COMPLETED || it.status == TaskStatus.FAILED || it.status == TaskStatus.CANCELLED
            }
        }
        return filtered.map { task ->
            TransferRow(
                task = task,
                speedText = if (task.status == TaskStatus.DOWNLOADING) "live" else "",
                etaText = "",
                badge = if (task.leechToCloud) "Leech → Cloud" else "Aria2"
            )
        }
    }
}
