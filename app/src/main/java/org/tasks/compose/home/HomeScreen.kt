package org.tasks.compose.home

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.todoroo.astrid.activity.MainActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.DrawerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.navigation.ThreePaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.fragment.compose.AndroidFragment
import androidx.fragment.compose.rememberFragmentState
import androidx.hilt.navigation.compose.hiltViewModel
import com.todoroo.astrid.activity.MainActivityViewModel
import com.todoroo.astrid.activity.TaskListFragment
import com.todoroo.astrid.activity.TaskListFragment.Companion.EXTRA_FILTER
import kotlinx.coroutines.launch
import org.tasks.R
import org.tasks.analytics.AnalyticsEvents
import org.tasks.auth.SignInActivity
import org.tasks.compose.drawer.DrawerItem
import org.tasks.compose.drawer.SearchButtonSize
import org.tasks.compose.drawer.TaskListDrawer
import org.tasks.filters.Filter
import org.tasks.kmp.org.tasks.compose.TouchSlopMultiplier
import org.tasks.kmp.org.tasks.compose.rememberImeState
import org.tasks.preferences.MainPreferences
import timber.log.Timber

private val BottomAppBarHeight = 80.dp

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun HomeScreen(
    viewModel: MainActivityViewModel = hiltViewModel(LocalActivity.current as ComponentActivity),
    state: MainActivityViewModel.State,
    drawerState: DrawerState,
    showNewFilterDialog: () -> Unit,
    navigator: ThreePaneScaffoldNavigator<Any>,
) {
    val drawerViewModel = viewModel.drawerViewModel
    val drawerViewModelState by drawerViewModel.state.collectAsStateWithLifecycle()
    val currentWindowInsets = WindowInsets.systemBars.asPaddingValues()
    val windowInsets = remember { mutableStateOf(currentWindowInsets) }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(currentWindowInsets) {
        Timber.d("insets: $currentWindowInsets")
        if (currentWindowInsets.calculateTopPadding() != 0.dp || currentWindowInsets.calculateBottomPadding() != 0.dp) {
            windowInsets.value = currentWindowInsets
        }
    }
    val isListVisible =
        navigator.scaffoldValue[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Expanded
    val isDetailVisible =
        navigator.scaffoldValue[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Expanded

    val searchButtonInset = (
        (BottomAppBarHeight - windowInsets.value.calculateBottomPadding())
            .coerceAtLeast(SearchButtonSize) - SearchButtonSize
        ) / 2

    val context = LocalContext.current
    val activity = LocalActivity.current
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        (activity as? MainActivity)?.restartActivity()
    }
    val addToDrawer = rememberDrawerAddHandler(
        viewModel = viewModel,
        showNewFilterDialog = showNewFilterDialog,
        beforeAdd = { drawerState.close() },
    )

    TouchSlopMultiplier {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = isListVisible,
            drawerContent = {
                ModalDrawerSheet(
                    drawerState = drawerState,
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    drawerContainerColor = MaterialTheme.colorScheme.surface,
                ) {
                    val context = LocalContext.current
                    val scope = rememberCoroutineScope()
                    Box(modifier = Modifier.fillMaxSize()) {
                        TaskListDrawer(
                            drawerOpen = drawerState.isOpen,
                            showSearchButton = false,
                            drawerState = drawerViewModelState,
                            onQueryChange = { drawerViewModel.setMenuQuery(it) },
                            onClick = {
                                when (it) {
                                    is DrawerItem.Filter -> {
                                        viewModel.setFilter(it.filter)
                                        scope.launch {
                                            drawerState.close()
                                            keyboard?.hide()
                                        }
                                    }

                                    is DrawerItem.Header -> {
                                        drawerViewModel.toggleCollapsed(it.header)
                                    }

                                    is DrawerItem.SignIn -> {}
                                }
                            },
                            onAddClick = addToDrawer,
                            onErrorClick = {
                                context.startActivity(Intent(context, MainPreferences::class.java))
                            },
                            onSignIn = {
                                scope.launch {
                                    drawerState.close()
                                    context.startActivity(
                                        Intent(context, SignInActivity::class.java)
                                            .putExtra(SignInActivity.EXTRA_SOURCE, AnalyticsEvents.SOURCE_DRAWER)
                                    )
                                }
                            },
                            searchButtonInset = searchButtonInset,
                            onSettingsClick = {
                                scope.launch { drawerState.close() }
                                settingsLauncher.launch(Intent(context, MainPreferences::class.java))
                            },
                            onMenuClick = { scope.launch { drawerState.close() } },
                            closeButton = true,
                            headerColor = MaterialTheme.colorScheme.surface,
                        )

                        SystemBarScrim(
                            modifier = Modifier
                                .windowInsetsTopHeight(WindowInsets.systemBars)
                                .align(Alignment.TopCenter),
                            color = MaterialTheme.colorScheme.surface,
                        )
                        SystemBarScrim(
                            modifier = Modifier
                                .windowInsetsBottomHeight(WindowInsets.systemBars)
                                .align(Alignment.BottomCenter),
                            color = MaterialTheme.colorScheme.surface,
                        )
                    }
                }
            }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val scope = rememberCoroutineScope()
                ListDetailPaneScaffold(
                    directive = navigator.scaffoldDirective,
                    value = navigator.scaffoldValue,
                    listPane = {
                        key (state.filter) {
                            val fragment = remember { mutableStateOf<TaskListFragment?>(null) }
                            val keyboardOpen = rememberImeState()
                            AndroidFragment<TaskListFragment>(
                                fragmentState = rememberFragmentState(),
                                arguments = remember(state.filter) {
                                    Bundle()
                                        .apply { putParcelable(EXTRA_FILTER, state.filter) }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .imePadding(),
                            ) { tlf ->
                                fragment.value = tlf
                                tlf.applyInsets(windowInsets.value)
                                tlf.setNavigationClickListener {
                                    scope.launch { drawerState.open() }
                                }
                            }
                            LaunchedEffect(fragment, windowInsets, keyboardOpen.value) {
                                fragment.value?.applyInsets(
                                    if (keyboardOpen.value) {
                                        PaddingValues(
                                            top = windowInsets.value.calculateTopPadding(),
                                        )
                                    } else {
                                        windowInsets.value
                                    }
                                )
                            }
                        }
                    },
                    detailPane = {
                        TaskDetailPane(
                            task = state.task,
                            showPlaceholder = isListVisible && isDetailVisible,
                            windowInsets = windowInsets.value,
                        )
                    },
                )

                SystemBarScrim(
                    modifier = Modifier
                        .windowInsetsTopHeight(WindowInsets.systemBars)
                        .align(Alignment.TopCenter),
                )
            }
        }
    }
}
