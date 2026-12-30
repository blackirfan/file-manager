package com.filemanager.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.filemanager.app.R
import com.filemanager.app.data.FileOperationManager
import com.filemanager.app.data.RunningOperation
import com.filemanager.app.data.Settings
import com.filemanager.app.data.UserMessage
import com.filemanager.app.domain.FileCategory
import com.filemanager.app.domain.FileItem
import com.filemanager.app.ui.browser.BrowserScreen
import com.filemanager.app.ui.cleaner.CleanerScreen
import com.filemanager.app.ui.collection.CollectionKind
import com.filemanager.app.ui.collection.CollectionScreen
import com.filemanager.app.ui.common.container
import com.filemanager.app.ui.dashboard.DashboardScreen
import com.filemanager.app.ui.home.HomeScreen
import com.filemanager.app.ui.search.SearchScreen
import com.filemanager.app.ui.settings.SettingsScreen
import com.filemanager.app.ui.trash.TrashScreen
import com.filemanager.app.ui.viewer.ViewerScreen
import kotlinx.coroutines.flow.collectLatest
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data class BrowseRoute(val path: String? = null)
@Serializable data object CleanRoute
@Serializable data object TrashRoute
@Serializable data class CollectionRoute(val kind: String)
@Serializable data object DashboardRoute
@Serializable data object SearchRoute
@Serializable data object SettingsRoute
@Serializable data class ViewerRoute(val path: String)

private data class Tab(val route: Any, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab(HomeRoute, R.string.nav_home, Icons.Rounded.Home),
    Tab(BrowseRoute(), R.string.nav_files, Icons.Rounded.Folder),
    Tab(CleanRoute, R.string.nav_clean, Icons.Rounded.CleaningServices),
    Tab(TrashRoute, R.string.nav_trash, Icons.Rounded.Delete),
)

/** Navigation, plus the snackbar and progress dialog shared by all screens. */
@Composable
fun AppRoot(settings: Settings) {
    val context = LocalContext.current
    val container = context.container
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val running by container.operations.running.collectAsStateWithLifecycle()
    val destination = nav.currentBackStackEntryAsState().value?.destination
    val currentTab = tabs.firstOrNull { tab -> destination?.hasRoute(tab.route::class) == true }

    MessageEffect(container.operations, snackbar)

    fun open(item: FileItem, siblings: List<FileItem>) {
        if (item.isDirectory) {
            nav.navigate(BrowseRoute(item.path))
        } else {
            container.imagePlaylist = siblings.filter { it.category == FileCategory.IMAGE }.map(FileItem::path)
            nav.navigate(ViewerRoute(item.path)) { launchSingleTop = true }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        // The bottom bar already covers the system navigation area; full-screen pages have to avoid it.
        snackbarHost = { SnackbarHost(snackbar, if (currentTab == null) Modifier.navigationBarsPadding() else Modifier) },
        bottomBar = {
            AnimatedVisibility(
                visible = currentTab != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == currentTab,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, null) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            nav, startDestination = HomeRoute,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = { fadeIn(tween(220)) },
            exitTransition = { fadeOut(tween(160)) },
        ) {
            composable<HomeRoute> {
                HomeScreen(
                    onOpen = ::open,
                    onBrowse = { nav.navigate(BrowseRoute(it)) },
                    onCollection = { nav.navigate(CollectionRoute(it.name)) },
                    onSearch = { nav.navigate(SearchRoute) },
                    onSettings = { nav.navigate(SettingsRoute) },
                    onClean = { nav.navigate(CleanRoute) },
                    onDashboard = { nav.navigate(DashboardRoute) },
                )
            }
            composable<DashboardRoute> {
                DashboardScreen(
                    onOpen = ::open,
                    onCollection = { nav.navigate(CollectionRoute(it.name)) },
                    onClean = { nav.navigate(CleanRoute) },
                    onBack = nav::navigateUp,
                )
            }
            composable<BrowseRoute> { entry ->
                BrowserScreen(entry.toRoute<BrowseRoute>().path, settings, ::open, onSearch = { nav.navigate(SearchRoute) })
            }
            composable<CleanRoute> { CleanerScreen(onReviewLarge = { nav.navigate(CollectionRoute(CollectionKind.LARGE.name)) }) }
            composable<TrashRoute> { TrashScreen() }
            composable<CollectionRoute> { entry ->
                CollectionScreen(CollectionKind.valueOf(entry.toRoute<CollectionRoute>().kind), settings, ::open, nav::navigateUp)
            }
            composable<SearchRoute> { SearchScreen(::open, nav::navigateUp) }
            composable<SettingsRoute> { SettingsScreen(settings, nav::navigateUp) }
            composable<ViewerRoute> { entry -> ViewerScreen(entry.toRoute<ViewerRoute>().path, nav::navigateUp) }
        }
    }

    running?.let { OperationDialog(it, container.operations::cancel) }
}

@Composable
private fun MessageEffect(operations: FileOperationManager, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    LaunchedEffect(operations) {
        // A newer message replaces the current one, so deleting several files in a row stays responsive.
        operations.messages.collectLatest { message ->
            when (message) {
                is UserMessage.Text -> snackbar.showSnackbar(context.getString(message.text))
                is UserMessage.Count -> {
                    val resources = context.resources
                    val text = listOfNotNull(
                        message.count.takeIf { it > 0 }?.let { resources.getQuantityString(message.text, it, it) },
                        message.failed.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.failed, it, it) },
                    ).joinToString(". ")
                    if (text.isEmpty()) return@collectLatest
                    val undo = message.undo.isNotEmpty()
                    val result = snackbar.showSnackbar(
                        text,
                        actionLabel = if (undo) context.getString(R.string.undo) else null,
                        duration = if (undo) SnackbarDuration.Long else SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) operations.restore(message.undo)
                }
            }
        }
    }
}

@Composable
private fun OperationDialog(operation: RunningOperation, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(operation.title)) },
        text = {
            Column {
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    val fraction = operation.fraction
                    if (fraction == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator({ fraction }, Modifier.fillMaxWidth())
                }
                operation.fraction?.let { Text("${(it * 100).toInt()}%") }
            }
        },
        confirmButton = { TextButton(onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}
