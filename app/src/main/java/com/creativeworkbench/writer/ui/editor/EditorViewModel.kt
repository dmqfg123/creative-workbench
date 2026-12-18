package com.creativeworkbench.writer.ui.editor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.creativeworkbench.writer.WorkbenchApp
import com.creativeworkbench.writer.core.common.Breadcrumbs
import com.creativeworkbench.writer.core.data.Block
import com.creativeworkbench.writer.core.data.ChapterEntity
import com.creativeworkbench.writer.core.data.OpenChapterResult
import com.creativeworkbench.writer.core.data.SaveResult
import com.creativeworkbench.writer.core.data.UpdateSource
import com.creativeworkbench.writer.core.ai.AiIssue
import com.creativeworkbench.writer.core.ai.IssueLocator
import com.creativeworkbench.writer.core.ai.IssueStatus
import com.creativeworkbench.writer.core.ai.SelectionInfo
import com.creativeworkbench.writer.core.settings.CheckReportStore
import com.creativeworkbench.writer.core.editor.EditCommand
import com.creativeworkbench.writer.core.editor.Typesetter
import com.creativeworkbench.writer.core.editor.EditEngine
import com.creativeworkbench.writer.core.editor.UndoEntry
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * 段首退格合并的结果：上一段的文字。
 * 只带这个前缀，让 EditText 用 insert(0, prefix) 增量改文本——
 * 整段 setText 会把输入法的组合状态一起打掉，长按退格可能就此中断。
 */
data class MergedBlock(val prefix: String) {
    val caret: Int get() = prefix.length
}

data class EditorUiState(
    val workId: String = "",
    val workTitle: String = "",
    val chapterTitle: String = "",
    /** 同一部作品的章节列表：编辑器里直接换章，不用退回目录。 */
    val chapters: List<ChapterEntity> = emptyList(),
    val chapterNote: String = "",
    /** 章节摘要（最近 10 章摘要进 AI 上下文的来源）。 */
    val chapterSummary: String? = null,
    val blocks: List<Block> = emptyList(),
    val revision: Long = 0L,
    val activeBlockId: String? = null,
    val cursorOffset: Int = 0,
    val wordCount: Long = 0L,
    val dirty: Boolean = false,
    val saving: Boolean = false,
    /** 保存冲突后停止自动保存：内容已进快照+journal，继续重试只会反复写快照。 */
    val saveBlocked: Boolean = false,
    val error: String? = null,
    val loading: Boolean = true,
    val undoAvailable: Boolean = false,
    val redoAvailable: Boolean = false,
    /** 光标所在的段落下标（单一编辑面里由光标位置推出来）。 */
    val caretBlockIndex: Int = 0,
    /** 光标所在段落的字数（底栏「第 N / M 段 · X 字」用）。 */
    val caretBlockChars: Int = 0,
    /** 当前选区字数（0 = 没有选区；底栏「已选 N 字」用）。 */
    val selectionChars: Int = 0,
    /** 撤销/段落操作后要求把光标放到这里（界面消费后清空）。 */
    val pendingCaret: Int? = null,
    /** 本章历史快照（恢复用）。 */
    val history: List<com.creativeworkbench.writer.core.data.SnapshotEntity> = emptyList(),
    /**
     * 上一次「检查」的结果。
     *
     * 放在编辑器状态里而不是 AI 面板里：面板一关/一跳转就没了，
     * 用户回头想再看一遍只能重跑一次（花钱又慢）。
     */
    val checkIssues: List<AiIssue> = emptyList(),
    /** 这一章最近一次检查的时间（0 = 没查过）。用它区分「查过，没问题」和「没查过」。 */
    val checkReportAtMs: Long = 0L
)

/** 一条检查问题在正文里的位置（全章字符偏移）。 */
data class CheckHit(
    val blockIndex: Int,
    val start: Int,
    val end: Int,
    /** 逐字命中；false = 靠去标点/锚点匹配到的（位置对，原文有出入）。 */
    val exact: Boolean
)

