package com.kiosk.launcher.sync

import android.content.Context
import com.kiosk.launcher.data.AtomicFileStore
import com.kiosk.launcher.diagnostics.AppFailure
import com.kiosk.launcher.diagnostics.AppResult
import com.kiosk.launcher.diagnostics.DiagnosticRingBuffer
import com.kiosk.launcher.diagnostics.ErrorCode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ThreadLocalRandom
import kotlin.math.min

/**
 * Local-first sync state machine with explicit queue states, idempotency keys,
 * bounded exponential backoff with jitter, pre-overwrite snapshot backups, and
 * non-destructive conflict quarantine.
 */
enum class SyncQueueState {
    LOCAL_ONLY,
    PENDING,
    SYNCED,
    CONFLICT
}

data class SyncQueueEntry(
    val recordId: String,
    val schemaVersion: Int,
    val state: SyncQueueState,
    val localRevision: Long,
    val remoteRevision: Long,
    val idempotencyKey: String,
    val attemptCount: Int,
    val nextRetryAtMs: Long,
    val updatedAtMs: Long,
    val snapshotBackupPath: String = "",
    val lastErrorCode: String = "",
    val lastErrorMessage: String = ""
)

data class QuarantineSnapshot(
    val recordId: String,
    val quarantinedAtMs: Long,
    val localRevision: Long,
    val remoteRevision: Long,
    val reasonCode: String,
    val backupPath: String
)

object SyncQueueStore {

    const val SCHEMA_VERSION = 1
    const val RECORD_DEVICE_POLICY = "device_policy"
    const val RECORD_SELF_IMPROVEMENT = "self_improvement"

    const val MAX_RETRY_ATTEMPTS = 6
    const val BASE_BACKOFF_MS = 2_000L
    const val MAX_BACKOFF_MS = 5 * 60_000L

    private const val DIR_NAME = "sync_queue"
    private const val QUEUE_FILE_NAME = "queue_state_v1.json"
    private const val QUARANTINE_FILE_NAME = "quarantine_v1.json"
    private val lock = Any()

    /**
     * Computes bounded exponential backoff with +/-20% jitter so offline fleets never storm.
     */
    fun computeBackoffMs(attemptCount: Int): Long {
        val exp = attemptCount.coerceIn(1, 10)
        val raw = BASE_BACKOFF_MS * (1L shl (exp - 1))
        val capped = min(raw, MAX_BACKOFF_MS)
        val jitterFactor = ThreadLocalRandom.current().nextDouble(0.8, 1.2)
        return (capped * jitterFactor).toLong().coerceIn(BASE_BACKOFF_MS, MAX_BACKOFF_MS)
    }

    fun isRetryEligible(entry: SyncQueueEntry, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (entry.state == SyncQueueState.CONFLICT) return false
        if (entry.attemptCount >= MAX_RETRY_ATTEMPTS) return false
        return nowMs >= entry.nextRetryAtMs
    }

