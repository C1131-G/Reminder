package com.c1131g.reminder

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.io.File

private sealed interface UpdateState {
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val release: AppRelease, val progress: Float) : UpdateState
    data class Ready(val release: AppRelease, val apk: File) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/** Settings section that checks GitHub for a newer Crem on open and installs it in two taps. */
@Composable
internal fun AppUpdateSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = Crem.colors
    val current = BuildConfig.VERSION_NAME
    var state by remember { mutableStateOf<UpdateState>(UpdateState.Checking) }
    var check by remember { mutableIntStateOf(0) }
    LaunchedEffect(check) {
        state = UpdateState.Checking
        state = runCatching { AppUpdater.latest() }.fold(
            onSuccess = { release ->
                if (release != null && isNewerVersion(release.version, current)) UpdateState.Available(release) else UpdateState.UpToDate
            },
            onFailure = { UpdateState.Failed("Couldn't reach GitHub. Check your connection.") },
        )
    }
    val install: (AppRelease, File) -> Unit = { release, apk ->
        state = UpdateState.Ready(release, apk)
        if (AppUpdater.canInstall(context)) AppUpdater.install(context, apk) else AppUpdater.openInstallPermission(context)
    }
    SectionHeader("App updates")
    InsetGroup {
        CellRow {
            Text("Crem $current", style = CremType.body, color = colors.label)
            Text(
                when (val s = state) {
                    UpdateState.Checking -> "Checking for updates…"
                    UpdateState.UpToDate -> "You're on the latest version"
                    is UpdateState.Available -> "Version ${s.release.version} is ready to install"
                    is UpdateState.Downloading -> "Downloading ${s.release.version}… ${(s.progress * 100).toInt()}%"
                    is UpdateState.Ready -> "Version ${s.release.version} downloaded"
                    is UpdateState.Failed -> s.message
                },
                style = CremType.subhead,
                color = if (state is UpdateState.Failed) colors.red else colors.secondaryLabel,
            )
            (state as? UpdateState.Downloading)?.let {
                LinearProgressIndicator(
                    progress = { it.progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    color = colors.accent,
                    trackColor = colors.fill,
                )
            }
        }
        when (val s = state) {
            is UpdateState.Available -> {
                CellDivider()
                ActionCell("Download and install ${s.release.version}") {
                    state = UpdateState.Downloading(s.release, 0f)
                    scope.launch {
                        runCatching {
                            AppUpdater.download(context, s.release) { progress -> state = UpdateState.Downloading(s.release, progress) }
                        }.onSuccess { install(s.release, it) }
                            .onFailure { state = UpdateState.Failed("The download stopped. Try again.") }
                    }
                }
            }
            is UpdateState.Ready -> {
                CellDivider()
                ActionCell("Install ${s.release.version}") { install(s.release, s.apk) }
            }
            UpdateState.UpToDate, is UpdateState.Failed -> {
                CellDivider()
                ActionCell("Check again") { check++ }
            }
            else -> Unit
        }
    }
    val notes = (state as? UpdateState.Available)?.release?.notes?.lineSequence()?.firstOrNull { it.isNotBlank() }
    SectionFooter(
        when {
            state is UpdateState.Ready && !AppUpdater.canInstall(context) ->
                "Allow Crem to install apps in the screen that opened, then come back and tap Install."
            notes != null -> "What's new: $notes"
            else -> "Crem checks GitHub for a new version each time you open Settings. Your data stays on your account."
        },
    )
}
