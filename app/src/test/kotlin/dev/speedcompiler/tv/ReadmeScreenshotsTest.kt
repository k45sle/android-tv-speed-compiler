package dev.speedcompiler.tv

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import org.junit.Assume.assumeNotNull
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import java.util.concurrent.atomic.AtomicInteger
import dev.speedcompiler.tv.ui.working.WorkingHost
import dev.speedcompiler.tv.ui.Routes
import com.github.takahirom.roborazzi.recordRoboVideo
import com.github.takahirom.roborazzi.RoboVideoOptions
import com.github.takahirom.roborazzi.RoboVideoRecorderScope
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.input.key.Key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import com.github.takahirom.roborazzi.captureRoboImage
import dev.speedcompiler.tv.adb.ConnectionState
import dev.speedcompiler.tv.adb.KeeperStatus
import dev.speedcompiler.tv.engine.SettingsValues
import dev.speedcompiler.tv.engine.ThemeChoice
import dev.speedcompiler.tv.theme.Presets
import dev.speedcompiler.tv.theme.SeedChoice
import dev.speedcompiler.tv.theme.SpeedTheme
import dev.speedcompiler.tv.ui.apps.AppDetailContent
import dev.speedcompiler.tv.ui.apps.AppInfo
import dev.speedcompiler.tv.ui.apps.AppsContent
import dev.speedcompiler.tv.ui.apps.AppsDeps
import dev.speedcompiler.tv.ui.apps.AppsScreen
import dev.speedcompiler.tv.ui.home.AppLook
import dev.speedcompiler.tv.ui.home.HomeContent
import dev.speedcompiler.tv.ui.home.HomeState
import dev.speedcompiler.tv.ui.settings.SettingsDeps
import dev.speedcompiler.tv.ui.settings.SettingsScreen
import dev.speedcompiler.tv.ui.working.JobView
import dev.speedcompiler.tv.ui.working.WorkingContent
import dev.speedcompiler.tv.ui.working.WorkingState
import dev.speedcompiler.tv.ui.working.games.AlienRunDef
import dev.speedcompiler.tv.ui.working.games.CosmicWormDef
import dev.speedcompiler.tv.ui.working.games.StarArrowDef
import dev.speedcompiler.tv.ui.working.GameKind
import dev.speedcompiler.tv.ui.home.ActivityContent
import dev.speedcompiler.tv.ui.setup.FakeSetupEnv
import dev.speedcompiler.tv.ui.setup.QuickRepairScreen
import dev.speedcompiler.tv.ui.help.DiagnosticsContent
import dev.speedcompiler.tv.ui.help.HelpContent
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import dev.speedcompiler.tv.ui.setup.SetupApp
import dev.speedcompiler.tv.ui.setup.SetupDeps
import dev.speedcompiler.tv.ui.setup.SetupMode
import dev.speedcompiler.tv.ui.setup.SetupScreen
import android.graphics.BitmapFactory
import androidx.compose.ui.test.onNodeWithText
import dev.speedcompiler.tv.web.PairingWebServer
import dev.speedcompiler.tv.watch.Eta
import dev.speedcompiler.tv.watch.Event
import dev.speedcompiler.tv.watch.FrameStat
import dev.speedcompiler.tv.watch.FakeScheduler
import dev.speedcompiler.tv.watch.QueueEntry
import dev.speedcompiler.tv.watch.QueueItem
import dev.speedcompiler.tv.watch.QueueSource
import dev.speedcompiler.tv.watch.QueueState
import dev.speedcompiler.tv.watch.WatchedApp
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * README screenshots from made-up demo data at 1920x1080. They go to build/outputs/roborazzi/readme, and to the
 * directory in env README_SHOTS_DIR (docs/media) when it is set. Skipped without -Pmedia, and recording is opt-in, so a normal run writes nothing:
 * README_SHOTS_DIR=$PWD/docs/media ./gradlew cleanTestDebugUnitTest testDebugUnitTest --tests ReadmeScreenshotsTest -Pmedia -Proborazzi.record
 */
