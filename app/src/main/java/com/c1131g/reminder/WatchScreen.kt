package com.c1131g.reminder

import android.app.TimePickerDialog
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.Alignment
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

private fun MediaEntity.tags(): List<String> = JSONArray(tagsJson).let { array -> (0 until array.length()).map(array::getString) }

private fun typeLabel(type: String) = if (type == "SERIES") "Series" else "Movie"

@Composable
internal fun WatchScreen(
    ownerId: String,
    onEnsurePermissions: () -> Unit,
    modifier: Modifier = Modifier,
    addRequests: Int = 0,
    importRequests: Int = 0,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = Crem.colors
    val library by MediaData.items.collectAsState()
    val todaySuggestion by MediaData.suggestion.collectAsState()
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<MediaEntity?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var reviewing by remember { mutableStateOf<MediaEntity?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }
    fun show(text: String, isError: Boolean = false) { message = text; messageIsError = isError }
    val seenAddRequests = remember { addRequests }
    val seenImportRequests = remember { importRequests }
    LaunchedEffect(addRequests) { if (addRequests > seenAddRequests) { editing = null; editorOpen = true } }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            show("Importing CSV…")
            try {
                val summary = withContext(Dispatchers.IO) {
                    val csv = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                        val value = StringBuilder()
                        val buffer = CharArray(4096)
                        while (true) {
                            val count = reader.read(buffer)
                            if (count < 0) break
                            value.append(buffer, 0, count)
                            require(value.length <= 2_000_000) { "That file is over 2 MB. Choose a smaller CSV." }
                        }
                        value.toString()
                    } ?: error("Couldn't open that file. Choose it again.")
                    MediaData.importCsv(context, ownerId, csv)
                }
                show("Added ${summary.added}; skipped ${summary.duplicates} duplicates" +
                    if (summary.errors.isEmpty()) "." else "; ${summary.errors.size} rows need fixing. ${summary.errors.take(2).joinToString(" ")}",
                    isError = summary.errors.isNotEmpty())
                if (summary.added > 0) onEnsurePermissions()
            } catch (error: Exception) {
                show(error.message ?: "Couldn't import this CSV. Check it has type and title columns.", isError = true)
            }
        }
    }
    LaunchedEffect(importRequests) {
        if (importRequests > seenImportRequests) importer.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel"))
    }
    val words = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
    // Every word must appear in the title, the type or a tag, so "horror 1983" or "series" narrows the list.
    val matches = remember(library, query) {
        library.filter { media ->
            val text = "${media.title} ${typeLabel(media.mediaType)} ${media.tags().joinToString(" ")}".lowercase()
            words.all { it in text }
        }
    }
    val toWatch = matches.filter { it.watchedAt == null }
    val watched = matches.filter { it.watchedAt != null }.sortedByDescending { it.watchedAt }
    val pickLabel = if (suggestionType(LocalDate.now()) == "MOVIE") "Today's movie" else "Today's series"

    fun LazyListScope.titles(header: String, rows: List<MediaEntity>) {
        if (rows.isEmpty()) return
        item(key = "header-$header") { SectionHeader(header, trailing = "${rows.size}") }
        itemsIndexed(rows, key = { _, media -> media.id }) { index, media ->
            Column(Modifier.insetGroupItem(index, rows.size)) {
                if (index > 0) CellDivider(startInset = 52.dp)
                CellRow(
                    onClick = { editing = media; editorOpen = true },
                    leading = {
                        CompletionCircle(
                            checked = media.watchedAt != null, enabled = true,
                            description = if (media.watchedAt == null) "Mark ${media.title} watched" else "Edit review of ${media.title}",
                            onToggle = { reviewing = media },
                        )
                    },
                ) {
                    Text(media.title, style = CremType.body, color = colors.label)
                    val tags = remember(media.tagsJson) { media.tags() }
                    Text(
                        (listOf(typeLabel(media.mediaType)) + tags + listOfNotNull(media.rating?.let { "★ $it" })).joinToString(" · "),
                        style = CremType.subhead, color = colors.secondaryLabel,
                    )
                    if (media.reviewNote.isNotBlank()) Text(media.reviewNote, style = CremType.footnote, color = colors.secondaryLabel)
                }
            }
        }
    }

    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = TabBarInset)) {
        item(key = "search") {
            Column {
                Spacer(Modifier.height(8.dp))
                SearchBar(query) { query = it }
                message?.let { SectionFooter(it, if (messageIsError) colors.red else colors.secondaryLabel) }
            }
        }
        // While searching, the results come first.
        if (words.isEmpty() && library.isNotEmpty()) item(key = "pick") {
            PickCard(
                label = pickLabel,
                pick = todaySuggestion?.item,
                onWatched = { todaySuggestion?.item?.let { reviewing = it } },
                onSuggest = { another ->
                    scope.launch {
                        val chosen = MediaData.suggestToday(context, ownerId, another = another)
                        val kind = suggestionType(LocalDate.now()).lowercase()
                        when {
                            chosen == null && another -> show("No other unwatched $kind to pick. Add one first.", isError = true)
                            chosen == null -> show("Add an unwatched $kind first.", isError = true)
                            else -> show("Picked ${chosen.title}.")
                        }
                    }
                    onEnsurePermissions()
                },
            )
        }
        if (library.isEmpty()) item(key = "empty") {
            Column {
                Spacer(Modifier.height(16.dp))
                InsetGroup { ActionCell("Add title") { editing = null; editorOpen = true } }
                SectionFooter("Add titles one by one, or use the import button at the top for a CSV with type and title columns.")
            }
        } else if (matches.isEmpty()) item(key = "none") {
            Column {
                Spacer(Modifier.height(16.dp))
                InsetGroup { CellRow { Text("No titles match \"${query.trim()}\".", style = CremType.subhead, color = colors.secondaryLabel) } }
            }
        }
        titles("To watch", toWatch)
        titles("Watched", watched)
    }

    if (editorOpen) MediaEditor(editing,
        onDismiss = { editorOpen = false },
        onSave = { type, title, tags ->
            val previous = editing
            scope.launch {
                try {
                    MediaData.save(context, ownerId, previous?.id, type, title, tags)
                    show("Saved $title.")
                    editorOpen = false
                    onEnsurePermissions()
                } catch (error: Exception) { show(error.message ?: "Couldn't save this title. Try again.", isError = true) }
            }
        },
        onDelete = { media ->
            scope.launch {
                try {
                    MediaData.delete(context, ownerId, media.id)
                    editorOpen = false
                    message = null
                    snackbar.offerUndo("Deleted ${media.title}") {
                        MediaData.save(context, ownerId, media.id, media.mediaType, media.title, media.tags())
                    }
                } catch (error: Exception) { show(error.message ?: "Couldn't delete this title. Try again.", isError = true) }
            }
        })
    reviewing?.let { item -> MediaReviewSheet(item,
        onDismiss = { reviewing = null },
        onSave = { rating, note ->
            scope.launch {
                try {
                    MediaData.markWatched(context, ownerId, item.id, rating, note)
                    reviewing = null
                    show("Review saved.")
                } catch (error: Exception) { show(error.message ?: "Couldn't save the review. Try again.", isError = true) }
            }
        }) }
}