    fun loadEntries(context: Context): AppResult<Map<String, SyncQueueEntry>> = synchronized(lock) {
        val file = queueFile(context)
        if (!file.exists()) return@synchronized AppResult.Ok(emptyMap())
        val rawRes = AtomicFileStore.readText(file, DiagnosticRingBuffer.TAG_SYNC)
        if (rawRes is AppResult.Err) return@synchronized rawRes
        val raw = (rawRes as AppResult.Ok).value
        if (raw.isBlank()) return@synchronized AppResult.Ok(emptyMap())
        try {
            val arr = JSONArray(raw)
            val map = LinkedHashMap<String, SyncQueueEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val recordId = obj.optString("recordId", "").trim()
                if (recordId.isEmpty()) continue
                val stateName = obj.optString("state", SyncQueueState.LOCAL_ONLY.name)
                val state = runCatching { SyncQueueState.valueOf(stateName) }
                    .getOrDefault(SyncQueueState.LOCAL_ONLY)
                map[recordId] = SyncQueueEntry(
                    recordId = recordId,
                    schemaVersion = obj.optInt("schemaVersion", SCHEMA_VERSION),
                    state = state,
                    localRevision = obj.optLong("localRevision", 0L),
                    remoteRevision = obj.optLong("remoteRevision", 0L),
                    idempotencyKey = obj.optString("idempotencyKey", "").ifBlank { newIdempotencyKey(recordId) },
                    attemptCount = obj.optInt("attemptCount", 0).coerceAtLeast(0),
                    nextRetryAtMs = obj.optLong("nextRetryAtMs", 0L).coerceAtLeast(0L),
                    updatedAtMs = obj.optLong("updatedAtMs", 0L).coerceAtLeast(0L),
                    snapshotBackupPath = obj.optString("snapshotBackupPath", ""),
                    lastErrorCode = obj.optString("lastErrorCode", ""),
                    lastErrorMessage = obj.optString("lastErrorMessage", "")
                )
            }
            AppResult.Ok(map)
        } catch (e: Exception) {
            AppResult.Err(
                AppFailure(
                    code = ErrorCode.SCHEMA_MISMATCH,
                    tag = DiagnosticRingBuffer.TAG_SYNC,
                    message = "Corrupt sync queue JSON",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }

    fun markPending(
        context: Context,
        recordId: String,
        localRevision: Long,
        nowMs: Long = System.currentTimeMillis()
    ): AppResult<SyncQueueEntry> = synchronized(lock) {
        val current = (loadEntries(context) as? AppResult.Ok)?.value?.toMutableMap() ?: LinkedHashMap()
        val prev = current[recordId]
        val entry = SyncQueueEntry(
            recordId = recordId,
            schemaVersion = SCHEMA_VERSION,
            state = SyncQueueState.PENDING,
            localRevision = maxOf(prev?.localRevision ?: 0L, localRevision),
            remoteRevision = prev?.remoteRevision ?: 0L,
            idempotencyKey = prev?.takeIf { it.state == SyncQueueState.PENDING }?.idempotencyKey
                ?: newIdempotencyKey(recordId),
            attemptCount = prev?.attemptCount ?: 0,
            nextRetryAtMs = prev?.nextRetryAtMs ?: 0L,
            updatedAtMs = nowMs,
            snapshotBackupPath = prev?.snapshotBackupPath.orEmpty(),
            lastErrorCode = "",
            lastErrorMessage = ""
        )
        current[recordId] = entry
        persistEntries(context, current, createBackup = true).let { res ->
            if (res is AppResult.Err) res else AppResult.Ok(entry)
        }
    }

    fun markSynced(
        context: Context,
        recordId: String,
        remoteRevision: Long,
        nowMs: Long = System.currentTimeMillis()
    ): AppResult<SyncQueueEntry> = synchronized(lock) {
        val current = (loadEntries(context) as? AppResult.Ok)?.value?.toMutableMap() ?: LinkedHashMap()
        val prev = current[recordId]
        val entry = SyncQueueEntry(
            recordId = recordId,
            schemaVersion = SCHEMA_VERSION,
            state = SyncQueueState.SYNCED,
            localRevision = maxOf(prev?.localRevision ?: 0L, remoteRevision),
            remoteRevision = remoteRevision,
            idempotencyKey = newIdempotencyKey(recordId),
            attemptCount = 0,
            nextRetryAtMs = 0L,
            updatedAtMs = nowMs
        )
        current[recordId] = entry
        persistEntries(context, current, createBackup = false).let { res ->
            if (res is AppResult.Err) res else AppResult.Ok(entry)
        }
    }

    fun markTransientFailure(
        context: Context,
        recordId: String,
        failure: AppFailure,
        nowMs: Long = System.currentTimeMillis()
    ): AppResult<SyncQueueEntry> = synchronized(lock) {
        val current = (loadEntries(context) as? AppResult.Ok)?.value?.toMutableMap() ?: LinkedHashMap()
        val prev = current[recordId]
        val nextAttempt = ((prev?.attemptCount ?: 0) + 1).coerceAtMost(MAX_RETRY_ATTEMPTS)
        val backoff = computeBackoffMs(nextAttempt)
        val entry = SyncQueueEntry(
            recordId = recordId,
            schemaVersion = SCHEMA_VERSION,
            state = SyncQueueState.PENDING,
            localRevision = prev?.localRevision ?: nowMs,
            remoteRevision = prev?.remoteRevision ?: 0L,
            idempotencyKey = prev?.idempotencyKey ?: newIdempotencyKey(recordId),
            attemptCount = nextAttempt,
            nextRetryAtMs = nowMs + backoff,
            updatedAtMs = nowMs,
            snapshotBackupPath = prev?.snapshotBackupPath.orEmpty(),
            lastErrorCode = failure.code.name,
            lastErrorMessage = DiagnosticRingBuffer.redact(failure.message)
        )
        current[recordId] = entry
        persistEntries(context, current, createBackup = false).let { res ->
            if (res is AppResult.Err) res else AppResult.Ok(entry)
        }
    }

    /**
     * Writes an immutable pre-overwrite snapshot backup containing local + remote payloads,
     * halts automatic retries, and transitions the record to [SyncQueueState.CONFLICT].
     */
    fun quarantineConflict(
        context: Context,
        recordId: String,
        localRevision: Long,
        remoteRevision: Long,
        localSnapshotJson: String,
        remoteSnapshotJson: String,
        reason: AppFailure,
        nowMs: Long = System.currentTimeMillis()
    ): AppResult<QuarantineSnapshot> = synchronized(lock) {
        val dir = File(context.noBackupFilesDir, "$DIR_NAME/snapshots")
        val snapshotFile = File(dir, "${recordId}.${nowMs}.snapshot.json")
        val bundle = JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("recordId", recordId)
            .put("quarantinedAtMs", nowMs)
            .put("localRevision", localRevision)
            .put("remoteRevision", remoteRevision)
            .put("reasonCode", reason.code.name)
            .put("reasonMessage", DiagnosticRingBuffer.redact(reason.message))
            .put("localSnapshot", localSnapshotJson)
            .put("remoteSnapshot", remoteSnapshotJson)

        val writeRes = AtomicFileStore.writeTextAtomic(
            target = snapshotFile,
            content = bundle.toString(),
            tag = DiagnosticRingBuffer.TAG_SYNC,
            createBackup = false
        )
        if (writeRes is AppResult.Err) {
            return@synchronized writeRes
        }

        val current = (loadEntries(context) as? AppResult.Ok)?.value?.toMutableMap() ?: LinkedHashMap()
        val prev = current[recordId]
        current[recordId] = SyncQueueEntry(
            recordId = recordId,
            schemaVersion = SCHEMA_VERSION,
            state = SyncQueueState.CONFLICT,
            localRevision = localRevision,
            remoteRevision = remoteRevision,
            idempotencyKey = prev?.idempotencyKey ?: newIdempotencyKey(recordId),
            attemptCount = prev?.attemptCount ?: 0,
            nextRetryAtMs = Long.MAX_VALUE,
            updatedAtMs = nowMs,
            snapshotBackupPath = snapshotFile.absolutePath,
            lastErrorCode = reason.code.name,
            lastErrorMessage = DiagnosticRingBuffer.redact(reason.message)
        )
        persistEntries(context, current, createBackup = true)

        val quarantineFile = File(context.noBackupFilesDir, "$DIR_NAME/$QUARANTINE_FILE_NAME")
        val list = JSONArray()
        val existingRaw = AtomicFileStore.readText(quarantineFile, DiagnosticRingBuffer.TAG_SYNC)
        if (existingRaw is AppResult.Ok && existingRaw.value.isNotBlank()) {
            try {
                val old = JSONArray(existingRaw.value)
                val start = (old.length() - 29).coerceAtLeast(0)
                for (i in start until old.length()) {
                    old.optJSONObject(i)?.let { list.put(it) }
                }
            } catch (e: Exception) {
                DiagnosticRingBuffer.recordError(
                    context,
                    AppFailure(
                        code = ErrorCode.SCHEMA_MISMATCH,
                        tag = DiagnosticRingBuffer.TAG_SYNC,
                        message = "Rotating corrupt quarantine index",
                        causeName = e.javaClass.simpleName
                    )
                )
            }
        }
        val qEntry = QuarantineSnapshot(
            recordId = recordId,
            quarantinedAtMs = nowMs,
            localRevision = localRevision,
            remoteRevision = remoteRevision,
            reasonCode = reason.code.name,
            backupPath = snapshotFile.absolutePath
        )
        list.put(
            JSONObject()
                .put("recordId", qEntry.recordId)
                .put("quarantinedAtMs", qEntry.quarantinedAtMs)
                .put("localRevision", qEntry.localRevision)
                .put("remoteRevision", qEntry.remoteRevision)
                .put("reasonCode", qEntry.reasonCode)
                .put("backupPath", qEntry.backupPath)
        )
        AtomicFileStore.writeTextAtomic(
            target = quarantineFile,
            content = list.toString(),
            tag = DiagnosticRingBuffer.TAG_SYNC,
            createBackup = true
        )
        AppResult.Ok(qEntry)
    }

    /**
     * Writes a pre-overwrite snapshot backup before applying a strictly newer remote update.
     */
    fun backupBeforeRemoteApply(
        context: Context,
        recordId: String,
        localSnapshotJson: String,
        remoteRevision: Long,
        nowMs: Long = System.currentTimeMillis()
    ): AppResult<File> = synchronized(lock) {
        val dir = File(context.noBackupFilesDir, "$DIR_NAME/backups")
        val target = File(dir, "${recordId}_last_pre_apply.json")
        val payload = JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("recordId", recordId)
            .put("savedAtMs", nowMs)
            .put("remoteRevision", remoteRevision)
            .put("localSnapshot", localSnapshotJson)
            .toString()
        AtomicFileStore.writeTextAtomic(
            target = target,
            content = payload,
            tag = DiagnosticRingBuffer.TAG_SYNC,
            createBackup = true,
            backupDir = dir
        )
    }

    fun newIdempotencyKey(recordId: String): String =
        "${recordId.take(24)}-${UUID.randomUUID().toString().replace("-", "").take(16)}"

    private fun persistEntries(
        context: Context,
        entries: Map<String, SyncQueueEntry>,
        createBackup: Boolean
    ): AppResult<File> {
        val arr = JSONArray()
        entries.values.forEach { e ->
            arr.put(
                JSONObject()
                    .put("recordId", e.recordId)
                    .put("schemaVersion", e.schemaVersion)
                    .put("state", e.state.name)
                    .put("localRevision", e.localRevision)
                    .put("remoteRevision", e.remoteRevision)
                    .put("idempotencyKey", e.idempotencyKey)
                    .put("attemptCount", e.attemptCount)
                    .put("nextRetryAtMs", e.nextRetryAtMs)
                    .put("updatedAtMs", e.updatedAtMs)
                    .put("snapshotBackupPath", e.snapshotBackupPath)
                    .put("lastErrorCode", e.lastErrorCode)
                    .put("lastErrorMessage", e.lastErrorMessage)
            )
        }
        return AtomicFileStore.writeTextAtomic(
            target = queueFile(context),
            content = arr.toString(),
            tag = DiagnosticRingBuffer.TAG_SYNC,
            createBackup = createBackup
        )
    }

    private fun queueFile(context: Context): File =
        File(File(context.noBackupFilesDir, DIR_NAME), QUEUE_FILE_NAME)
}
