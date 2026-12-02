package com.c1131g.reminder

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Destination(val title: String, val icon: ImageVector, val empty: String)

private val destinations = listOf(
    Destination("Today", Icons.Outlined.Home, "Nothing due today. Tap + to add a reminder."),
    Destination("Upcoming", Icons.Outlined.CalendarMonth, "Nothing coming up. Tap + to plan a reminder."),
    Destination("Watch", Icons.Outlined.Movie, ""),
    Destination("Dashboard", Icons.Outlined.Insights, ""),
    Destination("Settings", Icons.Outlined.Settings, ""),
)

/** Completions wait here briefly so they can be undone, and still save if the screen goes away. */
private val completionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
private const val UNDO_WINDOW_MS = 4_000L

private val timeFormat = DateTimeFormatter.ofPattern("h:mm a")

@Composable
internal fun ReminderHome(
    ownerId: String,
    email: String?,
    busy: Boolean,
    message: String?,
    watchOpenRequests: Int,
    pendingFriendCompletionId: String?,
    onFriendCompletionHandled: () -> Unit,
    onSignOut: () -> Unit,
    onEnsurePermissions: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var exportMessage by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            try {
                val json = withContext(Dispatchers.IO) { ReminderExport.create(context, ownerId) }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(json) }
                        ?: error("Couldn't open that file. Choose another place to save it.")
                }
                exportMessage = "Export saved. Keep the file private; it holds your notes."
            } catch (failure: Exception) { exportMessage = failure.message ?: "Export failed. Try again." }
        }
    }
    val items by ReminderData.items.collectAsState()
    val syncState by ReminderSync.state.collectAsState()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(watchOpenRequests) { if (watchOpenRequests > 0) selected = 2 }
    BackHandler(enabled = selected != 0) { selected = 0 }
    var editing by remember { mutableStateOf<ReminderItem?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var editorError by remember { mutableStateOf<String?>(null) }
    var actionMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selected) { actionMessage = null }
    var completingFriend by remember { mutableStateOf<ReminderItem?>(null) }
    var friendError by remember { mutableStateOf<String?>(null) }
    var watchAddRequests by remember { mutableIntStateOf(0) }
    val pendingDone = remember { mutableStateMapOf<String, Job>() }
    LaunchedEffect(pendingFriendCompletionId, items) {
        val friend = items.firstOrNull { it.id == pendingFriendCompletionId && it.kind == ReminderKind.FRIEND }
        if (friend != null) {
            if (friend.nextDue()?.isAfter(LocalDateTime.now()) == false) completingFriend = friend
            onFriendCompletionHandled()
        }
    }

    fun toggleDone(item: ReminderItem) {
        if (item.kind == ReminderKind.FRIEND) { friendError = null; completingFriend = item; return }
        pendingDone.remove(item.id)?.let { it.cancel(); return }
        pendingDone[item.id] = completionScope.launch {
            delay(UNDO_WINDOW_MS)
            try { ReminderData.complete(context.applicationContext, ownerId, item.id); actionMessage = null }
            catch (error: Exception) { actionMessage = error.message ?: "Couldn't complete this reminder. Try again." }
            // Only clear our own entry: a quick undo-and-redo may have queued a newer job.
            finally { if (pendingDone[item.id] === coroutineContext[Job]) pendingDone.remove(item.id) }
        }
        scope.launch { snackbar.offerUndo("Completed ${item.displayTitle()}") { pendingDone.remove(item.id)?.cancel() } }
    }

    val today = LocalDate.now()
    val listed = items.mapNotNull { item -> item.nextDue()?.let { item to it } }
        .filter { (_, due) -> if (selected == 0) due.toLocalDate() <= today else due.toLocalDate() > today }
        .sortedBy { (_, due) -> due }
    val colors = Crem.colors

    Scaffold(
        containerColor = colors.groupedBackground,
        snackbarHost = { CremSnackbarHost(snackbar) },
        bottomBar = {
            Column {
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(colors.separator))
                NavigationBar(containerColor = colors.cell, tonalElevation = 0.dp) {
                    destinations.forEachIndexed { index, destination ->
                        NavigationBarItem(
                            selected = selected == index,
                            onClick = { selected = index },
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { Text(destination.title, style = CremType.caption, maxLines = 1) },
                            alwaysShowLabel = true,
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = colors.accent, selectedTextColor = colors.accent,
                                unselectedIconColor = colors.secondaryLabel, unselectedTextColor = colors.secondaryLabel,
                                indicatorColor = colors.groupedBackground,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .then(if (selected == 2) Modifier else Modifier.verticalScroll(rememberScrollState()))
                .padding(horizontal = 20.dp),
        ) {
            LargeTitle(destinations[selected].title, Modifier.padding(top = 12.dp)) {
                when (selected) {
                    0, 1 -> TopIconButton(Icons.Rounded.Add, "Add reminder") { editing = null; editorError = null; editorOpen = true }
                    2 -> TopIconButton(Icons.Rounded.Add, "Add title") { watchAddRequests++ }
                }
            }
            if (actionMessage != null) SectionFooter(actionMessage.orEmpty(), colors.red)
            when (selected) {
                2 -> WatchScreen(ownerId, onEnsurePermissions, Modifier.weight(1f), watchAddRequests, snackbar)
                3 -> DashboardScreen(ownerId)
                4 -> SettingsScreen(
                    email, busy, message, syncState, exportMessage,
                    onEnsurePermissions = onEnsurePermissions,
                    onSyncNow = { ReminderSync.schedule(context) },
                    onExport = { exportLauncher.launch("crem-backup-${LocalDate.now()}.json") },
                    onSignOut = onSignOut,
                    ownerId = ownerId,
                )
                else -> {
                    if (listed.isEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        InsetGroup { CellRow { Text(destinations[selected].empty, style = CremType.subhead, color = colors.secondaryLabel) } }
                    } else {
                        val groups = listed.groupBy { (_, due) ->
                            val date = due.toLocalDate()
                            when {
                                selected == 0 && date < today -> "Overdue"
                                selected == 0 -> "Today"
                                date == today.plusDays(1) -> "Tomorrow"
                                else -> date.format(DateTimeFormatter.ofPattern("EEEE, d MMM"))
                            }
                        }
                        groups.forEach { (header, rows) ->
                            SectionHeader(header)
                            InsetGroup {
                                rows.forEachIndexed { index, (item, due) ->
                                    if (index > 0) CellDivider(startInset = 52.dp)
                                    ReminderRow(
                                        item, due,
                                        pendingDone = item.id in pendingDone,
                                        onToggle = { toggleDone(item) },
                                        onEdit = { editing = item; editorError = null; editorOpen = true },
                                        onSnooze = { scope.launch {
                                            try {
                                                ReminderData.snooze(context, ownerId, item.id)
                                                actionMessage = null
                                                snackbar.offerUndo("Snoozed ${item.displayTitle()} for 15 minutes") {
                                                    ReminderData.upsert(context, item)
                                                }
                                            } catch (error: Exception) { actionMessage = error.message ?: "Couldn't snooze this reminder. Try again." }
                                        } },
                                    )
                                }
                            }
                        }
                        SectionFooter(if (selected == 0) "Tap the circle when you're done. Tap Undo if you change your mind." else "Tap a reminder to change or delete it.")
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
    if (editorOpen) ReminderEditor(
        ownerId = ownerId, existing = editing,
        error = editorError,
        onDismiss = { editorOpen = false },
        onSave = { item -> scope.launch {
            try {
                ReminderData.upsert(context, item)
                editorOpen = false
                onEnsurePermissions()
            } catch (error: Exception) { editorError = error.message ?: "Couldn't save this reminder. Try again." }
        } },
        onDelete = { item -> scope.launch {
            try {
                ReminderData.delete(context, ownerId, item.id)
                editorOpen = false
                snackbar.offerUndo("Deleted ${item.displayTitle()}") { ReminderData.upsert(context, item) }
            } catch (error: Exception) { editorError = error.message ?: "Couldn't delete this reminder. Try again." }
        } },
    )
    completingFriend?.let { friend ->
        FriendCompletionDialog(friend, friendError, onDismiss = { completingFriend = null }, onSave = { note ->
            scope.launch {
                try { ReminderData.complete(context, ownerId, friend.id, note); completingFriend = null }
                catch (error: Exception) { friendError = error.message ?: "Couldn't save this call. Try again." }
            }
        })
    }
}

@Composable
private fun ReminderRow(
    item: ReminderItem,
    due: LocalDateTime,
    pendingDone: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onSnooze: () -> Unit,
) {
    val colors = Crem.colors
    val isDue = !due.isAfter(LocalDateTime.now())
    val alert = item.alertAt() ?: due
    val whenText = if (alert.toLocalDate() == LocalDate.now()) alert.format(timeFormat)
        else alert.format(DateTimeFormatter.ofPattern("EEE, d MMM · h:mm a"))
    val kindLabel = kindLabel(item.kind)
    CellRow(
        onClick = onEdit,
        leading = {
            CompletionCircle(
                checked = pendingDone, enabled = isDue,
                description = if (pendingDone) "Undo completing ${item.displayTitle()}" else "Complete ${item.displayTitle()}",
                onToggle = onToggle,
            )
        },
        trailing = if (due.toLocalDate() <= LocalDate.now() && !pendingDone) ({
            IconButton(onClick = onSnooze, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Snooze, contentDescription = "Snooze ${item.displayTitle()} for 15 minutes", tint = colors.accent)
            }
        }) else null,
    ) {
        Text(item.displayTitle(), style = CremType.body, color = if (pendingDone) colors.secondaryLabel else colors.label)
        Text("$whenText · $kindLabel", style = CremType.subhead,
            color = if (isDue && due.toLocalDate().isBefore(LocalDate.now())) colors.red else colors.secondaryLabel)
        if (item.note.isNotBlank()) Text(item.note, style = CremType.footnote, color = colors.secondaryLabel)
        if (item.tags.isNotEmpty()) Text(item.tags.joinToString(" · "), style = CremType.footnote, color = colors.secondaryLabel)
    }
}

private fun kindLabel(kind: ReminderKind) = when (kind) {
    ReminderKind.CUSTOM -> "Reminder"
    ReminderKind.WATCH -> "Watch"
    ReminderKind.FRIEND -> "Friend"
    ReminderKind.BIRTHDAY -> "Birthday"
}

@Composable
private fun SettingsScreen(
    email: String?,
    busy: Boolean,
    message: String?,
    syncState: SyncState,
    exportMessage: String?,
    onEnsurePermissions: () -> Unit,
    onSyncNow: () -> Unit,
    onExport: () -> Unit,
    onSignOut: () -> Unit,
    ownerId: String,
) {
    val colors = Crem.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    if (message != null) SectionFooter(message, colors.orange)

    SectionHeader("Your data")
    InsetGroup {
        CellRow {
            Text(
                when (syncState.stage) {
                    SyncStage.WAITING -> "Waiting for a connection"
                    SyncStage.SYNCING -> "Syncing…"
                    SyncStage.SYNCED -> "Up to date"
                    SyncStage.ERROR -> "Sync didn't finish"
                },
                style = CremType.body,
                color = when (syncState.stage) {
                    SyncStage.SYNCED -> colors.green
                    SyncStage.ERROR -> colors.orange
                    else -> colors.label
                },
            )
            syncState.lastSuccess?.let { stamp ->
                runCatching {
                    DateTimeFormatter.ofPattern("d MMM, h:mm a").withZone(ZoneId.systemDefault()).format(Instant.parse(stamp))
                }.getOrNull()?.let { Text("Last synced $it", style = CremType.subhead, color = colors.secondaryLabel) }
            }
        }
        CellDivider()
        ActionCell("Sync now", onClick = onSyncNow)
        CellDivider()
        ActionCell("Export my data", onClick = onExport)
    }
    SectionFooter(exportMessage ?: if (syncState.stage == SyncStage.ERROR)
        "Your changes are safe on this phone. Check your connection; sync will retry on its own."
        else "Changes save on this phone first and sync on their own. Export saves a private JSON copy.")

    SuggestionTimeSettings(ownerId, onEnsurePermissions)

    AppUpdateSection()

    SectionHeader("Account")
    InsetGroup {
        ValueCell("Signed in as", email ?: "Your account")
        CellDivider()
        ActionCell(if (busy) "Signing out…" else "Sign out", enabled = !busy, onClick = onSignOut)
        CellDivider()
        ActionCell("Delete all Crem data", color = colors.red, enabled = !busy && !deleting) { deleteError = null; confirmDelete = true }
    }
    SectionFooter("Deletes your reminders, history and watch list from this phone and Supabase. Your sign-in account stays available.")
    Spacer(Modifier.height(32.dp))

    if (confirmDelete) DeleteDataSheet(
        deleting = deleting,
        error = deleteError,
        onDismiss = { if (!deleting) confirmDelete = false },
        onConfirm = {
            deleting = true
            deleteError = null
            scope.launch {
                try {
                    val client = (context.applicationContext as ReminderApplication).supabase ?: error("Crem isn't connected to Supabase.")
                    ReminderData.deleteAll(context, ownerId, SupabaseReminderCloud(client))
                    confirmDelete = false
                } catch (failure: Exception) {
                    deleteError = "Nothing was deleted. Check your connection and try again."
                } finally { deleting = false }
            }
        },
    )
}

@Composable
private fun DeleteDataSheet(deleting: Boolean, error: String?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    EditSheet(
        title = "Delete all Crem data?",
        confirmText = if (deleting) "Deleting…" else "Delete data",
        confirmEnabled = typed == "DELETE" && !deleting,
        onDismiss = onDismiss,
        onConfirm = onConfirm,
    ) {
        SectionHeader("Type DELETE to confirm")
        InsetGroup { TextFieldCell(typed, { typed = it }, "DELETE") }
        SectionFooter(
            error ?: "This removes your reminders, history and watch list. It can't be undone. Export first if you want a copy.",
            if (error != null) Crem.colors.red else Crem.colors.secondaryLabel,
        )
    }
}

@Composable
private fun ReminderEditor(
    ownerId: String,
    existing: ReminderItem?,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (ReminderItem) -> Unit,
    onDelete: (ReminderItem) -> Unit,
) {
    val context = LocalContext.current
    val colors = Crem.colors
    var title by remember(existing) { mutableStateOf(existing?.title ?: "") }
    var note by remember(existing) { mutableStateOf(existing?.note ?: "") }
    var tagText by remember(existing) { mutableStateOf(existing?.tags?.joinToString(", ") ?: "") }
    var kind by remember(existing) { mutableStateOf(existing?.kind ?: ReminderKind.CUSTOM) }
    var repeat by remember(existing) { mutableStateOf(existing?.repeat ?: RepeatRule.ONCE) }
    var date by remember(existing) { mutableStateOf(existing?.startDate ?: LocalDate.now()) }
    var time by remember(existing) { mutableStateOf(existing?.time ?: LocalTime.of(8, 0)) }
    var mask by remember(existing) { mutableIntStateOf(existing?.weekdayMask ?: 0) }
    val canSave = title.isNotBlank() && (repeat != RepeatRule.WEEKDAYS || mask != 0)
    val kinds = ReminderKind.entries.toList()

    EditSheet(
        title = if (existing == null) "New reminder" else "Edit reminder",
        confirmText = "Save",
        confirmEnabled = canSave,
        onDismiss = onDismiss,
        onConfirm = {
            onSave(ReminderItem(
                id = existing?.id ?: UUID.randomUUID().toString(), ownerId = ownerId,
                title = title.trim(), kind = kind, note = note.trim(),
                tags = tagText.split(',').map(String::trim).filter(String::isNotEmpty).distinct(),
                startDate = date, time = time, repeat = repeat, weekdayMask = mask,
                completedThrough = existing?.completedThrough, snoozedUntilMillis = null,
            ))
        },
    ) {
        Spacer(Modifier.height(8.dp))
        SegmentedControl(kinds.map(::kindLabel), kinds.indexOf(kind), { index ->
            val chosen = kinds[index]
            kind = chosen
            if (chosen == ReminderKind.BIRTHDAY) { repeat = RepeatRule.YEARLY; if (existing == null) time = LocalTime.of(8, 0) }
            if (chosen == ReminderKind.FRIEND && existing == null && repeat == RepeatRule.ONCE) repeat = RepeatRule.WEEKLY
        })
        Spacer(Modifier.height(16.dp))
        InsetGroup {
            TextFieldCell(title, { title = it }, when (kind) {
                ReminderKind.FRIEND -> "Friend's name"
                ReminderKind.BIRTHDAY -> "Person's name"
                else -> "Title"
            })
            CellDivider()
            TextFieldCell(note, { note = it }, if (kind == ReminderKind.FRIEND) "What to talk about (optional)" else "Note (optional)", singleLine = false)
            CellDivider()
            TextFieldCell(tagText, { tagText = it }, "Tags, separated by commas")
        }

        SectionHeader(if (kind == ReminderKind.BIRTHDAY) "Birthday" else "When")
        InsetGroup {
            ValueCell(
                label = if (kind == ReminderKind.BIRTHDAY) "Date of birth" else "Date",
                value = date.format(DateTimeFormatter.ofPattern("EEE, d MMM uuuu")),
                onClick = {
                    DatePickerDialog(context, { _, year, month, day -> date = LocalDate.of(year, month + 1, day) },
                        date.year, date.monthValue - 1, date.dayOfMonth).show()
                },
                valueDescription = "${if (kind == ReminderKind.BIRTHDAY) "Birthday" else "Reminder"} date, ${date.format(DateTimeFormatter.ofPattern("d MMMM uuuu"))}",
            )
            CellDivider()
            ValueCell(
                label = "Time",
                value = time.format(timeFormat),
                onClick = { TimePickerDialog(context, { _, hour, minute -> time = LocalTime.of(hour, minute) }, time.hour, time.minute, false).show() },
                valueDescription = "Reminder time, ${time.format(timeFormat)}",
            )
        }

        SectionHeader("Repeat")
        if (kind == ReminderKind.BIRTHDAY) {
            InsetGroup { ValueCell("Repeats", "Every year") }
            SectionFooter("Birthdays repeat every year. A 29 February birthday falls on 28 February in other years.")
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RepeatRule.entries.forEach { rule -> ChoicePill(repeatLabel(rule), repeat == rule) { repeat = rule } }
            }
            Reveal(repeat == RepeatRule.WEEKDAYS) {
                Column {
                    SectionHeader("Days")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DayOfWeek.entries.forEach { day ->
                            val bit = 1 shl (day.value - 1)
                            ChoicePill(day.name.take(3).lowercase().replaceFirstChar(Char::uppercase), mask and bit != 0) { mask = mask xor bit }
                        }
                    }
                    if (mask == 0) SectionFooter("Pick at least one day.")
                }
            }
        }

        if (error != null) SectionFooter(error, colors.red)
        if (existing != null) {
            Spacer(Modifier.height(24.dp))
            InsetGroup { ActionCell("Delete reminder", color = colors.red) { onDelete(existing) } }
        }
    }
}

private fun repeatLabel(rule: RepeatRule): String = when (rule) {
    RepeatRule.ONCE -> "Once"
    RepeatRule.DAILY -> "Every day"
    RepeatRule.WEEKLY -> "Every week"
    RepeatRule.WEEKDAYS -> "Chosen days"
    RepeatRule.MONTHLY -> "Every month"
    RepeatRule.YEARLY -> "Every year"
}
