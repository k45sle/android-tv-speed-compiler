package dev.speedcompiler.tv.ui.home

import dev.speedcompiler.tv.theme.scrollbar
import androidx.compose.foundation.lazy.rememberLazyListState
import dev.speedcompiler.tv.theme.upper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import dev.speedcompiler.tv.theme.Marquee
import dev.speedcompiler.tv.theme.PixelText
import dev.speedcompiler.tv.theme.RoomBackdrop
import dev.speedcompiler.tv.theme.Tone
import dev.speedcompiler.tv.theme.toneColor
import dev.speedcompiler.tv.theme.LocalSpeedColors
import dev.speedcompiler.tv.theme.RowRadius
import dev.speedcompiler.tv.theme.focusFx
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.speedcompiler.tv.R
import dev.speedcompiler.tv.theme.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.speedcompiler.tv.theme.ListRow
import dev.speedcompiler.tv.ui.apps.SimpleDialog
import dev.speedcompiler.tv.theme.MonoStyle
import dev.speedcompiler.tv.theme.Space
import dev.speedcompiler.tv.watch.Event
import dev.speedcompiler.tv.watch.QueueEntry
import dev.speedcompiler.tv.watch.QueueItem
import dev.speedcompiler.tv.watch.QueueState
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ActivityScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val graph = rememberGraph()
    // Built once: a new Flow per recomposition would restart collection.
    val queueFlow = remember(graph) { graph.scheduler.queue }
    val historyFlow = remember(graph) { graph.scheduler.history }
    val eventsFlow = remember(graph) { graph.database.events().recent(200) }
    val queue by queueFlow.collectAsState(emptyList())
    val history by historyFlow.collectAsState(emptyList())
    val events by eventsFlow.collectAsState(emptyList())
    // Null until loaded: the rows show no badge before the answer is known. Read again on every resume, because apps can come
    // and go while this screen is in the background; the last answer stays up until the new one lands.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val installed by produceState<Set<String>?>(null, graph, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            runCatching { withContext(Dispatchers.IO) { graph.packageSystem.installed().map { it.packageName }.toSet() } }.onSuccess { value = it }
        }
    }
    ActivityContent(
        queue, history, events, rememberLook(installed),
        onCancel = { id -> graph.appScope.launch { graph.scheduler.cancel(id) } },
        onRetry = { id -> graph.appScope.launch { graph.scheduler.retry(id) } },
        onBack = onBack,
        installed = installed,
        onDelete = { id -> graph.appScope.launch { graph.scheduler.deleteHistory(id) } },
        onClearUninstalled = { installed?.let { graph.appScope.launch { graph.scheduler.clearUninstalledHistory(it) } } },
    )
}