class EditorViewModel(
    application: Application,
    private val chapterId: String
) : AndroidViewModel(application) {
    private val repository = (application as WorkbenchApp).container.chapters
    private val checkStore: CheckReportStore = (application as WorkbenchApp).container.checkReports
    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    private val undoStack = ArrayDeque<UndoEntry>()
    private val redoStack = ArrayDeque<UndoEntry>()
    private val blockWordCounts = HashMap<String, Long>()
    private var saveJob: Job? = null
    private var maxWaitJob: Job? = null
    private var checkReconcileJob: Job? = null
    /** 返回键节流：连按两次不要在 900ms 内退两层。 */
    private var leaving = false
    private var journalJob: Job? = null
    private var editVersion = 0L
    private var dirtySince = 0L
    /** 自动快照节流：每 5 分钟最多一份，别把 200 个额度几分钟用完。 */
    private var lastAutoSnapshotAt = 0L

    private val openedAtMs = android.os.SystemClock.elapsedRealtime()
    /** 打开这一章时的数据代际；导入/清空后会失效，内存正文不能再写回磁盘。 */
    private var openedEpoch = com.creativeworkbench.writer.core.data.WriteGate.epoch

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            val loaded = runCatching { repository.openChapterResult(chapterId) }.getOrElse { error ->
                _state.value = EditorUiState(
                    loading = false,
                    error = "打开章节失败：" + (error.message ?: error.javaClass.simpleName)
                )
                return@launch
            }
            when (loaded) {
                is com.creativeworkbench.writer.core.data.OpenChapterResult.Ok -> {
                    val opened = loaded.opened
                    openedEpoch = com.creativeworkbench.writer.core.data.WriteGate.epoch
                    val total = refreshWordCounts(opened.content.blocks)
                    if (com.creativeworkbench.writer.BuildConfig.DEBUG) {
                        android.util.Log.i(
                            "WB_PERF",
                            "load_ms=" + (android.os.SystemClock.elapsedRealtime() - openedAtMs) +
                                " blocks=" + opened.content.blocks.size
                        )
                    }
                    // 上次的检查结果跟着章节回来：关面板、换章、杀进程都不用重跑（重跑要花钱）
                    val report = runCatching { checkStore.load(chapterId) }.getOrNull()
                    _state.value = EditorUiState(
                        workId = opened.chapter.workId,
                        workTitle = repository.work(opened.chapter.workId)?.title.orEmpty(),
                        chapters = runCatching { repository.chapters(opened.chapter.workId) }
                            .getOrDefault(emptyList()),
                        chapterTitle = opened.chapter.title,
                        chapterNote = opened.chapter.note,
                        chapterSummary = opened.chapter.summary,
                        blocks = opened.content.blocks,
                        revision = opened.chapter.revision,
                        wordCount = total,
                        loading = false,
                        checkIssues = report?.issues.orEmpty(),
                        checkReportAtMs = report?.createdAtMs ?: 0L
                    )
                }
                com.creativeworkbench.writer.core.data.OpenChapterResult.Missing -> {
                    _state.value = EditorUiState(loading = false, error = "章节不存在")
                }
                is com.creativeworkbench.writer.core.data.OpenChapterResult.Corrupt -> {
                    _state.value = EditorUiState(
                        loading = false,
                        error = "章节文件损坏，已停止编辑；请从备份恢复。"
                    )
                }
            }
        }
    }

    /**
     * 回到这个编辑器页面时（例如从作品目录返回），如果磁盘上的章节比内存里的新，
     * 就把内容换成磁盘版本，避免同一个章节在返回栈里留下两份旧内容。
     * 只在没有未保存修改时刷新，正在编辑的内容不会被覆盖。
     */
    fun refreshIfClean() {
        // 从目录/大纲返回时把返回键节流复位（flushAndBack 走的是导航，不是 finish）
        leaving = false
        val current = _state.value
        if (current.loading || current.dirty || current.saving) return
        viewModelScope.launch {
            val loaded = runCatching { repository.openChapterResult(chapterId) }.getOrNull() ?: return@launch
            if (loaded !is OpenChapterResult.Ok) return@launch
            val opened = loaded.opened
            if (opened.chapter.revision <= _state.value.revision) return@launch
            val total = refreshWordCounts(opened.content.blocks)
            _state.update {
                it.copy(
                    blocks = opened.content.blocks,
                    revision = opened.chapter.revision,
                    chapterTitle = opened.chapter.title,
                    wordCount = total,
                    activeBlockId = null,
                    cursorOffset = 0,
                    undoAvailable = false,
                    redoAvailable = false
                )
            }
            undoStack.clear()
            redoStack.clear()
        }
    }

    /** 章节备注：不进正文，不计字数。 */
    fun setChapterNote(note: String) {
        _state.update { it.copy(chapterNote = note) }
    }

    /** 写入章节摘要（AI 生成后回填）：这是「最近章节摘要」上下文的数据源。 */
    fun setChapterSummary(summary: String) {
        val trimmed = summary.trim()
        val newSummary = trimmed.takeIf { it.isNotEmpty() }
        _state.update { it.copy(chapterSummary = newSummary) }
        viewModelScope.launch { runCatching { repository.updateSummary(chapterId, newSummary) } }
    }

    fun persistChapterNote() {
        viewModelScope.launch { runCatching { persistNoteNow() } }
    }

    private suspend fun persistNoteNow() {
        runCatching { repository.updateChapterNote(chapterId, _state.value.chapterNote) }
    }

    /**
     * 插入笔记：按空行拆段，接在光标所在段之后；整批算一步撤销。
     */
    fun insertNote(content: String) {
        val paragraphs = content.split(Regex("\\n\\s*\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        insertParagraphs(paragraphs)
    }

    /**
     * 统一插入规则（PRD §5.3）：一律插在光标所在段之后；
     * 光标停在段中时，先在该处把当前段拆成两段再插入。
     * 拆段 + 插入整批算一步撤销。
     */
    private fun insertParagraphs(paragraphs: List<String>) {
        if (paragraphs.isEmpty()) return
        val before = _state.value.blocks
        val activeId = _state.value.activeBlockId
        val active = before.firstOrNull { it.id == activeId }
        val cursor = _state.value.cursorOffset.coerceIn(0, active?.text?.length ?: 0)
        // AI 写的段落带 ai 标记：编辑器左侧画色条，用户改过就清掉（1.4.0）
        val inserted = paragraphs.map { Block(UUID.randomUUID().toString(), it, ai = true) }
        val after = ArrayList<Block>(before.size + paragraphs.size + 1)
        var placed = false
        before.forEach { block ->
            if (!placed && active != null && block.id == active.id) {
                placed = true
                if (cursor in 1 until block.text.length) {
                    after.add(block.copy(text = block.text.substring(0, cursor)))
                    after.addAll(inserted)
                    after.add(Block(UUID.randomUUID().toString(), block.text.substring(cursor)))
                } else {
                    after.add(block)
                    after.addAll(inserted)
                }
            } else {
                after.add(block)
            }
        }
        if (!placed) after.addAll(inserted)
        val result = after.toList()
        pushUndo(before.joinToString("\n") { it.text }, _state.value.cursorOffset, coalesce = false)
        _state.update {
            it.copy(
                blocks = result,
                wordCount = refreshWordCounts(result),
                dirty = true,
                activeBlockId = null,
                cursorOffset = 0,
                undoAvailable = true,
                redoAvailable = false,
                error = null
            )
        }
        editVersion++
        markDirty(result)
    }

    /** AI 续写写入：按空行拆段，接在当前段之后；整批一步撤销。返回插入的 block id。 */
    fun applyAiContinue(text: String): List<String> {
        val snapshotBlocks = _state.value.blocks
        viewModelScope.launch { runCatching { repository.saveSnapshot(chapterId, snapshotBlocks) } }
        val paragraphs = text.split(Regex("\\n\\s*\\n"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (paragraphs.isEmpty()) return emptyList()
        val before = _state.value.blocks
        val anchor = _state.value.activeBlockId
            ?.let { id -> before.indexOfFirst { it.id == id } }
            ?.takeIf { it >= 0 } ?: (before.size - 1)
        // AI 写的段落带 ai 标记：编辑器左侧画色条，用户改过就清掉（1.4.0）
        val inserted = paragraphs.map { Block(UUID.randomUUID().toString(), it, ai = true) }
        val after = before.toMutableList().apply { addAll(anchor + 1, inserted) }
        pushUndo(before.joinToString("\n") { it.text }, _state.value.cursorOffset, coalesce = false)
        _state.update {
            it.copy(
                blocks = after,
                wordCount = refreshWordCounts(after),
                dirty = true,
                activeBlockId = null,
                undoAvailable = true,
                redoAvailable = false,
                error = null
            )
        }
        editVersion++
        scheduleReconcileCheckIssues()
        markDirty(after)
        return inserted.map { it.id }
    }

    /** AI 改写写入：只替换当前段内的选区；一步撤销。 */
    fun applyAiRewrite(blockId: String, start: Int, end: Int, replacement: String): Boolean {
        val before = _state.value.blocks
        viewModelScope.launch { runCatching { repository.saveSnapshot(chapterId, before) } }
        val index = before.indexOfFirst { it.id == blockId }
        if (index < 0) return false
        val text = before[index].text
        if (start < 0 || end > text.length || start > end) return false
        val newText = text.replaceRange(start, end, replacement)
        // 改写过的段先当作"AI 内容"，用户再动一下才转为自己的
        val after = before.toMutableList().apply { this[index] = before[index].copy(text = newText, ai = true) }
        // 撤销栈只能有一套：以前压进 undoStack（没人读），撤销时反而吃掉用户刚打的字
        pushUndo(before.joinToString("\n") { it.text }, _state.value.cursorOffset, coalesce = false)
        // 段内偏移换算成全章偏移，否则改完立刻「删段/插段」会作用到别的段落
        val globalCaret = before.take(index).sumOf { it.text.length + 1 } +
            (start + replacement.length).coerceAtMost(newText.length)
        _state.update {
            it.copy(
                blocks = after,
                wordCount = refreshWordCounts(after),
                dirty = true,
                undoAvailable = true,
                redoAvailable = false,
                activeBlockId = blockId,
                cursorOffset = globalCaret,
                pendingCaret = globalCaret,
                error = null
            )
        }
        editVersion++
        markDirty(after)
        return true
    }

    // ================= 单一编辑面（0.17.0） =================

    /**
     * 整篇正文：段落之间用换行连接。
     *
     * 必须带缓存：这个函数在「每次按键 → 状态更新 → Compose 重组 → BodyEditor 对比」这条链上
     * 会被反复调用，原来每次都把整章 join 一遍（5 万字就是每次按键复制 5 万字），
     * 在 60Hz 手机上直接变成掉帧。blocks 是不可变列表，变了就是新实例，用引用相等判断即可。
     */
    private var bodyCacheKey: List<Block>? = null
    private var bodyCacheValue: String = ""

    fun bodyText(): String {
        val blocks = _state.value.blocks
        if (bodyCacheKey !== blocks) {
            bodyCacheKey = blocks
            bodyCacheValue = blocks.joinToString("\n") { it.text }
        }
        return bodyCacheValue
    }

    /**
     * 单一编辑面里的一次文本变化。
     * 只重切段落，不动 EditText：这样输入法的组合态不会被 setText 打断。
     */
    fun onBodyEdited(newText: String) {
        val before = bodyText()
        if (before == newText) return
        pushUndo(before, _state.value.cursorOffset)
        val oldBlocks = _state.value.blocks
        val blocks = reblock(newText, oldBlocks).map { block ->
            val old = oldBlocks.firstOrNull { it.id == block.id }
            // 文本没变的段保留 AI 标记；被改过的段清除（用户动手 = 这段是我的了）
            if (old != null && old.ai && old.text == block.text) block.copy(ai = true) else block.copy(ai = false)
        }
        recomputeCounts(blocks)
        _state.update {
            it.copy(
                blocks = blocks,
                wordCount = blockWordCounts.values.sum(),
                dirty = true,
                error = null,
                caretBlockIndex = _state.value.caretBlockIndex.coerceIn(0, (blocks.size - 1).coerceAtLeast(0)),
                caretBlockChars = blocks.getOrNull(_state.value.caretBlockIndex)?.text?.length ?: 0,
                undoAvailable = textUndo.isNotEmpty()
            )
        }
        editVersion++
        // 改完字顺手同步检查清单：改掉的标「已处理」，撤销回来再变回待处理
        scheduleReconcileCheckIssues()
        markDirty(blocks)
    }

    /** 光标移动：更新 AI 用的锚点段落与底栏段号。 */
    /** 光标所在段落下标：按块的累计长度算，别再对整章做 take().count()（选区拖动时每帧一次）。 */
    private fun blockIndexAt(caret: Int, blocks: List<Block>): Int {
        var offset = 0
        for (i in blocks.indices) {
            val end = offset + blocks[i].text.length
            if (caret <= end) return i
            offset = end + 1
        }
        return (blocks.size - 1).coerceAtLeast(0)
    }

    /** 选区变化：底栏显示「已选 N 字」。选区里的字数按引擎口径（不计标点空格）。 */
    fun onSelectionChanged(start: Int, end: Int) {
        val text = bodyText()
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(0, text.length)
        val chars = if (e > s) {
            repository.countWords(listOf(Block("selection", text.substring(s, e)))).toInt()
        } else 0
        val blocks = _state.value.blocks
        val index = blockIndexAt(s, blocks)
        val block = blocks.getOrNull(index)
        // 一次 update 把光标与选区一起写掉：拆两次会触发两轮重组，选区拖动更黏
        if (chars == _state.value.selectionChars && s == _state.value.cursorOffset) return
        _state.update {
            it.copy(
                cursorOffset = s,
                caretBlockIndex = index,
                caretBlockChars = block?.text?.length ?: 0,
                activeBlockId = block?.id,
                selectionChars = chars
            )
        }
    }

    /** AI 段落范围（全章字符偏移）：BodyEditor 用它画左侧色条。 */
    fun aiRanges(): List<IntRange> {
        val blocks = _state.value.blocks
        if (blocks.none { it.ai }) return emptyList()
        val out = ArrayList<IntRange>(blocks.size)
        var offset = 0
        blocks.forEachIndexed { index, block ->
            if (block.ai) out.add(offset until (offset + block.text.length))
            offset += block.text.length
            if (index != blocks.lastIndex) offset += 1 // joinToString("\n")
        }
        return out
    }

    /** 一键排版：只动空白与标点，作为一次可撤销操作。返回是否发生了改动。 */
    fun applyTypeset(options: Typesetter.Options = Typesetter.Options()): Boolean {
        val before = bodyText()
        val after = Typesetter.format(before, options)
        if (after == before) return false
        pushUndo(before, _state.value.cursorOffset)
        val blocks = reblock(after, _state.value.blocks)
        recomputeCounts(blocks)
        _state.update {
            it.copy(
                blocks = blocks,
                wordCount = blockWordCounts.values.sum(),
                dirty = true,
                error = null,
                undoAvailable = textUndo.isNotEmpty()
            )
        }
        return true
    }

    fun onCaretMoved(offset: Int) {
        val text = bodyText()
        val caret = offset.coerceIn(0, text.length)
        val blocks = _state.value.blocks
        val index = blockIndexAt(caret, blocks)
        val block = blocks.getOrNull(index)
        _state.update {
            it.copy(
                cursorOffset = caret,
                caretBlockIndex = index,
                caretBlockChars = block?.text?.length ?: 0,
                activeBlockId = block?.id
            )
        }
    }

    /** 选区 → AI 用的 SelectionInfo（blockId + 段内偏移）。 */
    fun selectionInfo(start: Int, end: Int): SelectionInfo? {
        val text = bodyText()
        if (start < 0 || end > text.length || start >= end) return null
        // 跨段选区不支持：数据是按段存的，硬算只会把首段替换掉、其余选中文字原样留下，
        // 用户看到的就是「改写结果重复/只改了一半」。宁可拒绝并提示，也不做半截替换。
        if (text.substring(start, end).contains('\n')) return null
        val index = text.take(start).count { it == '\n' }
        val block = _state.value.blocks.getOrNull(index) ?: return null
        val lineStart = text.lastIndexOf('\n', (start - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        val localStart = (start - lineStart).coerceIn(0, block.text.length)
        val localEnd = (localStart + (end - start)).coerceIn(0, block.text.length)
        return SelectionInfo(block.id, localStart, localEnd, text.substring(start, end))
    }

    /** 在光标处插入一个段（工具栏「新段」）。 */
    fun insertParagraphAtCaret() {
        val text = bodyText()
        val caret = _state.value.cursorOffset.coerceIn(0, text.length)
        applyTextEdit(text.substring(0, caret) + "\n" + text.substring(caret), caret + 1)
    }

    /** 删除光标所在段（工具栏「删段」）：连同它后面的换行一起删。 */
    fun deleteParagraphAtCaret() {
        val text = bodyText()
        val caret = _state.value.cursorOffset.coerceIn(0, text.length)
        val start = paragraphStart(text, caret)
        val end = paragraphEnd(text, caret)
        val newText = when {
            end < text.length -> text.removeRange(start, end + 1)
            start > 0 -> text.removeRange(start - 1, end)
            else -> ""
        }
        val newCaret = start.coerceIn(0, newText.length)
        applyTextEdit(newText, newCaret)
    }

    /** 上移/下移光标所在段。 */
    fun moveParagraphAtCaret(delta: Int) {
        val text = bodyText()
        val caret = _state.value.cursorOffset.coerceIn(0, text.length)
        val lines = text.split('\n').toMutableList()
        val index = text.take(caret).count { it == '\n' }
        val target = index + delta
        if (index !in lines.indices || target !in lines.indices) return
        val moved = lines.removeAt(index)
        lines.add(target, moved)
        val newText = lines.joinToString("\n")
        val newCaret = lines.take(target).sumOf { it.length + 1 }
        applyTextEdit(newText, newCaret)
    }

    /** 界面消费完 pendingCaret 后清掉，避免重复定位。 */
    fun clearPendingCaret() {
        if (_state.value.pendingCaret != null) _state.update { it.copy(pendingCaret = null) }
    }

    private fun paragraphStart(text: String, caret: Int): Int =
        text.lastIndexOf('\n', (caret - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }

    private fun paragraphEnd(text: String, caret: Int): Int =
        text.indexOf('\n', caret).let { if (it < 0) text.length else it }

    /** 统一入口：改全文 + 落段 + 定位光标；推撤销。 */
    private fun applyTextEdit(newText: String, caret: Int) {
        val before = bodyText()
        if (before == newText) return
        pushUndo(before, _state.value.cursorOffset, coalesce = false)
        val blocks = reblock(newText, _state.value.blocks)
        recomputeCounts(blocks)
        val index = newText.take(caret.coerceIn(0, newText.length)).count { it == '\n' }
        _state.update {
            it.copy(
                blocks = blocks,
                wordCount = blockWordCounts.values.sum(),
                dirty = true,
                error = null,
                cursorOffset = caret,
                caretBlockIndex = index.coerceIn(0, (blocks.size - 1).coerceAtLeast(0)),
                caretBlockChars = blocks.getOrNull(index)?.text?.length ?: 0,
                pendingCaret = caret,
                undoAvailable = true,
                redoAvailable = false
            )
        }
        editVersion++
        scheduleReconcileCheckIssues()
        markDirty(blocks)
    }

    /** 按换行切段：同一位置文本没变就沿用旧 block id（快照/journal 都按 id 记）。 */
    private fun reblock(text: String, old: List<Block>): List<Block> {
        val parts = text.split('\n')
        val used = HashSet<String>()
        return parts.mapIndexed { index, part ->
            val candidate = old.getOrNull(index)
            val reuse = candidate != null && candidate.text == part && used.add(candidate.id)
            val id = if (reuse) candidate!!.id else UUID.randomUUID().toString()
            // 沿用旧段的 AI 色条标记：原来重建 Block 时把它丢了，排版后色条凭空消失
            Block(id, part, if (reuse) candidate!!.ai else false)
        }
    }

    /** 只重算文本真的变了的那些段，避免每敲一个字就全篇数一遍。 */
    private fun recomputeCounts(blocks: List<Block>) {
        val alive = blocks.map { it.id }.toSet()
        blockWordCounts.keys.retainAll(alive)
        blocks.forEach { block ->
            if (!blockWordCounts.containsKey(block.id)) {
                blockWordCounts[block.id] = repository.countWords(listOf(block))
            }
        }
    }

    fun contentHash(): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        _state.value.blocks.forEach { block ->
            digest.update(block.id.toByteArray())
            digest.update(block.text.toByteArray())
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.take(32)
    }

    /**
     * 一次检查的结果落地。
     *
     * 三件事：逐条验证 excerpt 能不能在正文里找到（matched）、重置为待处理、按章落盘。
     * 结果**不再只活在内存里**——关面板、换章、杀进程回来都还在（这次检查花了钱）。
     */
    fun setCheckIssues(issues: List<AiIssue>) {
        val blocks = _state.value.blocks
        // 逐条验证要跑相似度匹配：整章 1.5 万字时放着主线程做会卡一下，丢到后台算
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val verified = issues.map { issue ->
                issue.copy(
                    status = IssueStatus.Open,
                    matched = IssueLocator.locate(blocks, issue) != null
                )
            }
            val at = System.currentTimeMillis()
            _state.update { it.copy(checkIssues = verified, checkReportAtMs = at) }
            runCatching { checkStore.save(chapterId, verified, at) }
        }
    }

    fun clearCheckIssues() {
        _state.update { it.copy(checkIssues = emptyList(), checkReportAtMs = 0L) }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { checkStore.clear(chapterId) }
        }
    }

    fun ignoreIssue(issue: AiIssue) = setIssueStatus(issue, IssueStatus.Ignored)

    fun reopenIssue(issue: AiIssue) = setIssueStatus(issue, IssueStatus.Open)

    private fun setIssueStatus(issue: AiIssue, status: IssueStatus) {
        val next = _state.value.checkIssues.map { if (it.key == issue.key) it.copy(status = status) else it }
        _state.update { it.copy(checkIssues = next) }
        persistCheck()
    }

    private fun persistCheck() {
        val at = _state.value.checkReportAtMs.takeIf { it > 0 } ?: System.currentTimeMillis()
        val issues = _state.value.checkIssues
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { checkStore.save(chapterId, issues, at) }
        }
    }

    /**
     * 这条问题在正文里的位置。
     *
     * 定位顺序（见 IssueLocator）：逐字 → 去标点 → 锚点；blockId 只决定「先在哪一段找」。
     * 老实现死认 blockId，模型回 b5 而段落 id 是 UUID，于是「点一条」永远没反应。
     */
    fun locateIssue(issue: AiIssue, fuzzy: Boolean = true): CheckHit? {
        val blocks = _state.value.blocks
        val found = IssueLocator.locate(blocks, issue, fuzzy) ?: return null
        val start = IssueLocator.globalOffset(blocks, found.blockIndex, found.start)
        val end = IssueLocator.globalOffset(blocks, found.blockIndex, found.end)
        return CheckHit(found.blockIndex, start, end, found.exact)
    }

    /** 这条问题所在段号（1 起）；定位不到时按 blockId 推，仍然推不出来返回 0。 */
    fun issueBlockNumber(issue: AiIssue): Int {
        val blocks = _state.value.blocks
        // 列表只要段号：不做模糊匹配（2 万字章节打开列表时会在组合期滑窗，卡首帧）
        val index = locateIssue(issue, fuzzy = false)?.blockIndex
            ?: IssueLocator.indexOfBlock(blocks, issue.blockId)
        return index + 1
    }

    /** 采纳某条建议：把原文片段替换成 suggestion，并标成已处理（不是从列表里删掉）。 */
    fun applyIssueSuggestion(issue: AiIssue): Boolean {
        if (issue.suggestion.isBlank()) return false
        val blocks = _state.value.blocks
        val found = IssueLocator.locate(blocks, issue) ?: return false
        val blockId = blocks[found.blockIndex].id
        val ok = applyAiRewrite(blockId, found.start, found.end, issue.suggestion)
        if (ok) setIssueStatus(issue, IssueStatus.Fixed)
        return ok
    }

    /**
     * 正文改动后同步问题清单（抄 Grammarly 的「清单跟着改动收敛」）：
     * 片段被改掉 → 自动标成「已处理」而不是让它凭空消失；撤销回来又能变回待处理。
     * 开头先用便宜的 contains 判断，绝大多数按键走不到归一化匹配。
     */
    /** 输入/撤销/恢复后 350ms 再收敛一次：不在每次按键的主线程上做全文匹配。 */
    private fun scheduleReconcileCheckIssues() {
        if (_state.value.checkIssues.isEmpty()) return
        checkReconcileJob?.cancel()
        checkReconcileJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            delay(350)
            reconcileCheckIssues()
        }
    }

    private fun reconcileCheckIssues() {
        val issues = _state.value.checkIssues
        if (issues.isEmpty()) return
        val blocks = _state.value.blocks
        var changed = false
        val next = issues.map { issue ->
            if (!issue.matched) return@map issue
            // 便宜路径：原样还在就跳过；不在时才做（非模糊的）定位，确认不是标点差异
            val present = blocks.any { it.text.contains(issue.excerpt) }
            when (issue.status) {
                IssueStatus.Open -> if (!present && IssueLocator.locate(blocks, issue, fuzzy = false) == null) {
                    changed = true
                    issue.copy(status = IssueStatus.Fixed)
                } else issue
                IssueStatus.Fixed -> if (present) {
                    changed = true
                    issue.copy(status = IssueStatus.Open)
                } else issue
                IssueStatus.Ignored -> issue
            }
        }
        if (changed) {
            _state.update { it.copy(checkIssues = next) }
            persistCheck()
        }
    }

    /** 从 AI「检查结果」跳到某一段：把光标定位到段首并让编辑器滚过去。 */
    fun jumpToBlock(blockId: String) {
        val blocks = _state.value.blocks
        val index = IssueLocator.indexOfBlock(blocks, blockId)
        if (index < 0) return
        val offset = blocks.take(index).sumOf { it.text.length + 1 }
        _state.update {
            it.copy(
                activeBlockId = blockId,
                caretBlockIndex = index,
                cursorOffset = offset,
                pendingCaret = offset
            )
        }
    }

    fun activate(blockId: String, cursorOffset: Int = 0) {
        _state.update {
            it.copy(
                activeBlockId = blockId,
                cursorOffset = cursorOffset.coerceAtLeast(0)
            )
        }
    }

    fun deactivate() {
        _state.update { it.copy(activeBlockId = null) }
    }

    /** 保存失败后手动重试。 */
    /** 打开历史面板时拉一次。 */
    fun loadHistory() {
        viewModelScope.launch {
            val list = runCatching { repository.snapshots(chapterId) }.getOrDefault(emptyList())
            _state.update { it.copy(history = list) }
        }
    }

    /** 恢复到某份历史快照（当前内容先压进撤销栈，可再撤回来）。 */
    fun restoreSnapshot(snapshotId: String) {
        viewModelScope.launch {
            val snapshot = _state.value.history.firstOrNull { it.id == snapshotId } ?: return@launch
            val blocks = runCatching { repository.readSnapshot(snapshot.path) }.getOrNull() ?: return@launch
            pushUndo(bodyText(), _state.value.cursorOffset, coalesce = false)
            _state.update {
                it.copy(
                    blocks = blocks,
                    wordCount = refreshWordCounts(blocks),
                    dirty = true,
                    activeBlockId = null,
                    cursorOffset = 0,
                    pendingCaret = 0,
                    history = emptyList(),
                    error = null
                )
            }
            editVersion++
            scheduleReconcileCheckIssues()
            markDirty(blocks)
        }
    }

    fun retrySave() {
        viewModelScope.launch { saveNow() }
    }

    fun onTextChanged(blockId: String, text: String) {
        val oldBlock = _state.value.blocks.firstOrNull { it.id == blockId }
        val oldCount = blockWordCounts[blockId] ?: oldBlock?.let { repository.countWords(listOf(it)) } ?: 0L
        val newCount = repository.countWords(listOf(Block(blockId, text)))
        blockWordCounts[blockId] = newCount
        // 用户亲手改过的段：AI 标记消失（这是"这段是我的"的唯一判据）
        val blocks = _state.value.blocks.map { if (it.id == blockId) it.copy(text = text, ai = false) else it }
        val total = (_state.value.wordCount - oldCount + newCount).coerceAtLeast(0L)
        _state.update {
            it.copy(
                blocks = blocks,
                wordCount = total,
                dirty = true,
                error = null
            )
        }
        editVersion++
        val updated = blocks.firstOrNull { it.id == blockId }
        if (updated != null) markDirty(listOf(updated))
    }

    fun splitBlock(blockId: String, charOffset: Int) {
        val block = _state.value.blocks.firstOrNull { it.id == blockId } ?: return
        val codePointOffset = block.text.codePointCount(0, charOffset.coerceIn(0, block.text.length))
        val newId = UUID.randomUUID().toString()
        apply(EditCommand.Split(blockId, codePointOffset, newId))
        _state.update { it.copy(activeBlockId = newId, cursorOffset = 0) }
    }

    /**
     * 段首退格：把上一段并进当前段，**保留当前段的 block id**。
     * 关键在「id 不变」——EditorScreen 里 EditText 是按 block.id 记住的，
     * 换成上一段的 id 会重建 EditText、丢掉输入法连接，长按退格删到段界就断。
     * 返回上一段的文字，让 EditText 当场 insert 到段首，不用等重组。
     */
    fun mergePreviousInto(blockId: String): MergedBlock? {
        val blocks = _state.value.blocks
        val index = blocks.indexOfFirst { it.id == blockId }
        if (index <= 0) return null
        val upper = blocks[index - 1]
        val current = blocks[index]
        val merged = upper.text + current.text
        val caret = upper.text.length
        val after = blocks.toMutableList().apply {
            this[index - 1] = current.copy(text = merged)
            removeAt(index)
        }
        undoStack.addLast(UndoEntry(blocks, after))
        redoStack.clear()
        _state.update {
            it.copy(
                blocks = after,
                wordCount = refreshWordCounts(after),
                dirty = true,
                activeBlockId = blockId,
                cursorOffset = caret,
                undoAvailable = true,
                redoAvailable = false,
                error = null
            )
        }
        editVersion++
        markDirty(after)
        return MergedBlock(upper.text)
    }

    /** 当前章之后的那一章；没有就返回 null（章节面板据此显示「新建下一章」）。 */
    fun nextChapter(): ChapterEntity? {
        val current = _state.value.chapters.firstOrNull { it.id == chapterId } ?: return null
        return _state.value.chapters
            .filter { it.orderIndex > current.orderIndex }
            .minByOrNull { it.orderIndex }
    }

    /**
     * 新建下一章并回调新 id：章节面板的「新建下一章」。
     * 先把当前章落盘，再建章，避免新章抢在当前章保存之前。
     */
    fun createNextChapter(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            runCatching { repository.appendJournalBlocks(chapterId, _state.value.blocks, openedEpoch) }
            withTimeoutOrNull(900) { runCatching { persistNoteNow(); saveNow() } }
            val workId = _state.value.workId.ifBlank {
                _state.value.chapters.firstOrNull { it.id == chapterId }?.workId.orEmpty()
            }
            if (workId.isBlank()) return@launch
            val title = com.creativeworkbench.writer.core.data.ChapterNaming.next(_state.value.chapters.map { it.title })
            val created = runCatching { repository.createChapter(workId, title) }.getOrNull() ?: return@launch
            _state.update {
                it.copy(chapters = runCatching { repository.chapters(workId) }.getOrDefault(it.chapters))
            }
            onCreated(created.id)
        }
    }

    /** 编辑器内换章前先落盘：备注与正文都存住再跳。 */
    fun flushThen(action: () -> Unit) {
        viewModelScope.launch {
            runCatching { repository.appendJournalBlocks(chapterId, _state.value.blocks, openedEpoch) }
            withTimeoutOrNull(900) {
                runCatching {
                    persistNoteNow()
                    saveNow()
                }
            }
            action()
        }
    }

    fun move(blockId: String, delta: Int) {
        val index = _state.value.blocks.indexOfFirst { it.id == blockId }
        if (index < 0) return
        apply(EditCommand.Move(blockId, index + delta))
    }

    fun remove(blockId: String) {
        val blocks = _state.value.blocks
        val index = blocks.indexOfFirst { it.id == blockId }
        if (index < 0) return
        val nextActive = blocks.getOrNull(index + 1)?.id ?: blocks.getOrNull(index - 1)?.id
        apply(EditCommand.Remove(blockId))
        _state.update { it.copy(activeBlockId = nextActive, cursorOffset = 0) }
    }

    fun insertAfter(blockId: String) {
        // 光标就在这一段时走统一插入规则（段中先拆段）；否则插在这段之后。
        if (_state.value.activeBlockId == blockId) {
            insertParagraphs(listOf(""))
            return
        }
        val index = _state.value.blocks.indexOfFirst { it.id == blockId }
        if (index < 0) return
        val newBlock = Block(UUID.randomUUID().toString(), "")
        apply(EditCommand.Insert(index + 1, newBlock))
        _state.update { it.copy(activeBlockId = newBlock.id, cursorOffset = 0) }
    }

    // ---- 文本级撤销（0.17.0）：单一编辑面下，「输入的字也能撤销」 ----

    private data class TextSnapshot(val text: String, val caret: Int)

    private val textUndo = ArrayDeque<TextSnapshot>()
    private val textRedo = ArrayDeque<TextSnapshot>()
    private var lastUndoAt = 0L

    /**
     * 压一步撤销。连续输入按 700ms 合并：否则打十个字要按十次撤销。
     * coalesce=false 用于「段落操作」这类一次就要能整体回退的动作。
     */
    private fun pushUndo(before: String, caret: Int, coalesce: Boolean = true) {
        val now = System.currentTimeMillis()
        if (coalesce && now - lastUndoAt < 700 && textUndo.isNotEmpty()) {
            lastUndoAt = now
            return
        }
        textUndo.addLast(TextSnapshot(before, caret))
        while (textUndo.size > 120) textUndo.removeFirst()
        textRedo.clear()
        lastUndoAt = now
    }

    fun undo() {
        val snapshot = textUndo.removeLastOrNull() ?: return
        textRedo.addLast(TextSnapshot(bodyText(), _state.value.cursorOffset))
        applyTextSnapshot(snapshot)
        _state.update { it.copy(undoAvailable = textUndo.isNotEmpty(), redoAvailable = true) }
    }

    fun redo() {
        val snapshot = textRedo.removeLastOrNull() ?: return
        textUndo.addLast(TextSnapshot(bodyText(), _state.value.cursorOffset))
        applyTextSnapshot(snapshot)
        _state.update { it.copy(undoAvailable = true, redoAvailable = textRedo.isNotEmpty()) }
    }

    private fun applyTextSnapshot(snapshot: TextSnapshot) {
        val blocks = reblock(snapshot.text, _state.value.blocks)
        recomputeCounts(blocks)
        val index = snapshot.text.take(snapshot.caret.coerceIn(0, snapshot.text.length)).count { it == '\n' }
        _state.update {
            it.copy(
                blocks = blocks,
                wordCount = blockWordCounts.values.sum(),
                dirty = true,
                cursorOffset = snapshot.caret.coerceIn(0, snapshot.text.length),
                caretBlockIndex = index.coerceIn(0, (blocks.size - 1).coerceAtLeast(0)),
                caretBlockChars = blocks.getOrNull(index)?.text?.length ?: 0,
                pendingCaret = snapshot.caret.coerceIn(0, snapshot.text.length),
                undoAvailable = textUndo.isNotEmpty(),
                redoAvailable = textRedo.isNotEmpty()
            )
        }
        lastUndoAt = 0L
        editVersion++
        scheduleReconcileCheckIssues()
        markDirty(blocks)
    }

    fun flush() {
        viewModelScope.launch { saveNow() }
    }

    /**
     * 离开编辑器：先尽量存好，但最多等 900ms，存不完也放人走。
     * 旧实现只在「保存成功」时才回调页面，一旦碰到保存冲突，返回键就成了死键——
     * 正文还有 journal 兜底，不能拿「可能丢掉最后一句」换「页面出不去」。
     */
    fun flushAndBack(onDone: () -> Unit) {
        if (leaving) return
        leaving = true
        viewModelScope.launch {
            // 先把正文塞进 journal：即使 saveChapter 被超时打断，重开也能从 journal 回放。
            runCatching { repository.appendJournalBlocks(chapterId, _state.value.blocks, openedEpoch) }
            withTimeoutOrNull(900) {
                runCatching {
                    persistNoteNow()
                    saveNow()
                }
            }
            onDone()
        }
    }

    private fun refreshWordCounts(blocks: List<Block>): Long {
        blockWordCounts.clear()
        var total = 0L
        blocks.forEach { block ->
            val count = repository.countWords(listOf(block))
            blockWordCounts[block.id] = count
            total += count
        }
        return total
    }

    private fun apply(command: EditCommand) {
        val entry = EditEngine.apply(_state.value.blocks, command) ?: return
        undoStack.addLast(entry)
        redoStack.clear()
        _state.update {
            it.copy(
                blocks = entry.after,
                wordCount = refreshWordCounts(entry.after),
                dirty = true,
                undoAvailable = true,
                redoAvailable = false,
                error = null
            )
        }
        editVersion++
        markDirty(entry.after)
    }

    private fun markDirty(blocks: List<Block>) {
        if (dirtySince == 0L) dirtySince = System.currentTimeMillis()
        journalJob?.cancel()
        journalJob = viewModelScope.launch {
            delay(250)
            repository.appendJournalBlocks(chapterId, blocks, openedEpoch)
        }
        // 冲突态下只留 journal，不再定时重试保存（否则每次按键都会再写一份整章快照）
        if (_state.value.saveBlocked) return
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(1500)
            saveNow()
        }
        // 用 isActive 判断是否已排期：Job 跑完引用还在，用「== null」会导致 10 秒兜底只生效一次
        if (maxWaitJob?.isActive != true) {
            maxWaitJob = viewModelScope.launch {
                try {
                    delay(10000)
                    if (_state.value.dirty) saveNow()
                } finally {
                    maxWaitJob = null
                }
            }
        }
    }

    private val saveMutex = kotlinx.coroutines.sync.Mutex()

    private suspend fun saveNow() {
        // 用锁排队，而不是「正在存就直接返回」：
        // 退出时的 flush 不能因为恰好有个 1.5 秒自动保存在跑，就被静默跳过。
        saveMutex.withLock { saveNowLocked() }
    }

    private suspend fun saveNowLocked(attempt: Int = 0) {
        val snapshot = _state.value
        if (!snapshot.dirty || snapshot.saveBlocked) return
        val version = editVersion
        // 保存前顺手留一份历史（5 分钟一次）：误删/误操作/崩溃后能回滚
        val snapshotNow = System.currentTimeMillis()
        if (snapshotNow - lastAutoSnapshotAt > 5 * 60_000L) {
            lastAutoSnapshotAt = snapshotNow
            runCatching { repository.saveSnapshot(chapterId, snapshot.blocks) }
        }
        _state.update { it.copy(saving = true) }
        val saved = runCatching {
            repository.saveChapter(chapterId, snapshot.blocks, snapshot.revision, UpdateSource.UserInput, openedEpoch)
        }.getOrElse { error ->
            _state.update {
                it.copy(
                    saving = false,
                    error = "保存失败：" + (error.message ?: error.javaClass.simpleName)
                )
            }
            return
        }
        when (saved) {
            is SaveResult.Saved -> {
                val stillDirty = editVersion != version
                _state.update {
                    it.copy(
                        revision = saved.revision,
                        wordCount = saved.wordCount,
                        saving = false,
                        dirty = stillDirty,
                        saveBlocked = false
                    )
                }
                if (!stillDirty) {
                    dirtySince = 0L
                    maxWaitJob = null
                } else {
                    saveJob = viewModelScope.launch {
                        delay(500)
                        saveNow()
                    }
                }
            }
            is SaveResult.Conflict -> {
                // 磁盘上的 revision 比内存新（另一处写过、或上次导入换过文件）。
                // 单用户写作场景下内存内容就是作者正在写的东西，取磁盘 revision 补存一次；
                // 不这么做，这一章在本次会话里的自动保存会永久失效，只剩 journal 兜底。
                val diskRevision = runCatching { repository.currentRevision(chapterId) }.getOrNull()
                // 0.19.x 以前这里会「拿磁盘 revision 把内存内容再存一遍」——那会把
                // AI 刚追加到正文的段落整段覆盖掉（工具写入用的也是 saveChapter）。
                // 现在：先留一份本章快照，再报错让用户重开这一章，绝不盲写。
                runCatching { repository.saveSnapshot(chapterId, snapshot.blocks) }
                // 停止自动保存：内容已经进了快照 + journal，再重试只会每次按键都写一份快照
                saveJob?.cancel()
                maxWaitJob?.cancel()
                maxWaitJob = null
                dirtySince = 0L
                _state.update {
                    it.copy(
                        saving = false,
                        dirty = false,
                        saveBlocked = true,
                        error = "这一章在别处被改过（可能是 AI 写入或恢复）。已为你留了一份本章快照；重开这一章可看到最新内容。"
                    )
                }
                Breadcrumbs.record("保存冲突：磁盘 revision 已变，保留快照并停止自动保存")
            }
            SaveResult.Stale -> {
                // 数据被导入/清空整包换过：内存里这章属于上一套数据，写回去就是覆盖别人的备份。
                // 内容和 journal 都停在这一步，提示用户重新打开（磁盘上是导入后的正文）。
                saveJob?.cancel()
                maxWaitJob?.cancel()
                maxWaitJob = null
                _state.update {
                    it.copy(
                        saving = false,
                        saveBlocked = true,
                        error = "数据已从备份恢复或被清空，这一章停止了自动保存。请返回目录重新打开。"
                    )
                }
                Breadcrumbs.record("保存被拒：数据代际已变（导入/清空），已停止自动保存")
            }
            SaveResult.NotFound -> {
                _state.update { it.copy(saving = false, error = "章节不存在") }
            }
        }
    }
}

class EditorViewModelFactory(
    private val application: Application,
    private val chapterId: String
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return EditorViewModel(application, chapterId) as T
    }
}