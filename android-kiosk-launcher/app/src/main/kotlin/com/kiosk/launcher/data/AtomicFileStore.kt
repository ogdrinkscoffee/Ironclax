package com.kiosk.launcher.data

import com.kiosk.launcher.diagnostics.AppFailure
import com.kiosk.launcher.diagnostics.AppResult
import com.kiosk.launcher.diagnostics.DiagnosticRingBuffer
import com.kiosk.launcher.diagnostics.ErrorCode
import java.io.File
import java.io.FileOutputStream

/**
 * Crash-safe local persistence helper:
 * - Writes to a sibling `.tmp` file, flushes + `fsync`s the descriptor, then atomically renames.
 * - Optional pre-overwrite snapshot backup rotated to [MAX_BACKUPS_PER_FILE].
 * - Never swallows I/O exceptions; returns explicit [AppResult] outcomes.
 */
object AtomicFileStore {

    private const val MAX_BACKUPS_PER_FILE = 5

    fun readText(file: File, tag: String = DiagnosticRingBuffer.TAG_STORAGE): AppResult<String> {
        if (!file.exists()) {
            return AppResult.Ok("")
        }
        return try {
            AppResult.Ok(file.readText(Charsets.UTF_8))
        } catch (e: Exception) {
            AppResult.Err(
                AppFailure(
                    code = ErrorCode.STORAGE_FAILURE,
                    tag = tag,
                    message = "Failed reading ${file.name}",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }

    fun writeTextAtomic(
        target: File,
        content: String,
        tag: String = DiagnosticRingBuffer.TAG_STORAGE,
        createBackup: Boolean = true,
        backupDir: File? = null
    ): AppResult<File> {
        return try {
            val parent = target.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                return AppResult.Err(
                    AppFailure(
                        code = ErrorCode.STORAGE_FAILURE,
                        tag = tag,
                        message = "Failed creating directory ${parent.name}"
                    )
                )
            }

            if (createBackup && target.exists() && target.length() > 0L) {
                val backupRes = createSnapshotBackup(target, backupDir ?: File(target.parentFile, "backups"), tag)
                if (backupRes is AppResult.Err) {
                    return backupRes
                }
            }

            val tmp = File(target.parentFile, "${target.name}.${System.nanoTime()}.tmp")
            try {
                FileOutputStream(tmp).use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                    out.fd.sync()
                }
                if (!tmp.renameTo(target)) {
                    // Fallback copy+delete only when filesystem rejects cross-inode rename
                    if (target.exists() && !target.delete()) {
                        return AppResult.Err(
                            AppFailure(
                                code = ErrorCode.STORAGE_FAILURE,
                                tag = tag,
                                message = "Atomic replace failed for ${target.name}"
                            )
                        )
                    }
                    if (!tmp.renameTo(target)) {
                        return AppResult.Err(
                            AppFailure(
                                code = ErrorCode.STORAGE_FAILURE,
                                tag = tag,
                                message = "Temp rename failed for ${target.name}"
                            )
                        )
                    }
                }
                AppResult.Ok(target)
            } finally {
                if (tmp.exists()) {
                    tmp.delete()
                }
            }
        } catch (e: Exception) {
            AppResult.Err(
                AppFailure(
                    code = ErrorCode.STORAGE_FAILURE,
                    tag = tag,
                    message = "Atomic write failed for ${target.name}",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }

    fun createSnapshotBackup(
        source: File,
        backupDir: File,
        tag: String = DiagnosticRingBuffer.TAG_STORAGE,
        label: String = "pre_overwrite"
    ): AppResult<File> {
        return try {
            if (!backupDir.exists() && !backupDir.mkdirs()) {
                return AppResult.Err(
                    AppFailure(
                        code = ErrorCode.STORAGE_FAILURE,
                        tag = tag,
                        message = "Failed creating backup directory"
                    )
                )
            }
            val safeLabel = label.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32)
            val backupFile = File(backupDir, "${source.name}.${safeLabel}.${System.currentTimeMillis()}.bak")
            FileOutputStream(backupFile).use { out ->
                source.inputStream().use { input ->
                    input.copyTo(out)
                }
                out.flush()
                out.fd.sync()
            }
            pruneBackups(backupDir, source.name)
            AppResult.Ok(backupFile)
        } catch (e: Exception) {
            AppResult.Err(
                AppFailure(
                    code = ErrorCode.STORAGE_FAILURE,
                    tag = tag,
                    message = "Snapshot backup failed for ${source.name}",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }

    private fun pruneBackups(backupDir: File, sourcePrefix: String) {
        val matching = backupDir.listFiles { file ->
            file.isFile && file.name.startsWith("$sourcePrefix.") && file.name.endsWith(".bak")
        }?.sortedByDescending { it.lastModified() } ?: return
        if (matching.size > MAX_BACKUPS_PER_FILE) {
            matching.drop(MAX_BACKUPS_PER_FILE).forEach { it.delete() }
        }
    }
}