@OptIn(ExperimentalRoborazziApi::class)
@Config(qualifiers = "w960dp-h540dp-xhdpi")
class ReadmeScreenshotsTest : ComposeTestBase() {
    private val utc = ZoneId.of("UTC")
    private val now = Instant.parse("2026-01-01T00:30:00Z")
    private val nowMs = now.toEpochMilli()
    private val min = 60_000L

    private class Demo(val pkg: String, val label: String, val color: Int)
    private val demo = listOf(
        Demo("com.example.streambox", "StreamBox", Color.rgb(200, 70, 90)),
        Demo("com.example.retroarcade", "Retro Arcade", Color.rgb(120, 90, 200)),
        Demo(NUVIO, "Nuvio", Color.rgb(20, 18, 40)),
        Demo("com.example.podcastplayer", "Podcast Player", Color.rgb(220, 140, 50)),
        Demo("com.example.weather", "Weather", Color.rgb(50, 160, 180)),
        Demo("com.example.musichub", "Music Hub", Color.rgb(60, 170, 110)),
        Demo("com.example.photoframe", "Photo Frame", Color.rgb(170, 90, 150)),
        Demo("com.example.cookbook", "Cookbook", Color.rgb(150, 110, 70)),
    )

    /** Nuvio's own art (see test resources nuvio/NOTICE); the made-up apps get their initial on a flat colour. */
    private fun nuvio(file: String, w: Int, h: Int) =
        javaClass.classLoader!!.getResourceAsStream("nuvio/$file")!!.use { Bitmap.createScaledBitmap(BitmapFactory.decodeStream(it), w, h, true) }

    // Decoded up front: the Apps screens load banners on another thread, and a slow 1080p decode there lost the race with the paused clock.
    private val nuvioBanner = nuvio("tv_banner.png", 320, 180)
    private val nuvioIcon = nuvio("app_logo_mark.png", 96, 96)