@Composable
fun ActivityContent(
    queue: List<QueueEntry>,
    history: List<QueueItem>,
    events: List<Event>,
    look: (String) -> AppLook,
    onCancel: (Long) -> Unit,
    onRetry: (Long) -> Unit,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault(),
    onBack: () -> Unit = {},
    /** Packages on the TV now; null while unknown, which counts every app as installed. */
    installed: Set<String>? = null,
    onDelete: (Long) -> Unit = {},
    onClearUninstalled: () -> Unit = {},
) {
    fun gone(pkg: String) = installed != null && pkg !in installed
    var open by remember { mutableStateOf<Long?>(null) }
    // The ids shown when the dialog opened, so a job added meanwhile is not cancelled unasked.
    var confirmAll by remember { mutableStateOf<List<Long>?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val queueHeader = remember { FocusRequester() }
    val historyHeader = remember { FocusRequester() }
    val rowFocus = remember { mutableMapOf<Long, FocusRequester>() }
    fun focusOf(id: Long) = rowFocus.getOrPut(id) { FocusRequester() }
    var refocus by remember { mutableStateOf<FocusRequester?>(null) }
    // The acted-on row leaves its list; park focus on that section's header so D-pad focus is not lost.
    LaunchedEffect(queue, history) {
        refocus?.let { r ->
            withFrameNanos {} // the list composes rows that slide into view while it is measured
            if (!runCatching { r.requestFocus() }.getOrDefault(false)) runCatching { queueHeader.requestFocus() }
            refocus = null
        }
    }
    // Start inside the board, not on the Marquee BACK chip.
    LaunchedEffect(Unit) { runCatching { queueHeader.requestFocus() } }
    val cs = MaterialTheme.colorScheme
    val sc = LocalSpeedColors.current
    val res = LocalResources.current
    confirmAll?.let { ids ->
        val keep = remember { FocusRequester() }
        LaunchedEffect(Unit) { keep.requestFocus() }
        SimpleDialog({ confirmAll = null }) {
            Text(pluralStringResource(R.plurals.activity_confirm_cancel, ids.size, ids.size))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.x1)) {
                // Focus starts on the safe choice.
                Button({ confirmAll = null }, Modifier.focusRequester(keep)) { Text(stringResource(R.string.activity_keep).upper()) }
                Button({ confirmAll = null; refocus = queueHeader; ids.forEach(onCancel) }) { Text(stringResource(R.string.activity_cancel_all).upper()) }
            }
        }
    }
    val uninstalledCount = history.count { gone(it.packageName) }
    if (confirmClear && uninstalledCount > 0) {
        val keep = remember { FocusRequester() }
        SimpleDialog({ confirmClear = false }) {
            LaunchedEffect(Unit) { keep.requestFocus() } // in the dialog, so the button exists by then
            Text(pluralStringResource(R.plurals.activity_confirm_clear, uninstalledCount, uninstalledCount))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.x1)) {
                Button({ confirmClear = false }, Modifier.focusRequester(keep)) { Text(stringResource(R.string.activity_keep).upper()) }
                // The button that opened this goes away with the rows, so focus moves to the header beside it first.
                Button({ confirmClear = false; runCatching { historyHeader.requestFocus() }; onClearUninstalled() }) { Text(stringResource(R.string.activity_clear).upper()) }
            }
        }
    }
    // Only an app's newest finished row offers Retry.
    val newest = remember(history) { history.distinctBy { it.packageName }.mapTo(HashSet()) { it.id } }
    // The row below, or else above, takes focus before the deleted one goes. With neither on screen, the row that slides in gets it.
    val delete: (Long) -> Unit = { id ->
        val i = history.indexOfFirst { it.id == id }
        val near = listOfNotNull(history.getOrNull(i + 1), history.getOrNull(i - 1)).map { focusOf(it.id) }.ifEmpty { listOf(historyHeader) }
        if (near.none { runCatching { it.requestFocus() }.getOrDefault(false) }) refocus = near.first()
        onDelete(id)
    }
    RoomBackdrop {
      Column(Modifier.padding(horizontal = 48.dp).padding(top = 12.dp, bottom = 12.dp)) {
        Marquee(stringResource(R.string.nav_activity), compact = true, onBack = onBack)
        Spacer(Modifier.height(12.dp))
        val list = rememberLazyListState()
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().background(cs.background).border(2.dp, sc.hairline).scrollbar(list),
            state = list,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(Space.x1),
        ) {
        item { PixelText(stringResource(R.string.activity_queue), Modifier.focusRequester(queueHeader).focusFx(1f, RowRadius), sc.accent, 36.sp) }
        aggregateLine(res, batchDone(queue, history), queue)?.let { line -> item { Text(line, color = cs.onSurfaceVariant) } }
        if (queue.isNotEmpty()) item { Button({ confirmAll = queue.map { it.item.id } }) { Text(stringResource(R.string.activity_cancel_all).upper()) } }
        if (queue.isEmpty()) item { Text(stringResource(R.string.home_nothing_waiting), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(queue, key = { "q${it.item.id}" }) { e ->
            val l = look(e.item.packageName)
            val eta = etaText(res, e.eta, now, zone, l.label)
            val gone = gone(e.item.packageName)
            val rowDesc = stringResource(R.string.activity_row_desc, l.label, stateText(res, e.state)).let { if (gone) stringResource(R.string.activity_row_desc, it, stringResource(R.string.activity_uninstalled)) else it }
            val cancelDesc = stringResource(R.string.activity_cancel_app, l.label)
            ListRow(
                l.label,
                Modifier.semantics { contentDescription = rowDesc },
                subtitle = stateText(res, e.state).let { st -> if (eta.isEmpty()) st else res.getString(R.string.common_join, st, eta) },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                        if (gone) UninstalledBadge()
                        Icon(l)
                        Button({ refocus = queueHeader; onCancel(e.item.id) }, Modifier.semantics { contentDescription = cancelDesc }) { Text(stringResource(R.string.common_cancel).upper()) }
                    }
                },
            )
        }
        item {
            val clearFocused = remember { mutableStateOf(false) }
            FocusHandoff(uninstalledCount > 0, clearFocused) {
                val first = history.firstOrNull()?.let { focusOf(it.id) } ?: historyHeader
                if (!runCatching { first.requestFocus() }.getOrDefault(false)) runCatching { historyHeader.requestFocus() }
            }
            Row(Modifier.fillMaxWidth().padding(top = Space.x2, end = Space.x2), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                PixelText(stringResource(R.string.activity_history), Modifier.focusRequester(historyHeader).focusFx(1f, RowRadius), sc.accent, 36.sp)
                if (uninstalledCount > 0) Button({ confirmClear = true }, Modifier.onFocusChanged { clearFocused.value = it.isFocused }, secondary = true) { Text(stringResource(R.string.activity_clear_uninstalled).upper()) }
            }
        }
        if (history.isEmpty()) item { Text(stringResource(R.string.activity_nothing_run), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(history, key = { "h${it.id}" }) { h ->
            val l = look(h.packageName)
            val reason = h.failureReason?.takeIf { h.state == QueueState.FAILED || h.state == QueueState.SKIPPED }?.let { storedText(res, it) }
            val time = clockText(h.finishedAt ?: h.enqueuedAt, zone)
            val retryDesc = stringResource(R.string.activity_retry_app, l.label)
            val deleteDesc = stringResource(R.string.activity_delete_app, l.label, time)
            val gone = gone(h.packageName)
            val goneText = if (gone) stringResource(R.string.activity_uninstalled) else null
            val focus = focusOf(h.id)
            // No Retry while the app is queued again or uninstalled.
            val canRetry = h.state == QueueState.FAILED && h.id in newest && !gone && queue.none { it.item.packageName == h.packageName }
            val retryFocused = remember { mutableStateOf(false) }
            val deleteFocus = remember { FocusRequester() }
            // After a press on Retry, refocus already sends focus to the row.
            FocusHandoff(canRetry, retryFocused) { if (refocus == null) runCatching { deleteFocus.requestFocus() } }
            Column {
              // Retry and Delete sit beside the focusable row, not inside it: inside, RIGHT never reached them and OK only toggled the details.
              Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).semantics { contentDescription = listOfNotNull(l.label, stateText(res, h.state), goneText, time, reason).joinToString(", ") }
                        .focusRequester(focus)
                        .focusFx(1.02f, RowRadius) { open = if (open == h.id) null else h.id }
                        .padding(horizontal = Space.x2, vertical = Space.x1),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.x2),
                ) {
                    PixelText(time, Modifier.width(140.dp), sc.accent)
                    Icon(l, gone)
                    Column(Modifier.weight(1f)) {
                        Text(l.label, style = MaterialTheme.typography.titleMedium, color = if (gone) cs.onSurfaceVariant else cs.onSurface)
                        if (reason != null) Text(stringResource(R.string.activity_failure_reason, stateText(res, h.state), reason), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    if (gone) UninstalledBadge()
                    PixelText(stateText(res, h.state).upper(), color = toneColor(when (h.state) {
                        QueueState.DONE -> Tone.Ok
                        QueueState.FAILED -> Tone.Error
                        QueueState.SKIPPED -> Tone.Warn
                        else -> Tone.Neutral
                    }))
                }
                // Once queued, focus moves back to this row, which stays as the record of the failure.
                if (canRetry) Button({ refocus = focus; onRetry(h.id) }, Modifier.padding(end = Space.x2).onFocusChanged { retryFocused.value = it.isFocused }.semantics { contentDescription = retryDesc }) { Text(stringResource(R.string.common_retry).upper()) }
                Button({ delete(h.id) }, Modifier.padding(end = Space.x2).focusRequester(deleteFocus).semantics { contentDescription = deleteDesc }, secondary = true) { Text(stringResource(R.string.activity_delete).upper()) }
              }
                if (open == h.id) {
                    val from = h.startedAt ?: h.enqueuedAt
                    val to = h.finishedAt ?: Long.MAX_VALUE
                    val out = events.filter { it.packageName == h.packageName && it.timeMillis in from..to }
                        .joinToString("\n") { storedText(res, it.message) }.ifEmpty { reason ?: stringResource(R.string.activity_no_output) }
                    Text(out, style = MonoStyle.copy(fontSize = 14.sp), modifier = Modifier.padding(horizontal = Space.x2, vertical = Space.x1))
                }
            }
        }
        }
      }
    }
}

/**
 * Runs [moveFocus] when a button that holds focus stops being [shown], for example because its app was uninstalled while
 * the screen was in the background. Otherwise focus jumps to the first control on the screen, BACK.
 */
@Composable
private fun FocusHandoff(shown: Boolean, focused: MutableState<Boolean>, moveFocus: () -> Unit) {
    // Read while composing: the button is still there, and removing it clears [focused].
    val lost = !shown && focused.value
    SideEffect { if (lost) { focused.value = false; moveFocus() } }
}

/** An uninstalled app has no icon left; an empty slot keeps its label in line with the others. */
@Composable
private fun Icon(l: AppLook, gone: Boolean = false) {
    val icon = l.icon
    if (icon != null) Image(icon, null, Modifier.size(32.dp))
    else if (gone) Spacer(Modifier.size(32.dp).border(2.dp, LocalSpeedColors.current.hairline))
}

@Composable
private fun UninstalledBadge() = PixelText(
    stringResource(R.string.activity_uninstalled),
    Modifier.border(2.dp, toneColor(Tone.Warn)).padding(horizontal = 8.dp), toneColor(Tone.Warn), 20.sp,
)
