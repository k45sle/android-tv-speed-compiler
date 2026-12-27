package dev.speedcompiler.tv

import dev.speedcompiler.tv.watch.ACTION_IDLE_CHECK
import dev.speedcompiler.tv.watch.WakeReceiver
import dev.speedcompiler.tv.watch.WatchService
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestDriver
import androidx.work.testing.WorkManagerTestInitHelper
import dev.speedcompiler.tv.engine.DEBUG_BUILD
import dev.speedcompiler.tv.engine.FakeClock
import dev.speedcompiler.tv.engine.FakeGate
import dev.speedcompiler.tv.engine.FakeOptimizer
import dev.speedcompiler.tv.engine.GateMode
import dev.speedcompiler.tv.engine.GateStatus
import dev.speedcompiler.tv.engine.GateWindow
import dev.speedcompiler.tv.engine.InstalledPackage
import dev.speedcompiler.tv.engine.Mode
import dev.speedcompiler.tv.engine.PackageChanges
import dev.speedcompiler.tv.engine.PackageSystem
import dev.speedcompiler.tv.engine.SettingsValues
import dev.speedcompiler.tv.engine.toGateConfig
import dev.speedcompiler.tv.watch.OpenGatesWorker
import dev.speedcompiler.tv.watch.QueueItem
import dev.speedcompiler.tv.watch.runNowWaiting
import dev.speedcompiler.tv.watch.QueueSource
import dev.speedcompiler.tv.watch.QueueState
import dev.speedcompiler.tv.watch.WatchedApp
import dev.speedcompiler.tv.watch.WorkScheduler
import dev.speedcompiler.tv.watch.freeBytes
import dev.speedcompiler.tv.watch.recompileWanted
import dev.speedcompiler.tv.watch.refreshDue
import dev.speedcompiler.tv.watch.runWantedRecompiles
import dev.speedcompiler.tv.watch.compileRunning
import dev.speedcompiler.tv.watch.restartOpenedGates
import dev.speedcompiler.tv.watch.requeueStaleRunning
import dev.speedcompiler.tv.watch.runDetect
import dev.speedcompiler.tv.watch.runVerify
import dev.speedcompiler.tv.watch.systemUpdated
import dev.speedcompiler.tv.watch.workName
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowLooper

private class FakeSystem(var apps: MutableMap<String, String>) : PackageSystem {
    override fun bootCount() = 1
    override fun installed() = apps.map { InstalledPackage(it.key, it.value) }
    override fun fingerprint(packageName: String) = apps[packageName]
    val debuggable = mutableSetOf<String>()
    override fun isDebuggable(packageName: String) = packageName in debuggable
    override fun changedSince(sequence: Int): PackageChanges? = null
}

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class SchedulingTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val system = FakeSystem(mutableMapOf("a" to "1", "b" to "1"))
    private val optimizer = FakeOptimizer()
    private val gate = FakeGate()
    private lateinit var g: AppGraph
    private lateinit var driver: TestDriver
    private lateinit var wm: WorkManager

    @Before fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            ctx, Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        driver = WorkManagerTestInitHelper.getTestDriver(ctx)!!
        wm = WorkManager.getInstance(ctx)
        g = (ctx as SpeedApp).graph
        g.database = Room.inMemoryDatabaseBuilder(ctx, dev.speedcompiler.tv.watch.AppDatabase::class.java)
            .allowMainThreadQueries().build()
        g.clock = FakeClock(1_000)
        g.packageSystem = system
        g.optimizer = optimizer
        g.gate = gate
        g.scheduler = WorkScheduler(ctx, g)
        g.screenOn = { false } // the TV's screen is off unless a test says otherwise
        freeBytes = { 10L shl 30 }
        runBlocking { (ctx as SpeedApp).startupRequeue?.join() } // it takes the compile lock at app start
    }

    /** The compile lock is one per process: a worker still letting go of it would make the next test's refresh skip its run. */
    @After fun tearDown() = runBlocking {
        await("compile lock released") { !compileRunning() }
        g.database.close()
    }

    private fun infos(pkg: String) = wm.getWorkInfosForUniqueWork(workName(pkg)).get()

    /** Workers run on Dispatchers.Default, so wait for their effect. */
    private suspend fun await(what: String, cond: suspend () -> Boolean) {
        repeat(250) { if (cond()) return else delay(20) }
        fail("timed out waiting for $what")
    }

    private suspend fun state(id: Long) = g.database.queue().get(id)!!.state

    /** Expedited jobs have no delay to skip, but the test driver starts with the storage constraint unmet. */
    private suspend fun optimizeNow(pkg: String) {
        g.scheduler.optimizeNow(pkg)
        infos(pkg).filter { !it.state.isFinished }.forEach { driver.setAllConstraintsMet(it.id) }
    }

    /** Skips the 5 minute debounce of the newest job for [pkg]. */
    private fun skipDelay(pkg: String) = infos(pkg).last { !it.state.isFinished }.id.let {
        driver.setInitialDelayMet(it)
        driver.setAllConstraintsMet(it) // the storage constraint is unmet by default in the test driver
    }

    @Test fun twoUpdatesProduceOneCompile() = runBlocking {
        g.scheduler.enqueue("a", QueueSource.AUTO)
        g.scheduler.enqueue("a", QueueSource.AUTO)
        assertEquals(1, g.database.queue().activeNow().size)
        assertEquals(listOf(WorkInfo.State.ENQUEUED), infos("a").map { it.state }) // REPLACE dropped the first job
        skipDelay("a")
        await("done") { state(1) == QueueState.DONE }
        assertEquals(listOf("a"), optimizer.optimized)
    }

    @Test fun uninstallCancelsOnlyItsOwnJob() = runBlocking {
        g.scheduler.enqueue("a")
        g.scheduler.enqueue("b")
        system.apps.remove("a")
        runDetect(g)
        assertEquals(WorkInfo.State.CANCELLED, infos("a").single().state)
        assertEquals(WorkInfo.State.ENQUEUED, infos("b").single().state)
        assertEquals(listOf("b"), g.database.queue().activeNow().map { it.packageName })
        assertEquals(QueueState.SKIPPED, g.database.queue().get(1)!!.state)
    }

    @Test fun detectQueuesAChangedWatchedApp() = runBlocking {
        g.database.watchedApps().upsert(WatchedApp("a", "0"))
        g.database.watchedApps().upsert(WatchedApp("b", "1"))
        runDetect(g)
        assertEquals(listOf("a"), g.database.queue().activeNow().map { it.packageName })
        assertEquals(QueueSource.UPDATE, g.database.queue().get(1)!!.source)
    }

    @Test fun anUpdateRowCompilesWhileTheScreenIsOn() = runBlocking {
        gate.status = GateStatus.WaitingForIdle
        g.scheduler.enqueue("a", QueueSource.UPDATE)
        assertEquals(0L, infos("a").single().initialDelayMillis) // no debounce
        driver.setAllConstraintsMet(infos("a").single().id)
        await("done") { state(1) == QueueState.DONE }
        assertEquals(listOf("a"), optimizer.optimized)
    }

    @Test fun anAutoRowStillWaitsForIdleAndKeepsTheDebounce() = runBlocking {
        gate.status = GateStatus.WaitingForIdle
        g.scheduler.enqueue("a", QueueSource.AUTO)
        assertEquals(5 * 60_000L, infos("a").single().initialDelayMillis)
        skipDelay("a")
        await("waiting") { state(1) == QueueState.WAITING_GATE }
        assertTrue(optimizer.optimized.isEmpty())
    }

    @Test fun anUpdatePromotesAWaitingAutoRow() = runBlocking {
        gate.status = GateStatus.WaitingForIdle
        g.scheduler.enqueue("a", QueueSource.AUTO)
        g.scheduler.enqueue("a", QueueSource.UPDATE)
        assertEquals(QueueSource.UPDATE, g.database.queue().get(1)!!.source)
        assertEquals(1, g.database.queue().activeNow().size)
        assertEquals(0L, infos("a").last { !it.state.isFinished }.initialDelayMillis)
    }

    @Test fun anUpdateRowWaitsWhileSomethingPlays() = runBlocking {
        gate.status = GateStatus.WaitingForPlayback
        g.scheduler.enqueue("a", QueueSource.UPDATE)
        driver.setAllConstraintsMet(infos("a").single().id)
        await("waiting") { state(1) == QueueState.WAITING_GATE }
        assertEquals("WaitingForPlayback", g.database.queue().get(1)!!.failureReason)
        assertTrue(optimizer.optimized.isEmpty())
    }

    @Test fun aWaitRetriesAfterTheBackoff() = runBlocking {
        gate.status = GateStatus.WaitingForIdle
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("waiting") { state(1) == QueueState.WAITING_GATE }
        assertEquals("WaitingForIdle", g.database.queue().get(1)!!.failureReason)
        await("retry scheduled") { infos("a").single().state == WorkInfo.State.ENQUEUED }
        assertEquals(1, infos("a").single().runAttemptCount)
        assertTrue(optimizer.optimized.isEmpty())
        gate.status = GateStatus.Open
        driver.setAllConstraintsMet(infos("a").single().id) // the backoff elapsing reruns the same worker
        await("done") { state(1) == QueueState.DONE }
        assertEquals(listOf("a"), optimizer.optimized)
        assertEquals(1, infos("a").size)
    }

    @Test fun detectReschedulesAWaitingItemOnceTheGateOpens() = runBlocking {
        gate.status = GateStatus.WaitingForIdle
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("waiting") { state(1) == QueueState.WAITING_GATE }
        await("backoff") { infos("a").single().let { it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount == 1 } }
        runDetect(g)
        val backedOff = infos("a").single()
        assertEquals(1, backedOff.runAttemptCount) // gate still closed: left in its backoff
        gate.status = GateStatus.Open
        runDetect(g)
        driver.setAllConstraintsMet(infos("a").single().id)
        await("done") { state(1) == QueueState.DONE }
        val fresh = infos("a").single() // REPLACE dropped the backed-off request
        assertTrue(fresh.id != backedOff.id)
        assertEquals(1, fresh.runAttemptCount) // its first run, not the backoff's second
        assertEquals(0L, fresh.initialDelayMillis) // no second debounce
        assertEquals(listOf("a"), optimizer.optimized)
    }

    @Test fun screenOffRestartsAWaitingItemOnlyOnceTheGateOpens() = runBlocking {
        gate.status = GateStatus.WaitingForIdle
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("backoff") { infos("a").single().let { it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount == 1 } }
        val backedOff = infos("a").single()
        restartOpenedGates(g) // screen off, but the gate still says not idle
        assertEquals(backedOff.id, infos("a").single().id)
        gate.status = GateStatus.Open
        restartOpenedGates(g)
        val fresh = infos("a").single()
        assertTrue(fresh.id != backedOff.id)
        assertEquals(0L, fresh.initialDelayMillis) // runs now, not after the backoff or a debounce
        driver.setAllConstraintsMet(fresh.id)
        await("done") { state(1) == QueueState.DONE }
        assertEquals(listOf("a"), optimizer.optimized)
    }

    private suspend fun assertBroadcastRestartsAWaitingItem(vararg actions: String) {
        gate.status = GateStatus.WaitingForIdle
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("backoff") { infos("a").single().let { it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount == 1 } }
        val backedOff = infos("a").single()
        gate.status = GateStatus.Open
        val watch = Robolectric.buildService(WatchService::class.java).create() // registers the screen-off receiver
        val wake = WakeReceiver().also { ctx.registerReceiver(it, IntentFilter(ACTION_IDLE_CHECK), Context.RECEIVER_NOT_EXPORTED) } // Robolectric skips our manifest receivers
        actions.forEach { ctx.sendBroadcast(Intent(it)) }
        ShadowLooper.idleMainLooper()
        watch.destroy()
        ctx.unregisterReceiver(wake)
        val check = wm.getWorkInfosByTag(OpenGatesWorker::class.java.name).get().single() // two broadcasts share one check
        assertEquals(5_000L, check.initialDelayMillis)
        assertEquals(backedOff.id, infos("a").single().id) // nothing happens before the settle delay
        driver.setInitialDelayMet(check.id)
        await("restarted") { infos("a").any { it.id != backedOff.id } }
        driver.setAllConstraintsMet(infos("a").last { !it.state.isFinished }.id)
        await("done") { state(1) == QueueState.DONE }
        assertEquals(listOf("a"), optimizer.optimized)
    }

    @Test fun screenOffRestartsAWaitingItemAfterTheSettleDelay() = runBlocking {
        assertBroadcastRestartsAWaitingItem(Intent.ACTION_SCREEN_OFF)
    }

    @Test fun screensaverStartRestartsAWaitingItemAfterTheSettleDelay() = runBlocking {
        assertBroadcastRestartsAWaitingItem(Intent.ACTION_DREAMING_STARTED)
    }

    @Test fun screenOffThenScreensaverQueuesOneCheck() = runBlocking {
        assertBroadcastRestartsAWaitingItem(Intent.ACTION_SCREEN_OFF, Intent.ACTION_DREAMING_STARTED)
    }

    @Test fun screenOffLeavesARowWaitingForTheFirstLaunchAlone() = runBlocking {
        val retry = waitForLaunch()
        gate.status = GateStatus.Open
        restartOpenedGates(g)
        assertEquals(QueueState.WAITING_GATE, state(1))
        assertEquals(retry, wm.getWorkInfosForUniqueWork("launch:1").get().single().id)
        assertTrue(infos("a").none { !it.state.isFinished })
        assertEquals(1, optimizer.usedFilters.size)
    }

    @Test fun detectLeavesARunningItemAlone() = runBlocking {
        val release = CompletableDeferred<Unit>()
        optimizer.before = { release.await() }
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("running") { state(1) == QueueState.RUNNING }
        runDetect(g)
        assertEquals(listOf(WorkInfo.State.RUNNING), infos("a").map { it.state })
        release.complete(Unit)
        await("done") { state(1) == QueueState.DONE }
        assertEquals(listOf("a"), optimizer.optimized)
    }

    @Test fun detectLeavesAStartedWorkerAloneWhileItsRowStillSaysWaiting() = runBlocking {
        val release = CompletableDeferred<Unit>()
        optimizer.before = { release.await() }
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("running") { state(1) == QueueState.RUNNING }
        val id = infos("a").single().id
        // The window between a retry worker starting and it writing RUNNING.
        g.database.queue().update(g.database.queue().get(1)!!.copy(state = QueueState.WAITING_GATE))
        runDetect(g)
        assertEquals(listOf(id to WorkInfo.State.RUNNING), infos("a").map { it.id to it.state })
        release.complete(Unit)
        await("done") { state(1) == QueueState.DONE }
        assertEquals(listOf("a"), optimizer.optimized)
    }

    @Test fun weeklyVerifyPrunesOldEventsAndKeepsFinishedRows() = runBlocking {
        val day = 24L * 60 * 60 * 1000
        (g.clock as FakeClock).now = 200 * day
        val events = g.database.events()
        events.insert(dev.speedcompiler.tv.watch.Event(timeMillis = 10 * day, packageName = null, kind = "old", message = "m"))
        events.insert(dev.speedcompiler.tv.watch.Event(timeMillis = 190 * day, packageName = null, kind = "new", message = "m"))
        val q = g.database.queue()
        fun row(state: QueueState, finished: Long?) = dev.speedcompiler.tv.watch.QueueItem(
            packageName = "a", source = QueueSource.AUTO, state = state, enqueuedAt = 1, finishedAt = finished,
        )
        q.insert(row(QueueState.DONE, 10 * day))
        q.insert(row(QueueState.DONE, 190 * day))
        q.insert(row(QueueState.QUEUED, null))
        runVerify(g)
        assertEquals(listOf("new"), g.database.events().recent(10).first().map { it.kind })
        assertEquals(listOf(1L, 2L, 3L), (q.history().first() + q.activeNow()).map { it.id }.sorted())
    }

    @Test fun optimizeWorkRequiresStorageNotLow() = runBlocking {
        g.scheduler.enqueue("a")
        assertTrue(infos("a").single().constraints.requiresStorageNotLow())
    }

    @Test fun optimizeNowIsNotHeldByLowStorage() = runBlocking {
        g.scheduler.optimizeNow("a")
        assertFalse(infos("a").single().constraints.requiresStorageNotLow())
    }

    @Test fun aStoppedWorkerDoesNotLeaveTheRowRunning() = runBlocking {
        optimizer.before = { CompletableDeferred<Unit>().await() }
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("running") { state(1) == QueueState.RUNNING }
        wm.cancelUniqueWork(workName("a")).result.get() // what Android does when constraints are lost
        await("reset") { state(1) == QueueState.QUEUED }
        assertEquals(null, g.database.queue().get(1)!!.startedAt)
    }

    @Test fun requeueLeavesARowThatWasCancelledMeanwhile() = runBlocking {
        val dao = g.database.queue()
        val id = dao.insert(QueueItem(packageName = "a", source = QueueSource.MANUAL, state = QueueState.SKIPPED, enqueuedAt = 1, finishedAt = 2))
        dao.requeueIfRunning(id)
        assertEquals(QueueState.SKIPPED, dao.get(id)!!.state)
    }

    @Test fun staleRunningRowGoesBackToQueued() = runBlocking {
        val dao = g.database.queue()
        val id = dao.insert(
            QueueItem(packageName = "a", source = QueueSource.MANUAL, state = QueueState.RUNNING, enqueuedAt = 1, startedAt = 5),
        )
        requeueStaleRunning(g)
        assertEquals(QueueState.QUEUED, dao.get(id)!!.state)
        assertNull(dao.get(id)!!.startedAt)
    }

    @Test fun requeueStaleRunningLeavesALiveCompileAlone() = runBlocking {
        val release = CompletableDeferred<Unit>()
        optimizer.before = { release.await() }
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("running") { state(1) == QueueState.RUNNING }
        // UNDISPATCHED runs until it suspends on the run lock the live compile holds, so the check below is deterministic.
        val requeue = launch(start = CoroutineStart.UNDISPATCHED) { requeueStaleRunning(g) }
        assertFalse(requeue.isCompleted)
        assertEquals(QueueState.RUNNING, state(1))
        release.complete(Unit)
        await("done") { state(1) == QueueState.DONE }
        await("requeue done") { requeue.isCompleted }
        assertEquals(QueueState.DONE, state(1))
    }

    @Test fun weeklyVerifyRequeuesADowngradedApp() = runBlocking {
        g.database.watchedApps().upsert(WatchedApp("a", "1"))
        g.database.watchedApps().upsert(WatchedApp("b", "1"))
        optimizer.filters["a"] = "speed"
        optimizer.filters["b"] = "verify"
        runVerify(g)
        assertEquals(listOf("b"), g.database.queue().activeNow().map { it.packageName })
    }

    @Test fun weeklyVerifySkipsADebuggableApp() = runBlocking {
        g.database.watchedApps().upsert(WatchedApp("a", "1"))
        optimizer.filters["a"] = "verify"
        system.debuggable += "a"
        runVerify(g)
        assertTrue(g.database.queue().activeNow().isEmpty())
    }

    @Test fun aDebuggableAppFailsWithoutCompiling() = runBlocking {
        system.debuggable += "a"
        optimizeNow("a")
        await("failed") { state(1) == QueueState.FAILED }
        assertEquals(DEBUG_BUILD, g.database.queue().get(1)!!.failureReason)
        assertTrue(optimizer.optimized.isEmpty())
    }

    @Test fun pauseStopsAutomaticJobsButNotOptimizeNow() = runBlocking {
        gate.status = GateStatus.Paused
        g.scheduler.enqueue("a", QueueSource.AUTO)
        skipDelay("a")
        await("paused") { g.database.queue().get(1)!!.failureReason == "Paused" }
        optimizeNow("b")
        await("b done") { state(2) == QueueState.DONE }
        assertEquals(listOf("b"), optimizer.optimized)
    }

    @Test fun aFailedJobCanBeRetried() = runBlocking {
        optimizer.result = dev.speedcompiler.tv.engine.OptimizeResult(false, "nope")
        optimizeNow("a")
        await("failed") { state(1) == QueueState.FAILED }
        assertEquals("nope", g.scheduler.history.first().single().failureReason)
        g.scheduler.retry(1)
        infos("a").filter { !it.state.isFinished }.forEach { driver.setAllConstraintsMet(it.id) }
        await("second run") { optimizer.optimized.size == 2 }
        assertEquals(QueueState.FAILED, state(1)) // the failed row stays in the history
        assertEquals("a", g.database.queue().get(2)!!.packageName)
    }

    private suspend fun finished(pkg: String, state: QueueState = QueueState.FAILED) = g.database.queue().insert(
        QueueItem(packageName = pkg, source = QueueSource.AUTO, state = state, enqueuedAt = 1, finishedAt = 2),
    )
    private suspend fun historyApps() = g.scheduler.history.first().map { it.packageName }.sorted()

    @Test fun retryOfAnUninstalledAppDoesNothing() = runBlocking {
        val id = finished("a")
        system.apps.remove("a")
        g.scheduler.retry(id)
        assertEquals(emptyList<QueueItem>(), g.database.queue().activeNow())
        assertEquals(emptyList<WorkInfo>(), infos("a"))
        assertEquals(QueueState.FAILED, state(id))
    }

    @Test fun deleteHistoryRemovesOnlyThatFinishedRow() = runBlocking {
        val gone = finished("a")
        finished("a", QueueState.DONE)
        g.scheduler.enqueue("b")
        val active = g.database.queue().activeNow().single().id
        g.scheduler.deleteHistory(gone)
        g.scheduler.deleteHistory(active)
        assertNull(g.database.queue().get(gone))
        assertEquals(listOf("a"), historyApps())
        assertEquals(listOf(active), g.database.queue().activeNow().map { it.id })
    }

    @Test fun clearUninstalledRemovesOnlyFinishedRowsOfMissingApps() = runBlocking {
        QueueState.entries.forEach { finished("gone", it) }
        finished("a")
        finished("back") // reinstalled after the screen read the installed set
        system.apps["back"] = "2"
        finished("left") // uninstalled after the screen read it, so the user did not see it marked
        g.scheduler.clearUninstalledHistory(setOf("a", "b", "left"))
        assertEquals(listOf("a", "back", "left"), historyApps())
        assertEquals(setOf(QueueState.QUEUED, QueueState.WAITING_GATE, QueueState.RUNNING), g.database.queue().activeNow().map { it.state }.toSet())
    }

    @Test fun clearUninstalledTakesMorePackagesThanOneSqlStatement() = runBlocking {
        repeat(1_100) { finished("gone$it") }
        finished("a")
        g.scheduler.clearUninstalledHistory(setOf("a", "b"))
        assertEquals(listOf("a"), historyApps())
    }

    @Test fun historyHasNoRowLimit() = runBlocking {
        repeat(60) { finished("a") }
        assertEquals(60, g.scheduler.history.first().size)
    }

    @Test fun detectCancelsAnUninstalledAppsJobButKeepsItWatched() = runBlocking {
        g.database.watchedApps().upsert(WatchedApp("a", "1"))
        g.scheduler.enqueue("a")
        system.apps.remove("a")
        runDetect(g)
        assertEquals(emptyList<QueueItem>(), g.database.queue().activeNow())
        assertEquals(listOf("a"), g.database.watchedApps().list().map { it.packageName })
        system.apps["a"] = "2" // reinstalled: picked up as a change
        g.database.syncState().put(dev.speedcompiler.tv.watch.SyncState("pkg_boot_count", "0")) // the fake lists no changes, so force the full compare
        runDetect(g)
        assertEquals(listOf("a"), g.database.queue().activeNow().map { it.packageName })
    }

    @Test fun aJobWhoseAppIsGoneIsSkippedNotCompiled() = runBlocking {
        g.database.watchedApps().upsert(WatchedApp("a", "1"))
        system.apps.remove("a")
        optimizeNow("a")
        await("skipped") { state(1) == QueueState.SKIPPED }
        assertEquals("Not installed", g.database.queue().get(1)!!.failureReason)
        assertEquals(emptyList<String>(), optimizer.optimized)
        assertEquals(1, g.database.watchedApps().list().size)
    }

    @Test fun systemUpdateIsReportedOnce() = runBlocking {
        val state = g.database.syncState()
        assertFalse(systemUpdated(state, "v1"))
        assertFalse(systemUpdated(state, "v1"))
        assertTrue(systemUpdated(state, "v2"))
        assertFalse(systemUpdated(state, "v2"))
    }

    @Test fun manualModeAndEmptyWindowMapToTheGate() {
        val manual = SettingsValues(mode = Mode.Manual, gateMode = GateMode.Window).toGateConfig()
        assertTrue(manual.paused)
        assertEquals(GateMode.Window, manual.mode)
        val empty = SettingsValues(windowStartMinute = 600, windowEndMinute = 600).toGateConfig()
        assertEquals(GateWindow(120, 360), empty.window)
        assertFalse(empty.paused)
    }

    @Test fun addToQueueIgnoresThePauseSwitch() = runBlocking {
        gate.status = GateStatus.Paused
        g.scheduler.enqueue("a", QueueSource.MANUAL)
        skipDelay("a")
        await("done") { state(1) == QueueState.DONE }
    }

    @Test fun optimizeNowGoesBeforeAWaitingAutoJob() = runBlocking {
        system.apps["c"] = "1"
        val release = CompletableDeferred<Unit>()
        optimizer.before = { if (it == "a") release.await() }
        g.scheduler.enqueue("a", QueueSource.AUTO)
        skipDelay("a")
        await("a compiling") { state(1) == QueueState.RUNNING }
        g.scheduler.enqueue("b", QueueSource.AUTO)
        skipDelay("b")
        optimizeNow("c")
        await("c waiting to go first") { runNowWaiting.get() == 1 }
        release.complete(Unit)
        await("all done") { state(1) == QueueState.DONE && state(2) == QueueState.DONE && state(3) == QueueState.DONE }
        assertEquals(listOf("a", "c", "b"), optimizer.optimized)
    }

    @Test fun concurrentEnqueuesKeepOneRow() = runBlocking {
        (1..20).map { async(Dispatchers.Default) { g.scheduler.enqueue("a", QueueSource.AUTO) } }.awaitAll()
        assertEquals(1, g.database.queue().activeNow().size)
    }

    @Test fun anUpdateDuringTheCompileStillDiffersAfterwards() = runBlocking {
        g.database.watchedApps().upsert(WatchedApp("a", "1"))
        optimizer.before = { system.apps["a"] = "2" }
        optimizeNow("a")
        await("done") { state(1) == QueueState.DONE }
        assertEquals("1", g.database.watchedApps().get("a")!!.fingerprint) // the pre-compile value
        runDetect(g)
        assertEquals(listOf("a"), g.database.queue().activeNow().map { it.packageName })
    }

    @Test fun verifyIgnoresAnUnreadableFilterAndLogsIt() = runBlocking {
        g.database.watchedApps().upsert(WatchedApp("a", "1"))
        runVerify(g) // no filter known for "a"
        assertTrue(g.database.queue().activeNow().isEmpty())
        assertEquals("verify_unknown", g.database.events().recent(5).first().first().kind)
    }

    @Test fun lostConnectionIsRetriedFiveTimesThenFails() = runBlocking {
        optimizer.result = dev.speedcompiler.tv.engine.OptimizeResult(false, "lost", connectionLost = true)
        g.scheduler.enqueue("a")
        skipDelay("a")
        for (n in 1..4) {
            await("try $n") { infos("a").single().let { it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount == n } }
            assertEquals(QueueState.WAITING_GATE, state(1))
            driver.setAllConstraintsMet(infos("a").single().id)
        }
        await("failed") { state(1) == QueueState.FAILED }
        assertEquals(5, optimizer.optimized.size)
        assertEquals("lost", g.database.queue().get(1)!!.failureReason)
    }

    private suspend fun refuseOnce(): java.util.UUID {
        optimizer.result = dev.speedcompiler.tv.engine.OptimizeResult(false, "refused", refused = true)
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("requeued") { wm.getWorkInfosForUniqueWork("refused:1").get().isNotEmpty() }
        assertEquals(QueueState.WAITING_GATE, state(1))
        assertEquals(1, optimizer.optimized.size)
        val retry = wm.getWorkInfosForUniqueWork("refused:1").get().single()
        assertEquals(15 * 60_000L, retry.initialDelayMillis) // fixed, not WorkManager's growing backoff
        return retry.id
    }

    private fun runRefusedRetry(id: java.util.UUID) {
        driver.setInitialDelayMet(id)
        driver.setAllConstraintsMet(id)
    }

    @Test fun aRefusedCompileIsRequeuedOnceThenFails() = runBlocking {
        runRefusedRetry(refuseOnce())
        await("failed") { state(1) == QueueState.FAILED }
        assertEquals(2, optimizer.optimized.size)
        assertEquals("refused", g.database.queue().get(1)!!.failureReason)
    }

    @Test fun aSuccessAfterARefusalClearsTheRefusalCount() = runBlocking {
        val id = refuseOnce()
        assertEquals("1", g.database.syncState().get("refused:a"))
        optimizer.result = dev.speedcompiler.tv.engine.OptimizeResult(true)
        runRefusedRetry(id)
        await("done") { state(1) == QueueState.DONE }
        assertEquals("0", g.database.syncState().get("refused:a"))
    }

    private val noProfile = dev.speedcompiler.tv.engine.OptimizeResult(false, dev.speedcompiler.tv.engine.NO_PROFILE_YET, noProfile = true)

    private suspend fun waitForLaunch(): java.util.UUID {
        optimizer.resultFor = { if (it == "speed") dev.speedcompiler.tv.engine.OptimizeResult(true) else noProfile }
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("requeued") { wm.getWorkInfosForUniqueWork("launch:1").get().isNotEmpty() }
        assertEquals(QueueState.WAITING_GATE, state(1))
        assertEquals(dev.speedcompiler.tv.engine.NO_PROFILE_YET, g.database.queue().get(1)!!.failureReason)
        val retry = wm.getWorkInfosForUniqueWork("launch:1").get().single()
        assertEquals(60 * 60_000L, retry.initialDelayMillis)
        return retry.id
    }

    @Test fun noProfileWaitsAndRequeuesTheSameRow() = runBlocking {
        val id = waitForLaunch()
        assertEquals(listOf("speed-profile"), optimizer.usedFilters)
        assertEquals("1|1000", g.database.syncState().get("noprofile:a"))
        runRefusedRetry(id)
        await("second try") { optimizer.usedFilters.size == 2 }
        assertEquals(listOf("speed-profile", "speed-profile"), optimizer.usedFilters)
    }

    @Test fun afterTwoDaysNoProfileCompilesWithSpeed() = runBlocking {
        val id = waitForLaunch()
        (g.clock as FakeClock).now += 2 * 24 * 60 * 60 * 1000L
        runRefusedRetry(id)
        await("done") { state(1) == QueueState.DONE }
        assertEquals(listOf("speed-profile", "speed-profile", "speed"), optimizer.usedFilters)
        assertEquals("", g.database.syncState().get("noprofile:a"))
    }

    @Test fun lowFreeSpaceKeepsWaitingPastTwoDays() = runBlocking {
        val id = waitForLaunch()
        freeBytes = { 500L shl 20 }
        (g.clock as FakeClock).now += 3 * 24 * 60 * 60 * 1000L
        runRefusedRetry(id)
        await("second try") { optimizer.usedFilters.size == 2 }
        await("waiting again") { state(1) == QueueState.WAITING_GATE && wm.getWorkInfosForUniqueWork("launch:1").get().any { !it.state.isFinished } }
        assertEquals(listOf("speed-profile", "speed-profile"), optimizer.usedFilters)
        assertEquals(dev.speedcompiler.tv.engine.NO_PROFILE_YET, g.database.queue().get(1)!!.failureReason)
    }

    @Test fun smootherModeCompilesThatAppWithSpeedAndStopsItsRefreshes() = runBlocking {
        g.database.watchedApps().upsert(WatchedApp("a", "1", useSpeed = true))
        g.database.syncState().put(dev.speedcompiler.tv.watch.SyncState("refresh:a", "1|0|0"))
        (g.clock as FakeClock).now = 24 * 60 * 60 * 1000L
        restartOpenedGates(g)
        assertTrue(optimizer.refreshed.isEmpty())
        assertEquals("", g.database.syncState().get("refresh:a"))
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("done") { state(1) == QueueState.DONE }
        assertEquals(listOf("speed"), optimizer.usedFilters)
    }

    @Test fun backToNormalModeCompilesWithTheProfileAndRecordsARefreshAgain() = runBlocking {
        optimizer.result = dev.speedcompiler.tv.engine.OptimizeResult(true, refreshable = true)
        g.database.watchedApps().upsert(WatchedApp("a", "1", useSpeed = true))
        dev.speedcompiler.tv.watch.dropRefresh(g, "a")
        g.database.watchedApps().setUseSpeed("a", false) // as the Back to normal mode button does
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("done") { state(1) == QueueState.DONE }
        assertEquals(listOf("speed-profile"), optimizer.usedFilters)
        assertTrue(g.database.syncState().get("refresh:a")!!.isNotEmpty())
    }

    @Test fun fullCompileSkipsTheProfileStepsAndCompilesSpeed() = runBlocking {
        g.settings.update { it.copy(optimizeHow = dev.speedcompiler.tv.engine.OptimizeHow.Full) }
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("done") { state(1) == QueueState.DONE }
        assertEquals(listOf("speed"), optimizer.usedFilters)
        g.settings.update { it.copy(optimizeHow = dev.speedcompiler.tv.engine.OptimizeHow.Automatic) }
    }

    @Test fun refreshStopsInFullModeWithAutoOffAfterResetAndUnwatch() = runBlocking {
        val day = 24 * 60 * 60 * 1000L
        val sync = g.database.syncState()
        val fp = system.apps.getValue("a")
        fun record() = runBlocking { sync.put(dev.speedcompiler.tv.watch.SyncState("refresh:a", "$fp|0|0")) }
        record()
        (g.clock as FakeClock).now = day
        g.settings.update { it.copy(optimizeHow = dev.speedcompiler.tv.engine.OptimizeHow.Full) }
        restartOpenedGates(g)
        assertEquals(emptyList<String>(), optimizer.refreshed) // Full compile: no refreshes
        g.settings.update { it.copy(optimizeHow = dev.speedcompiler.tv.engine.OptimizeHow.Automatic) }
        g.database.watchedApps().upsert(WatchedApp("a", fp, autoOptimize = false))
        restartOpenedGates(g)
        assertEquals(emptyList<String>(), optimizer.refreshed) // auto-optimize off (or not watched): the record is dropped
        assertEquals("", sync.get("refresh:a"))
        g.database.watchedApps().setAutoOptimize("a", true)
        record()
        restartOpenedGates(g)
        assertEquals(listOf("a"), optimizer.refreshed)
        assertEquals(listOf(dev.speedcompiler.tv.engine.REFRESHED), optimizer.refreshMessages)
        dev.speedcompiler.tv.watch.dropRefresh(g, "a") // as after a Reset
        (g.clock as FakeClock).now = 2 * day
        restartOpenedGates(g)
        assertEquals(listOf("a"), optimizer.refreshed)
        record()
        g.scheduler.unwatch("a")
        assertEquals("", sync.get("refresh:a"))
    }

    private val dayMillis = 24 * 60 * 60 * 1000L

    @Test fun aWantedRecompileRunsOnceAfterTheAppLeavesTheFront() = runBlocking {
        val fp = system.apps.getValue("a")
        g.database.watchedApps().upsert(WatchedApp("a", fp))
        dev.speedcompiler.tv.watch.wantRecompile(g, "a", fp)
        g.screenOn = { true }
        g.adbShell = frontShell("a")
        runWantedRecompiles(g)
        assertEquals(emptyList<String>(), optimizer.refreshed) // in front: waits
        g.adbShell = frontShell("b")
        runWantedRecompiles(g)
        assertEquals(listOf("a"), optimizer.refreshed)
        assertEquals(listOf(dev.speedcompiler.tv.engine.RECOMPILED_AT_START), optimizer.refreshMessages) // its own line in Activity
        // Wanted again within 24 h (same version): not recorded, not run.
        dev.speedcompiler.tv.watch.wantRecompile(g, "a", fp)
        runWantedRecompiles(g)
        assertEquals(listOf("a"), optimizer.refreshed)
        (g.clock as FakeClock).now += dayMillis + 1
        dev.speedcompiler.tv.watch.wantRecompile(g, "a", fp)
        g.screenOn = { false }
        g.adbShell = frontShell("a", fail = true) // screen off: nobody is using an app, so nothing is read
        runWantedRecompiles(g)
        assertEquals(listOf("a", "a"), optimizer.refreshed)
    }

    private fun frontShell(pkg: String?, fail: Boolean = false) = object : dev.speedcompiler.tv.adb.AdbShell {
        override suspend fun run(command: String): dev.speedcompiler.tv.adb.ShellResult {
            if (fail) throw java.io.IOException("link down")
            return dev.speedcompiler.tv.adb.ShellResult(0, if (pkg == null) "" else "  topResumedActivity=ActivityRecord{1a2b u0 $pkg/.Main t5}")
        }
    }

    @Test fun withTheScreenOnARecompileWithoutAGivenFrontResolvesTheFrontAndNeverTouchesIt() = runBlocking {
        val fp = system.apps.getValue("a")
        g.database.watchedApps().upsert(WatchedApp("a", fp))
        dev.speedcompiler.tv.watch.wantRecompile(g, "a", fp)
        g.screenOn = { true }
        g.adbShell = frontShell("a")
        restartOpenedGates(g) // as the 30 minute detect does
        assertEquals(emptyList<String>(), optimizer.refreshed)
        g.adbShell = frontShell(null) // front unknown: wait
        restartOpenedGates(g)
        assertEquals(emptyList<String>(), optimizer.refreshed)
        g.adbShell = frontShell("a", fail = true)
        restartOpenedGates(g)
        assertEquals(emptyList<String>(), optimizer.refreshed)
        g.adbShell = frontShell("b")
        restartOpenedGates(g)
        assertEquals(listOf("a"), optimizer.refreshed)
    }

    @Test fun theFrontAppIsReadAgainBeforeEachRefreshSoANewlyOpenedAppIsSkipped() = runBlocking {
        for (pkg in listOf("a", "b")) {
            val fp = system.apps.getValue(pkg)
            g.database.watchedApps().upsert(WatchedApp(pkg, fp))
            dev.speedcompiler.tv.watch.wantRecompile(g, pkg, fp)
        }
        g.screenOn = { true }
        val answers = ArrayDeque(listOf("c", "b", "a")) // nobody wanted in front at the first read; the second wanted app is then opened
        var reads = 0
        g.adbShell = object : dev.speedcompiler.tv.adb.AdbShell {
            override suspend fun run(command: String): dev.speedcompiler.tv.adb.ShellResult {
                reads++
                return dev.speedcompiler.tv.adb.ShellResult(0, "  topResumedActivity=ActivityRecord{1a2b u0 ${answers.removeFirst()}/.Main t5}")
            }
        }
        runWantedRecompiles(g)
        assertEquals(1, optimizer.refreshed.size) // one refreshed, the other was opened meanwhile
        assertEquals(2, reads) // one read per app, right before its refresh
        // The skipped app stays wanted and runs once it is not in front.
        g.adbShell = frontShell("c")
        runWantedRecompiles(g)
        assertEquals(setOf("a", "b"), optimizer.refreshed.toSet())
        // An unreadable front before a refresh skips that app this time.
        for (pkg in listOf("a", "b")) dev.speedcompiler.tv.watch.wantRecompile(g, pkg, system.apps.getValue(pkg)).also { (g.clock as FakeClock).now += dayMillis + 1 }
        g.adbShell = frontShell("a", fail = true)
        val before = optimizer.refreshed.size
        runWantedRecompiles(g)
        assertEquals(before, optimizer.refreshed.size)
    }

    @Test fun aWantedRecompileRunsFromRestartOpenedGatesAndNewVersionsMayRunAgain() = runBlocking {
        g.database.watchedApps().upsert(WatchedApp("a", "1"))
        dev.speedcompiler.tv.watch.wantRecompile(g, "a", "1")
        restartOpenedGates(g)
        assertEquals(listOf("a"), optimizer.refreshed)
        system.apps["a"] = "2" // updated: a new fingerprint may be recompiled at once
        dev.speedcompiler.tv.watch.wantRecompile(g, "a", "2")
        restartOpenedGates(g)
        assertEquals(listOf("a", "a"), optimizer.refreshed)
    }

    @Test fun aWantedRecompileRespectsTheGateAndSkipsSpeedAndFullApps() = runBlocking {
        val fp = system.apps.getValue("a")
        g.database.watchedApps().upsert(WatchedApp("a", fp))
        dev.speedcompiler.tv.watch.wantRecompile(g, "a", fp)
        gate.status = GateStatus.Paused
        runWantedRecompiles(g)
        gate.status = GateStatus.WaitingForPlayback
        runWantedRecompiles(g)
        assertEquals(emptyList<String>(), optimizer.refreshed)
        gate.status = GateStatus.WaitingForIdle // the screen is on: fine, the app is not in front
        g.settings.update { it.copy(optimizeHow = dev.speedcompiler.tv.engine.OptimizeHow.Full) }
        runWantedRecompiles(g)
        assertEquals(emptyList<String>(), optimizer.refreshed)
        g.settings.update { it.copy(optimizeHow = dev.speedcompiler.tv.engine.OptimizeHow.Automatic) }
        g.database.watchedApps().upsert(WatchedApp("a", fp, useSpeed = true))
        runWantedRecompiles(g)
        assertEquals(emptyList<String>(), optimizer.refreshed)
        assertEquals("", g.database.syncState().get("recompile:a")) // dropped
        gate.status = GateStatus.Open
    }

    @Test fun recompileRule() {
        val day = 24 * 60 * 60 * 1000L
        assertTrue(recompileWanted(null, "1", 5))
        assertFalse(recompileWanted("1|5|0", "1", 9)) // already waiting
        assertFalse(recompileWanted("1|5|100", "1", 100 + day - 1))
        assertTrue(recompileWanted("1|5|100", "1", 100 + day))
        assertTrue(recompileWanted("1|5|100", "2", 101)) // a new version
        assertTrue(recompileWanted("", "1", 5))
    }

    @Test fun refreshRule() {
        val day = 24 * 60 * 60 * 1000L
        val half = 30 * 60 * 1000L
        assertTrue(refreshDue("1|$day|${day - half}", "1", day)) // as written by a compile: due at once
        assertTrue(refreshDue("1|0|0", "1", day))
        assertFalse(refreshDue("1|0|$day", "1", day + half - 1)) // refreshed less than 30 min ago
        assertTrue(refreshDue("1|0|$day", "1", day + half))
        assertFalse(refreshDue("1|0|day", "1", day)) // unreadable
        assertFalse(refreshDue("1|0|0", "2", day)) // the app was updated
        assertFalse(refreshDue("1|0|0", "1", 7 * day)) // past the 7 days
        assertFalse(refreshDue("", "1", day))
    }

    @Test fun aRefreshableCompileIsRefreshedWhenTheGateIsOpenAndDue() = runBlocking {
        val day = 24 * 60 * 60 * 1000L
        optimizer.result = dev.speedcompiler.tv.engine.OptimizeResult(true, refreshable = true)
        g.database.watchedApps().upsert(WatchedApp("a", "1"))
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("done") { state(1) == QueueState.DONE }
        await("compile lock released") { !compileRunning() } // the row says DONE before the worker lets go of the lock
        assertEquals("1|1000|${1000 - 30 * 60 * 1000L}", g.database.syncState().get("refresh:a"))
        gate.status = GateStatus.WaitingForIdle
        restartOpenedGates(g)
        assertTrue(optimizer.refreshed.isEmpty())
        gate.status = GateStatus.Open
        restartOpenedGates(g) // the next open pass after the compile
        assertEquals(listOf("a"), optimizer.refreshed)
        assertEquals("1|1000|1000", g.database.syncState().get("refresh:a"))
        (g.clock as FakeClock).now += 29 * 60 * 1000L
        restartOpenedGates(g) // too soon
        assertEquals(1, optimizer.refreshed.size)
        (g.clock as FakeClock).now += 60 * 1000L
        restartOpenedGates(g)
        assertEquals(2, optimizer.refreshed.size)
        system.apps["a"] = "2" // updated: the record is dropped
        (g.clock as FakeClock).now += day
        restartOpenedGates(g)
        assertEquals(2, optimizer.refreshed.size)
        assertEquals("", g.database.syncState().get("refresh:a"))
    }

    @Test fun aNewFingerprintRestartsTheTwoDayClock() = runBlocking {
        val id = waitForLaunch()
        (g.clock as FakeClock).now += 8 * 24 * 60 * 60 * 1000L
        g.database.syncState().put(dev.speedcompiler.tv.watch.SyncState("noprofile:a", "old|0"))
        runRefusedRetry(id)
        await("second try") { optimizer.usedFilters.size == 2 }
        assertEquals("speed-profile", optimizer.usedFilters[1])
        // The row is written after the compile returns, so wait for it instead of reading it at once.
        await("waiting again") { state(1) == QueueState.WAITING_GATE && g.database.syncState().get("noprofile:a") != "old|0" }
        assertEquals("1|${g.clock.nowMillis()}", g.database.syncState().get("noprofile:a"))
    }

    @Test fun detectLeavesALaunchWaitAlone() = runBlocking {
        waitForLaunch()
        gate.status = GateStatus.Open
        runDetect(g)
        assertTrue(infos("a").all { it.state.isFinished })
        assertEquals(1, optimizer.usedFilters.size)
    }

    @Test fun cancelStopsThePendingLaunchTry() = runBlocking {
        waitForLaunch()
        g.scheduler.cancel(1)
        assertEquals(WorkInfo.State.CANCELLED, wm.getWorkInfosForUniqueWork("launch:1").get().single().state)
        assertEquals(QueueState.SKIPPED, state(1))
    }

    @Test fun optimizeNowOnAWaitingRowKeepsTheTwoDayClock() = runBlocking {
        waitForLaunch()
        (g.clock as FakeClock).now += 60_000
        optimizeNow("a")
        await("second try") { optimizer.usedFilters.size == 2 }
        await("waiting again") { state(1) == QueueState.WAITING_GATE }
        assertEquals("1|1000", g.database.syncState().get("noprofile:a"))
    }

    @Test fun aSuccessClearsTheNoProfileKey() = runBlocking {
        val id = waitForLaunch()
        optimizer.resultFor = { dev.speedcompiler.tv.engine.OptimizeResult(true) }
        runRefusedRetry(id)
        await("done") { state(1) == QueueState.DONE }
        assertEquals("", g.database.syncState().get("noprofile:a"))
    }

    @Test fun aNonGenericFailureIsNotRequeued() = runBlocking {
        optimizer.result = dev.speedcompiler.tv.engine.OptimizeResult(false, "Package not found")
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("failed") { state(1) == QueueState.FAILED }
        assertTrue(wm.getWorkInfosForUniqueWork("refused:1").get().isEmpty())
        assertEquals(1, optimizer.optimized.size)
    }

    @Test fun aFailedCompileQueuesOneRetrySixHoursLater() = runBlocking {
        g.database.watchedApps().upsert(WatchedApp("a", "1"))
        optimizer.result = dev.speedcompiler.tv.engine.OptimizeResult(false, "nope")
        g.scheduler.enqueue("a", QueueSource.AUTO)
        skipDelay("a")
        await("failed") { state(1) == QueueState.FAILED }
        await("retry scheduled") { wm.getWorkInfosForUniqueWork("retry:a").get().isNotEmpty() }
        val retry = wm.getWorkInfosForUniqueWork("retry:a").get().single()
        assertEquals(WorkInfo.State.ENQUEUED, retry.state)
        assertEquals(6 * 3_600_000L, retry.initialDelayMillis)
        driver.setInitialDelayMet(retry.id)
        await("queued again") { g.database.queue().activeNow().any { it.packageName == "a" } }
        skipDelay("a")
        await("failed again") { optimizer.optimized.size == 2 && g.database.queue().activeNow().isEmpty() }
        assertTrue(wm.getWorkInfosForUniqueWork("retry:a").get().none { it.state == WorkInfo.State.ENQUEUED }) // only one retry
    }

    @Test fun aLaterSuccessCancelsThePendingRetry() = runBlocking {
        optimizer.result = dev.speedcompiler.tv.engine.OptimizeResult(false, "nope")
        g.scheduler.enqueue("a", QueueSource.AUTO)
        skipDelay("a")
        await("retry scheduled") { wm.getWorkInfosForUniqueWork("retry:a").get().isNotEmpty() }
        optimizer.result = dev.speedcompiler.tv.engine.OptimizeResult(true)
        await("failed") { state(1) == QueueState.FAILED }
        g.scheduler.retry(1)
        skipDelay("a")
        await("done") { state(2) == QueueState.DONE }
        await("retry cancelled") { wm.getWorkInfosForUniqueWork("retry:a").get().single().state == WorkInfo.State.CANCELLED }
    }

    @Test fun aFailureThatNeedsTheUserGetsNoDelayedRetry() = runBlocking {
        optimizer.result = dev.speedcompiler.tv.engine.OptimizeResult(false, "pair again", terminal = true)
        g.scheduler.enqueue("a", QueueSource.AUTO)
        skipDelay("a")
        await("failed") { state(1) == QueueState.FAILED }
        await("worker finished") { infos("a").single().state == WorkInfo.State.SUCCEEDED }
        assertTrue(wm.getWorkInfosForUniqueWork("retry:a").get().isEmpty())
    }

    @Test fun aCancelGivesTheNextJobItsFullConnectionTries() = runBlocking {
        optimizer.result = dev.speedcompiler.tv.engine.OptimizeResult(false, "lost", connectionLost = true)
        g.scheduler.enqueue("a")
        skipDelay("a")
        await("one try counted") { g.database.syncState().get("lost:a") == "1" }
        await("waiting with a reason") { g.database.queue().get(1)?.failureReason != null }
        g.scheduler.cancel(1)
        assertEquals("0", g.database.syncState().get("lost:a"))
        assertEquals(QueueState.SKIPPED, state(1))
        assertNull(g.database.queue().get(1)!!.failureReason) // reads as cancelled, not as the old waiting reason
    }

    @Test fun anExceptionInTheRunMarksTheRowFailed() = runBlocking {
        g.database.syncState().put(dev.speedcompiler.tv.watch.SyncState("lost:a", "3"))
        optimizer.before = { throw IllegalStateException("boom") }
        optimizeNow("a")
        await("failed") { state(1) == QueueState.FAILED }
        assertTrue(g.database.queue().get(1)!!.failureReason!!.contains("IllegalStateException"))
        assertEquals("0", g.database.syncState().get("lost:a"))
    }

    @Test fun recordingAResultKeepsAConcurrentAutoOptimizeToggle() = runBlocking {
        g.database.watchedApps().upsert(WatchedApp("a", "1"))
        optimizer.before = { g.database.watchedApps().setAutoOptimize("a", false) } // the user flips it mid-compile
        optimizeNow("a")
        await("done") { state(1) == QueueState.DONE }
        val app = g.database.watchedApps().get("a")!!
        assertFalse(app.autoOptimize)
        assertEquals(1_000L, app.lastOptimizedAt)
        assertEquals("1", app.fingerprint)
    }
}
