package com.creativeworkbench.writer.ui.screens

import android.app.Application
import android.content.Context
import android.graphics.Color as AndroidColor
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.ActionMode
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.creativeworkbench.writer.R
import com.creativeworkbench.writer.WorkbenchApp
import com.creativeworkbench.writer.core.data.Block
import com.creativeworkbench.writer.core.data.ChapterEntity
import com.creativeworkbench.writer.core.data.NoteEntity
import com.creativeworkbench.writer.core.data.NoteKind
import com.creativeworkbench.writer.core.settings.FontSizePreset
import com.creativeworkbench.writer.core.ai.AiActions
import com.creativeworkbench.writer.core.ai.AiIssue
import com.creativeworkbench.writer.core.ai.IssueStatus
import com.creativeworkbench.writer.core.ai.SelectionInfo
import com.creativeworkbench.writer.core.ai.WriteTarget
import com.creativeworkbench.writer.ui.ai.AiPanel
import com.creativeworkbench.writer.ui.ai.AiViewModel
import com.creativeworkbench.writer.ui.ai.AiViewModelFactory
import com.creativeworkbench.writer.ui.components.ActionSheet
import com.creativeworkbench.writer.ui.components.SheetAction
import com.creativeworkbench.writer.ui.design.GhostButton
import com.creativeworkbench.writer.ui.design.IconAction
import com.creativeworkbench.writer.ui.design.PillButton
import com.creativeworkbench.writer.ui.design.Tag
import com.creativeworkbench.writer.ui.editor.BodyEditor
import com.creativeworkbench.writer.ui.editor.BodyEditorController
import com.creativeworkbench.writer.ui.editor.SnippetBar
import com.creativeworkbench.writer.ui.editor.SnippetStore
import com.creativeworkbench.writer.ui.editor.EditorViewModel
import com.creativeworkbench.writer.ui.editor.EditorViewModelFactory
import com.creativeworkbench.writer.ui.editor.MergedBlock
import com.creativeworkbench.writer.ui.theme.Motion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    workId: String,
    chapterId: String,
    notes: List<NoteEntity>,
    onBack: () -> Unit,
    onSwitchChapter: (String) -> Unit,
    onOpenDirectory: () -> Unit,
    onOpenOutline: () -> Unit = {},
    onOpenNote: (String) -> Unit = {}
) {
    val application = LocalContext.current.applicationContext as Application
    val app = application as WorkbenchApp
    val context = LocalContext.current
    val settings by app.container.settings.settings.collectAsStateWithLifecycle()
    val bodySize = when (settings.fontSize) {
        FontSizePreset.Small -> 15f
        FontSizePreset.Standard -> 17f
        FontSizePreset.Large -> 19f
    }
    val lineHeight = when (settings.fontSize) {
        FontSizePreset.Small -> 27f
        FontSizePreset.Standard -> 31f
        FontSizePreset.Large -> 35f
    }
    val viewModel: EditorViewModel = viewModel(
        key = "editor-" + chapterId,
        factory = EditorViewModelFactory(application, chapterId)
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val aiViewModel: AiViewModel = viewModel(
        key = "ai-" + chapterId,
        factory = AiViewModelFactory(application, workId, chapterId)
    )
    val aiState by aiViewModel.state.collectAsStateWithLifecycle()
    var aiOpen by remember { mutableStateOf(false) }
    var pendingSelection by remember { mutableStateOf<SelectionInfo?>(null) }
    val composedAtMs = remember { android.os.SystemClock.elapsedRealtime() }
    // 1.4.0 手感项（都存在 settings.aiPrefs 里，不新增表）
    val immersive = app.container.settings.aiPref("immersive", "true").toBoolean()
    val typewriter = app.container.settings.aiPref("typewriter", "false").toBoolean()
    val previewMode = app.container.settings.aiPref("preview_mode", "false").toBoolean()
    var editing by remember { mutableStateOf(!previewMode) }
    var typing by remember { mutableStateOf(false) }
    val imeVisible = androidx.compose.foundation.layout.WindowInsets.ime
        .getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    val hideHeader = immersive && typing && imeVisible && !aiOpen
    LaunchedEffect(state.blocks) {
        typing = true
        kotlinx.coroutines.delay(3000)
        typing = false
    }
    // 快捷输入栏：词条存 prefs JSON，最多 30 条
    var snippets by remember {
        mutableStateOf(SnippetStore.parse(app.container.settings.aiPref("snippets", "[]")))
    }
    // 单一编辑面的控制器：外部改文本/定位光标/滚动都由它做，绝不 setText
    val bodyController = remember { BodyEditorController() }
    val density = LocalDensity.current
    val keyboard = LocalSoftwareKeyboardController.current
    val bottomMarginPx = with(density) { 12.dp.roundToPx() }
    var notesOpen by remember { mutableStateOf(false) }
    // 删段落后的撤销条：内联在工具条上方，不再用 Snackbar（会压在键盘/工具条上）
    var undoBarVisible by remember { mutableStateOf(false) }
    var undoBarText by remember { mutableStateOf("") }
    var chapterSheetOpen by remember { mutableStateOf(false) }
    var historyOpen by remember { mutableStateOf(false) }
    var checkSheetOpen by remember { mutableStateOf(false) }
    // AI 检查结果落到编辑器状态并按章落盘：关面板、换章、杀进程回来都还在（重跑要花钱）。
    // 解析成功就收（包括「0 条」——那也是一次结论），解析失败则不动旧结果，由面板提示重跑。
    LaunchedEffect(aiState.checkParsed, aiState.issues) {
        if (aiState.action?.id == AiActions.CHECK && aiState.checkParsed == true) {
            viewModel.setCheckIssues(aiState.issues)
        }
    }
    var activeBlockMaxHeight by remember { mutableStateOf(320.dp) }

    val imeBottomPx = WindowInsets.ime.getBottom(density)
    var noteExpanded by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var restoredPosition by remember { mutableStateOf(false) }
    // 保存失败时的兜底出口：立刻把全量备份导到用户选的位置
    val backupExport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/gzip")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = app.container.backup.export(uri, gzip = true)
                snackbar.showSnackbar(if (result.isSuccess) "已导出备份" else "导出失败")
            }
        }
    }

    LaunchedEffect(state.loading) {
        if (!state.loading && com.creativeworkbench.writer.BuildConfig.DEBUG) {
            android.util.Log.i(
                "WB_PERF",
                "content_ms=" + (android.os.SystemClock.elapsedRealtime() - composedAtMs)
            )
        }
    }
    LaunchedEffect(state.chapterNote) {
        if (!state.loading) {
            delay(900)
            viewModel.persistChapterNote()
        }
    }
    // 继续上次位置：记「光标字符偏移 + 滚动比例」。
    // 存比例而不是像素——换字号/换屏宽后，像素值会把用户丢到别的地方。
    val savePosition: () -> Unit = {
        runCatching {
            app.container.positions.save(
                chapterId = chapterId,
                caret = bodyController.caretForSave(),
                scrollRatio = bodyController.ratioForSave(),
                topChar = bodyController.topCharForSave()
            )
        }
    }
    LaunchedEffect(chapterId) {
        // 书架点进来时优先回到这一章：记的是「上次在编辑哪一章」，不是「最近保存过哪一章」
        app.container.positions.setLastChapter(workId, chapterId)
    }
    // 位置随滚动/移光标持续落盘（控制器内部 500ms 节流）：
    // 不等退出那一刻——返回、被杀、切后台都可能来不及走保存分支。
    DisposableEffect(bodyController, chapterId) {
        bodyController.onPositionChanged = { caret, ratio, topChar ->
            app.container.positions.save(chapterId, caret, ratio, topChar)
        }
        onDispose { bodyController.onPositionChanged = null }
    }
    /**
     * 恢复到上次位置（每章只做一次）。
     *
     * 旧实现的坑：章节加载完成的那一刻，BodyEditor 这个 AndroidView 往往还没挂上、
     * 更没有完成排版，moveCaret/scrollTo 全落在 null 上；然后 restoredPosition 直接置 true，
     * 再也不重试——表现就是「每次从首页进来都回到开头」。
     * 现在：等挂载 → 等布局出高度 → 按比例滚（restoreScroll 内部还有布局重试）。
     */
    LaunchedEffect(state.loading) {
        if (state.loading || restoredPosition) return@LaunchedEffect
        restoredPosition = true
        val position = app.container.positions.load(chapterId) ?: return@LaunchedEffect
        var waited = 0
        while (!bodyController.isAttached && waited < 1200) {
            delay(32)
            waited += 32
        }
        if (!bodyController.isAttached) return@LaunchedEffect
        // setCaret 只放光标不滚动；滚动交给 restoreScroll 按比例做
        if (com.creativeworkbench.writer.BuildConfig.DEBUG) {
            android.util.Log.i(
                "WB_POS",
                "restore-chapter " + chapterId.take(8) + " caret=" + position.caret +
                    " ratio=" + String.format(java.util.Locale.US, "%.3f", position.scrollRatio)
            )
        }
        if (position.caret > 0) bodyController.setCaret(position.caret)
        delay(60)
        // 主锚点：字符偏移（换字号/换屏宽也落在同一句）；没有偏移才退回比例/光标
        when {
            position.topChar > 0 -> bodyController.restoreToChar(position.topChar, position.scrollRatio)
            position.scrollRatio > 0.001f -> bodyController.restoreScroll(position.scrollRatio)
            position.caret > 0 -> bodyController.scrollCaretIntoView()
        }
    }

    // 只在切换段落 / 键盘弹出或收起时对齐几次（等键盘动画落定），**不监听滚动**：
    // 之前盯着视口/可见项变化，用户一上下滑就被拽回光标位置，根本没法看全文。
    // 0.13：把「键盘是否弹出」也作为触发条件——之前只在切段时对齐一次，
    // 搜狗键盘弹得慢（>600ms）时视口还没缩完就对齐完了，光标又被挡在键盘后面，
    // 用户看到的就是「自动顶到键盘上面这个功能时灵时不灵」。
    // 键盘弹出/候选条高度变化后，把光标行顶进可视区。
    // 单一编辑面下这是 EditText 自己的 requestRectangleOnScreen，不再靠 LazyColumn 算偏移，
    // 所以「长段落里的光标」也能保证可见（旧的分块设计这里必然失败）。
    val imePx = WindowInsets.ime.getBottom(density)
    // 只认「键盘弹出/收起」这个布尔态：imePx 在动画期间每帧都变，
    // 直接当 key 会让这段每帧重启、反复排 3 次定位（违反「一次性定位」红线）。
    val imeVisibleForCaret = imePx > 0
    LaunchedEffect(imeVisibleForCaret, state.activeBlockId) {
        if (!imeVisibleForCaret) return@LaunchedEffect
        listOf(120L, 360L, 700L).forEach { wait ->
            delay(wait)
            bodyController.scrollCaretIntoView()
        }
    }
    // 段落操作/撤销后由 VM 指定光标位置
    LaunchedEffect(state.pendingCaret) {
        val target = state.pendingCaret ?: return@LaunchedEffect
        bodyController.setTextExternally(viewModel.bodyText(), target)
        // 只 setSelection 不一定滚：从 AI 检查结果跳段、撤销后回填都要主动把光标行顶进可视区
        delay(30)
        bodyController.scrollCaretIntoView()
        viewModel.clearPendingCaret()
    }
    // 撤销条 4 秒后自己消失（不阻塞任何操作）
    LaunchedEffect(undoBarVisible) {
        if (undoBarVisible) {
            delay(4000)
            undoBarVisible = false
        }
    }

    BackHandler {
        keyboard?.hide()
        // 返回这一刻视图还在，可以把最后 300ms 内的滚动补进缓存
        bodyController.notifyPosition(force = true)
        viewModel.flushAndBack(onBack)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshIfClean()
            if (event == Lifecycle.Event.ON_PAUSE) {
                // 只写缓存：此时视图可能已经被导航摘掉，重算会得到 0
                savePosition()
                viewModel.flush()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            // 返回时界面先于 viewmodel 销毁：这里再存一次（此时控制器已缓存最后位置）
            savePosition()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val activeBlockText = state.blocks.firstOrNull { it.id == state.activeBlockId }?.text

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconAction(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = {
                    keyboard?.hide()
                    viewModel.flushAndBack(onBack)
                }
            )
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        keyboard?.hide()
                        chapterSheetOpen = true
                    }
                    .padding(start = 4.dp, top = 4.dp, bottom = 4.dp, end = 4.dp)
            ) {
                Text(
                    state.workTitle.ifBlank { "作品" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        state.chapterTitle.ifBlank { "未命名章节" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = "换章",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            IconButton(
                onClick = {
                    pendingSelection = null
                    keyboard?.hide()
                    aiOpen = true
                    aiViewModel.prepare(
                        AiActions.CONTINUE,
                        state.blocks,
                        state.activeBlockId,
                        null
                    )
                },
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    painterResource(R.drawable.ic_sparkle),
                    contentDescription = "AI 助手",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            IconButton(onClick = { notesOpen = true }, modifier = Modifier.size(44.dp)) {
                Icon(
                    painterResource(R.drawable.ic_notes),
                    contentDescription = "笔记抽屉",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        if (state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("正在打开章节…", style = MaterialTheme.typography.bodyMedium)
            }
            return@Column
        }
        if (state.error != null && state.blocks.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    state.error ?: "章节无法打开",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error
                )
            }
            return@Column
        }

        Column(Modifier.fillMaxSize().imePadding()) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp)) {
                if (!hideHeader) {
                EditorHeader(
                    chapterTitle = state.chapterTitle,
                    wordCount = state.wordCount,
                    saving = state.saving,
                    dirty = state.dirty,
                    error = state.error,
                    empty = state.blocks.all { it.text.isBlank() },
                    note = state.chapterNote,
                    noteExpanded = noteExpanded,
                    onToggleNote = {
                        if (noteExpanded) viewModel.persistChapterNote()
                        noteExpanded = !noteExpanded
                    },
                    onNoteChange = {
                        viewModel.setChapterNote(it)
                    },
                    warning = when {
                        state.wordCount >= 50_000 -> "单章已超过 5 万字，建议拆分为多章"
                        state.caretBlockChars > 2000 -> "本段较长，建议按情节分段"
                        else -> null
                    },
                    onStartWriting = { bodyController.focusAndShowKeyboard() },
                    onRetrySave = { viewModel.retrySave() },
                    onExportBackup = { backupExport.launch("雨刮模拟器-紧急备份.json.gz") }
                )
                }
                // 正文：一整章一个 EditText（见 BodyEditor 的注释：为什么不能一段一个）
                Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
                    BodyEditor(
                        controller = bodyController,
                        text = viewModel.bodyText(),
                        textSizeSp = bodySize,
                        lineHeightSp = lineHeight,
                        onTextChange = { viewModel.onBodyEdited(it) },
                        onSelectionChange = { viewModel.onCaretMoved(it) },
                        onAiRewriteSelection = { start, end, selected ->
                            val info = viewModel.selectionInfo(start, end)
                            if (info != null) {
                                pendingSelection = info
                                keyboard?.hide()
                                aiOpen = true
                                aiViewModel.prepare(AiActions.REWRITE, state.blocks, info.blockId, info)
                            } else {
                                // 跨段选中、或选区在点菜单前被输入法改短了：给个明确提示，别静默无反应
                                android.widget.Toast.makeText(
                                    context,
                                    "改写只支持单段选中：请只选一段文字（跨段请分段改）",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        typewriter = typewriter,
                        aiRanges = viewModel.aiRanges(),
                        onSelectionRange = { s, e -> viewModel.onSelectionChanged(s, e) },
                        modifier = Modifier.fillMaxSize()
                    )
                    // 预览模式：整块盖一层"点一下开始编辑"，不碰 EditText 本身
                    if (previewMode && !editing) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .clickable { editing = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "预览模式 · 点一下开始编辑",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (imeVisible) {
                    SnippetBar(
                        items = snippets,
                        onInsert = { bodyController.insertAtCaret(it) },
                        onAdd = { text ->
                            if (snippets.size >= 30) {
                                android.widget.Toast.makeText(context, "最多 30 条，请先删一条", android.widget.Toast.LENGTH_SHORT).show()
                            } else {
                                snippets = snippets + text
                                app.container.settings.rememberAiPref("snippets", SnippetStore.encode(snippets))
                            }
                        },
                        onRemove = { text ->
                            snippets = snippets - text
                            app.container.settings.rememberAiPref("snippets", SnippetStore.encode(snippets))
                        }
                    )
                }
            }

            AnimatedVisibility(
                visible = true,
                enter = slideInVertically(
                    animationSpec = tween(Motion.Medium, easing = Motion.EmphasizedDecelerate)
                ) { full -> full } + fadeIn(tween(Motion.Fast)),
                exit = slideOutVertically(
                    animationSpec = tween(Motion.Fast, easing = Motion.EmphasizedAccelerate)
                ) { full -> full } + fadeOut(tween(Motion.Fast))
            ) {
                Column {
                    // 提示条放在底栏内部：既不会被键盘挡住，也不会压在正文上（Snackbar 自己是独立窗口，
                    // 放在外层 Box 里时它只按窗口底部对齐，键盘一弹就钻到键盘后面）。
                    SnackbarHost(hostState = snackbar, modifier = Modifier.fillMaxWidth())
                    // 正在编辑哪一段，说清楚：之前点段落没有任何选中反馈，
                    // 用户不知道「上移/删除」作用在哪一段，只能靠猜。
                    val activeIndex = state.caretBlockIndex
                    if (state.blocks.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, top = 2.dp, bottom = 2.dp)
                        ) {
                            Text(
                                buildString {
                                    append("第 ")
                                    append((activeIndex + 1).coerceAtMost(state.blocks.size))
                                    append(" / ")
                                    append(state.blocks.size)
                                    append(" 段 · ")
                                    append(state.caretBlockChars)
                                    append(" 字")
                                    if (state.selectionChars > 0) {
                                        append(" · 已选 ")
                                        append(state.selectionChars)
                                        append(" 字")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { viewModel.applyTypeset() },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
                            ) {
                                Text("排版", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    // 删除段落的撤销条：内联在工具条上方，不弹窗、不盖字、不被键盘挡。
                    androidx.compose.animation.AnimatedVisibility(visible = undoBarVisible) {
                        UndoBar(
                            text = undoBarText,
                            onUndo = {
                                undoBarVisible = false
                                viewModel.undo()
                            },
                            onDismiss = { undoBarVisible = false }
                        )
                    }
                    androidx.compose.animation.AnimatedVisibility(visible = state.checkReportAtMs > 0L) {
                        val pending = state.checkIssues.count { it.status == IssueStatus.Open }
                        CheckResultsBar(
                            text = when {
                                state.checkIssues.isEmpty() -> "检查过 · 没发现问题"
                                pending == 0 -> "检查 · 全部处理完（" + state.checkIssues.size + " 条）"
                                else -> "检查 · 待处理 " + pending + " 条"
                            },
                            highlight = pending > 0,
                            onClick = { checkSheetOpen = true }
                        )
                    }
                    EditorToolbar(
                        undoAvailable = state.undoAvailable,
                        redoAvailable = state.redoAvailable,
                        hasActiveBlock = state.blocks.isNotEmpty(),
                        canMoveUp = state.caretBlockIndex > 0,
                        canMoveDown = state.caretBlockIndex < state.blocks.lastIndex,
                        onUndo = viewModel::undo,
                        onRedo = viewModel::redo,
                        onMoveUp = { viewModel.moveParagraphAtCaret(-1) },
                        onMoveDown = { viewModel.moveParagraphAtCaret(1) },
                        onAdd = {
                            viewModel.insertParagraphAtCaret()
                            bodyController.focusAndShowKeyboard()
                        },
                        onDelete = {
                            val hadText = state.caretBlockChars > 0
                            viewModel.deleteParagraphAtCaret()
                            if (hadText) {
                                undoBarText = "已删除这一段"
                                undoBarVisible = true
                            }
                        }
                    )
                }
            }
        }
    }



    // 换章：这是**唯一**入口（点标题/工具条「章节」）。
    // 0.12 还有「右上角三点」「侧滑侧栏」两条路，三条路互相打架、
    // 右侧滑入又和系统返回手势抢边缘手势，全部砍掉，只留底部弹层。
    if (chapterSheetOpen) {
        // 提及扫描是 O(全章 × 笔记数)：面板每次重组（切 Tab、键盘 insets）都重跑会卡
        val mentioned = remember(chapterSheetOpen, notes, state.blocks) {
            com.creativeworkbench.writer.core.data.MentionIndex.scan(
                notes.filter { it.workId == null || it.workId == workId },
                com.creativeworkbench.writer.core.data.MentionIndex.textOf(state.blocks)
            )
        }
        ChapterSheet(
            workTitle = state.workTitle,
            chapters = state.chapters,
            currentChapterId = chapterId,
            nextChapter = viewModel.nextChapter(),
            mentioned = mentioned,
            onOpenNote = { noteId -> onOpenNote(noteId) },
            onPick = { target ->
                chapterSheetOpen = false
                keyboard?.hide()
                if (target == chapterId) return@ChapterSheet
                viewModel.flushThen { onSwitchChapter(target) }
            },
            onOpenDirectory = {
                chapterSheetOpen = false
                keyboard?.hide()
                viewModel.flushAndBack(onOpenDirectory)
            },
            onOpenOutline = {
                chapterSheetOpen = false
                keyboard?.hide()
                viewModel.flushAndBack(onOpenOutline)
            },
            onOpenHistory = {
                chapterSheetOpen = false
                keyboard?.hide()
                viewModel.loadHistory()
                historyOpen = true
            },
            onCreateNext = {
                chapterSheetOpen = false
                keyboard?.hide()
                viewModel.createNextChapter { newId -> onSwitchChapter(newId) }
            },
            onDismiss = { chapterSheetOpen = false }
        )
    }
    }


    if (notesOpen) {
        NotesDrawer(
            notes = notes.filter { it.workId == null || it.workId == workId || NoteKind.setting.contains(it.kind) },
            onInsert = { note ->
                keyboard?.hide()
                viewModel.insertNote(note.content)
                notesOpen = false
                scope.launch {
                    val result = snackbar.showSnackbar(
                        message = "已插入笔记，可撤销",
                        actionLabel = "撤销",
                        duration = androidx.compose.material3.SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undo()
                }
            },
            onDismiss = { notesOpen = false }
        )
    }

    // 可以手动勾选/取消引用的设定与素材（人物/设定 + 勾过 AI 参考的素材）
    val aiContextNotes = notes.filter {
        (it.workId == null || it.workId == workId) && (NoteKind.setting.contains(it.kind) ||
            (NoteKind.material.contains(it.kind) && it.aiReference))
    }
    val reprepareAi: () -> Unit = {
        val actionId = aiState.action?.id ?: AiActions.CONTINUE
        aiViewModel.prepare(
            actionId,
            state.blocks,
            state.activeBlockId,
            if (actionId == AiActions.REWRITE || actionId == AiActions.EXPAND) pendingSelection else null
        )
    }

    if (checkSheetOpen) {
        // 段号只在「打开列表」时算一次：定位要走全文匹配，别让它跟着每次重组重算
        val issueBlockNumbers = remember(state.checkIssues, state.blocks) {
            state.checkIssues.associate { it.key to viewModel.issueBlockNumber(it) }
        }
        CheckSheet(
            issues = state.checkIssues,
            blockNumberOf = { issue -> issueBlockNumbers[issue.key] ?: 0 },
            onLocate = { issue ->
                val hit = viewModel.locateIssue(issue)
                checkSheetOpen = false
                if (hit != null && hit.end > hit.start) {
                    bodyController.flashRange(hit.start, hit.end)
                } else {
                    // 模型偶尔引用正文里并不存在的片段：别静默无反应，落到那一段并直说
                    viewModel.jumpToBlock(issue.blockId)
                    android.widget.Toast.makeText(
                        context,
                        "这句原文对不上（可能已被改过），已跳到那一段",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onApply = { issue ->
                val ok = viewModel.applyIssueSuggestion(issue)
                android.widget.Toast.makeText(
                    context,
                    if (ok) "已替换，可撤销" else "这条建议和正文对不上，请手动改",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            },
            onIgnore = { issue -> viewModel.ignoreIssue(issue) },
            onReopen = { issue -> viewModel.reopenIssue(issue) },
            onClear = {
                viewModel.clearCheckIssues()
                checkSheetOpen = false
            },
            onRecheck = {
                checkSheetOpen = false
                aiOpen = true
                aiViewModel.prepare(AiActions.CHECK, state.blocks, state.activeBlockId, null)
            },
            onDismiss = { checkSheetOpen = false }
        )
    }

    if (historyOpen) {
        HistorySheet(
            items = state.history,
            onRestore = { id ->
                viewModel.restoreSnapshot(id)
                historyOpen = false
            },
            onDismiss = { historyOpen = false }
        )
    }

    if (aiOpen) {
        // 只看内容哈希：revision 是「写过几次」的计数器，每次自动保存都会 +1，
        // 拿它判「正文改过没有」会把一个字没动的情况也判成过期，写入按钮白白变灰。
        // 组合期不要每帧算 SHA-256：按 blocks 记忆，流式生成时 aiState 每秒变十几次也不重算
        val currentHash = remember(state.blocks) { viewModel.contentHash() }
        val aiStale = aiState.resultText.isNotBlank() &&
            aiState.contentHash != currentHash
        AiPanel(
            state = aiState,
            stale = aiStale,
            selection = pendingSelection,
            hasContent = state.blocks.any { it.text.isNotBlank() },
            hasActiveBlock = state.activeBlockId != null,
            onAction = { actionId ->
                val replacesSelection =
                    actionId == AiActions.REWRITE || actionId == AiActions.EXPAND
                var selection = if (replacesSelection) pendingSelection else null
                // 没选中文字时，改写/扩写默认作用于当前段：面板里会明确显示「原文」。
                if (replacesSelection && selection == null) {
                    val active = state.blocks.firstOrNull { it.id == state.activeBlockId }
                    if (active != null && active.text.isNotBlank()) {
                        selection = SelectionInfo(active.id, 0, active.text.length, active.text)
                        pendingSelection = selection
                    }
                }
                aiViewModel.prepare(actionId, state.blocks, state.activeBlockId, selection)
            },
            onGenerate = { aiViewModel.generate(state.revision, viewModel.contentHash()) },
            onOverflowRetry = {
                val actionId = aiState.action?.id ?: AiActions.CONTINUE
                val selection = if (actionId == AiActions.REWRITE || actionId == AiActions.EXPAND) {
                    pendingSelection
                } else {
                    null
                }
                aiViewModel.prepare(actionId, state.blocks, state.activeBlockId, selection, allowOverflow = true)
            },
            onCancel = { aiViewModel.cancel() },
            onDismiss = {
                aiOpen = false
                aiViewModel.reset()
            },
            onWrite = { text ->
                val action = aiState.action
                var writeFailed = false
                if (action?.write == WriteTarget.BodyReplaceSelection) {
                    val selection = pendingSelection
                    if (selection == null) {
                        writeFailed = true
                    } else {
                        val ok = viewModel.applyAiRewrite(
                            selection.blockId,
                            selection.start,
                            selection.end,
                            text
                        )
                        if (ok) {
                            aiViewModel.saveUndoInfo(
                                mode = "replace",
                                blockId = selection.blockId,
                                start = selection.start,
                                end = selection.start + text.length,
                                before = selection.text,
                                after = text,
                                insertedIds = emptyList()
                            )
                        } else {
                            writeFailed = true
                        }
                    }
                } else {
                    val ids = viewModel.applyAiContinue(text)
                    aiViewModel.saveUndoInfo(
                        mode = "insert",
                        blockId = null,
                        start = -1,
                        end = -1,
                        before = "",
                        after = text,
                        insertedIds = ids
                    )
                }
                if (writeFailed) {
                    // 写不进去就别说「已写入」：面板留着，结果还能复制走。
                    scope.launch { snackbar.showSnackbar("写入失败：这一段已经变了，请重新生成或手动复制") }
                    return@AiPanel
                }
                aiOpen = false
                aiViewModel.reset()
                pendingSelection = null
                scope.launch {
                    val result = snackbar.showSnackbar(
                        message = "已写入，不满意可以撤销",
                        actionLabel = "撤销",
                        duration = androidx.compose.material3.SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.undo()
                }
            },
            onLocateIssue = { issue ->
                // 面板里的问题点一下：关面板 → 高亮那句原文（不是段首）；对不上就落到那一段并直说
                aiOpen = false
                aiViewModel.reset()
                val hit = viewModel.locateIssue(issue)
                if (hit != null && hit.end > hit.start) {
                    bodyController.flashRange(hit.start, hit.end)
                } else {
                    viewModel.jumpToBlock(issue.blockId)
                    android.widget.Toast.makeText(
                        context,
                        "这句原文对不上（可能已被改过），已跳到那一段",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onOpenCheckList = {
                aiOpen = false
                aiViewModel.reset()
                checkSheetOpen = true
            },
            lastCheckTotal = state.checkIssues.size,
            lastCheckPending = state.checkIssues.count { it.status == IssueStatus.Open },
            hasLastCheck = state.checkReportAtMs > 0L,
            // 改字数/范围/来源/勾选笔记后立刻按新配置重新装配上下文（预览马上跟着变）
            onLength = { len ->
                aiViewModel.setLength(len)
                reprepareAi()
            },
            onResultEdit = { aiViewModel.editResult(it) },
            contextNotes = aiContextNotes,
            excludedNoteIds = aiState.excludedNoteIds,
            onToggleNote = { id ->
                aiViewModel.toggleNote(id)
                reprepareAi()
            },
            onBodyRange = { range ->
                aiViewModel.setBodyRange(range)
                reprepareAi()
            },
            onToggleBody = { on ->
                aiViewModel.setIncludeBody(on)
                reprepareAi()
            },
            onToggleOutline = { on ->
                aiViewModel.setIncludeOutline(on)
                reprepareAi()
            },
            onToggleNotes = { on ->
                aiViewModel.setIncludeNotes(on)
                reprepareAi()
            },
            onNoteMode = { mode ->
                aiViewModel.setNoteMode(mode)
                reprepareAi()
            },
            onToggleFollowOutline = { on ->
                aiViewModel.setFollowOutline(on)
                reprepareAi()
            },
            onToggleStyle = { on ->
                aiViewModel.setStyleReference(on)
                reprepareAi()
            },
            onToggleAllNotes = { includeAll ->
                aiViewModel.setNotesExcluded(aiContextNotes.map { it.id }, excluded = !includeAll)
                reprepareAi()
            },
            onOpenOutline = {
                aiOpen = false
                aiViewModel.reset()
                viewModel.flushAndBack(onOpenOutline)
            },
            onSaveAsOutlineNode = {
                val text = aiState.resultText.trim()
                if (text.isNotEmpty()) {
                    val title = text.lineSequence().firstOrNull()?.take(24)?.ifBlank { state.chapterTitle }
                        ?: state.chapterTitle
                    aiOpen = false
                    aiViewModel.reset()
                    scope.launch {
                        runCatching {
                            app.container.outline.create(
                                workId = workId,
                                chapterId = chapterId,
                                title = title,
                                content = text
                            )
                        }
                        snackbar.showSnackbar("已存成大纲节点")
                    }
                }
            },
            onWriteSummary = { text ->
                viewModel.setChapterSummary(text)
                aiOpen = false
                aiViewModel.reset()
                scope.launch { snackbar.showSnackbar("已写入本章摘要") }
            }
        )
    }
}

@Composable
private fun EditorHeader(
    chapterTitle: String,
    wordCount: Long,
    saving: Boolean,
    dirty: Boolean,
    error: String?,
    empty: Boolean,
    note: String,
    noteExpanded: Boolean,
    onToggleNote: () -> Unit,
    onNoteChange: (String) -> Unit,
    warning: String?,
    onStartWriting: () -> Unit,
    onRetrySave: () -> Unit,
    onExportBackup: () -> Unit
) {
    val animatedWordCount by animateIntAsState(
        targetValue = wordCount.toInt(),
        animationSpec = tween(420, easing = Motion.Standard),
        label = "wordCount"
    )
    val saveLabel = when {
        error != null -> error
        saving -> "保存中…"
        dirty -> "未保存"
        else -> "已保存"
    }
    Column(Modifier.padding(bottom = 6.dp)) {
        Text(
            chapterTitle.ifBlank { "未命名章节" },
            style = MaterialTheme.typography.headlineMedium.copy(
                fontFamily = androidx.compose.ui.text.font.FontFamily.Serif
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                animatedWordCount.toString() + " 字",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "  ·  ",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
            Crossfade(
                targetState = saveLabel,
                animationSpec = tween(Motion.Fast),
                label = "saveState"
            ) { label ->
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (noteExpanded) "收起备注" else "备注",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onToggleNote)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        AnimatedVisibility(visible = noteExpanded) {
            Column {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Box(Modifier.fillMaxWidth().height(96.dp).padding(10.dp)) {
                        if (note.isEmpty()) {
                            Text(
                                "本章备注，不计字数。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        BasicTextField(
                            value = note,
                            onValueChange = onNoteChange,
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
        if (error != null) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onRetrySave) { Text("重试保存") }
                TextButton(onClick = onExportBackup) { Text("立即导出备份") }
            }
        }
        if (warning != null) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    warning,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        if (empty) {
            Spacer(Modifier.height(26.dp))
            Text(
                "点这里开始写，回车分段。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onStartWriting)
                    .padding(vertical = 6.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
    }
}


/**
 * 删段落的撤销条。0.12 用的是 Snackbar，压在键盘上沿的工具条和正文之间，
 * 既盖字又和工具条重叠；这里改成工具条正上方的一条常驻内联条，4 秒后自己消失。
 */
@Composable
private fun UndoBar(
    text: String,
    onUndo: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.inverseSurface,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onUndo) {
                Text("撤销", color = MaterialTheme.colorScheme.inversePrimary)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "关闭",
                    tint = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * 键盘上方的工具条：六个等宽触控块，贴住输入法上沿。
 *
 * 0.13 的改动：
 * - 删掉「收起」按钮：工具条本来就跟着键盘走，键盘一收它自己就没意义了，
 *   那个按钮唯一的作用是让功能消失，用户完全猜不到它要干什么；
 * - 删掉「换章」「笔记」：换章入口收敛到标题（唯一入口），笔记在顶栏；
 * - 加进「上移 / 下移 / 删除」：段落操作条不再插在正文里把正文往上挤，
 *   段落的增删移和文字操作统一在这一条上，正文区域永远是纯文字。
 */
@Composable
private fun EditorToolbar(
    undoAvailable: Boolean,
    redoAvailable: Boolean,
    hasActiveBlock: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onAdd: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            // 不再 navigationBarsPadding：外层 Scaffold 的 innerPadding 已经把导航栏算进去了，
            // 这里再加一次就是双计（工具条会浮在导航栏上方一大截，和键盘一起把正文挤没）。
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolbarAction(painterResource(R.drawable.ic_undo), "撤销", undoAvailable, onUndo, Modifier.weight(1f))
            ToolbarAction(painterResource(R.drawable.ic_redo), "重做", redoAvailable, onRedo, Modifier.weight(1f))
            ToolbarAction(Icons.Default.KeyboardArrowUp, "上移", canMoveUp, onMoveUp, Modifier.weight(1f))
            ToolbarAction(Icons.Default.KeyboardArrowDown, "下移", canMoveDown, onMoveDown, Modifier.weight(1f))
            ToolbarAction(Icons.Default.Add, "新段", hasActiveBlock, onAdd, Modifier.weight(1f))
            ToolbarAction(Icons.Default.Delete, "删段", hasActiveBlock, onDelete, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ToolbarAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ToolbarActionContent(label, enabled, onClick, modifier) { tint ->
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun ToolbarAction(
    icon: Painter,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ToolbarActionContent(label, enabled, onClick, modifier) { tint ->
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun ToolbarActionContent(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    icon: @Composable (Color) -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val alpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.3f,
        animationSpec = tween(Motion.Fast),
        label = "toolbarAction"
    )
    Column(
        modifier = modifier
            .alpha(alpha)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                enabled = enabled,
                onClick = onClick
            )
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        icon(MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotesDrawer(
    notes: List<NoteEntity>,
    onInsert: (NoteEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 4.dp)
        ) {
            Text("笔记", style = MaterialTheme.typography.titleLarge)
            Text(
                "点一条插入到当前段之后",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            if (notes.isEmpty()) {
                Text(
                    "还没有笔记。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                LazyColumn(Modifier.height(420.dp)) {
                    itemsIndexed(notes, key = { _, note -> note.id }) { _, note ->
                        Surface(
                            onClick = { onInsert(note) },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Column(Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Tag(NoteKind.label(note.kind), active = NoteKind.setting.contains(note.kind))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        note.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                                if (note.content.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        note.content.replace('\n', ' '),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}


/** 输入法弹出的可靠做法：窗口有焦点后 showSoftInput，SHOW_IMPLICIT 不弹候选条也能出来。 */
private fun showSoftKeyboard(view: View) {
    val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
    if (!view.isFocused) view.requestFocus()
    imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
}

/**
 * 软键盘的退格在段首不会触发 OnKeyListener；用 InputConnectionWrapper
 * 拦截 deleteSurroundingText 作为补充。
 */
private const val MENU_AI_REWRITE = 1001


/**
 * 章节面板（唯一入口）：底部弹层。
 *
 * 为什么从「右侧滑出侧栏」换成底部弹层：
 * 1) 右边缘全屏侧栏和 Android 10+ 的全面屏左右边缘返回手势抢同一片热区，
 *    系统手势优先，用户想拉侧栏结果退出编辑器；靠 systemGestureExclusion 也救不回来
 *    （每条边最多 200dp，且系统手势仍然优先）；
 * 2) 底部弹层是纵向手势，和边缘手势零重叠，还能被拖拽关闭；
 * 3) 顺手把「下一章 / 新建下一章」「作品目录」「本章大纲」放进同一个面板，
 *    用户不用先退出编辑器再找目录。
 */
/** 本章历史：每 5 分钟自动留一份，误删/误操作后能回滚（恢复本身也能再撤销）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistorySheet(
    items: List<com.creativeworkbench.writer.core.data.SnapshotEntity>,
    onRestore: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val format = remember { java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault()) }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
            Text("本章历史", style = MaterialTheme.typography.titleLarge)
            Text(
                "保存时每 5 分钟自动留一份；点一条恢复，恢复本身也能撤销。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            if (items.isEmpty()) {
                Text(
                    "还没有历史快照（编辑几分钟并保存后会出现）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(items, key = { it.id }) { snapshot ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onRestore(snapshot.id) }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                format.format(java.util.Date(snapshot.createdAtMs)),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Text("恢复", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 检查结果常驻条：只显示「待处理 N 条」，点开就是完整列表。
 * 这里**故意没有清除按钮**——上次就是手滑一点，整份检查结果没了（再查一次要花钱）。
 * 清除放在列表里，并且要再确认一次。
 */
@Composable
private fun CheckResultsBar(text: String, highlight: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.weight(1f))
        Text(
            "查看",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * 检查结果列表（抄 Grammarly / 火龙果 / LanguageTool 的那一套）：
 * 分类问题清单 → 点一条跳到那句原文（高亮，不是段首）→ 就地给建议、接受/忽略 → 清单跟着改动收敛。
 * 已处理/已忽略的条目不删除：用户回头能知道自己改了什么、忽略过什么。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CheckSheet(
    issues: List<AiIssue>,
    blockNumberOf: (AiIssue) -> Int,
    onLocate: (AiIssue) -> Unit,
    onApply: (AiIssue) -> Unit,
    onIgnore: (AiIssue) -> Unit,
    onReopen: (AiIssue) -> Unit,
    onClear: () -> Unit,
    onRecheck: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showDone by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val pending = remember(issues) { issues.filter { it.status == IssueStatus.Open } }
    val done = remember(issues) { issues.filter { it.status != IssueStatus.Open } }
    val shown = if (showDone) done else pending
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("检查结果", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onRecheck) { Text("重新检查") }
                TextButton(onClick = { confirmClear = true }) { Text("清除") }
            }
            Text(
                "待处理 " + pending.size + " 条" + (if (done.isNotEmpty()) " · 已处理 " + done.size + " 条" else ""),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tag(
                    text = "待处理 " + pending.size,
                    active = !showDone,
                    onClick = { showDone = false }
                )
                Tag(
                    text = "已处理 " + done.size,
                    active = showDone,
                    onClick = { showDone = true }
                )
            }
            Spacer(Modifier.height(4.dp))
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 470.dp)) {
                if (shown.isEmpty()) {
                    item {
                        Text(
                            if (showDone) "还没有处理过的条目" else if (issues.isEmpty()) "这次检查没有发现问题" else "都处理完了",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    }
                }
                items(shown, key = { it.key }) { issue ->
                    CheckIssueRow(
                        issue = issue,
                        blockNumber = blockNumberOf(issue),
                        onLocate = { onLocate(issue) },
                        onApply = { onApply(issue) },
                        onIgnore = { onIgnore(issue) },
                        onReopen = { onReopen(issue) }
                    )
                    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清除这次检查结果？") },
            text = { Text("清除后要重新跑一次 AI 检查（会再花一次 token）。正文不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClear()
                }) { Text("清除") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } },
            shape = MaterialTheme.shapes.large
        )
    }
}

/** 一条检查问题：严重度 + 类型 + 段号 + 说明 + 原文 + 建议（可直接替换）。 */
@Composable
private fun CheckIssueRow(
    issue: AiIssue,
    blockNumber: Int,
    onLocate: () -> Unit,
    onApply: () -> Unit,
    onIgnore: () -> Unit,
    onReopen: () -> Unit
) {
    val handled = issue.status != IssueStatus.Open
    val severityColor = when (issue.severityRank) {
        2 -> MaterialTheme.colorScheme.error
        1 -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                issue.severityLabel,
                style = MaterialTheme.typography.labelMedium,
                color = severityColor
            )
            if (issue.category.isNotBlank()) {
                Text(
                    " · " + issue.category,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                (if (blockNumber > 0) "第 " + blockNumber + " 段" else "段号未知") +
                    when (issue.status) {
                        IssueStatus.Fixed -> " · 已处理"
                        IssueStatus.Ignored -> " · 已忽略"
                        IssueStatus.Open -> ""
                    },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            issue.message,
            style = MaterialTheme.typography.bodyMedium,
            color = if (handled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
        )
        if (issue.excerpt.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Surface(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onLocate),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Text(
                    "「" + issue.excerpt + "」",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
        if (!issue.matched) {
            Text(
                "这句原文对不上（模型抄错或正文已改），点「定位」会跳到第 " +
                    (if (blockNumber > 0) blockNumber.toString() else "?") + " 段",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        if (issue.suggestion.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "建议：" + issue.suggestion,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f).padding(top = 6.dp)
                )
                TextButton(onClick = onApply, enabled = !handled) { Text("替换") }
            }
        } else if (issue.advice.isNotBlank()) {
            // 逻辑矛盾这类没法一键替换，但「怎么改」照样要说清楚
            Text(
                "怎么改：" + issue.advice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onLocate) { Text("定位") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = if (handled) onReopen else onIgnore) {
                Text(if (handled) "恢复待处理" else "忽略")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChapterSheet(
    workTitle: String,
    chapters: List<ChapterEntity>,
    currentChapterId: String,
    nextChapter: ChapterEntity?,
    /** 本章正文里提到的笔记（与 AI 注入共用 MentionIndex）。 */
    mentioned: List<com.creativeworkbench.writer.core.data.MentionIndex.Mention>,
    onOpenNote: (String) -> Unit,
    onPick: (String) -> Unit,
    onOpenDirectory: () -> Unit,
    onOpenOutline: () -> Unit,
    onOpenHistory: () -> Unit,
    onCreateNext: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentIndex = chapters.indexOfFirst { it.id == currentChapterId }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("章节", style = MaterialTheme.typography.titleLarge)
                    Text(
                        workTitle.ifBlank { "作品" } + " · " +
                            (if (currentIndex >= 0) "第 " + (currentIndex + 1) + " 章" else "未定位") +
                            " / 共 " + chapters.size + " 章",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (nextChapter != null) {
                    PillButton(
                        text = "下一章 · " + nextChapter.title,
                        onClick = { onPick(nextChapter.id) }
                    )
                } else {
                    PillButton(
                        text = "新建下一章",
                        icon = Icons.Default.Add,
                        onClick = onCreateNext
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GhostButton(text = "作品目录", onClick = onOpenDirectory)
                GhostButton(text = "本章大纲", onClick = onOpenOutline)
                GhostButton(text = "本章历史", onClick = onOpenHistory)
            }
            if (nextChapter != null) {
                TextButton(
                    onClick = onCreateNext,
                    modifier = Modifier.padding(start = 12.dp)
                ) { Text("在末尾新建一章") }
            }
            // 本章提到了哪些人物/设定：点一下进笔记详情。规则和 AI 注入完全相同。
            if (mentioned.isNotEmpty()) {
                Text(
                    "本章提到 " + mentioned.size + " 条笔记",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, top = 2.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    mentioned.take(12).forEach { mention ->
                        Tag(
                            text = mention.note.title + " ×" + mention.count,
                            active = false,
                            onClick = { onOpenNote(mention.note.id) }
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                items(chapters, key = { it.id }) { chapter ->
                    val current = chapter.id == currentChapterId
                    Surface(
                        onClick = { if (!current) onPick(chapter.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp),
                        shape = MaterialTheme.shapes.small,
                        color = if (current) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                ((chapters.indexOfFirst { it.id == chapter.id }) + 1).toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(28.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    chapter.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal
                                )
                                Text(
                                    chapter.wordCount.toString() + " 字" + (if (current) " · 正在写" else ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
