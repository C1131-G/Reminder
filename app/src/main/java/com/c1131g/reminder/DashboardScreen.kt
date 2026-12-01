package com.c1131g.reminder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@Composable
internal fun DashboardScreen(ownerId: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reminders by ReminderData.items.collectAsState()
    val historyItems by ReminderData.historyItems.collectAsState()
    val occurrences by ReminderData.occurrences.collectAsState()
    val media by MediaData.items.collectAsState()
    val titles = remember(historyItems) { historyItems.associateBy { it.id } }
    var editingNote by remember { mutableStateOf<OccurrenceEntity?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy")
    val birthdays = reminders.filter { it.kind == ReminderKind.BIRTHDAY }
        .mapNotNull { item -> item.nextDue()?.let { item to it } }
        .sortedBy { it.second }.take(5)
    val completed = occurrences.filter { it.action == "COMPLETED" }.take(10)
    val discussions = occurrences.filter { it.action == "COMPLETED" && titles[it.reminderId]?.kind == ReminderKind.FRIEND.name }.take(10)
    val watched = media.filter { it.watchedAt != null }.sortedByDescending { it.watchedAt }.take(10)

    DashboardSection("Upcoming birthdays", if (birthdays.isEmpty()) "Add a birthday to see it here." else null) {
        birthdays.forEach { (item, due) ->
            Text("${item.title} · ${due.format(dateFormat)} at ${due.format(DateTimeFormatter.ofPattern("h:mm a"))}")
        }
    }
    DashboardSection("Recent completions", if (completed.isEmpty()) "Completed reminders will appear here." else null) {
        completed.forEach { occurrence ->
            val title = titles[occurrence.reminderId]?.title ?: "Deleted reminder"
            Text("$title · ${runCatching { LocalDateTime.parse(occurrence.dueLocal).format(dateFormat) }.getOrDefault(occurrence.dueLocal)}")
        }
    }
    DashboardSection("Watch ratings & reviews", if (watched.isEmpty()) "Rate a watched title to see it here." else null) {
        watched.forEach { item ->
            Text("${item.title} · ${item.rating ?: 0}/5", fontWeight = FontWeight.SemiBold)
            if (item.reviewNote.isNotBlank()) Text(item.reviewNote, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    DashboardSection("Friend discussions", if (discussions.isEmpty()) "Notes from completed calls will appear here." else null) {
        discussions.forEach { occurrence ->
            val name = titles[occurrence.reminderId]?.title ?: "Friend"
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.SemiBold)
                    Text(occurrence.discussionNote.ifBlank { "No note yet" }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { error = null; editingNote = occurrence }) { Text("Edit note") }
            }
        }
    }
    editingNote?.let { occurrence ->
        DiscussionNoteDialog(
            title = "Call with ${titles[occurrence.reminderId]?.title ?: "friend"}",
            initial = occurrence.discussionNote,
            error = error,
            onDismiss = { editingNote = null },
            onSave = { note -> scope.launch {
                try {
                    ReminderData.updateDiscussionNote(context, ownerId, occurrence.id, note)
                    editingNote = null
                } catch (failure: Exception) { error = failure.message ?: "Could not save the note." }
            } },
        )
    }
}

@Composable
private fun DashboardSection(title: String, empty: String?, content: @Composable () -> Unit) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (empty != null) Text(empty, color = MaterialTheme.colorScheme.onSurfaceVariant) else content()
        }
    }
}

@Composable
internal fun FriendCompletionDialog(friend: ReminderItem, error: String?, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    DiscussionNoteDialog("Call with ${friend.title}", "", error, onDismiss, onSave)
}

@Composable
private fun DiscussionNoteDialog(title: String, initial: String, error: String?, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var note by remember(initial) { mutableStateOf(initial) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text("What did you discuss? You can add or edit this later.")
                OutlinedTextField(note, { note = it }, label = { Text("Discussion note (optional)") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(onClick = { onSave(note.trim()) }) { Text("Save") }
                }
            }
        }
    }
}
