package com.c1131g.reminder

import android.app.TimePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

@Composable
internal fun WatchScreen(ownerId: String, onEnsurePermissions: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val library by MediaData.items.collectAsState()
    val todaySuggestion by MediaData.suggestion.collectAsState()
    var filter by remember { mutableStateOf("Unwatched") }
    var editing by remember { mutableStateOf<MediaEntity?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var reviewing by remember { mutableStateOf<MediaEntity?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            message = "Importing CSV…"
            try {
                val summary = withContext(Dispatchers.IO) {
                    val csv = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                        val value = StringBuilder()
                        val buffer = CharArray(4096)
                        while (true) {
                            val count = reader.read(buffer)
                            if (count < 0) break
                            value.append(buffer, 0, count)
                            require(value.length <= 2_000_000) { "Choose a CSV under 2 MB." }
                        }
                        value.toString()
                    } ?: error("Could not open the selected file.")
                    MediaData.importCsv(context, ownerId, csv)
                }
                message = "Added ${summary.added}; skipped ${summary.duplicates} duplicates" +
                    if (summary.errors.isEmpty()) "." else "; ${summary.errors.size} invalid rows. ${summary.errors.take(2).joinToString(" ")}"
                if (summary.added > 0) onEnsurePermissions()
            } catch (error: Exception) {
                message = error.message ?: "Could not import this CSV."
            }
        }
    }
    val shown = when (filter) {
        "Movies" -> library.filter { it.mediaType == "MOVIE" }
        "Series" -> library.filter { it.mediaType == "SERIES" }
        "Watched" -> library.filter { it.watchedAt != null }.sortedByDescending { it.watchedAt }
        else -> library.filter { it.watchedAt == null }
    }
    LazyColumn(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { editing = null; editorOpen = true }) { Text("Add title") }
                OutlinedButton(onClick = { importer.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel")) }) {
                    Text("Import CSV")
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (suggestionType(LocalDate.now()) == "MOVIE") "Today's movie" else "Today's series",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(todaySuggestion?.item?.title ?: "Your daily pick arrives at the time in Settings.")
                    if (todaySuggestion == null) {
                        TextButton(onClick = {
                            scope.launch {
                                val pick = MediaData.suggestToday(context, ownerId)
                                message = if (pick == null) "Add an unwatched ${suggestionType(LocalDate.now()).lowercase()} first." else "Picked ${pick.title}."
                            }
                            onEnsurePermissions()
                        }) { Text("Suggest now") }
                    }
                }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Unwatched", "Movies", "Series", "Watched").forEach { option ->
                    FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text(option) })
                }
            }
        }
        if (message != null) item { Text(message.orEmpty(), color = MaterialTheme.colorScheme.primary) }
        if (shown.isEmpty()) item {
            Text(if (filter == "Watched") "Your watched history will appear here." else "Add a movie or series to start your library.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(shown, key = { it.id }) { media ->
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(media.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(media.mediaType.lowercase().replaceFirstChar(Char::uppercase) +
                        if (media.watchedAt == null) " · Unwatched" else " · Watched · ${media.rating ?: 0}/5",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val tags = remember(media.tagsJson) { JSONArray(media.tagsJson).let { array ->
                        (0 until array.length()).map(array::getString)
                    } }
                    if (tags.isNotEmpty()) Text(tags.joinToString(" · "), color = MaterialTheme.colorScheme.primary)
                    if (media.reviewNote.isNotBlank()) Text(media.reviewNote)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { reviewing = media }) { Text(if (media.watchedAt == null) "Mark watched" else "Edit review") }
                        TextButton(onClick = { editing = media; editorOpen = true }) { Text("Edit") }
                    }
                }
            }
        }
    }
    if (editorOpen) MediaEditor(editing,
        onDismiss = { editorOpen = false },
        onSave = { type, title, tags ->
            val previous = editing
            scope.launch {
                try {
                    MediaData.save(context, ownerId, previous?.id, type, title, tags)
                    message = "Saved $title."
                    editorOpen = false
                    onEnsurePermissions()
                } catch (error: Exception) { message = error.message ?: "Could not save the title." }
            }
        },
        onDelete = { id ->
            scope.launch { MediaData.delete(context, ownerId, id) }
            editorOpen = false
        })
    reviewing?.let { item -> MediaReviewDialog(item,
        onDismiss = { reviewing = null },
        onSave = { rating, note ->
            scope.launch {
                try {
                    MediaData.markWatched(context, ownerId, item.id, rating, note)
                    reviewing = null
                    message = "Review saved."
                } catch (error: Exception) { message = error.message ?: "Could not save the review." }
            }
        }) }
}