/** Today's pick as a hero card: the one thing to watch tonight, with one clear action. */
@Composable
private fun PickCard(label: String, pick: MediaEntity?, onWatched: () -> Unit, onSuggest: (another: Boolean) -> Unit) {
    val colors = Crem.colors
    Column(
        Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(colors.accent.copy(alpha = 0.12f)).padding(20.dp),
    ) {
        Text(label.uppercase(), style = CremType.caption, color = colors.accent)
        Spacer(Modifier.height(6.dp))
        if (pick != null) {
            Text(pick.title, style = CremType.title3, color = colors.label)
            val tags = pick.tags()
            Text((listOf(typeLabel(pick.mediaType)) + tags).joinToString(" · "), style = CremType.subhead, color = colors.secondaryLabel)
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Mark watched", onClick = onWatched)
            ActionCell("Pick another") { onSuggest(true) }
        } else {
            Text("Nothing picked yet", style = CremType.title3, color = colors.label)
            Text("Get tonight's suggestion from your unwatched list.", style = CremType.subhead, color = colors.secondaryLabel)
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Suggest now") { onSuggest(false) }
        }
    }
}

/** An iOS-style search field: a soft pill with a clear button. */
@Composable
private fun SearchBar(query: String, onQueryChange: (String) -> Unit) {
    val colors = Crem.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CircleShape).background(colors.fill).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.secondaryLabel, modifier = Modifier.size(20.dp))
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = CremType.body.copy(color = colors.label),
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { contentDescription = "Search titles" },
            decorationBox = { field ->
                if (query.isEmpty()) Text("Search titles, tags or years", style = CremType.body, color = colors.secondaryLabel)
                field()
            },
        )
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = colors.secondaryLabel)
            }
        }
    }
}

