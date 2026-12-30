package com.kiosk.launcher.update

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.diagnostics.DiagnosticRingBuffer
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Downloads a published APK into `cacheDir/updates/` and hands it to Android's package installer.
 *
 * Two paths, in order:
 *  1. A [PackageInstaller] session backed by manifest-registered [UpdateInstallReceiver].
 *  2. The standard install prompt via FileProvider — used when the session is refused.
 *
 * Android only accepts an update signed with the same key as the installed app, so a
 * mismatched APK fails at the platform rather than being trusted here.
 */
class UpdateInstaller(context: Context) {

    sealed interface Event {
        data class Progress(
            val percent: Int,
            val bytesDownloaded: Long = 0L,
            val totalBytes: Long = 0L,
            val isPatch: Boolean = false
        ) : Event
        data object ApplyingPatch : Event
        data object FallingBackToFull : Event
        data class Failed(val reason: String) : Event
        data object ReadyToInstall : Event
        /** The system wants one confirmation tap before it will install. */
        data class NeedsUserAction(val confirmIntent: Intent? = null) : Event
        data object Installed : Event
    }

    private val appContext: Context = context.applicationContext
    private val prefs = KioskPreferences(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * Checks whether the installed base APK is eligible for a published delta patch.
     * Runs SHA-256 on the caller's thread — call off the main thread.
     */
    fun resolveApplicablePatch(
        manifest: UpdateManifest,
        installedVersionCode: Int
    ): UpdateManifest.PatchInfo? {
        if (!manifest.hasPatchCandidate(installedVersionCode)) {
            DiagnosticRingBuffer.recordEvent(
                context = appContext,
                tag = DiagnosticRingBuffer.TAG_UPDATE,
                code = "DELTA_SKIP_NO_CANDIDATE",
                message = "No delta patch listed for v$installedVersionCode -> v${manifest.versionCode} (${manifest.patches.size} patches in feed)"
            )
            return null
        }
        val appInfo = appContext.applicationInfo ?: return null
        if (!appInfo.splitSourceDirs.isNullOrEmpty()) {
            DiagnosticRingBuffer.recordEvent(
                context = appContext,
                tag = DiagnosticRingBuffer.TAG_UPDATE,
                code = "DELTA_SKIP_SPLIT_APK",
                message = "Installed app uses split APKs; falling back to full APK",
                level = "W"
            )
            return null
        }
        val basePath = appInfo.sourceDir ?: return null
        val baseFile = File(basePath)
        if (!baseFile.isFile || !baseFile.canRead()) {
            DiagnosticRingBuffer.recordEvent(
                context = appContext,
                tag = DiagnosticRingBuffer.TAG_UPDATE,
                code = "DELTA_SKIP_BASE_UNREADABLE",
                message = "Installed base APK is unreadable; falling back to full APK",
                level = "W"
            )
            return null
        }
        val baseHash = checksum(baseFile)
        if (baseHash.length != 64) return null
        val match = manifest.findPatch(installedVersionCode, baseHash)
        if (match == null) {
            DiagnosticRingBuffer.recordEvent(
                context = appContext,
                tag = DiagnosticRingBuffer.TAG_UPDATE,
                code = "DELTA_SKIP_HASH_MISMATCH",
                message = "Base APK SHA-256 did not match patch descriptor for v$installedVersionCode -> v${manifest.versionCode}",
                level = "W"
            )
        }
        return match
    }

    /** Downloads and verifies on a worker; prefers a matching delta patch and falls back to full APK. */
    fun download(
        manifest: UpdateManifest,
        fallbackApkUrl: String? = null,
        installedVersionCode: Int = 0,
        onEvent: (Event) -> Unit
    ) {
        fun emit(event: Event) = mainHandler.post { onEvent(event) }

        worker.execute {
            val target = stagedApkFile(appContext, manifest.versionCode)
            target.parentFile?.mkdirs()
            val cached = target.isFile &&
                target.length() == manifest.sizeBytes &&
                checksum(target) == manifest.sha256

            if (cached) {
                emit(Event.ReadyToInstall)
                return@execute
            }

            target.delete()
            val patch = if (installedVersionCode > 0) {
                runCatching { resolveApplicablePatch(manifest, installedVersionCode) }.getOrNull()
            } else {
                null
            }

            if (patch != null) {
                val patchedOk = tryDownloadAndApplyPatch(manifest, patch, target, ::emit)
                if (patchedOk) {
                    emit(Event.ReadyToInstall)
                    return@execute
                }
                emit(Event.FallingBackToFull)
            }

            val urls = listOfNotNull(manifest.apkUrl, fallbackApkUrl).distinct()
            var lastFailure: Throwable? = null
            var downloaded = false

            for (url in urls) {
                val failure = runCatching {
                    UpdateHttpClient().download(url, target) { percent, bytes, total ->
                        val resolvedTotal = if (total > 0L) total else manifest.sizeBytes
                        val resolvedPercent = if (percent >= 0) percent else {
                            ((bytes * 100L) / resolvedTotal).toInt().coerceIn(0, 100)
                        }
                        emit(Event.Progress(resolvedPercent, bytes, resolvedTotal, isPatch = false))
                    }
                }.exceptionOrNull()

                if (failure == null) {
                    val validFile = target.length() == manifest.sizeBytes &&
                        checksum(target) == manifest.sha256
                    if (validFile) {
                        downloaded = true
                        break
                    }
                    Log.w(TAG, "SHA-256 or size mismatch for $url")
                    lastFailure = UpdateException(FAILED_CHECKSUM)
                    target.delete()
                } else {
                    Log.w(TAG, "Update download failed from $url: ${failure.message}")
                    lastFailure = failure
                    target.delete()
                }
            }

            if (!downloaded) {
                target.delete()
                emit(Event.Failed(lastFailure?.message ?: FAILED_DOWNLOAD))
                return@execute
            }

            emit(Event.ReadyToInstall)
        }
    }

    private fun tryDownloadAndApplyPatch(
        manifest: UpdateManifest,
        patch: UpdateManifest.PatchInfo,
        target: File,
        emit: (Event) -> Unit
    ): Boolean {
        val basePath = appContext.applicationInfo?.sourceDir ?: return false
        val baseFile = File(basePath)
        val patchFile = stagedPatchFile(appContext, patch.fromVersionCode, manifest.versionCode)
        patchFile.parentFile?.mkdirs()
        return try {
            patchFile.delete()
            UpdateHttpClient().download(patch.url, patchFile) { percent, bytes, total ->
                val resolvedTotal = if (total > 0L) total else patch.sizeBytes
                val resolvedPercent = if (percent >= 0) percent else {
                    ((bytes * 100L) / resolvedTotal).toInt().coerceIn(0, 100)
                }
                emit(Event.Progress(resolvedPercent, bytes, resolvedTotal, isPatch = true))
            }
            if (patchFile.length() != patch.sizeBytes || checksum(patchFile) != patch.sha256) {
                Log.w(TAG, "Patch checksum or size mismatch for ${patch.url}; falling back to full APK")
                DiagnosticRingBuffer.recordEvent(
                    context = appContext,
                    tag = DiagnosticRingBuffer.TAG_UPDATE,
                    code = "DELTA_FALLBACK_PATCH_CHECKSUM",
                    message = "Patch size/SHA-256 mismatch for v${patch.fromVersionCode} -> v${manifest.versionCode}",
                    level = "W"
                )
                return false
            }
            emit(Event.ApplyingPatch)
            DeltaPatcher.apply(baseFile, patchFile, target, manifest.sizeBytes)
            if (target.length() != manifest.sizeBytes || checksum(target) != manifest.sha256) {
                Log.w(TAG, "Reconstructed APK failed verification; falling back to full APK")
                DiagnosticRingBuffer.recordEvent(
                    context = appContext,
                    tag = DiagnosticRingBuffer.TAG_UPDATE,
                    code = "DELTA_FALLBACK_REBUILT_CHECKSUM",
                    message = "Reconstructed APK checksum mismatch for v${patch.fromVersionCode} -> v${manifest.versionCode}",
                    level = "W"
                )
                target.delete()
                return false
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Delta patch update failed (${e.message}); falling back to full APK")
            DiagnosticRingBuffer.recordEvent(
                context = appContext,
                tag = DiagnosticRingBuffer.TAG_UPDATE,
                code = "DELTA_FALLBACK_ERROR",
                message = "Delta patch failed (${e.javaClass.simpleName}: ${e.message})",
                level = "W"
            )
            target.delete()
            false
        } finally {
            patchFile.delete()
        }
    }

    /**
     * Preferred path: installs through a package installer session whose commit status
     * is delivered to the manifest-registered, non-exported [UpdateInstallReceiver].
     */
    fun installFromSession(apk: File, onEvent: (Event) -> Unit): Boolean {
        prefs.beginUpdateInstall()
        activeCallback = { event -> mainHandler.post { onEvent(event) } }

        return runCatching {
            val installer = appContext.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(appContext.packageName)
            val sessionId = installer.createSession(params)

            installer.openSession(sessionId).use { session ->
                apk.inputStream().use { input ->
                    session.openWrite("base.apk", 0, apk.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }

                val callbackIntent = Intent(appContext, UpdateInstallReceiver::class.java).apply {
                    action = UpdateInstallReceiver.ACTION_INSTALL_STATUS
                    putExtra(UpdateInstallReceiver.EXTRA_APK_PATH, apk.absolutePath)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val pending = PendingIntent.getBroadcast(
                    appContext,
                    sessionId,
                    callbackIntent,
                    flags
                )
                session.commit(pending.intentSender)
            }
            true
        }.onFailure {
            Log.w(TAG, "PackageInstaller session failed: ${it.message}")
            activeCallback = null
            prefs.finishUpdateInstall()
        }.getOrDefault(false)
    }

    /**
     * Fallback: the standard installer UI. The admin sees Android's own "Update app?"
     * dialog; lock task is relaxed just enough for it to appear over the launcher.
     */
    fun promptUserInstall(activity: Activity, apk: File): Boolean {
        val policy = DevicePolicyHelper(activity)
        if (!canInstall(appContext)) {
            prefs.finishUpdateInstall()
            if (policy.isInLockTaskMode()) {
                prefs.grantTemporaryAdminWindow()
                policy.applyPolicy()
                policy.stopKiosk(activity)
            }
            runCatching {
                activity.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${appContext.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure {
                Log.w(TAG, "Unable to open install-unknown-apps settings: ${it.message}")
            }
            return false
        }

        val uri: Uri = runCatching {
            FileProvider.getUriForFile(appContext, "${appContext.packageName}.updates", apk)
        }.onFailure {
            Log.e(TAG, "FileProvider URI creation failed: ${it.message}")
        }.getOrElse {
            prefs.finishUpdateInstall()
            return false
        }

        prefs.beginUpdateInstall()
        policy.refreshLockTaskPackages()

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            activity.startActivity(viewIntent)
            true
        }.onFailure {
            Log.w(TAG, "ACTION_VIEW package install failed, trying fallback: ${it.message}")
        }.getOrElse {
            @Suppress("DEPRECATION")
            val installIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                data = uri
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                putExtra(Intent.EXTRA_RETURN_RESULT, true)
            }
            runCatching {
                activity.startActivity(installIntent)
                true
            }.onFailure {
                Log.e(TAG, "ACTION_INSTALL_PACKAGE fallback failed: ${it.message}")
            }.getOrElse {
                prefs.finishUpdateInstall()
                false
            }
        }
    }

    companion object {
        private const val TAG = "UpdateInstaller"
        private const val UPDATES_SUBDIR = "updates"
        private const val FAILED_DOWNLOAD = "download_failed"
        private const val FAILED_CHECKSUM = "checksum_mismatch"

        @Volatile
        private var activeCallback: ((Event) -> Unit)? = null

        internal fun dispatchCallback(event: Event): Boolean {
            val cb = activeCallback
            if (event is Event.Installed || event is Event.Failed) {
                activeCallback = null
            }
            if (cb == null) return false
            cb.invoke(event)
            return true
        }

        fun stagedApkFile(context: Context, versionCode: Int): File {
            val dir = File(context.cacheDir, UPDATES_SUBDIR)
            return File(dir, "IronclaxOS-$versionCode.apk")
        }

        fun stagedPatchFile(context: Context, fromVersionCode: Int, toVersionCode: Int): File {
            val dir = File(context.cacheDir, UPDATES_SUBDIR)
            return File(dir, "IronclaxOS-$fromVersionCode-to-$toVersionCode.patch")
        }

        fun canInstall(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.packageManager.canRequestPackageInstalls()
            } else {
                true
            }

        fun checksumResult(file: File): com.kiosk.launcher.diagnostics.AppResult<String> {
            return try {
                val digest = MessageDigest.getInstance("SHA-256")
                file.inputStream().use { stream ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        digest.update(buffer, 0, read)
                    }
                }
                com.kiosk.launcher.diagnostics.AppResult.Ok(
                    digest.digest().joinToString("") { "%02x".format(it) }
                )
            } catch (e: Exception) {
                val failure = com.kiosk.launcher.diagnostics.AppFailure(
                    code = com.kiosk.launcher.diagnostics.ErrorCode.STORAGE_FAILURE,
                    tag = com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.TAG_UPDATE,
                    message = "SHA-256 checksum failed for ${file.name}",
                    causeName = e.javaClass.simpleName
                )
                com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.recordError(failure = failure)
                com.kiosk.launcher.diagnostics.AppResult.Err(failure)
            }
        }

        fun checksum(file: File): String = checksumResult(file).getOrNull().orEmpty()

        private val worker = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "kiosk-update").apply { isDaemon = true }
        }
    }
}
