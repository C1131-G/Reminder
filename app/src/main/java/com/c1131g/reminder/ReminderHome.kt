package com.c1131g.reminder

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class Destination(val title: String, val icon: ImageVector, val detail: String)

private val destinations = listOf(
    Destination("Today", Icons.Outlined.Home, "Your reminders for today will appear here."),
    Destination("Upcoming", Icons.Outlined.CalendarMonth, "Future reminders will appear here."),
    Destination("Watch", Icons.Outlined.Movie, "Your movie and series library will appear here."),
    Destination("Dashboard", Icons.Outlined.Insights, "Your reminder history will appear here."),
    Destination("Settings", Icons.Outlined.Settings, "Manage your account here."),
)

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
    var exportMessage by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            try {
                val json = withContext(Dispatchers.IO) { ReminderExport.create(context, ownerId) }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(json) }
                        ?: error("Could not open the selected file.")
                }
                exportMessage = "Export saved."
            } catch (failure: Exception) { exportMessage = failure.message ?: "Export failed." }
        }
    }
    val items by ReminderData.items.collectAsState()
    val syncState by ReminderSync.state.collectAsState()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(watchOpenRequests) { if (watchOpenRequests > 0) selected = 2 }
    var editing by remember { mutableStateOf<ReminderItem?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var editorError by remember { mutableStateOf<String?>(null) }
    var actionMessage by remember { mutableStateOf<String?>(null) }
    var completingFriend by remember { mutableStateOf<ReminderItem?>(null) }
    var friendError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pendingFriendCompletionId, items) {
        val friend = items.firstOrNull { it.id == pendingFriendCompletionId && it.kind == ReminderKind.FRIEND }
        if (friend != null) {
            if (friend.nextDue()?.isAfter(LocalDateTime.now()) == false) completingFriend = friend
            onFriendCompletionHandled()
        }
    }
    val today = LocalDate.now()
    val listed = items.mapNotNull { item -> item.nextDue()?.let { item to it } }
        .filter { (_, due) -> if (selected == 0) due.toLocalDate() <= today else due.toLocalDate() > today }
        .sortedBy { (_, due) -> due }
    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                destinations.forEachIndexed { index, destination ->
                    NavigationBarItem(
                        selected = selected == index,
                        onClick = { selected = index },
                        icon = { Icon(destination.icon, contentDescription = null) },
                        label = { Text(destination.title, maxLines = 1) },
                        alwaysShowLabel = true,
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .then(if (selected == 2) Modifier else Modifier.verticalScroll(rememberScrollState()))
                .padding(horizontal = 20.dp, vertical = 24.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(destinations[selected].title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                if (selected < 2) TextButton(onClick = { editing = null; editorError = null; editorOpen = true }) { Text("Add") }
            }
            Spacer(Modifier.height(20.dp))
            if (actionMessage != null) Text(actionMessage.orEmpty(), color = MaterialTheme.colorScheme.error)
            if (selected == 2) {
                WatchScreen(ownerId, onEnsurePermissions, Modifier.weight(1f))
            } else if (selected == 3) {
                DashboardScreen(ownerId)
            } else if (selected < 2 && listed.isNotEmpty()) {
                listed.forEach { (item, due) ->
                    ReminderCard(
                        item, due,
                        onEdit = { editing = item; editorError = null; editorOpen = true },
                        onComplete = {
                            if (item.kind == ReminderKind.FRIEND) { friendError = null; completingFriend = item }
                            else scope.launch {
                                try { ReminderData.complete(context, ownerId, item.id) }
                                catch (error: Exception) { actionMessage = error.message ?: "Could not complete this reminder." }
                            }
                        },
                        onSnooze = { scope.launch {
                            try { ReminderData.snooze(context, ownerId, item.id) }
                            catch (error: Exception) { actionMessage = error.message ?: "Could not snooze this reminder." }
                        } },
                    )
                    Spacer(Modifier.height(12.dp))
                }
            } else {
                Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (selected == 4) "Signed in" else "Nothing here yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (selected == 4) email ?: "Your account is ready." else destinations[selected].detail,
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (selected == 4) {
                            SuggestionTimeSettings(ownerId, onEnsurePermissions)
                            if (message != null) Text(message, color = MaterialTheme.colorScheme.error)
                            Text(
                                when (syncState.stage) {
                                    SyncStage.WAITING -> "Changes are saved on this phone. Sync is waiting for a connection."
                                    SyncStage.SYNCING -> "Syncing reminders…"
                                    SyncStage.SYNCED -> "Reminders synced."
                                    SyncStage.ERROR -> "Sync could not finish. Changes are saved on this phone and will retry."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            syncState.lastSuccess?.let { stamp ->
                                val formatted = runCatching {
                                    DateTimeFormatter.ofPattern("d MMM, h:mm a").withZone(ZoneId.systemDefault())
                                        .format(Instant.parse(stamp))
                                }.getOrNull()
                                if (formatted != null) Text("Last synced $formatted", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            OutlinedButton(onClick = { ReminderSync.schedule(context) }) { Text("Sync now") }
                            OutlinedButton(onClick = { exportLauncher.launch("crem-backup-${LocalDate.now()}.json") }) { Text("Export my data") }
                            if (exportMessage != null) Text(exportMessage.orEmpty())
                            Button(onClick = onSignOut, enabled = !busy) { Text(if (busy) "Signing out…" else "Sign out") }
                        }
                    }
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
            } catch (error: Exception) { editorError = error.message ?: "Could not save this reminder." }
        } },
        onDelete = { item -> scope.launch {
            try { ReminderData.delete(context, ownerId, item.id); editorOpen = false }
            catch (error: Exception) { editorError = error.message ?: "Could not delete this reminder." }
        } },
    )
    completingFriend?.let { friend ->
        FriendCompletionDialog(friend, friendError, onDismiss = { completingFriend = null }, onSave = { note ->
            scope.launch {
                try { ReminderData.complete(context, ownerId, friend.id, note); completingFriend = null }
                catch (error: Exception) { friendError = error.message ?: "Could not save this call." }
            }
        })
    }
}

@Composable
private fun ReminderCard(item: ReminderItem, due: LocalDateTime, onEdit: () -> Unit, onComplete: () -> Unit, onSnooze: () -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item.displayTitle(), modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            val format = DateTimeFormatter.ofPattern("EEE, d MMM · h:mm a")
            Text((item.alertAt() ?: due).format(format) + " · " + item.kind.name.lowercase().replaceFirstChar(Char::uppercase), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (item.note.isNotBlank()) Text(item.note, style = MaterialTheme.typography.bodyMedium)
            if (item.tags.isNotEmpty()) Text(item.tags.joinToString(" · "), color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!due.isAfter(LocalDateTime.now())) {
                    TextButton(onClick = onComplete) { Text(if (item.kind == ReminderKind.FRIEND) "Called" else "Complete") }
                    TextButton(onClick = onSnooze) { Text("Snooze 15 min") }
                }
                TextButton(onClick = onEdit) { Text("Edit") }
            }
        }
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
    var title by remember(existing) { mutableStateOf(existing?.title ?: "") }
    var note by remember(existing) { mutableStateOf(existing?.note ?: "") }
    var tagText by remember(existing) { mutableStateOf(existing?.tags?.joinToString(", ") ?: "") }
    var kind by remember(existing) { mutableStateOf(existing?.kind ?: ReminderKind.CUSTOM) }
    var repeat by remember(existing) { mutableStateOf(existing?.repeat ?: RepeatRule.ONCE) }
    var date by remember(existing) { mutableStateOf(existing?.startDate ?: LocalDate.now()) }
    var time by remember(existing) { mutableStateOf(existing?.time ?: LocalTime.of(8, 0)) }
    var mask by remember(existing) { mutableIntStateOf(existing?.weekdayMask ?: 0) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (existing == null) "New reminder" else "Edit reminder", style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(title, { title = it }, label = { Text(when (kind) {
                    ReminderKind.FRIEND -> "Friend's name"
                    ReminderKind.BIRTHDAY -> "Person's name"
                    else -> "Title"
                }) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Type", style = MaterialTheme.typography.titleSmall)
                ReminderChoices(ReminderKind.entries.toList(), kind, { chosen ->
                    kind = chosen
                    if (chosen == ReminderKind.BIRTHDAY) { repeat = RepeatRule.YEARLY; if (existing == null) time = LocalTime.of(8, 0) }
                    if (chosen == ReminderKind.FRIEND && existing == null && repeat == RepeatRule.ONCE) repeat = RepeatRule.WEEKLY
                }, label = { it.name.lowercase().replaceFirstChar(Char::uppercase) })
                OutlinedTextField(note, { note = it }, label = { Text(if (kind == ReminderKind.FRIEND) "What to talk about (optional)" else "Note (optional)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tagText, { tagText = it }, label = { Text("Tags, separated by commas") }, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        DatePickerDialog(context, { _, year, month, day -> date = LocalDate.of(year, month + 1, day) }, date.year, date.monthValue - 1, date.dayOfMonth).show()
                    }, modifier = Modifier.semantics { contentDescription = "${if (kind == ReminderKind.BIRTHDAY) "Birthday" else "Reminder"} date, ${date.format(DateTimeFormatter.ofPattern("d MMMM uuuu"))}" }) { Text(date.toString()) }
                    OutlinedButton(onClick = {
                        TimePickerDialog(context, { _, hour, minute -> time = LocalTime.of(hour, minute) }, time.hour, time.minute, false).show()
                    }, modifier = Modifier.semantics { contentDescription = "Reminder time, ${time.format(DateTimeFormatter.ofPattern("h:mm a"))}" }) { Text(time.format(DateTimeFormatter.ofPattern("h:mm a"))) }
                }
                Text("Repeat", style = MaterialTheme.typography.titleSmall)
                if (kind == ReminderKind.BIRTHDAY) Text("Every year at the selected time")
                else ReminderChoices(RepeatRule.entries.toList(), repeat, { repeat = it }, label = { it.name.lowercase().replaceFirstChar(Char::uppercase) })
                if (repeat == RepeatRule.WEEKDAYS) {
                    Text("Days", style = MaterialTheme.typography.titleSmall)
                    ReminderChoices(DayOfWeek.entries.toList(), null, { day -> mask = mask xor (1 shl (day.value - 1)) }, { it.name.take(3) }) { day -> mask and (1 shl (day.value - 1)) != 0 }
                }
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (existing != null) TextButton(onClick = { onDelete(existing) }) { Text("Delete") }
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(
                        enabled = title.isNotBlank() && (repeat != RepeatRule.WEEKDAYS || mask != 0),
                        onClick = {
                            onSave(ReminderItem(
                                id = existing?.id ?: UUID.randomUUID().toString(), ownerId = ownerId,
                                title = title.trim(), kind = kind, note = note.trim(),
                                tags = tagText.split(',').map(String::trim).filter(String::isNotEmpty).distinct(),
                                startDate = date, time = time, repeat = repeat, weekdayMask = mask,
                                completedThrough = existing?.completedThrough, snoozedUntilMillis = null,
                            ))
                        },
                    ) { Text("Save") }
                }
            }
        }
    }
}

@Composable
private fun <T> ReminderChoices(
    choices: List<T>, selected: T?, onSelect: (T) -> Unit, label: (T) -> String,
    isSelected: (T) -> Boolean = { it == selected },
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { choice -> FilterChip(selected = isSelected(choice), onClick = { onSelect(choice) }, label = { Text(label(choice)) }) }
    }
}