    private fun art(d: Demo, w: Int, h: Int): Bitmap {
        if (d.pkg == NUVIO) return if (w == h) nuvioIcon else nuvioBanner
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(d.color)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = h * 0.44f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER
        }
        c.drawText(d.label.take(1), w / 2f, h * 0.61f, p)
        return bmp
    }

    // Banners decode on Dispatchers.IO, which runs on real time, not the paused clock; shoot() waits until each started one finished.
    private val bannersStarted = AtomicInteger()
    private val bannersDone = AtomicInteger()
    private fun banner(d: Demo): Bitmap {
        bannersStarted.incrementAndGet()
        try { return art(d, 320, 180) } finally { bannersDone.incrementAndGet() }
    }

    private fun look(pkg: String) = demo.firstOrNull { it.pkg == pkg }
        ?.let { AppLook(it.label, art(it, 96, 96).asImageBitmap(), banner(it).asImageBitmap()) } ?: AppLook(pkg)

    private fun shoot(name: String, dark: Boolean, act: () -> Unit = {}, seed: SeedChoice = SeedChoice.Preset(0), content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { SpeedTheme(if (dark) ThemeChoice.Dark else ThemeChoice.Light, seed) { content() } }
        rule.mainClock.advanceTimeBy(500)
        // shortcut: done once every started banner finished and none started for 50 ms; use a test dispatcher if shots still flake.
        var quietSince = System.nanoTime()
        var seen = -1
        while (System.nanoTime() - quietSince < 50_000_000) {
            val started = bannersStarted.get()
            if (started != seen || started != bannersDone.get()) { seen = started; quietSince = System.nanoTime() }
            Thread.yield()
        }
        act()
        // A game opens a few frames after its click; 1100 ms in, the 100 ms logo loop is on frame 3 (whole logo).
        rule.mainClock.advanceTimeBy(600)
        val out = File("build/outputs/roborazzi/readme/$name.png")
        rule.onRoot().captureRoboImage(out.path)
        // Copies only when recording, else out is missing or stale. README_SHOTS_DIR must be absolute (tests run in app/); run with cleanTest so Gradle does not skip it.
        if (System.getProperty("roborazzi.test.record") == "true") System.getenv("README_SHOTS_DIR")?.let { out.copyTo(File(it, "$name.png").absoluteFile, overwrite = true) }
    }

    private fun optimized(pkg: String, agoMin: Long) =
        WatchedApp(pkg, "1", lastResult = "Optimized (checked)", lastOptimizedAt = nowMs - agoMin * min)

    private fun q(id: Long, pkg: String, st: QueueState) = QueueItem(id, pkg, QueueSource.AUTO, st, enqueuedAt = 1_000)
    private val nuvioEntry = QueueEntry(q(1, NUVIO, QueueState.WAITING_GATE), 0, Eta.StartsAt(Instant.parse("2026-01-01T02:00:00Z")))

    /** [nuvioDone]: Nuvio was just optimized (the demo flow's last screen). */
    private fun homeState(nuvioDone: Boolean = false): HomeState {
        val watched = listOf(
            optimized("com.example.streambox", 20), optimized("com.example.retroarcade", 180),
            if (nuvioDone) optimized(NUVIO, 0) else WatchedApp(NUVIO, "1"),
            optimized("com.example.musichub", 26 * 60),
        )
        val podcast = QueueEntry(q(2, "com.example.podcastplayer", QueueState.QUEUED), 1, Eta.InQueue(1, 120_000))
        val queue = if (nuvioDone) listOf(QueueEntry(podcast.item, 0, Eta.InQueue(0, 120_000))) else listOf(nuvioEntry, podcast)
        val events = listOfNotNull(
            if (nuvioDone) Event(4, nowMs, NUVIO, "optimize_verified", "Optimized (checked)") else null,
            Event(1, nowMs - 20 * min, "com.example.streambox", "optimize_verified", "Optimized (checked)"),
            Event(2, nowMs - 180 * min, "com.example.retroarcade", "optimize_verified", "Optimized (checked)"),
            Event(3, nowMs - 26 * 60 * min, "com.example.musichub", "optimize_verified", "Optimized (checked)"),
        )
        return HomeState(ConnectionState.Connected, true, watched, queue, events, ::look)
    }

    @Test fun homeDark() = shoot("home-dark", true) { HomeContent(homeState(), {}, now, utc) }
    @Test fun homeLight() = shoot("home-light", false) { HomeContent(homeState(), {}, now, utc) }

    private fun appsDeps(): AppsDeps {
        val infos = demo.mapIndexed { i, d ->
            AppInfo(d.pkg, d.label, "${i + 1}.${i % 3}", nowMs - (i + 1) * 9L * 24 * 60 * min, banner = { banner(d) })
        }
        val watched = MutableStateFlow(listOf(
            optimized("com.example.streambox", 20), optimized("com.example.retroarcade", 180),
            WatchedApp(NUVIO, "1"), WatchedApp("com.example.podcastplayer", "1"),
            optimized("com.example.musichub", 26 * 60),
        ))
        val sched = FakeScheduler()
        runBlocking { sched.enqueue(NUVIO, QueueSource.AUTO); sched.enqueue("com.example.podcastplayer", QueueSource.AUTO) }
        return AppsDeps({ infos }, sched, watched, { false }, { _, _ -> }, { nowMs }, utc)
    }

    @Test fun appsDark() = shoot("apps-dark", true) { AppsScreen({}, {}, appsDeps()) }
    @Test fun appsLight() = shoot("apps-light", false) { AppsScreen({}, {}, appsDeps()) }

    @Test fun appsSelectDark() = shoot("apps-select-dark", true) {
        val watched = mapOf(NUVIO to WatchedApp(NUVIO, "1"), "com.example.podcastplayer" to WatchedApp("com.example.podcastplayer", "1"))
        val infos = demo.mapIndexed { i, d -> AppInfo(d.pkg, d.label, "${i + 1}.${i % 3}", nowMs - (i + 1) * 9L * 24 * 60 * min, banner = { banner(d) }) }
        AppsContent(infos, emptyMap(), watched, emptyMap(), nowMs, utc, {}, {}, {}, { _, _ -> },
            startSelecting = true, startSelected = setOf("com.example.streambox", "com.example.retroarcade", NUVIO))
    }

    @Composable private fun AppDetailShot() {
        val d = demo[2]
        AppDetailContent(
            AppInfo(d.pkg, d.label, "3.2", nowMs - 9L * 24 * 60 * min, banner = { banner(d) }),
            optimized(d.pkg, 20), nowMs - 20 * min, null, nowMs, utc, {}, {}, {},
            // 30% slow frames on the shipped profile and nothing on full compile yet: the Try Smoother line and its button.
            stats = listOf(FrameStat(d.pkg, "3.2", "speed-profile", 12_000, 3_600)),
        )
    }

    @Test fun appDetailDark() = shoot("appdetail-dark", true) { AppDetailShot() }
    @Test fun appDetailLight() = shoot("appdetail-light", false) { AppDetailShot() }

    @Composable private fun ActivityShot() {
        val history = listOf(
            q(5, "com.example.streambox", QueueState.DONE).copy(startedAt = nowMs - 22 * min, finishedAt = nowMs - 20 * min),
            q(4, "com.example.weather", QueueState.FAILED).copy(startedAt = nowMs - 95 * min, finishedAt = nowMs - 94 * min, failureReason = "Connection lost"),
            q(3, "com.example.retroarcade", QueueState.DONE).copy(startedAt = nowMs - 183 * min, finishedAt = nowMs - 180 * min),
            q(2, "com.example.musichub", QueueState.DONE).copy(startedAt = nowMs - 26 * 60 * min - 2 * min, finishedAt = nowMs - 26 * 60 * min),
        )
        val s = homeState()
        // One queued app leaves room for the history. Retro Arcade was uninstalled, so it has the badge and Clear uninstalled shows.
        ActivityContent(s.queue.take(1), history, s.events, { p -> look(p).let { if (p == GONE) AppLook(it.label) else it } }, {}, {}, now, utc, installed = demo.map { it.pkg }.toSet() - GONE)
    }

    // Scrolled to the bottom so the finished jobs show, with Delete, Retry and the Uninstalled badge.
    private val toHistory: () -> Unit = {
        rule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5_000f) }; rule.mainClock.advanceTimeBy(300)
    }
    @Test fun activityDark() = shoot("activity-dark", true, toHistory) { ActivityShot() }
    @Test fun activityLight() = shoot("activity-light", false, toHistory) { ActivityShot() }

    private fun nuvioWorking() = WorkingState("Nuvio", banner(demo[2]).asImageBitmap(), JobView.Running, 72_000, 120_000)

    @Test fun workingDark() = shoot("working-dark", true) { WorkingContent(nuvioWorking(), {}) }

    /** A game on the Working screen: open its cabinet, then [play] presses keys on it (seeded so the shot repeats). */
    @OptIn(ExperimentalTestApi::class)
    private fun gameShot(name: String, kind: GameKind, play: (press: () -> Unit) -> Unit = {}) {
        CosmicWormDef.seed = 7; AlienRunDef.seed = 7; StarArrowDef.seed = 7
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        try {
            shoot(name, true, act = {
                rule.onNodeWithContentDescription(res.getString(R.string.working_play_game, res.getString(kind.title), res.getString(kind.hint))).performSemanticsAction(SemanticsActions.OnClick)
                rule.mainClock.advanceTimeBy(100)
                play {
                    rule.onNodeWithContentDescription(res.getString(R.string.working_game_desc, res.getString(kind.title)))
                        .performKeyInput { pressKey(Key.DirectionCenter) }
                }
            }) { WorkingContent(nuvioWorking(), {}) }
        } finally { CosmicWormDef.seed = null; AlienRunDef.seed = null; StarArrowDef.seed = null }
    }

    @Test fun cosmicWormDark() = gameShot("cosmicworm-dark", GameKind.CosmicWorm)
    @Test fun alienRunDark() = gameShot("alienrun-dark", GameKind.AlienRun) { press ->
        rule.mainClock.advanceTimeBy(1_600); press(); rule.mainClock.advanceTimeBy(300) // mid-jump over the first cactus
    }
    @Test fun starArrowDark() = gameShot("stararrow-dark", GameKind.StarArrow) { press ->
        // A flap every 650 ms (the key press takes 50) holds the ship level; shoot() waits one more period, so no wait after the last.
        press(); repeat(4) { rule.mainClock.advanceTimeBy(600); press() }
    }

    private val plum = Presets.indexOfFirst { it.name == "Plum" }

    @Test fun settingsLight() = shoot("settings-light", false) {
        val v = MutableStateFlow(SettingsValues(setupDone = true, theme = ThemeChoice.Light))
        SettingsScreen({}, {}, SettingsDeps(v, { f -> v.value = f(v.value) }, flowOf(KeeperStatus.Connected), "1.0.0"))
    }

    // Scrolled to the bottom so Keep Wireless debugging on, the connection status and How to optimize show.
    @Test fun settingsAdvancedDark() = shoot("settings-advanced-dark", true, act = {
        rule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5_000f) }; rule.mainClock.advanceTimeBy(300)
    }) {
        val v = MutableStateFlow(SettingsValues(setupDone = true, theme = ThemeChoice.Dark))
        SettingsScreen({}, {}, SettingsDeps(v, { f -> v.value = f(v.value) }, flowOf(KeeperStatus.Connected), "1.0.0"))
    }

    @Test fun helpDark() = shoot("help-dark", true) { HelpContent({}) }

    // The address and token are made up (192.0.2.x is the documentation range, RFC 5737).
    @Test fun diagnosticsDark() = shoot("diagnostics-dark", true) {
        DiagnosticsContent("http://192.0.2.10:38417/6b1e0c94d2a85f37a9c4e8d1b0f27a53", null, remember { FocusRequester() }, {})
    }

    @Test fun quickRepairDark() = shoot("quickrepair-dark", true) { QuickRepairScreen({}, setupDeps(false, PAIR_URL)) }

    /** One Home thumbnail per preset (5x2), made by capturing the same screen under each preset in turn. */
    @Test fun presets() {
        val tw = 320; val th = 180; val gap = 8; val label = 22
        val sheet = Bitmap.createBitmap(5 * tw + 6 * gap, 2 * (th + label) + 3 * gap, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.rgb(11, 32, 23))
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(242, 230, 196); textSize = 15f; typeface = Typeface.DEFAULT_BOLD }
        var preset by mutableStateOf(0)
        val state = homeState()
        rule.mainClock.autoAdvance = false
        rule.setContent { SpeedTheme(ThemeChoice.Dark, SeedChoice.Preset(preset)) { HomeContent(state, {}, now, utc) } }
        Presets.forEachIndexed { i, p ->
            preset = i
            rule.mainClock.advanceTimeBy(600)
            val full = File("build/outputs/roborazzi/readme/presets-$i.png")
            rule.onRoot().captureRoboImage(full.path)
            // Halving first averages the pixels; one big filtered step would skip most of them and mangle the text.
            var shot = BitmapFactory.decodeFile(full.path)
            while (shot.width / 2 >= tw) shot = Bitmap.createScaledBitmap(shot, shot.width / 2, shot.height / 2, true)
            shot = Bitmap.createScaledBitmap(shot, tw, th, true)
            full.delete()
            val x = gap + (i % 5) * (tw + gap); val y = gap + (i / 5) * (th + label + gap)
            canvas.drawBitmap(shot, x.toFloat(), y.toFloat(), null)
            canvas.drawText(p.name, x.toFloat(), (y + th + 16).toFloat(), text)
        }
        val out = File("build/outputs/roborazzi/readme/presets.png").apply { parentFile!!.mkdirs() }
        out.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (System.getProperty("roborazzi.test.record") == "true") System.getenv("README_SHOTS_DIR")?.let { out.copyTo(File(it, "presets.png").absoluteFile, overwrite = true) }
    }

    // The one non-default preset in the README, so a theme regression outside the default palette shows up in review.
    @Test fun settingsPlum() = shoot("settings-plum", true, seed = SeedChoice.Preset(plum)) {
        val v = MutableStateFlow(SettingsValues(setupDone = true, theme = ThemeChoice.Dark, accentPreset = plum))
        SettingsScreen({}, {}, SettingsDeps(v, { f -> v.value = f(v.value) }, flowOf(KeeperStatus.Connected), "1.0.0"))
    }

    private val setupApps = listOf(NUVIO, "com.example.streambox", "com.example.retroarcade", "com.example.musichub")
        .map { pkg -> demo.first { it.pkg == pkg }.let { d -> SetupApp(d.pkg, d.label, banner = { banner(d) }) } }

    /** Setup with Developer options, Wireless debugging and the connection already done, so Start goes to the app picker. */
    private fun setupDeps(ready: Boolean, url: String? = null) = SetupDeps(
        FakeSetupEnv(ready, ready, setupApps), MutableStateFlow(if (ready) ConnectionState.Connected else ConnectionState.Unpaired), MutableStateFlow(url),
    )

    private fun pickApps() {
        rule.onNodeWithText("Start").performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(500)
        listOf("Nuvio", "Retro Arcade").forEach { rule.onNodeWithText(it).performSemanticsAction(SemanticsActions.OnClick); rule.mainClock.advanceTimeBy(100) }
    }

    @Test fun setupWelcomeDark() = shoot("setup-welcome-dark", true) { SetupScreen({}, deps = setupDeps(false)) }
    @Test fun setupPairDark() = shoot("setup-pair-dark", true) {
        // 192.0.2.x is the documentation range (RFC 5737), and the token is made up.
        SetupScreen({}, SetupMode.Repair, setupDeps(false, PAIR_URL))
    }
    @Test fun setupAppsDark() = shoot("setup-apps-dark", true, act = ::pickApps) { SetupScreen({}, deps = setupDeps(true)) }
    @Test fun setupDoneDark() = shoot("setup-done-dark", true, act = {
        pickApps(); rule.onNodeWithText("Continue (2 selected)", ignoreCase = true).performSemanticsAction(SemanticsActions.OnClick)
    }) { SetupScreen({}, deps = setupDeps(true)) }

    private enum class Step { Home, Apps, Detail, Working, Activity, Setup }

    // State the clip screens read; each clip test sets what it needs, then starts the runner.
    private var step by mutableStateOf(Step.Home)
    private var home by mutableStateOf(homeState())
    private var activityEvents by mutableStateOf(emptyList<Event>())
    private var run = q(9, NUVIO, QueueState.RUNNING).copy(source = QueueSource.MANUAL, runNow = true)
    private val queue = MutableStateFlow(emptyList<QueueEntry>())
    private val history = MutableStateFlow(emptyList<QueueItem>())
    private val setupEnv = FakeSetupEnv(false, false, setupApps)
    private val setupConn = MutableStateFlow(ConnectionState.Unpaired)
    private val setupUrl = MutableStateFlow<String?>(null)
    private fun clock() = nowMs + rule.mainClock.currentTime

    // Key events go to whatever has focus, as with a remote.
    @OptIn(ExperimentalTestApi::class)
    private fun press(key: Key = Key.DirectionCenter) = rule.onRoot().performKeyInput { pressKey(key) }

    private val oldEvents = listOf(
        Event(1, nowMs - 20 * min, "com.example.streambox", "optimize_verified", "Optimized (checked)"),
        Event(2, nowMs - 180 * min, "com.example.retroarcade", "optimize_verified", "Optimized (checked)"),
        Event(3, nowMs - 26 * 60 * min, "com.example.musichub", "optimize_verified", "Optimized (checked)"),
    )

    /** Home and Activity for the hands-off clip: Nuvio was optimized three days ago, or just now when [nuvioDone]. */
    private fun handsoff(q: List<QueueEntry>, events: List<Event>, nuvioDone: Boolean = false) {
        val watched = listOf(
            optimized("com.example.streambox", 20), optimized("com.example.retroarcade", 180),
            optimized(NUVIO, if (nuvioDone) 0 else 3 * 24 * 60), optimized("com.example.musichub", 26 * 60),
        )
        queue.value = q; activityEvents = events
        home = HomeState(ConnectionState.Connected, true, watched, q, events, ::look)
    }

    /**
     * The one runner behind every clip: sets up the screens at [start], the keyboard input mode and window focus, the game seeds
     * and the fake setup state, then records [script] into <DEMO_CLIPS_DIR>/[name].gif. Skipped without that env var (absolute dir),
     * so the stills run never records. tools/demo.sh runs all clips and builds the media.
     */
    @OptIn(ExperimentalTestApi::class)
    private fun clip(name: String, start: Step, script: RoboVideoRecorderScope.() -> Unit) {
        val dir = System.getenv("DEMO_CLIPS_DIR")
        assumeNotNull(dir)
        val nuvio = demo[2]
        step = start
        rule.mainClock.autoAdvance = false // the games and the Working banner never go idle
        rule.setContent {
            // Robolectric starts in touch mode, where the clickable rows cannot take focus; a TV remote is keyboard mode.
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            val q by queue.collectAsState()
            val h by history.collectAsState()
            SpeedTheme(ThemeChoice.Dark) {
                when (step) {
                    Step.Home -> HomeContent(home, { step = when (it) { Routes.Apps -> Step.Apps; Routes.Activity -> Step.Activity; else -> step } }, now, utc)
                    Step.Apps -> AppsScreen({ if (it == Routes.appDetail(nuvio.pkg)) step = Step.Detail }, {}, appsDeps())
                    Step.Detail -> AppDetailContent(
                        AppInfo(nuvio.pkg, nuvio.label, "3.2", nowMs - 27L * 24 * 60 * min, banner = { banner(nuvio) }),
                        WatchedApp(nuvio.pkg, "1"), null, QueueEntry(nuvioEntry.item.copy(state = QueueState.QUEUED), 0, Eta.InQueue(0, 60_000)), nowMs, utc,
                        { run = run.copy(startedAt = clock()); queue.value = listOf(QueueEntry(run, 0, Eta.None)); step = Step.Working }, {}, {},
                    )
                    Step.Working -> WorkingHost(nuvio.pkg, look(nuvio.pkg), queue, history, ::clock, verified = flowOf(true)) { home = homeState(nuvioDone = true); step = Step.Home }
                    Step.Activity -> ActivityContent(q, h, activityEvents, ::look, {}, {}, now, utc)
                    Step.Setup -> SetupScreen({}, deps = SetupDeps(setupEnv, setupConn, setupUrl))
                }
            }
        }
        rule.mainClock.advanceTimeByFrame() // keyboard mode first, so the first focus shows its ring
        // Robolectric's window never gets focus, and the screens wait for it before taking their first focus.
        rule.runOnUiThread { rule.activity.window.decorView.dispatchWindowFocusChanged(true) }
        rule.mainClock.advanceTimeByFrame()
        CosmicWormDef.seed = 270 // picked by simulation: the gate loop in the arcade clip eats two stars on it
        AlienRunDef.seed = 7; StarArrowDef.seed = 7
        try {
            rule.onRoot().recordRoboVideo(rule, File(dir, "$name.gif"), RoboVideoOptions(fps = 15, settleTimeoutMillis = 100)) { script() }
        } finally { CosmicWormDef.seed = null; AlienRunDef.seed = null; StarArrowDef.seed = null }
    }

    /** Apps, Nuvio, Optimize now, a second of the arcade, the job finishing, Done, and Home with Nuvio optimized. */
    @Config(qualifiers = "w960dp-h540dp-mdpi") // 960x540; 1080p frames run out of heap
    @Test fun hero() = clip("hero", Step.Apps) {
        delay(700)
        repeat(3) { press(Key.DirectionDown); delay(350) }
        delay(250)
        press() // Nuvio
        delay(1_300)
        press() // Optimize now
        delay(600)
        press() // the first cabinet
        delay(1_000)
        queue.value = emptyList()
        history.value = listOf(run.copy(state = QueueState.DONE, finishedAt = clock()))
        delay(1_200)
        press(Key.Back)
        delay(1_000)
        press() // Done
        delay(2_400)
    }

    /** The arcade picker, then about 3 s each of Alien Run, Star Arrow and Cosmic Worm while the job strip ticks. */
    @Config(qualifiers = "w960dp-h540dp-mdpi")
    @Test fun arcade() {
        run = run.copy(startedAt = clock())
        queue.value = listOf(QueueEntry(run, 0, Eta.None))
        clip("arcade", Step.Working) {
            delay(600)
            press(Key.DirectionRight)
            delay(200)
            press() // Alien Run
            delay(1_600) // the first cactus reaches the alien at about 2.1 s
            press()
            delay(700)
            press(Key.Back)
            delay(600)
            press(Key.DirectionRight) // after Back the picker keeps focus on the cabinet just played
            delay(300)
            press() // Star Arrow
            delay(300)
            // Out before the first rock column: the video's frame steps make longer blind flapping drift into the rocks.
            repeat(3) { press(); delay(600) }
            press(Key.Back)
            delay(600)
            repeat(2) { press(Key.DirectionLeft); delay(250) }
            press() // Cosmic Worm
            // The head starts at (4, 3) going right, a cell every 0.17 s: the turn up comes at x = 10.
            delay(1_000)
            press(Key.DirectionUp)
            delay(500) // the worm hits the wall about 0.8 s after this turn, so the clip ends first
        }
    }

    /** An app update is detected, waits as Queued until nothing is playing, runs, and Activity shows it done. */
    @Config(qualifiers = "w960dp-h540dp-mdpi")
    @Test fun handsoff() {
        handsoff(emptyList(), oldEvents)
        clip("handsoff", Step.Home) {
            delay(800)
            press(Key.DirectionRight); delay(400); press(Key.DirectionLeft) // the first focus shows no ring under Robolectric
            delay(600)
            // The engine writes no event for a detected update; the card going from Optimized to Queued shows it.
            val detected = oldEvents
            handsoff(listOf(QueueEntry(q(10, NUVIO, QueueState.QUEUED), 0, Eta.None)), detected)
            delay(1_200)
            handsoff(listOf(QueueEntry(q(10, NUVIO, QueueState.WAITING_GATE), 0, Eta.WaitingForPlayback)), detected)
            delay(1_000)
            press(Key.DirectionRight); delay(300); press() // Activity
            delay(1_700)
            handsoff(listOf(QueueEntry(q(10, NUVIO, QueueState.RUNNING).copy(startedAt = clock()), 0, Eta.None)), detected)
            delay(1_000)
            val item = q(10, NUVIO, QueueState.DONE).copy(startedAt = clock() - 90_000, finishedAt = clock())
            history.value = listOf(item)
            handsoff(emptyList(), listOf(Event(6, clock(), NUVIO, "optimize_verified", "Optimized (checked)")) + detected, nuvioDone = true)
            delay(1_800)
        }
    }

    /** Welcome, Developer options, Wireless debugging, the pair page with its QR code (the phone page is shown beside it by demo.sh), allowed, picking apps, Done. */
    @Config(qualifiers = "w960dp-h540dp-mdpi")
    @Test fun setup() = clip("setup", Step.Setup) {
        delay(900)
        press() // Start
        delay(1_000)
        setupEnv.developerOptions = true // the screen polls twice a second
        delay(1_100)
        setupEnv.wireless = true
        delay(700)
        // 192.0.2.x is the documentation range (RFC 5737), and the token is made up.
        setupUrl.value = PAIR_URL
        delay(3_000) // demo.sh shows the phone page beside the TV for this stretch
        setupConn.value = ConnectionState.Connecting
        setupUrl.value = null // the session ended: pairing worked
        delay(1_000)
        setupConn.value = ConnectionState.Connected
        delay(1_000)
        press() // Nuvio
        delay(300)
        repeat(2) { press(Key.DirectionDown); delay(300) }
        press() // Retro Arcade
        delay(400)
        press(Key.DirectionRight) // jumps to Continue
        delay(300)
        press()
        delay(1_500)
    }

    /** The page a phone gets after scanning the QR code, with made-up code and port filled in, for demo.sh to render. */
    @Test fun phonePage() {
        val dir = System.getenv("DEMO_CLIPS_DIR")
        assumeNotNull(dir)
        val html = PairingWebServer.page(ApplicationProvider.getApplicationContext<Context>().resources)
            .replace("id=\"code\" ", "id=\"code\" value=\"482916\" ")
            .replace("name=\"port\" ", "name=\"port\" value=\"37215\" ")
        File(dir, "phone.html").writeText(html)
    }

    private companion object {
        const val NUVIO = "com.nuvio.tv"
        const val GONE = "com.example.retroarcade"
        const val PAIR_URL = "http://192.0.2.10:41237/3f9c2a7be15d4086c4e1a9b2d7f05c63"
        @JvmStatic @BeforeClass fun mediaOnly() = assumeTrue(System.getProperty("media") != null)
    }
}
