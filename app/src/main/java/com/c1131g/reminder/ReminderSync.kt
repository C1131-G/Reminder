package com.c1131g.reminder

import android.content.Context
import androidx.room.withTransaction
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.util.concurrent.TimeUnit

enum class SyncStage { WAITING, SYNCING, SYNCED, ERROR }
data class SyncState(val stage: SyncStage = SyncStage.WAITING, val lastSuccess: String? = null)

object ReminderSync {
    private val mutex = Mutex()
    private const val oneTimeName = "reminder-sync-now"
    private const val periodicName = "reminder-sync-periodic"
    private val mutableState = MutableStateFlow(SyncState())
    val state = mutableState.asStateFlow()

    fun restoreStatus(context: Context, ownerId: String) {
        val last = context.getSharedPreferences("reminder-sync", Context.MODE_PRIVATE)
            .getString("last-success-$ownerId", null)
        mutableState.value = SyncState(if (last == null) SyncStage.WAITING else SyncStage.SYNCED, last)
    }

    private suspend inline fun <reified T> loadAll(client: SupabaseClient, table: String, ownerId: String): List<T> {
        val all = mutableListOf<T>()
        var start = 0L
        do {
            val page = client.from(table).select {
                filter { eq("owner_id", ownerId) }
                order("id", Order.ASCENDING)
                range(start..start + 499)
            }.decodeList<T>()
            all.addAll(page)
            start += page.size
        } while (page.size == 500)
        return all
    }

    fun schedule(context: Context) {
        if (mutableState.value.stage != SyncStage.SYNCING) mutableState.value = mutableState.value.copy(stage = SyncStage.WAITING)
        val request = OneTimeWorkRequestBuilder<ReminderSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork(oneTimeName, ExistingWorkPolicy.REPLACE, request)
    }

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<ReminderSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(periodicName, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun stop(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(oneTimeName)
        WorkManager.getInstance(context).cancelUniqueWork(periodicName)
    }

    fun failed() {
        mutableState.value = mutableState.value.copy(stage = SyncStage.ERROR)
    }

    suspend fun sync(context: Context, ownerId: String) = mutex.withLock {
        mutableState.value = mutableState.value.copy(stage = SyncStage.SYNCING)
        val client = (context.applicationContext as ReminderApplication).supabase ?: error("Supabase is not configured")
        val db = ReminderDatabase.get(context)
        val dao = db.dao()

        val remoteBefore = loadAll<RemoteReminder>(client, "reminders", ownerId).associateBy { it.id }
        dao.pending(ownerId).forEach { local ->
            val remote = remoteBefore[local.id]
            if (remote != null && newerVersion(remote.updatedAt, local.updatedAt)) {
                db.withTransaction {
                    if (dao.find(ownerId, local.id)?.updatedAt == local.updatedAt) dao.upsert(remote.toLocal())
                }
            } else {
                client.from("reminders").upsert(local.toRemote())
                dao.markSynced(local.id, local.updatedAt)
            }
        }
        loadAll<RemoteReminder>(client, "reminders", ownerId).forEach { remote ->
                db.withTransaction {
                    val local = dao.find(ownerId, remote.id)
                    if (local == null || (!local.pending && newerVersion(remote.updatedAt, local.updatedAt))) {
                        dao.upsert(remote.toLocal())
                    }
                }
            }

        ReminderData.recordMissed(context, ownerId)

        val remoteOccurrences = loadAll<RemoteOccurrence>(client, "reminder_occurrences", ownerId).associateBy { it.id }
        dao.pendingOccurrences(ownerId).forEach { local ->
            val remote = remoteOccurrences[local.id]
            if (remote != null && newerVersion(remote.updatedAt, local.updatedAt)) {
                db.withTransaction {
                    if (dao.findOccurrence(ownerId, local.id)?.updatedAt == local.updatedAt) dao.upsertOccurrence(remote.toLocal())
                }
            } else {
                client.from("reminder_occurrences").upsert(local.toRemote())
                dao.markOccurrenceSynced(local.id, local.updatedAt)
            }
        }
        loadAll<RemoteOccurrence>(client, "reminder_occurrences", ownerId).forEach { remote ->
                db.withTransaction {
                    val local = dao.findOccurrence(ownerId, remote.id)
                    if (local == null || (!local.pending && newerVersion(remote.updatedAt, local.updatedAt))) {
                        dao.upsertOccurrence(remote.toLocal())
                    }
                }
            }

        val remoteMedia = loadAll<RemoteMedia>(client, "media_items", ownerId).associateBy { it.id }
        dao.allMedia(ownerId).filter { it.pending }.forEach { local ->
            val remote = remoteMedia[local.id]
            if (remote != null && newerVersion(remote.updatedAt, local.updatedAt)) {
                db.withTransaction {
                    if (dao.findMedia(ownerId, local.id)?.updatedAt == local.updatedAt) dao.upsertMedia(remote.toLocal())
                }
            } else {
                client.from("media_items").upsert(local.toRemote())
                dao.markMediaSynced(local.id, local.updatedAt)
            }
        }
        loadAll<RemoteMedia>(client, "media_items", ownerId).forEach { remote ->
                db.withTransaction {
                    val local = dao.findMedia(ownerId, remote.id)
                    if (local == null || (!local.pending && newerVersion(remote.updatedAt, local.updatedAt))) {
                        dao.upsertMedia(remote.toLocal())
                    }
                }
            }

        val remoteSettings = client.from("suggestion_settings").select { filter { eq("owner_id", ownerId) } }
            .decodeList<RemoteSuggestionSettings>().firstOrNull()
        val localSettings = dao.settings(ownerId)
        when {
            localSettings == null && remoteSettings != null -> db.withTransaction {
                if (dao.settings(ownerId) == null) dao.upsertSettings(remoteSettings.toLocal())
            }
            localSettings != null && localSettings.pending && (remoteSettings == null || !newerVersion(remoteSettings.updatedAt, localSettings.updatedAt)) -> {
                client.from("suggestion_settings").upsert(localSettings.toRemote())
                dao.markSettingsSynced(localSettings.ownerId, localSettings.updatedAt)
            }
            localSettings != null && remoteSettings != null && newerVersion(remoteSettings.updatedAt, localSettings.updatedAt) ->
                db.withTransaction {
                    if (dao.settings(ownerId)?.updatedAt == localSettings.updatedAt) dao.upsertSettings(remoteSettings.toLocal())
                }
        }
        val completedAt = Instant.now().toString()
        context.getSharedPreferences("reminder-sync", Context.MODE_PRIVATE).edit()
            .putString("last-success-$ownerId", completedAt).apply()
        mutableState.value = SyncState(SyncStage.SYNCED, completedAt)
        ReminderAlarms.scheduleAll(context, ReminderData.all(context, ownerId))
    }
}

class ReminderSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as ReminderApplication
        val client = app.supabase ?: return Result.failure()
        val status = withTimeoutOrNull(20_000) {
            client.auth.sessionStatus.first { it !is SessionStatus.Initializing }
        } ?: return Result.retry()
        val owner = when (status) {
            is SessionStatus.Authenticated -> status.session.user?.id ?: client.auth.currentUserOrNull()?.id
            is SessionStatus.RefreshFailure -> return Result.retry()
            is SessionStatus.NotAuthenticated -> return Result.failure()
            SessionStatus.Initializing -> return Result.retry()
        } ?: return Result.retry()
        return try {
            ReminderSync.sync(applicationContext, owner)
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            ReminderSync.failed()
            Result.retry()
        }
    }
}
