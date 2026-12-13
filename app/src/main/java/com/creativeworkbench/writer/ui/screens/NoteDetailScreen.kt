package com.creativeworkbench.writer.ui.screens

import android.app.Application
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.creativeworkbench.writer.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.creativeworkbench.writer.ui.common.multiFingerScrollWhileSelecting
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.first
import com.creativeworkbench.writer.WorkbenchApp
import com.creativeworkbench.writer.core.data.NoteKind
import com.creativeworkbench.writer.core.data.WorkEntity
import com.creativeworkbench.writer.ui.components.ActionSheet
import com.creativeworkbench.writer.ui.components.SheetAction
import com.creativeworkbench.writer.ui.design.ChipRow
import com.creativeworkbench.writer.ui.design.IconAction
import com.creativeworkbench.writer.ui.design.PillButton
import com.creativeworkbench.writer.ui.design.Tag
import com.creativeworkbench.writer.ui.notes.NoteDetailViewModel
import com.creativeworkbench.writer.ui.notes.NoteDetailViewModelFactory
import com.creativeworkbench.writer.ui.notes.newNoteId

/**
 * 笔记详情：一个页面装六种 kind。
 * 标题/正文/别名/标签都是自由文本，不做专用字段表单。
 */
@Composable
fun NoteDetailScreen(
    noteId: String,
    workId: String?,
    kind: String,
    onBack: () -> Unit,
    /** 点「出现位置」里的章节直接进编辑器。 */
    onOpenChapter: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val application = context.applicationContext as Application
    // rememberSaveable：进程被杀后回到 note/new 时不能换一个新 UUID，
    // 否则刚写进去的笔记成孤儿，页面上是空白新笔记。
    val actualId = androidx.compose.runtime.saveable.rememberSaveable(noteId) {
        if (noteId == "new") newNoteId() else noteId
    }
    val viewModel: NoteDetailViewModel = viewModel(
        key = "note-" + actualId,
        factory = NoteDetailViewModelFactory(application, actualId, workId, kind)
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    var works by remember { mutableStateOf<List<WorkEntity>>(emptyList()) }
    var showCopyTo by remember { mutableStateOf(false) }
    var showRelation by remember { mutableStateOf(false) }
    var showChange by remember { mutableStateOf(false) }
    val note = state.note

    LaunchedEffect(Unit) {
        works = (application as WorkbenchApp).container.database.workDao().observeAll().first()
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.flush() }
    }

    // 退后台也存一次：只有 700ms 防抖的话，切走再被系统杀掉会丢最后一段输入
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) viewModel.flush()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showCopyTo) {
        ActionSheet(
            title = "复制到哪部作品",
            subtitle = "会生成独立副本，改副本不影响原设定",
            actions = works.map { work ->
                SheetAction(
                    label = work.title,
                    description = if (work.id == note?.workId) "当前作品" else "",
                    onClick = {
                        viewModel.duplicateTo(work.id) { ok ->
                            Toast.makeText(
                                context,
                                if (ok) "已复制到《" + work.title + "》" else "复制失败",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        showCopyTo = false
                    }
                )
            },
            onDismiss = { showCopyTo = false }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这条笔记？") },
            text = { Text("不能恢复（备份里可能还有）。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        viewModel.delete(onBack)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
            shape = MaterialTheme.shapes.large
        )
    }

    if (showRelation) {
        var label by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showRelation = false },
            title = { Text("关联到哪条") },
            text = {
                Column {
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("关系（可空，如：盟友/敌对/持有）") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.small
                    )
                    Spacer(Modifier.height(8.dp))
                    Column(
                        Modifier
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        state.allNotes
                            // 只关联同作品（或全局素材）：跨作品的关系进上下文时找不到对应人物
                            .filter { it.id != actualId && (state.note?.workId == null || it.workId == null || it.workId == state.note?.workId) }
                            .forEach { other ->
                                TextButton(
                                    onClick = {
                                        viewModel.addRelation(other.id, label)
                                        showRelation = false
                                    }
                                ) {
                                    Text(NoteKind.label(other.kind) + " · " + other.title)
                                }
                            }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showRelation = false }) { Text("关闭") } },
            shape = MaterialTheme.shapes.large
        )
    }

    if (showChange) {
        var chapterId by remember { mutableStateOf(state.chapters.firstOrNull()?.id.orEmpty()) }
        var replace by remember { mutableStateOf(false) }
        var changeText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showChange = false },
            title = { Text("加一条章节变更") },
            text = {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        state.chapters.forEachIndexed { index, chapter ->
                            Tag(
                                (index + 1).toString() + " 章",
                                active = chapterId == chapter.id,
                                onClick = { chapterId = chapter.id }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Tag("追加", active = !replace, onClick = { replace = false })
                        Tag("替换", active = replace, onClick = { replace = true })
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = changeText,
                        onValueChange = { changeText = it },
                        label = { Text(if (replace) "替换成什么" else "追加什么（如：左脸多了道疤）") },
                        minLines = 2,
                        maxLines = 4,
                        shape = MaterialTheme.shapes.small
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addChange(chapterId, if (replace) "replace" else "add", changeText)
                        showChange = false
                    },
                    enabled = chapterId.isNotBlank() && changeText.isNotBlank()
                ) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showChange = false }) { Text("取消") } },
            shape = MaterialTheme.shapes.large
        )
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconAction(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = {
                    viewModel.flush()
                    onBack()
                }
            )
            Text(
                if (note?.createdAtMs == note?.updatedAtMs) "新建笔记" else "笔记",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            androidx.compose.material3.IconButton(
                onClick = { viewModel.togglePinned() },
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    painterResource(R.drawable.ic_pin),
                    contentDescription = "置顶",
                    tint = if (note?.pinned == true) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
            androidx.compose.material3.IconButton(
                onClick = { showCopyTo = true },
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    painterResource(R.drawable.ic_copy),
                    contentDescription = "复制到其他作品",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
            IconAction(
                icon = Icons.Default.Delete,
                contentDescription = "删除",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = { confirmDelete = true }
            )
        }

        if (note == null || state.loading) {
            Text(
                "正在打开…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp)
            )
            return@Column
        }

        val noteScroll = rememberScrollState()
        Column(
            Modifier
                .fillMaxSize()
                .multiFingerScrollWhileSelecting(noteScroll)
                .verticalScroll(noteScroll)
                .padding(horizontal = 24.dp)
        ) {
            ChipRow {
                NoteKind.all.forEach { option ->
                    Tag(
                        text = NoteKind.label(option),
                        active = note.kind == option,
                        onClick = { viewModel.setKind(option) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    NoteKind.setting.contains(note.kind) -> "人物/设定固定进上下文。"
                    note.kind == NoteKind.MEMO -> "备忘不进上下文。"
                    else -> "素材要开开关才进。"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (NoteKind.setting.contains(note.kind)) {
                Spacer(Modifier.height(6.dp))
                ChipRow {
                    Tag(
                        "常驻",
                        active = note.injection == "always",
                        onClick = { viewModel.setInjection("always") }
                    )
                    Tag(
                        "命中才给",
                        active = note.injection == "auto",
                        onClick = { viewModel.setInjection("auto") }
                    )
                    Tag(
                        "仅手动",
                        active = note.injection == "manual",
                        onClick = { viewModel.setInjection("manual") }
                    )
                    Tag(
                        "不给 AI",
                        active = note.injection == "never",
                        onClick = { viewModel.setInjection("never") }
                    )
                }
                Text(
                    when (note.injection) {
                        "always" -> "常驻：每次请求都带上，不参与预算淘汰"
                        "manual" -> "仅手动：命中也不自动带，只在「全部 / 手动」模式里勾选才带"
                        "never" -> "不给 AI：只给自己看"
                        else -> "命中才给：正文出现名字/别名时才带"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // 提及排除词：同名不同义时用（如"黎明"）
                Spacer(Modifier.height(8.dp))
                BasicTextField(
                    value = note.exclusionWords,
                    onValueChange = { viewModel.edit { n -> n.copy(exclusionWords = it.replace("\n", "")) } },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        if (note.exclusionWords.isEmpty()) {
                            Text(
                                "提及排除词（逗号分隔，出现这些词不算命中）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        inner()
                    }
                )
                // 字段级 AI 开关：按「标签：内容」解析出的字段逐个开关
                val fields = remember(note.content) {
                    com.creativeworkbench.writer.core.data.NoteFields.labels(note.content)
                }
                if (fields.isNotEmpty()) {
                    val hidden = com.creativeworkbench.writer.core.data.NoteFields.parseHidden(note.fieldHidden)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "字段级 AI 开关（点一下切换是否给 AI）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ChipRow {
                        fields.forEach { label ->
                            Tag(
                                label,
                                active = label !in hidden,
                                onClick = {
                                    val next = if (label in hidden) hidden - label else hidden + label
                                    viewModel.edit { n ->
                                        n.copy(
                                            fieldHidden = com.creativeworkbench.writer.core.data.NoteFields.encodeHidden(next)
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            BasicTextField(
                value = note.title,
                onValueChange = { viewModel.edit { n -> n.copy(title = it.replace("\n", "")) } },
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineSmall.copy(color = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    if (note.title.isEmpty()) {
                        Text(
                            "标题",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    }
                    inner()
                }
            )
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            FieldLine(
                label = "别名",
                value = note.aliases,
                placeholder = "别名，逗号分隔",
                onChange = { value -> viewModel.edit { it.copy(aliases = value) } }
            )
            FieldLine(
                label = "标签",
                value = note.tags,
                placeholder = "标签，用逗号分隔",
                onChange = { value -> viewModel.edit { it.copy(tags = value) } }
            )

            Spacer(Modifier.height(8.dp))
            BasicTextField(
                value = note.content,
                onValueChange = { viewModel.edit { n -> n.copy(content = it) } },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.fillMaxWidth().height(300.dp),
                decorationBox = { inner ->
                    if (note.content.isEmpty()) {
                        Text(
                            "正文。",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    }
                    inner()
                }
            )

            // 反向索引：这条笔记在正文里出现在哪几章（novelWriter 的 back references / Obsidian 的 backlinks）
            if (note.kind != NoteKind.MEMO && state.chapters.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("出现位置", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = { viewModel.scanAppearances() },
                        enabled = !state.scanning
                    ) {
                        Text(
                            when {
                                state.scanning -> "扫描中…"
                                state.scanned -> "重新扫描"
                                else -> "扫描全书"
                            }
                        )
                    }
                }
                if (state.scanned) {
                    if (state.appearances.isEmpty()) {
                        Text(
                            "正文里还没提到过",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            state.appearances.forEach { (chapter, count) ->
                                Tag(
                                    text = chapter.title + " ×" + count,
                                    active = true,
                                    onClick = { onOpenChapter(chapter.id) }
                                )
                            }
                        }
                    }
                }
            }

            // 设定从哪一章开始生效：抄 Novelcrafter 的 Codex Progressions——
            // 第三章才成立的设定，不该在第一章的上下文里出现。
            if (NoteKind.setting.contains(note.kind) && state.chapters.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("从哪一章开始生效", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Tag(
                        text = "全篇",
                        active = note.fromChapterId == null,
                        onClick = { viewModel.setFromChapter(null) }
                    )
                    state.chapters.forEachIndexed { index, chapter ->
                        Tag(
                            (index + 1).toString() + " 章",
                            active = note.fromChapterId == chapter.id,
                            onClick = { viewModel.setFromChapter(chapter.id) }
                        )
                    }
                }
            }

            // 关系：列表维护（PRD 明确不做关系图）
            if (NoteKind.setting.contains(note.kind)) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("关系", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showRelation = true }) { Text("+ 关联") }
                }
                if (state.relations.isEmpty()) {
                    Text(
                        "还没有关联条目",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.relations.forEach { relation ->
                        val otherId = if (relation.fromId == actualId) relation.toId else relation.fromId
                        val other = state.allNotes.firstOrNull { it.id == otherId }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                (relation.label.ifBlank { "关联" }) + "：" + (other?.title ?: "（已删除）"),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { viewModel.removeRelation(relation.id) }) { Text("删") }
                        }
                    }
                }
            }

            // 章节变更（Progressions）：只对当前章及之后生效
            if (NoteKind.setting.contains(note.kind) && state.chapters.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("章节变更", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showChange = true }) { Text("+ 变更") }
                }
                if (state.changes.isEmpty()) {
                    Text(
                        "没有变更：基础描述全篇生效",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.changes.sortedBy { change ->
                        state.chapters.indexOfFirst { it.id == change.chapterId }
                    }.forEach { change ->
                        val index = state.chapters.indexOfFirst { it.id == change.chapterId }
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    (if (index >= 0) "第 " + (index + 1) + " 章起" else "某章起") +
                                        (if (change.mode == "replace") " · 替换" else " · 追加"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(change.text, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { viewModel.removeChange(change.id) }) { Text("删") }
                        }
                    }
                }
            }

            // 只有素材类（灵感/片段/对白）有得选，才给开关。
            // 人物/设定固定参与、备忘不参与——放个点不动的开关只会骗人。
            if (NoteKind.material.contains(note.kind)) {
                Spacer(Modifier.height(18.dp))
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("参与 AI 上下文", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "进 AI 上下文",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = note.aiReference, onCheckedChange = { viewModel.setAiReference(it) })
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                when {
                    state.saving -> "保存中…"
                    state.savedAt != null -> "已保存"
                    else -> "改动会自动保存"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun FieldLine(
    label: String,
    value: String,
    placeholder: String,
    onChange: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(44.dp)
        )
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(
                        placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
                inner()
            }
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
}
