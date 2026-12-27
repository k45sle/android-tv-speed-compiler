package dev.speedcompiler.tv.ui.home

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.lifecycle.Lifecycle
import dev.speedcompiler.tv.SpeedApp
import dev.speedcompiler.tv.engine.InstalledPackage
import dev.speedcompiler.tv.engine.PackageSystem
import dev.speedcompiler.tv.watch.Scheduler
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import org.robolectric.Shadows.shadowOf
import androidx.test.core.app.ApplicationProvider
import dev.speedcompiler.tv.ComposeTestBase
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.dp
import dev.speedcompiler.tv.ui.Routes
import org.junit.Assert.assertTrue
import com.github.takahirom.roborazzi.captureRoboImage
import dev.speedcompiler.tv.adb.ConnectionState
import dev.speedcompiler.tv.adb.KeyCheck
import dev.speedcompiler.tv.theme.SpeedTheme
import dev.speedcompiler.tv.watch.Eta
import dev.speedcompiler.tv.watch.Event
import dev.speedcompiler.tv.watch.QueueEntry
import dev.speedcompiler.tv.watch.QueueItem
import dev.speedcompiler.tv.watch.QueueSource
import dev.speedcompiler.tv.watch.QueueState
import dev.speedcompiler.tv.watch.WatchedApp
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HomeActivityTest : ComposeTestBase() {
    private val utc = ZoneId.of("UTC")
    private val res = ApplicationProvider.getApplicationContext<Context>().resources
    private val now = Instant.parse("2026-01-01T00:30:00Z")
    private val look: (String) -> AppLook = { AppLook(it.substringAfterLast('.').replaceFirstChar(Char::uppercase)) }
    private fun queued(id: Long, pkg: String, state: QueueState = QueueState.QUEUED) =
        QueueItem(id, pkg, QueueSource.AUTO, state, enqueuedAt = 1_000)
    private val queue = listOf(
        QueueEntry(queued(1, "a.alpha", QueueState.RUNNING), 0, Eta.None),
        QueueEntry(queued(2, "b.beta", QueueState.WAITING_GATE), 1, Eta.StartsAt(Instant.parse("2026-01-01T02:00:00Z"))),
    )
    /** Nothing queued for a.alpha, so its failed row still offers Retry. */
    private val queueWithoutAlpha = listOf(QueueEntry(queued(1, "c.gamma", QueueState.RUNNING), 0, Eta.None), queue[1])
    private val watched = listOf(WatchedApp("a.alpha", "1"), WatchedApp("b.beta", "1", lastResult = "Optimized (checked)"))
    private val events = listOf(Event(1, 5_000, "a.alpha", "optimize_failed", "Didn't finish: base.apk (arm64) is verify, not speed."))

    private fun show(content: @Composable () -> Unit) {
        rule.setContent { SpeedTheme { content() } }
        rule.waitForIdle()
    }

    private fun home(connection: ConnectionState, go: (String) -> Unit = {}) =
        show { HomeContent(HomeState(connection, true, watched, queue, events, look), go, now, utc) }

    // tv Surface ignores touch clicks in Robolectric; its OnClick action is what a D-pad press invokes.
    private fun SemanticsNodeInteraction.invokeClick() = performSemanticsAction(SemanticsActions.OnClick)

    private fun everyClickableIsLabelled() {
        val nodes = rule.onAllNodesWithClick()
        assertFalse(nodes.isEmpty())
        nodes.forEach {
            val c = it.config
            val label = c.getOrNull(SemanticsProperties.Text)?.isNotEmpty() == true ||
                c.getOrNull(SemanticsProperties.ContentDescription)?.isNotEmpty() == true
            assertEquals("unlabelled focusable: $c", true, label)
        }
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithClick() =
        onAllNodes(hasClickAction() or SemanticsMatcher.keyIsDefined(SemanticsActions.RequestFocus)).fetchSemanticsNodes()

    @Test
    fun homeConnectedShowsStatusEtaAndLabels() {
        home(ConnectionState.Connected)
        rule.onNodeWithText("Auto-optimize is on", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("Connected", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("1 waiting · next: Starts at 02:00 · 0 of 2").assertIsDisplayed()
        rule.onNodeWithText("Recent activity", ignoreCase = true).assertIsDisplayed()
        everyClickableIsLabelled()
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/home_connected.png")
    }

    @Test
    fun gridButtonsFitInsideTheScreenAndNavigate() {
        val went = mutableListOf<String>()
        home(ConnectionState.Connected) { went += it }
        val screen = rule.onRoot().getBoundsInRoot()
        listOf("Apps", "Activity", "Settings").forEach {
            val b = rule.onNodeWithText(it, ignoreCase = true)
            b.assertIsDisplayed()
            val r = b.getBoundsInRoot()
            assertTrue("$it clipped: $r", r.left >= 0.dp && r.top >= 0.dp && r.right <= screen.right && r.bottom <= screen.bottom)
            b.invokeClick()
        }
        rule.onNodeWithText("Setup", ignoreCase = true).assertDoesNotExist()
        assertEquals(listOf(Routes.Apps, Routes.Activity, Routes.Settings), went)
    }

    @Test
    fun recentActivityShowsFailedAndOptimizedWords() {
        show {
            HomeContent(HomeState(ConnectionState.Connected, true, watched, queue, events + Event(2, 6_000, "b.beta", "optimize_verified", "ok"), look), {}, now, utc)
        }
        rule.onNodeWithText("Failed", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("Optimized", ignoreCase = true).assertIsDisplayed()
    }

    @Test
    fun homeBeforeSetupSaysSoAndOffersSetup() {
        var went: String? = null
        show { HomeContent(HomeState(ConnectionState.Connecting, true, emptyList(), emptyList(), emptyList(), look, setupDone = false), { went = it }, now, utc) }
        rule.onNodeWithText("Not set up yet", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("Connecting", ignoreCase = true).assertDoesNotExist()
        rule.onNodeWithText("Set up", ignoreCase = true).invokeClick()
        assertEquals("setup", went)
    }

    @Test
    fun homeDisconnectedShowsWaitingCountAndReconnectNavigates() {
        var went: String? = null
        home(ConnectionState.Disconnected) { went = it }
        rule.onNodeWithText("Disconnected", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("1 waiting").assertIsDisplayed()
        rule.onNodeWithText("Fix connection", ignoreCase = true).invokeClick()
        assertEquals("reconnect", went)
        everyClickableIsLabelled()
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/home_disconnected.png")
    }

    @Test
    fun homeUnpairedFixConnectionGoesToRepair() {
        var went: String? = null
        home(ConnectionState.Unpaired) { went = it }
        rule.onNodeWithText("Fix connection", ignoreCase = true).invokeClick()
        assertEquals(Routes.QuickRepair, went)
    }

    @Test
    fun homeLegacyKeyNotSavedWarnsAndOffersHowToFix() {
        var went: String? = null
        show {
            HomeContent(
                HomeState(ConnectionState.Connected, true, watched, queue, events, look, legacy = true, keyCheck = KeyCheck.NotSaved),
                { went = it }, now, utc,
            )
        }
        rule.onNodeWithText("The TV didn't save Always allow, so it will ask again after a restart.", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("Connected", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("1 waiting · next: Starts at 02:00 · 0 of 2").assertIsDisplayed()
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/home_key_note.png")
        rule.onNodeWithText("How to fix", ignoreCase = true).invokeClick()
        assertEquals(Routes.KeyHelp, went)
    }

    @Test
    fun homeLegacyKeySavedShowsNeither() {
        show {
            HomeContent(
                HomeState(ConnectionState.Connected, true, watched, queue, events, look, legacy = true, keyCheck = KeyCheck.Saved),
                {}, now, utc,
            )
        }
        rule.onAllNodesWithText("Always allow", substring = true).assertCountEquals(0)
        rule.onNodeWithText("How to fix", ignoreCase = true).assertDoesNotExist()
        rule.onNodeWithText("Connected", ignoreCase = true).assertIsDisplayed()
    }

    @Test
    fun homeKeyWarningNeedsLegacyMode() {
        show {
            HomeContent(
                HomeState(ConnectionState.Connected, true, watched, queue, events, look, legacy = false, keyCheck = KeyCheck.NotSaved),
                {}, now, utc,
            )
        }
        rule.onAllNodesWithText("Always allow", substring = true).assertCountEquals(0)
        rule.onNodeWithText("How to fix", ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun homeDisconnectedForgottenKeyKeepsFixConnection() {
        show {
            HomeContent(HomeState(ConnectionState.Disconnected, true, watched, queue, events, look, legacy = true, keyCheck = KeyCheck.Forgotten), {}, now, utc)
        }
        rule.onNodeWithText("The TV stopped accepting the app, usually after a restart.", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("Disconnected", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("Fix connection", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("How to fix", ignoreCase = true).assertIsDisplayed()
    }

    @Test
    fun homeForgetsAtRestartShowsItsLine() {
        show {
            HomeContent(HomeState(ConnectionState.Connected, true, watched, queue, events, look, legacy = true, keyCheck = KeyCheck.ForgetsAtRestart), {}, now, utc)
        }
        rule.onNodeWithText("This TV forgets the app at every full restart. After one, choose Fix connection.", ignoreCase = true).assertIsDisplayed()
        rule.onNodeWithText("How to fix", ignoreCase = true).assertIsDisplayed()
    }

    @Test
    fun homeSavedAgainShowsNoLine() {
        show {
            HomeContent(HomeState(ConnectionState.Connected, true, watched, queue, events, look, legacy = true, keyCheck = KeyCheck.SavedAgain), {}, now, utc)
        }
        rule.onNodeWithText("This TV forgets the app at every full restart", substring = true, ignoreCase = true).assertDoesNotExist()
        rule.onNodeWithText("How to fix", ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun jobResultMapsEveryCase() {
        assertEquals(JobResult.Verified, jobResult("Optimized (checked)", null))
        assertEquals(JobResult.Unverified, jobResult("Optimized (this TV doesn't report the result)", null))
        assertEquals(JobResult.Failed, jobResult("Didn't finish: base.apk (arm64) is verify, not speed.", QueueState.FAILED))
        assertEquals(JobResult.Running, jobResult("Optimized (checked)", QueueState.RUNNING))
        assertEquals(JobResult.Queued, jobResult(null, QueueState.QUEUED))
        assertEquals(JobResult.Queued, jobResult(null, QueueState.WAITING_GATE))
        assertEquals(null, jobResult(null, null))
        assertEquals(JobResult.entries.size, JobResult.entries.map { it.label }.toSet().size)
    }

    private fun cards(shot: String, vararg expected: String, apps: List<WatchedApp>, q: List<QueueEntry> = emptyList()) {
        show { HomeContent(HomeState(ConnectionState.Connected, true, apps, q, emptyList(), look), {}, now, utc) }
        expected.forEach { rule.onNodeWithText(it, ignoreCase = true).assertIsDisplayed() }
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/$shot.png")
    }

    @Test
    fun homeCardsShowLiveResultLabels() = cards(
        "home_results_live", "Running", "Queued", "Optimized",
        apps = listOf(
            WatchedApp("a.alpha", "1"), WatchedApp("b.beta", "1", lastResult = "Optimized (checked)"),
            WatchedApp("c.gamma", "1", lastResult = "Optimized (this TV doesn't report the result)"),
        ),
        q = listOf(QueueEntry(queued(1, "a.alpha", QueueState.RUNNING), 0, Eta.None), QueueEntry(queued(2, "b.beta"), 1, Eta.None)),
    )

    @Test
    fun homeCardsShowFinishedResultLabels() = cards(
        "home_results_done", "Optimized", "Didn't finish", "Not optimized yet",
        apps = listOf(
            WatchedApp("b.beta", "1", lastResult = "Optimized (checked)"),
            WatchedApp("d.delta", "1", lastResult = "Didn't finish: base.apk (arm64) is verify, not speed."), WatchedApp("a.alpha", "1"),
        ),
    )

    @Test
    fun homeDisconnectedWithEmptyQueueSaysNothingWaiting() {
        show { HomeContent(HomeState(ConnectionState.Disconnected, true, watched, emptyList(), emptyList(), look), {}, now, utc) }
        rule.onNodeWithText("Nothing waiting").assertIsDisplayed()
        rule.onNodeWithText("0 waiting").assertDoesNotExist()
    }

    @Test
    fun etaRules() {
        val zone = utc
        assertEquals("Starts at 02:00", etaText(res, Eta.StartsAt(Instant.parse("2026-01-01T02:00:00Z")), now, zone))
        assertEquals("Starts tomorrow 02:00", etaText(res, Eta.StartsAt(Instant.parse("2026-01-02T02:00:00Z")), now, zone))
        assertEquals("Starts Sat Jan 3 02:00", etaText(res, Eta.StartsAt(Instant.parse("2026-01-03T02:00:00Z")), now, zone))
        assertEquals("Waiting for the TV to be idle", etaText(res, Eta.WaitingForIdle))
        assertEquals("Waiting for playback to stop", etaText(res, Eta.WaitingForPlayback))
        assertEquals("#2 in queue, about 4 min", etaText(res, Eta.InQueue(1, 240_000)))
        assertEquals("Auto-optimize is off", etaText(res, Eta.Paused))
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    fun retryIsReachableByFocus() {
        // Enough finished jobs that the failed row starts below the viewport.
        val done = (1L..12).map { QueueItem(it, "p.app$it", QueueSource.AUTO, QueueState.DONE, 1_000, startedAt = 2_000, finishedAt = 3_000) }
        val failed = QueueItem(99, "a.alpha", QueueSource.AUTO, QueueState.FAILED, 1_000, startedAt = 2_000, finishedAt = 2_500, failureReason = "Connection lost")
        val retried = mutableListOf<Long>()
        show { ActivityContent(queueWithoutAlpha, done + failed, events, look, {}, { retried += it }, now, utc) }
        val row = "Alpha, Failed, ${clockText(2_500, utc)}, Connection lost"
        rule.onNode(hasScrollAction()).performScrollToNode(hasContentDescription(row))
        rule.onNodeWithContentDescription(row).requestFocus()
        rule.onNodeWithContentDescription(row).performKeyInput { keyDown(Key.DirectionRight); keyUp(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Retry Alpha").assertIsFocused().assertIsDisplayed().invokeClick()
        assertEquals(listOf(99L), retried)
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test
    fun retryHidesAndFocusReturnsToTheFailedRow() {
        val failed = QueueItem(7, "a.alpha", QueueSource.AUTO, QueueState.FAILED, 1_000, startedAt = 2_000, finishedAt = 6_000, failureReason = "Connection lost")
        val current = androidx.compose.runtime.mutableStateOf(emptyList<QueueEntry>())
        show {
            // A TV is always in keyboard mode; in touch mode a clickable row cannot take focus.
            val input = androidx.compose.ui.platform.LocalInputModeManager.current
            androidx.compose.runtime.SideEffect { input.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
            ActivityContent(current.value, listOf(failed), events, look, {}, { current.value = current.value + QueueEntry(queued(8, "a.alpha"), 0, Eta.None) }, now, utc)
        }
        rule.onNodeWithContentDescription("Retry Alpha").requestFocus()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Retry Alpha").assertIsFocused().invokeClick()
        rule.waitForIdle()
        rule.onAllNodesWithContentDescription("Retry Alpha").assertCountEquals(0)
        rule.onNodeWithContentDescription("Alpha, Failed, ${clockText(6_000, utc)}, Connection lost").assertIsFocused()
    }

    @Test
    fun onlyTheNewestRowOfAnAppOffersRetry() {
        val older = QueueItem(7, "a.alpha", QueueSource.AUTO, QueueState.FAILED, 1_000, startedAt = 2_000, finishedAt = 3_000, failureReason = "Connection lost")
        val newer = QueueItem(8, "a.alpha", QueueSource.AUTO, QueueState.DONE, 4_000, startedAt = 5_000, finishedAt = 6_000)
        show { ActivityContent(queueWithoutAlpha, listOf(newer, older), events, look, {}, {}, now, utc) }
        rule.onAllNodesWithContentDescription("Retry Alpha").assertCountEquals(0)
    }

    @Test
    fun activityQueueCancelHistoryRetryAndExpand() {
        val cancelled = mutableListOf<Long>()
        val retried = mutableListOf<Long>()
        val history = listOf(
            QueueItem(7, "a.alpha", QueueSource.AUTO, QueueState.FAILED, 1_000, startedAt = 2_000, finishedAt = 6_000, failureReason = "Connection lost"),
        )
        show { ActivityContent(queueWithoutAlpha, history, events, look, { cancelled += it }, { retried += it }, now, utc) }
        rule.onNodeWithText("Running", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Waiting · Starts at 02:00").assertIsDisplayed()
        rule.onNodeWithContentDescription("Cancel Beta").invokeClick()
        assertEquals(listOf(2L), cancelled)
        rule.onNodeWithText("Failed: Connection lost").assertIsDisplayed()
        rule.onNodeWithContentDescription("Alpha, Failed, ${clockText(6_000, utc)}, Connection lost").fetchSemanticsNode()
        rule.onNodeWithContentDescription("Retry Alpha").performScrollTo().invokeClick()
        assertEquals(listOf(7L), retried)
        rule.onNodeWithText("Failed: Connection lost").invokeClick()
        rule.onNodeWithText("Didn't finish", substring = true).performScrollTo().assertIsDisplayed()
        everyClickableIsLabelled()
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/activity.png")
    }

    @Test
    fun activityLightShot() {
        val history = listOf(
            QueueItem(7, "a.alpha", QueueSource.AUTO, QueueState.FAILED, 1_000, startedAt = 2_000, finishedAt = 6_000, failureReason = "Connection lost"),
            QueueItem(8, "b.beta", QueueSource.AUTO, QueueState.DONE, 1_000, startedAt = 2_000, finishedAt = 7_000),
        )
        rule.setContent { SpeedTheme(dev.speedcompiler.tv.engine.ThemeChoice.Light) { ActivityContent(queue, history, events, look, {}, {}, now, utc) } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/activity_light.png")
    }

    private fun inQueue(vararg etas: Eta) = etas.mapIndexed { i, e -> QueueEntry(queued(i + 1L, "p.$i"), i, e) }

    @Test
    fun aggregateLineCases() {
        val three = inQueue(Eta.None, Eta.InQueue(1, 120_000), Eta.InQueue(2, 240_000))
        assertEquals("0 of 3, about 6 min left", aggregateLine(res, 0, three))
        assertEquals("1 of 3, about 4 min left", aggregateLine(res, 1, three.drop(1)))
        assertEquals(null, aggregateLine(res, 3, emptyList()))
        assertEquals("1 of 3", aggregateLine(res, 1, inQueue(Eta.None, Eta.WaitingForIdle)))
        assertEquals(null, aggregateLine(res, 0, three.take(1)))
        assertEquals(null, aggregateLine(res, 0, emptyList()))
        val done = listOf(queued(9, "x").copy(state = QueueState.DONE, finishedAt = 2_000), queued(8, "y").copy(state = QueueState.DONE, finishedAt = 500))
        assertEquals(1, batchDone(three, done))
        assertEquals(0, batchDone(three, done.map { it.copy(state = QueueState.SKIPPED) }))
    }

    @Test
    fun cancelAllAsksFirstThenCancelsEveryItem() {
        val cancelled = mutableListOf<Long>()
        show { ActivityContent(queue, emptyList(), events, look, { cancelled += it }, {}, now, utc) }
        rule.onNodeWithText("CANCEL ALL").invokeClick()
        rule.onNodeWithText("KEEP").invokeClick() // dismiss
        assertEquals(emptyList<Long>(), cancelled)
        rule.onNodeWithText("CANCEL ALL").invokeClick()
        rule.onAllNodesWithText("CANCEL ALL").assertCountEquals(2)
        rule.onAllNodesWithText("CANCEL ALL")[1].invokeClick()
        assertEquals(listOf(1L, 2L), cancelled)
    }

    private fun finished(id: Long, pkg: String, state: QueueState = QueueState.FAILED) =
        QueueItem(id, pkg, QueueSource.AUTO, state, 1_000, startedAt = 2_000, finishedAt = 60_000 * id, failureReason = "Connection lost".takeIf { state == QueueState.FAILED })
    private fun rowOf(id: Long, name: String, state: String = "Failed, Uninstalled") = "$name, $state, ${clockText(60_000 * id, utc)}, Connection lost"

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    private fun press(key: Key) {
        rule.onNode(androidx.compose.ui.test.isFocused()).performKeyInput { keyDown(key); keyUp(key) }
        rule.waitForIdle()
    }

    /** Activity over a live history, as on a TV: keyboard mode, and Delete and Clear take their rows away. */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun liveActivity(start: List<QueueItem>, installed: Set<String>?): androidx.compose.runtime.MutableState<List<QueueItem>> {
        val history = androidx.compose.runtime.mutableStateOf(start)
        show {
            val input = androidx.compose.ui.platform.LocalInputModeManager.current
            androidx.compose.runtime.SideEffect { input.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
            ActivityContent(
                emptyList(), history.value, events, look, {}, {}, now, utc, installed = installed,
                onDelete = { id -> history.value = history.value.filter { it.id != id } },
                onClearUninstalled = { history.value = history.value.filter { it.packageName in installed!! } },
            )
        }
        return history
    }

    @Test
    fun uninstalledRowsAreMarkedAndOfferNoRetry() {
        val queue = listOf(QueueEntry(queued(1, "c.gone"), 0, Eta.None))
        val cancelled = mutableListOf<Long>()
        show {
            ActivityContent(queue, listOf(finished(3, "a.alpha"), finished(2, "b.beta")), events, look, { cancelled += it }, {}, now, utc, installed = setOf("b.beta"))
        }
        rule.onAllNodesWithText("UNINSTALLED", useUnmergedTree = true).assertCountEquals(2)
        rule.onNodeWithContentDescription(rowOf(3, "Alpha")).assertIsDisplayed()
        rule.onNodeWithContentDescription(rowOf(2, "Beta", "Failed")).assertIsDisplayed()
        rule.onAllNodesWithText("Failed: Connection lost", useUnmergedTree = true).assertCountEquals(2)
        rule.onAllNodesWithContentDescription("Retry Alpha").assertCountEquals(0)
        rule.onNodeWithContentDescription("Retry Beta").assertIsDisplayed()
        rule.onNodeWithContentDescription("Gone, Queued, Uninstalled").assertIsDisplayed()
        rule.onNodeWithContentDescription("Cancel Gone").invokeClick()
        assertEquals(listOf(1L), cancelled)
        everyClickableIsLabelled()
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/activity_uninstalled.png")
    }

    /**
     * The real ActivityScreen over [history], in keyboard mode as on a TV. [body] gets a function that stops the screen,
     * changes which apps are installed, and comes back to it.
     */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun realActivity(history: List<QueueItem>, installedAtStart: Set<String>, body: (comeBackWith: (Set<String>) -> Unit) -> Unit) {
        val graph = (ApplicationProvider.getApplicationContext<Context>() as SpeedApp).graph
        val oldSystem = graph.packageSystem
        val oldScheduler = graph.scheduler
        val installed = AtomicReference(installedAtStart)
        graph.packageSystem = object : PackageSystem by oldSystem {
            override fun installed() = installed.get().map { InstalledPackage(it, "1") }
        }
        graph.scheduler = object : Scheduler by oldScheduler {
            override val queue = MutableStateFlow(emptyList<QueueEntry>())
            override val history = MutableStateFlow(history)
        }
        try {
            show {
                val input = androidx.compose.ui.platform.LocalInputModeManager.current
                androidx.compose.runtime.SideEffect { input.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
                ActivityScreen {}
            }
            body { packages ->
                rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
                installed.set(packages)
                rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            }
        } finally {
            graph.packageSystem = oldSystem
            graph.scheduler = oldScheduler
        }
    }

    private fun badges() = rule.onAllNodesWithText("UNINSTALLED", useUnmergedTree = true).fetchSemanticsNodes().size
    private fun shown(desc: String) = rule.onAllNodesWithContentDescription(desc).fetchSemanticsNodes().isNotEmpty()

    /** An app is removed and later put back while Activity stays open behind another app. */
    @Test
    fun comingBackToActivityReadsTheInstalledAppsAgain() = realActivity(listOf(finished(3, "a.alpha")), setOf("a.alpha")) { comeBackWith ->
        rule.waitUntil(5_000) { shown("Retry a.alpha") }
        assertEquals(0, badges())
        comeBackWith(setOf("b.beta"))
        rule.waitUntil(5_000) { badges() == 1 }
        rule.onAllNodesWithContentDescription("Retry a.alpha").assertCountEquals(0)
        // Installed again, now known to PackageManager: the mark goes and the row gets the app's name.
        shadowOf(ApplicationProvider.getApplicationContext<Context>().packageManager).installPackage(PackageInfo().apply {
            packageName = "a.alpha"
            applicationInfo = ApplicationInfo().apply { packageName = "a.alpha"; nonLocalizedLabel = "Alpha" }
        })
        comeBackWith(setOf("a.alpha"))
        rule.waitUntil(5_000) { badges() == 0 && shown("Retry Alpha") }
    }

    @Test
    fun retryGoneOnResumeMovesFocusToDeleteOnTheSameRow() =
        realActivity(listOf(finished(3, "b.beta"), finished(2, "a.alpha"), finished(1, "c.gamma")), setOf("a.alpha", "b.beta", "c.gamma")) { comeBackWith ->
            rule.waitUntil(5_000) { shown("Retry a.alpha") }
            rule.onNodeWithContentDescription("Retry a.alpha").requestFocus()
            rule.waitForIdle()
            rule.onNodeWithContentDescription("Retry a.alpha").assertIsFocused()
            comeBackWith(setOf("b.beta", "c.gamma"))
            rule.waitUntil(5_000) { badges() == 1 }
            rule.waitForIdle()
            rule.onAllNodesWithContentDescription("Retry a.alpha").assertCountEquals(0)
            rule.onNodeWithContentDescription("Delete a.alpha, ${clockText(120_000, ZoneId.systemDefault())}").assertIsFocused()
            // The D-pad goes on from there.
            press(Key.DirectionLeft)
            rule.onNodeWithContentDescription("a.alpha, Failed, Uninstalled, ${clockText(120_000, ZoneId.systemDefault())}, Connection lost").assertIsFocused()
        }

    @Test
    fun clearUninstalledGoneOnResumeMovesFocusToTheFirstHistoryRow() =
        realActivity(listOf(finished(3, "b.beta"), finished(2, "a.alpha")), setOf("b.beta")) { comeBackWith ->
            rule.waitUntil(5_000) { badges() == 1 }
            rule.onNodeWithText("CLEAR UNINSTALLED").requestFocus()
            rule.waitForIdle()
            rule.onNodeWithText("CLEAR UNINSTALLED").assertIsFocused()
            comeBackWith(setOf("a.alpha", "b.beta"))
            rule.waitUntil(5_000) { badges() == 0 }
            rule.waitForIdle()
            rule.onAllNodesWithText("CLEAR UNINSTALLED").assertCountEquals(0)
            val first = "b.beta, Failed, ${clockText(180_000, ZoneId.systemDefault())}, Connection lost"
            rule.onNodeWithContentDescription(first).assertIsFocused()
            press(Key.DirectionDown)
            rule.onNodeWithContentDescription("a.alpha, Failed, ${clockText(120_000, ZoneId.systemDefault())}, Connection lost").assertIsFocused()
        }

    /** Left with the Clear dialog open: the dialog and the button under it both go. */
    @Test
    fun clearDialogGoneOnResumeMovesFocusToTheFirstHistoryRow() =
        realActivity(listOf(finished(3, "b.beta"), finished(2, "a.alpha")), setOf("b.beta")) { comeBackWith ->
            rule.waitUntil(5_000) { badges() == 1 }
            rule.onNodeWithText("CLEAR UNINSTALLED").requestFocus()
            rule.waitForIdle()
            press(Key.DirectionCenter)
            rule.onNodeWithText("KEEP").assertIsFocused()
            comeBackWith(setOf("a.alpha", "b.beta"))
            rule.waitUntil(5_000) { badges() == 0 }
            rule.waitForIdle()
            rule.onNodeWithText("KEEP").assertDoesNotExist()
            rule.onNodeWithContentDescription("b.beta, Failed, ${clockText(180_000, ZoneId.systemDefault())}, Connection lost").assertIsFocused()
        }

    /** Focus that was somewhere else stays there when Retry and Clear uninstalled change on resume. */
    @Test
    fun buttonsChangingOnResumeLeaveOtherFocusAlone() =
        realActivity(listOf(finished(3, "b.beta"), finished(2, "a.alpha")), setOf("a.alpha", "b.beta")) { comeBackWith ->
            rule.waitUntil(5_000) { shown("Retry a.alpha") }
            rule.onNodeWithContentDescription("Retry b.beta").requestFocus()
            rule.waitForIdle()
            comeBackWith(setOf("b.beta"))
            rule.waitUntil(5_000) { badges() == 1 }
            rule.waitForIdle()
            rule.onNodeWithContentDescription("Retry b.beta").assertIsFocused()
            comeBackWith(setOf("a.alpha", "b.beta"))
            rule.waitUntil(5_000) { badges() == 0 }
            rule.waitForIdle()
            rule.onNodeWithContentDescription("Retry b.beta").assertIsFocused()
        }

    @Test
    fun beforeTheInstalledAppsAreKnownNothingIsMarked() {
        show { ActivityContent(emptyList(), listOf(finished(3, "a.alpha")), events, look, {}, {}, now, utc, installed = null) }
        rule.onAllNodesWithText("UNINSTALLED", useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithText("CLEAR UNINSTALLED").assertCountEquals(0)
        rule.onNodeWithContentDescription("Retry Alpha").assertIsDisplayed()
    }

    @Test
    fun deleteIsRightOfTheRowAndFocusMovesToTheNeighbor() {
        val history = liveActivity(listOf(finished(3, "a.alpha"), finished(2, "b.beta"), finished(1, "c.gamma")), setOf("a.alpha", "b.beta"))
        rule.onNodeWithContentDescription(rowOf(3, "Alpha", "Failed")).requestFocus()
        rule.waitForIdle()
        press(Key.DirectionRight)
        rule.onNodeWithContentDescription("Retry Alpha").assertIsFocused()
        press(Key.DirectionRight)
        rule.onNodeWithContentDescription("Delete Alpha, ${clockText(180_000, utc)}").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf(2L, 1L), history.value.map { it.id })
        rule.onNodeWithContentDescription(rowOf(2, "Beta", "Failed")).assertIsFocused()
        // The last row falls back to the one above it. An uninstalled row has no Retry, so Delete is the first button.
        rule.onNodeWithContentDescription(rowOf(1, "Gamma")).requestFocus()
        rule.waitForIdle()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        rule.onNodeWithContentDescription(rowOf(2, "Beta", "Failed")).assertIsFocused()
        // The only row left: the History header.
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(emptyList<QueueItem>(), history.value)
        rule.onNodeWithText("HISTORY").assertIsFocused()
    }

    @Test
    fun deletingFarDownALongHistoryKeepsFocusOnScreen() {
        val history = liveActivity((40L downTo 1).map { finished(it, "p.app$it") }, null)
        rule.onNode(hasScrollAction()).performScrollToNode(hasContentDescription(rowOf(20, "App20", "Failed")))
        rule.onNodeWithContentDescription("Delete App20, ${clockText(60_000 * 20, utc)}").requestFocus()
        rule.waitForIdle()
        press(Key.DirectionCenter)
        assertEquals(39, history.value.size)
        // The row below was past the edge of the screen, so the one above took focus.
        rule.onNodeWithContentDescription(rowOf(21, "App21", "Failed")).assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun clearUninstalledAsksFirstAndKeepsInstalledApps() {
        val history = liveActivity(listOf(finished(4, "a.alpha"), finished(3, "b.beta"), finished(2, "a.alpha", QueueState.DONE)), setOf("b.beta"))
        rule.onNodeWithText("HISTORY").requestFocus()
        rule.waitForIdle()
        press(Key.DirectionRight)
        rule.onNodeWithText("CLEAR UNINSTALLED").assertIsFocused()
        press(Key.DirectionCenter)
        rule.onNodeWithText("Clear 2 history entries for uninstalled apps?").assertIsDisplayed()
        rule.onNodeWithText("KEEP").assertIsFocused().invokeClick()
        rule.waitForIdle()
        assertEquals(3, history.value.size)
        rule.onNodeWithText("CLEAR UNINSTALLED").invokeClick()
        rule.onNodeWithText("CLEAR").invokeClick()
        rule.waitForIdle()
        assertEquals(listOf(3L), history.value.map { it.id })
        rule.onAllNodesWithText("CLEAR UNINSTALLED").assertCountEquals(0)
        rule.onNodeWithText("HISTORY").assertIsFocused()
    }

    @Test
    fun clearUninstalledIsHiddenWhenOnlyTheQueueHasAMissingApp() {
        val queue = listOf(QueueEntry(queued(1, "c.gone"), 0, Eta.None))
        show { ActivityContent(queue, listOf(finished(2, "b.beta")), events, look, {}, {}, now, utc, installed = setOf("b.beta")) }
        rule.onAllNodesWithText("CLEAR UNINSTALLED").assertCountEquals(0)
    }
}
