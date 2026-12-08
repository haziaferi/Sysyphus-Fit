package com.hazia.sisyphusfit.ui

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hazia.sisyphusfit.AppContainer
import com.hazia.sisyphusfit.SisyphusApp
import com.hazia.sisyphusfit.core.Module
import com.hazia.sisyphusfit.data.DatabaseOpen
import com.hazia.sisyphusfit.data.SisyphusDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The shell's gate: the choice only while nothing is recorded (SPEC:R90); never a flash of it once something is. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ShellViewModelTest {
    private val app = ApplicationProvider.getApplicationContext<SisyphusApp>()
    private val db = Room.inMemoryDatabaseBuilder<SisyphusDatabase>(app).build()
    private val container = AppContainer({ DatabaseOpen(db, recovered = false) })

    @Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun close() {
        Dispatchers.resetMain()
        db.close()
    }

    private fun <T> waitFor(block: suspend () -> T): T = runBlocking { withTimeout(5_000) { block() } }

    @Test fun nothingRecordedAsksForTheChoice() {
        val vm = ShellViewModel(container.settings)
        assertEquals(ShellState.Loading, vm.state.value)
        assertEquals(ShellState.Choose, waitFor { vm.state.first { it != ShellState.Loading } })
    }

    @Test fun aChosenAppNeverPassesThroughTheChoice() {
        waitFor { container.settings.chooseModules(setOf(Module.STRENGTH)) }
        val vm = ShellViewModel(container.settings)
        val seen = waitFor { vm.state.takeWhile { it != ShellState.Ready }.toList() }
        assertEquals(listOf(ShellState.Loading), seen)
    }

    @Test fun choosingRecordsAndOpensTheTabs() {
        val vm = ShellViewModel(container.settings)
        waitFor { vm.state.first { it == ShellState.Choose } }
        vm.choose(setOf(Module.STAMINA))
        waitFor { vm.state.first { it == ShellState.Ready } }
        assertEquals(setOf(Module.STAMINA), waitFor { container.settings.modules().first() })
    }

    // Owner's call (b): a database that will not open says so, in place of the choice or the tabs.
    @Test fun aFailedReadSaysSo() {
        val broken = AppContainer({ throw IllegalStateException("could not set aside") })
        val vm = ShellViewModel(broken.settings)
        assertEquals(ShellState.Failed, waitFor { vm.state.first { it != ShellState.Loading } })
    }

    @Test fun tryingAgainAfterARecoveryGoesOn() {
        var fail = true
        val flaky = AppContainer({ check(!fail) { "not yet" }; DatabaseOpen(db, recovered = false) })
        val vm = ShellViewModel(flaky.settings)
        waitFor { vm.state.first { it == ShellState.Failed } }
        fail = false
        vm.retry()
        assertEquals(ShellState.Choose, waitFor { vm.state.first { it != ShellState.Failed && it != ShellState.Loading } })
    }

    private fun shown(vm: ShellViewModel) = waitFor { vm.state.first { it != ShellState.Loading } }

    // SPEC:R122: a file set aside (stamp 42 on disk) is told before the choice, on every launch until dismissed.
    @Test fun aSetAsideFileIsToldUntilDismissed() {
        assertEquals(ShellState.SetAside, shown(ShellViewModel(container.settings) { 42L }))
        val nextLaunch = ShellViewModel(container.settings) { 42L }
        assertEquals(ShellState.SetAside, shown(nextLaunch))
        nextLaunch.dismissSetAside()
        assertEquals(ShellState.Choose, waitFor { nextLaunch.state.first { it == ShellState.Choose } })
        assertEquals(ShellState.Choose, shown(ShellViewModel(container.settings) { 42L }))
        // A later file set aside is told again.
        assertEquals(ShellState.SetAside, shown(ShellViewModel(container.settings) { 43L }))
    }

    // Review of PR #16: an open that failed after setting the file aside must not lose the notice on the retry.
    @Test fun theNoticeSurvivesAFailedOpenAfterTheSetAside() {
        var fail = true
        val flaky = AppContainer({ check(!fail) { "second open failed" }; DatabaseOpen(db, recovered = false) })
        val vm = ShellViewModel(flaky.settings) { 42L }
        waitFor { vm.state.first { it == ShellState.Failed } }
        fail = false
        vm.retry()
        assertEquals(ShellState.SetAside, waitFor { vm.state.first { it != ShellState.Failed && it != ShellState.Loading } })
    }

    @Test fun nothingSetAsideTellsNothing() {
        assertEquals(ShellState.Choose, shown(ShellViewModel(container.settings) { null }))
    }

    // A write that fails (a full disk) leaves the choice up to tap again; it must not end the app.
    @Test fun aFailedChoiceDoesNotCrash() {
        val crashes = mutableListOf<Throwable>()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> synchronized(crashes) { crashes += e } }
        try {
            val other = Room.inMemoryDatabaseBuilder<SisyphusDatabase>(app).build()
            val vm = ShellViewModel(AppContainer({ DatabaseOpen(other, recovered = false) }).settings)
            waitFor { vm.state.first { it == ShellState.Choose } }
            other.close()
            vm.choose(setOf(Module.STRENGTH))
            runBlocking { delay(500) }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
        assertEquals(emptyList<Throwable>(), crashes)
    }

    // Back right after "Step forward" ends the ViewModel before the write lands; the choice must still be recorded.
    @Test fun aChoiceSurvivesLeavingAtOnce() {
        val store = ViewModelStore()
        val extras = MutableCreationExtras().apply { set(APPLICATION_KEY, app) }
        app.container = container
        val vm = ViewModelProvider.create(store, ShellViewModel.Factory, extras)[ShellViewModel::class]
        vm.choose(setOf(Module.STRENGTH))
        store.clear()
        assertEquals(setOf(Module.STRENGTH), waitFor { container.settings.modules().first { it != null } })
    }
}