@Composable
private fun MediaEditor(
    existing: MediaEntity?, onDismiss: () -> Unit,
    onSave: (String, String, List<String>) -> Unit, onDelete: (MediaEntity) -> Unit,
) {
    var type by remember(existing?.id) { mutableStateOf(existing?.mediaType ?: "MOVIE") }
    var title by remember(existing?.id) { mutableStateOf(existing?.title ?: "") }
    var tags by remember(existing?.id) { mutableStateOf(existing?.tags()?.joinToString(", ") ?: "") }
    EditSheet(
        title = if (existing == null) "Add title" else "Edit title",
        confirmText = "Save",
        confirmEnabled = title.isNotBlank() && title.length <= 240,
        onDismiss = onDismiss,
        onConfirm = { onSave(type, title.trim(), tags.split(',').map(String::trim).filter(String::isNotEmpty).distinct()) },
    ) {
        Spacer(Modifier.height(16.dp))
        SegmentedControl(listOf("Movie", "Series"), if (type == "SERIES") 1 else 0, { type = if (it == 1) "SERIES" else "MOVIE" })
        Spacer(Modifier.height(16.dp))
        InsetGroup {
            TextFieldCell(title, { title = it }, "Title")
            CellDivider()
            TextFieldCell(tags, { tags = it }, "Tags, separated by commas")
        }
        if (title.length > 240) SectionFooter("Keep the title under 240 characters.", Crem.colors.red)
        if (existing != null) {
            Spacer(Modifier.height(24.dp))
            InsetGroup { ActionCell("Delete title", color = Crem.colors.red) { onDelete(existing) } }
            SectionFooter("You can undo this right after.")
        }
    }
}

@Composable
private fun MediaReviewSheet(item: MediaEntity, onDismiss: () -> Unit, onSave: (Int, String) -> Unit) {
    var rating by remember(item.id) { mutableIntStateOf(item.rating ?: 0) }
    var note by remember(item.id) { mutableStateOf(item.reviewNote) }
    EditSheet(
        title = item.title,
        confirmText = "Save review",
        confirmEnabled = rating in 1..5,
        onDismiss = onDismiss,
        onConfirm = { onSave(rating, note.trim()) },
    ) {
        SectionHeader("Your rating")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..5).forEach { score -> ChoicePill("$score", rating == score) { rating = score } }
        }
        SectionHeader("Review")
        InsetGroup { TextFieldCell(note, { note = it }, "Review note (optional)", singleLine = false) }
        SectionFooter("Saving marks it watched. Your rating shows in Dashboard.")
    }
}

@Composable
internal fun SuggestionTimeSettings(ownerId: String, onEnsurePermissions: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved by MediaData.settings.collectAsState()
    val weekday = saved?.weekdayTime?.let(LocalTime::parse) ?: LocalTime.of(19, 0)
    val weekend = saved?.weekendTime?.let(LocalTime::parse) ?: LocalTime.of(19, 0)
    val format = DateTimeFormatter.ofPattern("h:mm a")
    fun pick(current: LocalTime, onPicked: (LocalTime) -> Unit) {
        TimePickerDialog(context, { _, hour, minute -> onPicked(LocalTime.of(hour, minute)) }, current.hour, current.minute, false).show()
    }
    fun save(newWeekday: LocalTime, newWeekend: LocalTime) {
        scope.launch { MediaData.saveTimes(context, ownerId, newWeekday, newWeekend) }
        onEnsurePermissions()
    }
    SectionHeader("Daily watch pick")
    InsetGroup {
        ValueCell("Weekday movie", weekday.format(format), onClick = { pick(weekday) { save(it, weekend) } })
        CellDivider()
        ValueCell("Weekend series", weekend.format(format), onClick = { pick(weekend) { save(weekday, it) } })
    }
    SectionFooter("You get a movie Monday to Friday and a series on weekends, at these times.")
}
