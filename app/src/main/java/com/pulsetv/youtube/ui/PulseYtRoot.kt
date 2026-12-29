package com.pulsetv.youtube.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pulsetv.youtube.data.update.AppReleaseInfo
import com.pulsetv.youtube.data.update.UpdateCheckResult
import com.pulsetv.youtube.di.AppContainer
import com.pulsetv.youtube.domain.model.PlayerPreferences
import com.pulsetv.youtube.domain.model.YtVideo
import com.pulsetv.youtube.ui.auth.YouTubeWebLoginOverlay
import com.pulsetv.youtube.ui.components.TopNavBar
import com.pulsetv.youtube.ui.components.TopTab
import com.pulsetv.youtube.ui.home.HomeScreen
import com.pulsetv.youtube.ui.home.HomeViewModel
import com.pulsetv.youtube.ui.player.PlayerScreen
import com.pulsetv.youtube.ui.search.SearchScreen
import com.pulsetv.youtube.ui.search.SearchViewModel
import com.pulsetv.youtube.ui.settings.SettingsOverlay
import com.pulsetv.youtube.ui.stage.Stage
import com.pulsetv.youtube.ui.stage.StagePlayer
import com.pulsetv.youtube.ui.stage.StageShade
import com.pulsetv.youtube.ui.theme.PulseColors
import com.pulsetv.youtube.ui.update.UpdateOverlay
import kotlinx.coroutines.launch

@Immutable
data class StageRequest(
    val video: YtVideo?,
    val dim: Boolean = false,
)

