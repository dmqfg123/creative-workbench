package com.creativeworkbench.writer.ui.directory

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.creativeworkbench.writer.WorkbenchApp
import com.creativeworkbench.writer.core.data.ChapterEntity
import com.creativeworkbench.writer.core.data.WorkEntity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DirectoryViewModel(
    application: Application,
    private val workId: String
) : AndroidViewModel(application) {
    private val repository = (application as WorkbenchApp).container.chapters

    val chapters: StateFlow<List<ChapterEntity>> = repository.observeChapters(workId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 卷：目录页的一级分组（1.4.0）。 */
    private val volumeRepository = (application as WorkbenchApp).container.volumes
    val volumes: StateFlow<List<com.creativeworkbench.writer.core.data.VolumeEntity>> =
        volumeRepository.observe(workId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addVolume(title: String) {
        viewModelScope.launch {
            runCatching { volumeRepository.create(workId, title) }
                .onFailure { _messages.emit("新建卷失败：" + (it.message ?: "存储错误")) }
        }
    }

    fun renameVolume(id: String, title: String) {
        viewModelScope.launch { runCatching { volumeRepository.rename(id, title) } }
    }

    fun deleteVolume(id: String) {
        viewModelScope.launch {
            runCatching { volumeRepository.delete(id) }
                .onSuccess { _messages.emit("已删卷，章节回到第一卷") }
        }
    }

    fun moveChapterToVolume(chapterId: String, volumeId: String) {
        viewModelScope.launch { runCatching { volumeRepository.moveChapter(chapterId, volumeId) } }
    }

    private val _work = MutableStateFlow<WorkEntity?>(null)
    val work: StateFlow<WorkEntity?> = _work.asStateFlow()

    /** 每章有几条大纲：目录页直接看出来哪章还没排过。 */
    val outlineCounts: StateFlow<Map<String, Int>> =
        (application as WorkbenchApp).container.outline.observeByWork(workId)
            .map { nodes -> nodes.groupingBy { it.chapterId ?: "" }.eachCount() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    init {
        viewModelScope.launch { _work.value = repository.work(workId) }
    }

    fun addChapter(title: String) {
        viewModelScope.launch {
            try {
                val chapter = repository.createChapter(workId, title)
                if (chapter == null) {
                    _messages.emit("创建章节失败")
                } else {
                    _messages.emit("已创建「" + chapter.title + "」")
                    _work.value = repository.work(workId)
                }
            } catch (error: Exception) {
                _messages.emit("创建章节失败：" + (error.message ?: "存储错误"))
            }
        }
    }

    fun moveChapter(chapterId: String, delta: Int) {
        viewModelScope.launch {
            try {
                repository.moveChapter(chapterId, delta)
            } catch (error: Exception) {
                _messages.emit("移动失败：" + (error.message ?: "存储错误"))
            }
        }
    }

    fun updateNote(chapterId: String, note: String) {
        viewModelScope.launch {
            try {
                repository.updateChapterNote(chapterId, note)
                _messages.emit("备注已保存")
            } catch (error: Exception) {
                _messages.emit("备注保存失败：" + (error.message ?: "存储错误"))
            }
        }
    }

    fun renameChapter(chapterId: String, title: String) {
        viewModelScope.launch {
            try {
                repository.renameChapter(chapterId, title)
                _messages.emit("已改名")
            } catch (error: Exception) {
                _messages.emit("改名失败：" + (error.message ?: "存储错误"))
            }
        }
    }

    fun deleteChapter(chapterId: String) {
        viewModelScope.launch {
            try {
                repository.deleteChapter(chapterId)
                _work.value = repository.work(workId)
                _messages.emit("章节已删除")
            } catch (error: Exception) {
                _messages.emit("删除失败：" + (error.message ?: "存储错误"))
            }
        }
    }

    fun updateSummary(chapterId: String, summary: String) {
        viewModelScope.launch {
            try {
                repository.updateSummary(chapterId, summary)
                _messages.emit("摘要已保存")
            } catch (error: Exception) {
                _messages.emit("摘要保存失败：" + (error.message ?: "存储错误"))
            }
        }
    }
}

class DirectoryViewModelFactory(
    private val application: Application,
    private val workId: String
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return DirectoryViewModel(application, workId) as T
    }
}