@Composable
private fun MediaEditor(
    existing: MediaEntity?, onDismiss: () -> Unit,
    onSave: (String, String, List<String>) -> Unit, onDelete: (String) -> Unit,
) {
    var type by remember(existing?.id) { mutableStateOf(existing?.mediaType ?: "MOVIE") }
    var title by remember(existing?.id) { mutableStateOf(existing?.title ?: "") }
    var tags by remember(existing?.id) { mutableStateOf(existing?.tagsJson?.let { json ->
        JSONArray(json).let { array -> (0 until array.length()).joinToString(", ") { array.getString(it) } }
    } ?: "") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().heightIn(max = 550.dp).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (existing == null) "Add to Watch Library" else "Edit title", style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("MOVIE", "SERIES").forEach { option ->
                        FilterChip(selected = type == option, onClick = { type = option },
                            label = { Text(option.lowercase().replaceFirstChar(Char::uppercase)) })
                    }
                }
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tags, { tags = it }, label = { Text("Tags, separated by commas") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (existing != null) TextButton(onClick = { onDelete(existing.id) }) { Text("Delete") }
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(enabled = title.isNotBlank() && title.length <= 240,
                        onClick = { onSave(type, title.trim(), tags.split(',').map(String::trim).filter(String::isNotEmpty).distinct()) }) {
                        Text("Save")
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaReviewDialog(item: MediaEntity, onDismiss: () -> Unit, onSave: (Int, String) -> Unit) {
    var rating by remember(item.id) { mutableIntStateOf(item.rating ?: 0) }
    var note by remember(item.id) { mutableStateOf(item.reviewNote) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().heightIn(max = 500.dp).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(item.title, style = MaterialTheme.typography.headlineSmall)
                Text("Your rating")
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    (1..5).forEach { score ->
                        FilterChip(selected = rating == score, onClick = { rating = score }, label = { Text("$score") })
                    }
                }
                OutlinedTextField(note, { note = it }, label = { Text("Review note (optional)") },
                    minLines = 3, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(enabled = rating in 1..5, onClick = { onSave(rating, note) }) { Text("Save review") }
                }
            }
        }
    }
}

@Composable
internal fun SuggestionTimeSettings(ownerId: String, onEnsurePermissions: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved by MediaData.settings.collectAsState()
    var weekday by remember(saved?.weekdayTime) { mutableStateOf(saved?.weekdayTime?.let(LocalTime::parse) ?: LocalTime.of(19, 0)) }
    var weekend by remember(saved?.weekendTime) { mutableStateOf(saved?.weekendTime?.let(LocalTime::parse) ?: LocalTime.of(19, 0)) }
    val format = DateTimeFormatter.ofPattern("h:mm a")
    Text("Daily watch suggestions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Text("Movies Monday to Friday; series Saturday and Sunday.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedButton(onClick = {
        TimePickerDialog(context, { _, hour, minute -> weekday = LocalTime.of(hour, minute) }, weekday.hour, weekday.minute, false).show()
    }) { Text("Weekday movies · ${weekday.format(format)}") }
    OutlinedButton(onClick = {
        TimePickerDialog(context, { _, hour, minute -> weekend = LocalTime.of(hour, minute) }, weekend.hour, weekend.minute, false).show()
    }) { Text("Weekend series · ${weekend.format(format)}") }
    Button(onClick = {
        scope.launch { MediaData.saveTimes(context, ownerId, weekday, weekend) }
        onEnsurePermissions()
    }) { Text("Save suggestion times") }
}
