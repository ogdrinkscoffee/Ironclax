package com.kiosk.launcher.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.data.KioskPreferences

/**
 * One place for "is there a newer build, and install it". The launcher checks quietly on
 * start; Admin uses the same object for the automatic check + install button.
 */
class UpdateManager(private val context: Context) {

    sealed interface CheckOutcome {
        data class Success(val manifest: UpdateManifest, val resolvedFeedUrl: String) : CheckOutcome
        data class Error(
            val reason: String,
            val failedUrl: String? = null,
            val customFeedConfigured: Boolean = false
        ) : CheckOutcome
    }

    private val prefs = KioskPreferences(context)

    /** Build baked into whatever is installed right now. */
    fun installedVersionName(): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.recordError(
            context,
            com.kiosk.launcher.diagnostics.AppFailure(
                code = com.kiosk.launcher.diagnostics.ErrorCode.UNEXPECTED,
                tag = com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.TAG_UPDATE,
                message = "Failed reading installed versionName",
                causeName = e.javaClass.simpleName
            )
        )
        "?"
    }

    fun installedVersionCode(): Int = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
    } catch (e: Exception) {
        com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.recordError(
            context,
            com.kiosk.launcher.diagnostics.AppFailure(
                code = com.kiosk.launcher.diagnostics.ErrorCode.UNEXPECTED,
                tag = com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.TAG_UPDATE,
                message = "Failed reading installed versionCode",
                causeName = e.javaClass.simpleName
            )
        )
        0
    }

    /** Primary feed location saved in Admin, or the built-in default. */
    fun feedUrl(): String {
        val stored = prefs.updateFeedUrl
        return stored.ifBlank { context.getString(R.string.update_default_feed) }
            .let(UpdateManifest::manifestUrl)
    }

    /** Built-in update feed chain is always available without manual configuration. */
    fun hasFeed(): Boolean = feedCandidates().isNotEmpty()

    fun feedCandidates(): List<String> {
        val list = mutableListOf<String>()
        if (prefs.updateFeedUrl.isNotBlank()) {
            list.addAll(UpdateManifest.candidateUrls(prefs.updateFeedUrl))
        }
        list.add(GITHUB_RELEASES_FEED)
        list.add(GITHUB_RAW_FEED)
        list.addAll(UpdateManifest.candidateUrls(context.getString(R.string.update_default_feed)))
        return list.distinct()
    }

    /**
     * Fetches the manifest off the main thread across the candidate feed URLs.
     */
    fun check(onResult: (UpdateManifest?) -> Unit) {
        checkDetailed { outcome ->
            onResult((outcome as? CheckOutcome.Success)?.manifest)
        }
    }

    fun checkDetailed(onResult: (CheckOutcome) -> Unit) {
        val candidates = feedCandidates()
        if (candidates.isEmpty()) {
            mainHandler.post { onResult(CheckOutcome.Error("no_feed")) }
            return
        }
        val customConfigured = prefs.updateFeedUrl.isNotBlank()
        worker.execute {
            val client = UpdateHttpClient()
            var primaryError: String? = null
            var primaryFailedUrl: String? = null
            var lastError: String? = null
            var lastFailedUrl: String? = null
            var best: CheckOutcome.Success? = null

            for ((index, url) in candidates.withIndex()) {
                val bodyResult = runCatching { client.fetchText(url) }
                if (bodyResult.isFailure) {
                    val err = bodyResult.exceptionOrNull()?.message ?: "network_error"
                    if (index == 0) {
                        primaryError = err
                        primaryFailedUrl = url
                    }
                    lastError = err
                    lastFailedUrl = url
                    continue
                }
                val manifest = UpdateManifest.parse(bodyResult.getOrNull().orEmpty(), url)
                if (manifest != null) {
                    if (best == null || manifest.versionCode > best.manifest.versionCode) {
                        best = CheckOutcome.Success(manifest, url)
                    }
                    if (isUpdateAvailable(manifest)) {
                        break
                    }
                } else {
                    if (index == 0) {
                        primaryError = "invalid_manifest"
                        primaryFailedUrl = url
                    }
                    lastError = "invalid_manifest"
                    lastFailedUrl = url
                }
            }

            prefs.lastUpdateCheckMs = System.currentTimeMillis()
            val errorReason = if (customConfigured && primaryError != null) {
                primaryError
            } else {
                primaryError ?: lastError ?: "unreachable"
            }
            val failedUrl = if (customConfigured && primaryFailedUrl != null) {
                primaryFailedUrl
            } else {
                primaryFailedUrl ?: lastFailedUrl
            }
            val outcome: CheckOutcome = best ?: CheckOutcome.Error(
                reason = errorReason,
                failedUrl = failedUrl,
                customFeedConfigured = customConfigured
            )
            if (outcome is CheckOutcome.Error) {
                com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.recordError(
                    context,
                    com.kiosk.launcher.diagnostics.AppFailure(
                        code = com.kiosk.launcher.diagnostics.ErrorCode.HTTP_FAILURE,
                        tag = com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.TAG_UPDATE,
                        message = "Update check failed: ${outcome.reason}"
                    )
                )
            }
            mainHandler.post { onResult(outcome) }
        }
    }

    fun isUpdateAvailable(manifest: UpdateManifest?): Boolean =
        manifest != null && manifest.isNewerThan(installedVersionCode())

    /** The admin dismissed this exact version; the launcher should not nag about it. */
    fun isSkipped(manifest: UpdateManifest?): Boolean =
        manifest != null && prefs.skippedUpdateVersionCode == manifest.versionCode

    fun skip(manifest: UpdateManifest?) {
        manifest ?: return
        prefs.skippedUpdateVersionCode = manifest.versionCode
    }

    /** Resolves a matching delta patch off the main thread for showing accurate download size. */
    fun findApplicablePatchAsync(
        manifest: UpdateManifest,
        onResult: (UpdateManifest.PatchInfo?) -> Unit
    ) {
        val code = installedVersionCode()
        if (!manifest.hasPatchCandidate(code)) {
            onResult(null)
            return
        }
        worker.execute {
            val patch = runCatching {
                UpdateInstaller(context).resolveApplicablePatch(manifest, code)
            }.getOrNull()
            mainHandler.post { onResult(patch) }
        }
    }

    fun downloadAndInstall(
        activity: Activity,
        manifest: UpdateManifest,
        resolvedFeedUrl: String? = null,
        onEvent: (UpdateInstaller.Event) -> Unit
    ) {
        val fallbackApkUrl = resolvedFeedUrl?.let { UpdateManifest.siblingApkUrl(it) }
        val installer = UpdateInstaller(activity)
        installer.download(
            manifest = manifest,
            fallbackApkUrl = fallbackApkUrl,
            installedVersionCode = installedVersionCode(),
            onEvent = { event ->
            when (event) {
                is UpdateInstaller.Event.ReadyToInstall -> {
                    val file = UpdateInstaller.stagedApkFile(activity, manifest.versionCode)
                    val currentCode = installedVersionCode()
                    val archiveInfo = try {
                        activity.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
                    } catch (e: Exception) {
                        com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.recordError(
                            context,
                            com.kiosk.launcher.diagnostics.AppFailure(
                                code = com.kiosk.launcher.diagnostics.ErrorCode.UNEXPECTED,
                                tag = com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.TAG_UPDATE,
                                message = "Failed inspecting downloaded APK versionCode",
                                causeName = e.javaClass.simpleName
                            )
                        )
                        null
                    }
                    val archiveCode = archiveInfo?.let { info ->
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                            info.longVersionCode.toInt()
                        } else {
                            @Suppress("DEPRECATION")
                            info.versionCode
                        }
                    } ?: 0
                    val isStaleArchive = currentCode > 0 && archiveCode > 0 && archiveCode <= currentCode
                    if (isStaleArchive) {
                        val deleted = file.delete()
                        if (!deleted && file.exists()) {
                            com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.recordEvent(
                                context = context,
                                tag = com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.TAG_UPDATE,
                                code = "UPDATE_STALE_DELETE_FAILED",
                                message = "Could not remove downgraded APK ${file.name}",
                                level = "W"
                            )
                        }
                        val detail = "Downloaded APK is v${archiveInfo?.versionName ?: "?"} (code $archiveCode), " +
                            "which is not newer than installed code $currentCode."
                        com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.recordError(
                            context,
                            com.kiosk.launcher.diagnostics.AppFailure(
                                code = com.kiosk.launcher.diagnostics.ErrorCode.UNEXPECTED,
                                tag = com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.TAG_UPDATE,
                                message = detail
                            )
                        )
                        onEvent(UpdateInstaller.Event.Failed(detail))
                    } else {
                        // Mark update install active BEFORE refreshing policy so INSTALLER_PACKAGES
                        // are allowed and DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY is temporarily lifted.
                        prefs.beginUpdateInstall()
                        val policyHelper = DevicePolicyHelper(activity)
                        policyHelper.applyPolicy()

                        val sessionStarted = installer.installFromSession(file) { installEvent ->
                            if (installEvent is UpdateInstaller.Event.NeedsUserAction) {
                                val confirm = installEvent.confirmIntent
                                val launchedConfirm = confirm != null && runCatching {
                                    activity.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    true
                                }.onFailure {
                                    com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.recordError(
                                        context,
                                        com.kiosk.launcher.diagnostics.AppFailure(
                                            code = com.kiosk.launcher.diagnostics.ErrorCode.UNEXPECTED,
                                            tag = com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.TAG_UPDATE,
                                            message = "Confirm intent launch failed",
                                            causeName = it.javaClass.simpleName
                                        )
                                    )
                                }.getOrDefault(false)

                                if (launchedConfirm) {
                                    onEvent(installEvent)
                                } else if (!installer.promptUserInstall(activity, file)) {
                                    policyHelper.applyPolicy()
                                    onEvent(
                                        UpdateInstaller.Event.Failed(
                                            context.getString(R.string.update_install_permission)
                                        )
                                    )
                                } else {
                                    onEvent(installEvent)
                                }
                            } else {
                                if (installEvent is UpdateInstaller.Event.Failed || installEvent is UpdateInstaller.Event.Installed) {
                                    policyHelper.applyPolicy()
                                }
                                onEvent(installEvent)
                            }
                        }
                        if (!sessionStarted) {
                            if (!installer.promptUserInstall(activity, file)) {
                                policyHelper.applyPolicy()
                                onEvent(
                                    UpdateInstaller.Event.Failed(
                                        context.getString(R.string.update_install_permission)
                                    )
                                )
                            } else {
                                onEvent(UpdateInstaller.Event.NeedsUserAction())
                            }
                        }
                    }
                }
                else -> onEvent(event)
            }
        })
    }

    private companion object {
        const val GITHUB_RELEASES_FEED =
            "https://github.com/ogdrinkscoffee/Ironclax/releases/latest/download/latest.json"
        const val GITHUB_RAW_FEED =
            "https://raw.githubusercontent.com/ogdrinkscoffee/Ironclax/main/public/downloads/latest.json"

        val worker = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "kiosk-update-check").apply { isDaemon = true }
        }
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    }
}
