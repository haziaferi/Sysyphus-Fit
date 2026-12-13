package com.hazia.sisyphusfit.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.hazia.sisyphusfit.R
import com.hazia.sisyphusfit.ui.exercises.ExerciseEditorRoute
import com.hazia.sisyphusfit.ui.exercises.ExerciseEditorViewModel
import com.hazia.sisyphusfit.ui.exercises.ExerciseListViewModel
import com.hazia.sisyphusfit.ui.modules.ModuleChoiceScreen
import com.hazia.sisyphusfit.ui.routines.RoutineEditorRoute
import com.hazia.sisyphusfit.ui.routines.RoutineEditorViewModel
import com.hazia.sisyphusfit.ui.routines.RoutineListViewModel
import com.hazia.sisyphusfit.ui.stone.TabBar
import com.hazia.sisyphusfit.ui.stone.TabItem
import com.hazia.sisyphusfit.ui.theme.SisyphusTheme
import com.hazia.sisyphusfit.ui.theme.Tokens
import kotlinx.serialization.Serializable

// One nested graph per tab, each with its root; a screen opened inside a tab adds its route to that tab's graph.
@Serializable data object StartTab
@Serializable data object WeekTab
@Serializable data object HistoryTab
@Serializable data object MoreTab

@Serializable data object StartRoot
@Serializable data object WeekRoot
@Serializable data object HistoryRoot
@Serializable data object MoreRoot

/** The exercise editor under More (SPEC:R99): an exercise's id, or null for a new one. Not a root, so no tab bar (SPEC:R82). */
@Serializable data class ExerciseEdit(val id: String? = null)

/**
 * The routine editor under More (SPEC:R132): a routine's id, or null for a new one, which [fromSession] fills from that
 * session (SPEC:R131). No tab bar (SPEC:R82).
 */
@Serializable data class RoutineEdit(val id: String? = null, val fromSession: String? = null)

/** The bottom tabs (SPEC:R82, in English first as SPEC:R58 says). */
val AppTabs = listOf(
    TabItem("Start", R.drawable.ic_tab_start), TabItem("This week", R.drawable.ic_tab_week),
    TabItem("History", R.drawable.ic_tab_history), TabItem("More", R.drawable.ic_tab_more),
)

// Above, the status bar; at the sides, three-button navigation in landscape and any cutout. The bottom belongs to
// the bottom zone or the tab bar.
private val screenInsets @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

private val graphs = listOf(StartTab, WeekTab, HistoryTab, MoreTab)
private val roots = listOf(StartRoot, WeekRoot, HistoryRoot, MoreRoot)

/**
 * The app's frame. Until a module choice is recorded it shows the choice (SPEC:R90), without the tab bar; while the setting
 * loads, only the page; when the data cannot be opened, a screen that says so (SPEC:R92); when a damaged file was set
 * aside, a screen that says so first, until dismissed (SPEC:R122). Then the current tab's screen above the fixed tab bar (SPEC:R88), which shows on the four roots. The
 * app opens on Start (SPEC:R83). Changing tab keeps each tab's place (the documented multiple-back-stacks pattern); Back from
 * another tab's root returns to Start, and from Start leaves the app. The screen changes at once (SPEC:R82): only the
 * valley moves.
 */
@Composable
fun AppShell(gate: ShellViewModel = viewModel(factory = ShellViewModel.Factory)) {
    // Above the gate, so the tabs keep one controller across it. (Process death restores the tab either way: saved
    // state waits until it is first read; tested by processDeathKeepsTheTabAndBackStillLeadsToStart.)
    val nav = rememberNavController()
    val state by gate.state.collectAsStateWithLifecycle()
    SisyphusTheme {
        when (state) {
            ShellState.Loading -> Box(Modifier.fillMaxSize().background(Tokens.Colors.surfacePage))
            ShellState.SetAside -> SetAsideScreen(
                onContinue = gate::dismissSetAside,
                Modifier.background(Tokens.Colors.surfacePage).windowInsetsPadding(screenInsets),
            )
            ShellState.Choose -> ModuleChoiceScreen(
                onStepForward = gate::choose,
                Modifier.background(Tokens.Colors.surfacePage).windowInsetsPadding(screenInsets),
            )
            ShellState.Ready -> Tabs(nav)
            ShellState.Failed -> CantOpenScreen(
                onRetry = gate::retry,
                Modifier.background(Tokens.Colors.surfacePage).windowInsetsPadding(screenInsets),
            )
        }
    }
}

@Composable
private fun Tabs(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val selected = graphs.indexOfFirst { g -> destination?.hierarchy?.any { it.hasRoute(g::class) } == true }.coerceAtLeast(0)
    val onRoot = destination == null || roots.any { destination.hasRoute(it::class) }
    Column(Modifier.fillMaxSize().background(Tokens.Colors.surfacePage)) {
        NavHost(
            nav,
            startDestination = StartTab,
            modifier = Modifier.weight(1f).windowInsetsPadding(screenInsets),
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None },
        ) {
            navigation<StartTab>(startDestination = StartRoot) { composable<StartRoot> { StartRootScreen() } }
            navigation<WeekTab>(startDestination = WeekRoot) { composable<WeekRoot> { TabRootTitle(1) } }
            navigation<HistoryTab>(startDestination = HistoryRoot) { composable<HistoryRoot> { TabRootTitle(2) } }
            navigation<MoreTab>(startDestination = MoreRoot) {
                composable<MoreRoot> {
                    MoreRoute(
                        viewModel(factory = ExerciseListViewModel.Factory),
                        viewModel(factory = RoutineListViewModel.Factory),
                        onNewExercise = { nav.navigate(ExerciseEdit()) },
                        onOpenExercise = { id -> nav.navigate(ExerciseEdit(id)) },
                        onNewRoutine = { nav.navigate(RoutineEdit()) },
                        onOpenRoutine = { id -> nav.navigate(RoutineEdit(id)) },
                        // Question 2 of the routines plan: Start's resume card shows the session until its own screen exists.
                        onStarted = { nav.selectTab(0) },
                        modifier = Modifier.testTag("root:3"),
                    )
                }
                composable<RoutineEdit> { entry ->
                    val route = entry.toRoute<RoutineEdit>()
                    val list = remember(entry) { nav.getBackStackEntry<MoreRoot>() }
                    RoutineEditorRoute(
                        viewModel(factory = RoutineEditorViewModel.factory(route.id, route.fromSession)),
                        viewModel(list, factory = RoutineListViewModel.Factory),
                        onLeave = { nav.popBackStack<MoreRoot>(inclusive = false) },
                    )
                }
                composable<ExerciseEdit> { entry ->
                    val id = entry.toRoute<ExerciseEdit>().id
                    // The list's own ViewModel, so an archive lands where its Undo shows.
                    val list = remember(entry) { nav.getBackStackEntry<MoreRoot>() }
                    ExerciseEditorRoute(
                        viewModel(factory = ExerciseEditorViewModel.factory(id)),
                        viewModel(list, factory = ExerciseListViewModel.Factory),
                        onLeave = { nav.popBackStack<MoreRoot>(inclusive = false) },
                    )
                }
            }
        }
        if (onRoot) TabBar(AppTabs, selected, onSelect = nav::selectTab)
    }
}

private fun NavHostController.selectTab(index: Int) = navigate(graphs[index]) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