@Composable
fun PulseYtRoot(container: AppContainer) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    val session by container.repository.sessionFlow.collectAsStateWithLifecycle(initialValue = null)
    val preferences by container.repository.preferencesFlow.collectAsStateWithLifecycle(initialValue = PlayerPreferences())

    val stagePlayer = remember(container) {
        StagePlayer(context.applicationContext, container.httpClient, container.repository, coroutineScope)
    }

    LaunchedEffect(preferences) {
        stagePlayer.updatePreferences(preferences)
    }

    DisposableEffect(lifecycleOwner, stagePlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> stagePlayer.suspend()
                Lifecycle.Event.ON_START -> stagePlayer.resume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stagePlayer.release()
        }
    }

    var selectedTab by remember { mutableStateOf(TopTab.HOME) }
    var stageRequest by remember { mutableStateOf(StageRequest(null, dim = true)) }
    var onTopShelf by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var showWebLogin by remember { mutableStateOf(false) }

    var availableRelease by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateStatusLabel by remember {
        mutableStateOf(if (container.appUpdater.isConfigured) "Проверить" else "Не настроен")
    }

    val navFocusRequester = remember { FocusRequester() }
    val homeContentFocus = remember { FocusRequester() }
    val searchContentFocus = remember { FocusRequester() }

    val homeViewModel: HomeViewModel = viewModel(
        key = "yt_home",
        factory = simpleFactory { HomeViewModel(container.repository) },
    )

    fun checkForUpdates(openDialogIfFound: Boolean) {
        coroutineScope.launch {
            updateStatusLabel = "Проверяем…"
            when (val res = container.appUpdater.checkForUpdate()) {
                UpdateCheckResult.NotConfigured -> updateStatusLabel = "Не настроен"
                UpdateCheckResult.UpToDate -> updateStatusLabel = "Актуальная версия"
                is UpdateCheckResult.UpdateAvailable -> {
                    availableRelease = res.release
                    updateStatusLabel = "Доступна ${res.release.tagName}"
                    if (openDialogIfFound) {
                        showSettings = false
                        showUpdateDialog = true
                    }
                }
                is UpdateCheckResult.Error -> updateStatusLabel = "Ошибка проверки"
            }
        }
    }

    LaunchedEffect(Unit) {
        if (container.appUpdater.isConfigured) {
            checkForUpdates(openDialogIfFound = false)
        }
    }

    // Drive background preview whenever focused video changes while browsing
    LaunchedEffect(stageRequest.video?.id, stagePlayer.watching) {
        if (!stagePlayer.watching) {
            stagePlayer.preview(stageRequest.video)
        }
    }

    val isWatching = stagePlayer.watching
    val modalOpen = showSettings || showWebLogin || showUpdateDialog

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PulseColors.Background),
    ) {
        // Shared full-screen live video stage behind everything (v1.5.0 architecture)
        Stage(
            player = stagePlayer,
            artwork = if (isWatching) stagePlayer.video else stageRequest.video,
        )

        StageShade(
            visible = !isWatching,
            dim = stageRequest.dim || modalOpen,
        )

        if (isWatching) {
            PlayerScreen(
                player = stagePlayer,
                onSwitchVideo = { nextVideo -> stagePlayer.watch(nextVideo) },
                onBack = {
                    stagePlayer.leave()
                    homeViewModel.refresh(silent = true)
                },
            )
        } else {
            var searchVmRef by remember { mutableStateOf<SearchViewModel?>(null) }

            BackHandler(enabled = modalOpen || selectedTab != TopTab.HOME) {
                when {
                    showWebLogin -> showWebLogin = false
                    showUpdateDialog -> showUpdateDialog = false
                    showSettings -> showSettings = false
                    selectedTab != TopTab.HOME -> selectedTab = TopTab.HOME
                }
            }

            when (selectedTab) {
                TopTab.HOME -> HomeScreen(
                    viewModel = homeViewModel,
                    active = true,
                    mayTakeFocus = !modalOpen,
                    isSignedIn = session != null,
                    contentFocusRequester = homeContentFocus,
                    navFocusRequester = navFocusRequester,
                    onStage = { stageRequest = it },
                    onTopShelf = { onTopShelf = it },
                    onVideoSelected = { stagePlayer.watch(it) },
                    onOpenLogin = { showWebLogin = true },
                )

                TopTab.SEARCH -> {
                    val searchViewModel: SearchViewModel = viewModel(
                        key = "yt_search",
                        factory = simpleFactory { SearchViewModel(container.repository) },
                    )
                    searchVmRef = searchViewModel
                    onTopShelf = true
                    SearchScreen(
                        viewModel = searchViewModel,
                        active = true,
                        contentFocusRequester = searchContentFocus,
                        navFocusRequester = navFocusRequester,
                        onStage = { stageRequest = it },
                        onVideoSelected = { stagePlayer.watch(it) },
                    )
                }
            }

            AnimatedVisibility(
                visible = onTopShelf && !modalOpen,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                TopNavBar(
                    selectedTab = selectedTab,
                    isSignedIn = session != null,
                    updateAvailableVersion = availableRelease?.tagName,
                    navFocusRequester = navFocusRequester,
                    contentFocusRequester = if (selectedTab == TopTab.HOME) homeContentFocus else searchContentFocus,
                    onSelectTab = { selectedTab = it },
                    onRefreshClick = {
                        when (selectedTab) {
                            TopTab.HOME -> homeViewModel.refresh()
                            TopTab.SEARCH -> searchVmRef?.clearQuery()
                        }
                    },
                    onUpdateClick = { if (availableRelease != null) showUpdateDialog = true },
                    onSettingsClick = { showSettings = true },
                    enabled = !modalOpen,
                )
            }

            if (showSettings) {
                SettingsOverlay(
                    isSignedIn = session != null,
                    preferences = preferences,
                    updateStatusLabel = updateStatusLabel,
                    onAccountAction = {
                        if (session != null) {
                            coroutineScope.launch {
                                container.repository.logout()
                                homeViewModel.refresh()
                            }
                        } else {
                            showSettings = false
                            showWebLogin = true
                        }
                    },
                    onSelectQuality = { q -> coroutineScope.launch { container.repository.setQualityPreference(q) } },
                    onToggleLivePreview = { en -> coroutineScope.launch { container.repository.setLivePreviewEnabled(en) } },
                    onCheckUpdates = { checkForUpdates(openDialogIfFound = true) },
                    onDismiss = { showSettings = false },
                )
            }

            if (showWebLogin) {
                YouTubeWebLoginOverlay(
                    onSessionCaptured = { captured ->
                        showWebLogin = false
                        coroutineScope.launch {
                            container.repository.saveSession(captured)
                            homeViewModel.refresh()
                        }
                    },
                    onDismiss = { showWebLogin = false },
                )
            }

            val releaseToShow = availableRelease
            if (showUpdateDialog && releaseToShow != null) {
                UpdateOverlay(
                    release = releaseToShow,
                    updater = container.appUpdater,
                    onDismiss = { showUpdateDialog = false },
                )
            }
        }
    }
}

private inline fun <reified T : ViewModel> simpleFactory(
    crossinline create: () -> T,
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = create() as VM
}
