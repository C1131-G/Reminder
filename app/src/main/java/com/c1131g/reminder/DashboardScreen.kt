package com.c1131g.reminder

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private val dashboardDate = DateTimeFormatter.ofPattern("d MMM yyyy")

@Composable
internal fun DashboardScreen(ownerId: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = Crem.colors
    val reminders by ReminderData.items.collectAsState()
    val historyItems by ReminderData.historyItems.collectAsState()
    val occurrences by ReminderData.occurrences.collectAsState()
    val media by MediaData.items.collectAsState()
    val titles = remember(historyItems) { historyItems.associateBy { it.id } }
    var editingNote by remember { mutableStateOf<OccurrenceEntity?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val birthdays = reminders.filter { it.kind == ReminderKind.BIRTHDAY }
        .mapNotNull { item -> item.nextDue()?.let { item to it } }
        .sortedBy { it.second }.take(5)
    val completed = occurrences.filter { it.action == "COMPLETED" }.take(10)
    val discussions = occurrences.filter { it.action == "COMPLETED" && titles[it.reminderId]?.kind == ReminderKind.FRIEND.name }.take(10)
    val watched = media.filter { it.watchedAt != null }.sortedByDescending { it.watchedAt }.take(10)

    DashboardSection("Upcoming birthdays", birthdays, "Add a birthday reminder to see it here.") { (item, due) ->
        CellRow {
            Text(item.title, style = CremType.body, color = colors.label)
            Text(due.format(dashboardDate), style = CremType.subhead, color = colors.secondaryLabel)
        }
    }
    DashboardSection("Recent completions", completed, "Reminders you complete appear here, even after you delete them.") { occurrence ->
        CellRow {
            Text(titles[occurrence.reminderId]?.title ?: "Deleted reminder", style = CremType.body, color = colors.label)
            Text(runCatching { LocalDateTime.parse(occurrence.dueLocal).format(dashboardDate) }.getOrDefault(occurrence.dueLocal),
                style = CremType.subhead, color = colors.secondaryLabel)
        }
    }
    DashboardSection("Watch ratings and reviews", watched, "Rate a title you've watched to see it here.") { item ->
        CellRow {
            Text(item.title, style = CremType.body, color = colors.label)
            Text("Rated ${item.rating ?: 0}/5", style = CremType.subhead, color = colors.secondaryLabel)
            if (item.reviewNote.isNotBlank()) Text(item.reviewNote, style = CremType.footnote, color = colors.secondaryLabel)
        }
    }
    DashboardSection("Friend calls", discussions, "Notes from calls you mark as called appear here.",
        footer = "Tap a call to add or change its note.") { occurrence ->
        CellRow(onClick = { error = null; editingNote = occurrence }) {
            Text(titles[occurrence.reminderId]?.title ?: "Friend", style = CremType.body, color = colors.label)
            Text(occurrence.discussionNote.ifBlank { "No note yet" }, style = CremType.subhead, color = colors.secondaryLabel)
        }
    }
    Spacer(Modifier.height(TabBarInset))

    editingNote?.let { occurrence ->
        DiscussionNoteSheet(
            title = "Call with ${titles[occurrence.reminderId]?.title ?: "your friend"}",
            initial = occurrence.discussionNote,
            confirmText = "Save note",
            error = error,
            onDismiss = { editingNote = null },
            onSave = { note -> scope.launch {
                try {
                    ReminderData.updateDiscussionNote(context, ownerId, occurrence.id, note)
                    editingNote = null
                } catch (failure: Exception) { error = failure.message ?: "Couldn't save the note. Try again." }
            } },
        )
    }
}

@Composable
private fun <T> DashboardSection(title: String, rows: List<T>, empty: String, footer: String? = null, row: @Composable (T) -> Unit) {
    SectionHeader(title)
    InsetGroup {
        if (rows.isEmpty()) CellRow { Text(empty, style = CremType.subhead, color = Crem.colors.secondaryLabel) }
        rows.forEachIndexed { index, item ->
            if (index > 0) CellDivider()
            row(item)
        }
    }
    if (footer != null && rows.isNotEmpty()) SectionFooter(footer)
}

@Composable
internal fun FriendCompletionDialog(friend: ReminderItem, error: String?, onDismiss: () -> Unit, onSave: (String) -> Unit) =
    DiscussionNoteSheet("Called ${friend.title}", "", "Save call", error, onDismiss, onSave)

@Composable
private fun DiscussionNoteSheet(
    title: String,
    initial: String,
    confirmText: String,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var note by remember { mutableStateOf(initial) }
    EditSheet(title = title, confirmText = confirmText, confirmEnabled = true, onDismiss = onDismiss, onConfirm = { onSave(note.trim()) }) {
        SectionHeader("What did you talk about?")
        InsetGroup { TextFieldCell(note, { note = it }, "Discussion note (optional)", singleLine = false) }
        SectionFooter(error ?: "You can add or change this later in Dashboard.", if (error != null) Crem.colors.red else Crem.colors.secondaryLabel)
    }
}
