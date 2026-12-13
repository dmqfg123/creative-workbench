package com.creativeworkbench.writer.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.creativeworkbench.writer.ui.screens.AiChatScreen
import com.creativeworkbench.writer.ui.screens.AiHistoryScreen
import com.creativeworkbench.writer.ui.screens.AiSettingsScreen
import com.creativeworkbench.writer.ui.screens.DataSettingsScreen
import com.creativeworkbench.writer.ui.screens.DirectoryScreen
import com.creativeworkbench.writer.ui.screens.EditorScreen
import com.creativeworkbench.writer.ui.screens.LibraryScreen
import com.creativeworkbench.writer.ui.screens.MoreScreen
import com.creativeworkbench.writer.ui.screens.NoteDetailScreen
import com.creativeworkbench.writer.ui.screens.NotesScreen
import com.creativeworkbench.writer.ui.screens.OutlineScreen
import com.creativeworkbench.writer.ui.theme.CreativeWorkbenchTheme
import kotlinx.coroutines.launch
import com.creativeworkbench.writer.ui.theme.Motion

@Composable
fun CreativeWorkbenchApp(viewModel: AppViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val appState by viewModel.appState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 根 Tab 上连按返回：先提示，2 秒内再按才退出（避免手滑直接退出 App）
    var lastBackAt by remember { mutableLongStateOf(0L) }
    val rootRoutes = remember { setOf("library", "notes", "chat", "more") }
    BackHandler(enabled = route in rootRoutes) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastBackAt <= 2000L) {
            (context as? Activity)?.finish()
        } else {
            lastBackAt = now
            scope.launch { snackbarHostState.showSnackbar("再按一次退出") }
        }
    }

    // 崩溃日志要记录「当时在哪个页面」
    LaunchedEffect(route) {
        com.creativeworkbench.writer.core.common.Breadcrumbs.page(
            when {
                route == null -> "启动中"
                route == "library" -> "书架"
                route == "notes" -> "笔记列表"
                route == "more" -> "更多"
                route?.startsWith("note/") == true -> "笔记详情"
                route?.startsWith("directory/") == true -> "作品目录"
                route?.startsWith("editor/") == true -> "编辑器"
                route == "more/ai" -> "AI 设置"
                route == "more/ai-history" -> "AI 调用历史"
                route == "more/data" -> "数据与备份"
                route == "chat" -> "AI 对话"
                route?.startsWith("outline/") == true -> "大纲"
                else -> route.orEmpty()
            }
        )
    }

    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        // 只在 STARTED 收集：原来无 repeatOnLifecycle，后台/重组间隙的事件会丢
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            viewModel.events.collect { event ->
                when (event) {
                    is AppEvent.OpenEditor -> navController.navigate("editor/" + event.workId + "/" + event.chapterId)
                    is AppEvent.Toast -> snackbarHostState.showSnackbar(event.text)
                }
            }
        }
    }

    CreativeWorkbenchTheme(settings) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (route == "library" || route == "notes" || route == "more" || route == "chat") {
                    BottomBar(
                        navController = navController,
                        route = route
                    )
                }
            }
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = "library",
                modifier = Modifier.padding(padding),
                // 同级页面之间（书架/笔记/更多）用淡入+微缩放，不假装有前后层级
                enterTransition = {
                    fadeIn(tween(Motion.Medium, easing = Motion.Standard)) +
                        scaleIn(
                            initialScale = 0.985f,
                            animationSpec = tween(Motion.Medium, easing = Motion.Standard)
                        )
                },
                exitTransition = {
                    fadeOut(tween(Motion.Fast)) +
                        scaleOut(targetScale = 0.99f, animationSpec = tween(Motion.Fast))
                },
                popEnterTransition = {
                    fadeIn(tween(Motion.Medium)) +
                        scaleIn(initialScale = 0.99f, animationSpec = tween(Motion.Medium))
                },
                popExitTransition = { fadeOut(tween(Motion.Fast)) }
            ) {
                composable("library") {
                    LibraryScreen(
                        works = viewModel.works.collectAsStateWithLifecycle().value,
                        sort = settings.librarySort,
                        onCreateWork = viewModel::createWork,
                        onOpenWork = viewModel::openWork,
                        onOpenDirectory = { workId -> navController.navigate("directory/" + workId) },
                        onOpenOutline = { workId -> navController.navigate("outline/" + workId) },
                        onRenameWork = viewModel::renameWork,
                        onScheduleDelete = viewModel::scheduleDeleteWork,
                        onCancelDelete = viewModel::cancelScheduledDelete,
                        onSaveQuickNote = { kind, content, tag ->
                            viewModel.saveQuickNote(kind, null, content, appState.currentWorkId)
                        },
                        onOpenNotes = { filter ->
                            viewModel.requestNotesFilter(filter)
                            navController.navigateSingleTop("notes")
                        },
                        onOpenLibrary = { navController.navigateSingleTop("library") },
                        onOpenSettings = { navController.navigateSingleTop("more") },
                        onSortChange = viewModel::setLibrarySort
                    )
                }
                composable("notes") {
                    NotesScreen(
                        notes = viewModel.notes.collectAsStateWithLifecycle().value,
                        works = viewModel.works.collectAsStateWithLifecycle().value,
                        currentWorkId = viewModel.appState.collectAsStateWithLifecycle().value.currentWorkId,
                        pendingFilter = viewModel.pendingNotesFilter.collectAsStateWithLifecycle().value,
                        onFilterConsumed = viewModel::consumeNotesFilter,
                        onOpenNote = { noteId -> navController.navigate("note/" + noteId + "/" + "") },
                        onNewNote = { kind -> navController.navigate("note/new/" + kind) },
                        onOpenLibrary = { navController.navigateSingleTop("library") },
                        onDeleteNotes = { ids -> viewModel.deleteNotes(ids) }
                    )
                }
                composable("note/{noteId}/{kind}") { entry ->
                    val noteId = entry.arguments?.getString("noteId").orEmpty()
                    val kind = entry.arguments?.getString("kind").orEmpty().ifBlank { "idea" }
                    NoteDetailScreen(
                        noteId = noteId,
                        workId = viewModel.appState.collectAsStateWithLifecycle().value.currentWorkId,
                        kind = kind,
                        onBack = { navController.popBackStack() },
                        onOpenChapter = { targetChapterId ->
                            val work = viewModel.works.value.firstOrNull { work ->
                                work.id == viewModel.appState.value.currentWorkId
                            }
                            val targetWork = work?.id ?: viewModel.appState.value.currentWorkId
                            if (!targetWork.isNullOrBlank()) {
                                viewModel.setCurrentChapter(targetWork, targetChapterId)
                                navController.navigate("editor/" + targetWork + "/" + targetChapterId)
                            }
                        }
                    )
                }
                composable("chat") {
                    val currentId = viewModel.appState.collectAsStateWithLifecycle().value.currentWorkId
                    val title = viewModel.works.collectAsStateWithLifecycle().value
                        .firstOrNull { it.id == currentId }?.title.orEmpty()
                    AiChatScreen(workId = currentId, workTitle = title)
                }
                composable("outline/{workId}") { entry ->
                    val workId = entry.arguments?.getString("workId").orEmpty()
                    OutlineScreen(
                        workId = workId,
                        highlightChapterId = appState.currentChapterId,
                        onBack = { navController.popBackStack() },
                        onOpenChapter = { chapterId ->
                            viewModel.setCurrentChapter(workId, chapterId)
                            navController.navigate("editor/" + workId + "/" + chapterId)
                        }
                    )
                }
                composable("more") {
                    MoreScreen(
                        viewModel = viewModel,
                        settings = settings,
                        onOpenAi = { navController.navigate("more/ai") },
                        onOpenAiHistory = { navController.navigate("more/ai-history") },
                        onOpenData = { navController.navigate("more/data") }
                    )
                }
                composable("more/ai") { AiSettingsScreen(onBack = { navController.popBackStack() }) }
                composable("more/ai-history") { AiHistoryScreen(onBack = { navController.popBackStack() }) }
                composable("more/data") { DataSettingsScreen(onBack = { navController.popBackStack() }) }
                composable(
                    "directory/{workId}",
                    // 进入下一层：从右侧滑入，旧页面轻微左移，符合"推开一层"的直觉
                    enterTransition = {
                        slideInHorizontally(
                            animationSpec = tween(Motion.Slow, easing = Motion.EmphasizedDecelerate)
                        ) { full -> full } + fadeIn(tween(200))
                    },
                    exitTransition = {
                        slideOutHorizontally(
                            animationSpec = tween(Motion.Medium, easing = Motion.EmphasizedAccelerate)
                        ) { full -> -full / 4 } + fadeOut(tween(200))
                    },
                    popEnterTransition = {
                        slideInHorizontally(
                            animationSpec = tween(Motion.Medium, easing = Motion.EmphasizedDecelerate)
                        ) { full -> -full / 4 } + fadeIn(tween(200))
                    },
                    popExitTransition = {
                        slideOutHorizontally(
                            animationSpec = tween(Motion.Slow, easing = Motion.EmphasizedAccelerate)
                        ) { full -> full } + fadeOut(tween(200))
                    }
                ) { entry ->
                    val workId = entry.arguments?.getString("workId").orEmpty()
                    DirectoryScreen(
                        workId = workId,
                        currentChapterId = appState.currentChapterId,
                        onOpenChapter = { chapterId ->
                            viewModel.setCurrentChapter(workId, chapterId)
                            navController.navigate("editor/" + workId + "/" + chapterId)
                        },
                        onBack = { navController.popBackStack() },
                        onOpenOutline = { outlineWorkId ->
                            navController.navigate("outline/" + outlineWorkId)
                        }
                    )
                }
                composable(
                    "editor/{workId}/{chapterId}",
                    enterTransition = {
                        slideInHorizontally(
                            animationSpec = tween(Motion.Slow, easing = Motion.EmphasizedDecelerate)
                        ) { full -> full } + fadeIn(tween(200))
                    },
                    exitTransition = {
                        slideOutHorizontally(
                            animationSpec = tween(Motion.Medium, easing = Motion.EmphasizedAccelerate)
                        ) { full -> -full / 4 } + fadeOut(tween(200))
                    },
                    popEnterTransition = {
                        slideInHorizontally(
                            animationSpec = tween(Motion.Medium, easing = Motion.EmphasizedDecelerate)
                        ) { full -> -full / 4 } + fadeIn(tween(200))
                    },
                    popExitTransition = {
                        slideOutHorizontally(
                            animationSpec = tween(Motion.Slow, easing = Motion.EmphasizedAccelerate)
                        ) { full -> full } + fadeOut(tween(200))
                    }
                ) { entry ->
                    val workId = entry.arguments?.getString("workId").orEmpty()
                    val chapterId = entry.arguments?.getString("chapterId").orEmpty()
                    EditorScreen(
                        workId = workId,
                        chapterId = chapterId,
                        notes = viewModel.notes.collectAsStateWithLifecycle().value,
                        // 只退一层：从「笔记详情 → 出现位置 → 编辑器」返回时回到笔记页，
                        // 而不是一路弹回书架（旧实现把 note/…、outline/… 一起弹掉了）。
                        onBack = {
                            if (!navController.popBackStack()) {
                                navController.navigate("library") { launchSingleTop = true }
                            }
                        },
                        onSwitchChapter = { targetChapterId ->
                            // 换章：把当前章的编辑器从栈里换掉，返回键仍然回到目录，不会越退越多
                            viewModel.setCurrentChapter(workId, targetChapterId)
                            navController.navigate("editor/" + workId + "/" + targetChapterId) {
                                popUpTo("editor/{workId}/{chapterId}") { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        onOpenDirectory = {
                            // 不把编辑器从栈里删掉：目录按返回应该回到刚才那一章。
                            // 同一章两份内容由 EditorViewModel.refreshIfClean() 在 ON_RESUME 按 revision 刷新兜住。
                            navController.navigate("directory/" + workId)
                        },
                        onOpenOutline = {
                            navController.navigate("outline/" + workId)
                        },
                        onOpenNote = { noteId -> navController.navigate("note/" + noteId + "/") }
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomBar(navController: NavHostController, route: String?) {
    NavigationBar {
        NavigationBarItem(
            selected = route == "library",
            onClick = { navController.navigateSingleTop("library") },
            icon = { Icon(Icons.Default.Home, contentDescription = null) },
            label = { Text("书架") }
        )
        NavigationBarItem(
            selected = route == "notes",
            onClick = { navController.navigateSingleTop("notes") },
            icon = { Icon(Icons.Default.Edit, contentDescription = null) },
            label = { Text("笔记") }
        )
        NavigationBarItem(
            selected = route == "chat",
            onClick = { navController.navigateSingleTop("chat") },
            icon = {
                Icon(
                    androidx.compose.ui.res.painterResource(com.creativeworkbench.writer.R.drawable.ic_sparkle),
                    contentDescription = null
                )
            },
            label = { Text("AI") }
        )
        NavigationBarItem(
            selected = route == "more",
            onClick = { navController.navigateSingleTop("more") },
            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
            label = { Text("更多") }
        )
    }
}

private fun NavHostController.navigateSingleTop(route: String) {
    // 已经在当前 Tab：再点一次不要重建页面（旧实现会先 pop 再 push，页面闪一下、状态全丢）
    if (currentDestination?.route == route) return
    navigate(route) {
        // 官方多返回栈写法：切 Tab 保留各自滚动位置/筛选状态
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}