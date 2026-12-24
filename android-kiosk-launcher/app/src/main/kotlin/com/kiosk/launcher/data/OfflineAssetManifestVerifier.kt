package com.kiosk.launcher.data

import android.content.Context
import com.kiosk.launcher.diagnostics.AppFailure
import com.kiosk.launcher.diagnostics.AppResult
import com.kiosk.launcher.diagnostics.DiagnosticRingBuffer
import com.kiosk.launcher.diagnostics.ErrorCode
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Passively verifies the bundled `assets/offline_payload_manifest.json` and every listed
 * offline asset SHA-256 digest on a low-priority background thread so cold start never blocks.
 */
object OfflineAssetManifestVerifier {

    const val MANIFEST_ASSET_PATH = "offline_payload_manifest.json"

    data class VerifiedAssetReport(
        val schemaVersion: String,
        val assetCount: Int,
        val verifiedCount: Int,
        val mismatchedAssets: List<String>,
        val totalBytes: Long
    )

    private val verifiedOnce = AtomicBoolean(false)
    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ironclax-asset-verify").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    fun verifyAsyncOnce(context: Context, onComplete: ((AppResult<VerifiedAssetReport>) -> Unit)? = null) {
        if (!verifiedOnce.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        worker.execute {
            val result = verifySync(appCtx)
            when (result) {
                is AppResult.Ok -> {
                    val report = result.value
                    if (report.mismatchedAssets.isNotEmpty()) {
                        DiagnosticRingBuffer.recordError(
                            appCtx,
                            AppFailure(
                                code = ErrorCode.SCHEMA_MISMATCH,
                                tag = DiagnosticRingBuffer.TAG_ASSETS,
                                message = "Offline asset checksum mismatch count=${report.mismatchedAssets.size}"
                            )
                        )
                    } else {
                        DiagnosticRingBuffer.recordEvent(
                            appCtx,
                            tag = DiagnosticRingBuffer.TAG_ASSETS,
                            code = "ASSETS_VERIFIED",
                            message = "schema=${report.schemaVersion} assets=${report.verifiedCount}/${report.assetCount} bytes=${report.totalBytes}"
                        )
                    }
                }
                is AppResult.Err -> DiagnosticRingBuffer.recordError(appCtx, result.failure)
            }
            onComplete?.invoke(result)
        }
    }

    fun verifySync(context: Context): AppResult<VerifiedAssetReport> {
        return try {
            val manifestText = context.assets.open(MANIFEST_ASSET_PATH).bufferedReader(Charsets.UTF_8).use {
                it.readText()
            }
            val json = JSONObject(manifestText)
            val schemaVersion = json.optString("schemaVersion", "").trim()
            if (schemaVersion.isEmpty()) {
                return AppResult.Err(
                    AppFailure(
                        code = ErrorCode.SCHEMA_MISMATCH,
                        tag = DiagnosticRingBuffer.TAG_ASSETS,
                        message = "Offline manifest missing schemaVersion"
                    )
                )
            }
            val assetsArr = json.optJSONArray("assets")
                ?: return AppResult.Err(
                    AppFailure(
                        code = ErrorCode.SCHEMA_MISMATCH,
                        tag = DiagnosticRingBuffer.TAG_ASSETS,
                        message = "Offline manifest missing assets array"
                    )
                )

            var verifiedCount = 0
            var totalBytes = 0L
            val mismatches = ArrayList<String>()

            for (i in 0 until assetsArr.length()) {
                val item = assetsArr.optJSONObject(i) ?: continue
                val assetPath = item.optString("path", "").trim()
                val expectedSha = item.optString("sha256", "").trim().lowercase()
                val expectedBytes = item.optLong("sizeBytes", -1L)
                if (assetPath.isEmpty() || expectedSha.length != 64 || expectedBytes < 0L) {
                    mismatches.add(assetPath.ifEmpty { "index_$i" })
                    continue
                }
                val digestResult = sha256Asset(context, assetPath)
                if (digestResult is AppResult.Ok) {
                    val (actualSha, actualBytes) = digestResult.value
                    totalBytes += actualBytes
                    if (actualSha == expectedSha && actualBytes == expectedBytes) {
                        verifiedCount++
                    } else {
                        mismatches.add(assetPath)
                    }
                } else {
                    mismatches.add(assetPath)
                }
            }

            AppResult.Ok(
                VerifiedAssetReport(
                    schemaVersion = schemaVersion,
                    assetCount = assetsArr.length(),
                    verifiedCount = verifiedCount,
                    mismatchedAssets = mismatches,
                    totalBytes = totalBytes
                )
            )
        } catch (e: Exception) {
            AppResult.Err(
                AppFailure(
                    code = ErrorCode.SCHEMA_MISMATCH,
                    tag = DiagnosticRingBuffer.TAG_ASSETS,
                    message = "Failed verifying offline asset manifest",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }

    private fun sha256Asset(context: Context, assetPath: String): AppResult<Pair<String, Long>> {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            val buffer = ByteArray(64 * 1024)
            context.assets.open(assetPath).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                    total += read
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            AppResult.Ok(hex to total)
        } catch (e: Exception) {
            AppResult.Err(
                AppFailure(
                    code = ErrorCode.STORAGE_FAILURE,
                    tag = DiagnosticRingBuffer.TAG_ASSETS,
                    message = "Failed reading asset $assetPath",
                    causeName = e.javaClass.simpleName
                )
            )
        }
    }
}
