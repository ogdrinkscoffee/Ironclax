package com.kiosk.launcher.diagnostics

import android.content.Context
import android.util.Log
import com.kiosk.launcher.data.AtomicFileStore
import com.kiosk.launcher.data.SecurePrefCipher
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * Local bounded AES-256-GCM encrypted diagnostic ring buffer with strict allowlisted logcat tags.
 *
 * Guarantees:
 * - Zero secrets, PINs, OAuth tokens, passwords, or email addresses written to disk or logcat.
 * - Fixed max entry count ([MAX_ENTRIES]) and rotated file cap so storage never grows unbounded.
 * - Off-main-thread atomic writes via [AtomicFileStore] (temp-file + fsync + rename).
 */
object DiagnosticRingBuffer {

    const val TAG_CORE = "IronclaxCore"
    const val TAG_SYNC = "IronclaxSync"
    const val TAG_UPDATE = "IronclaxUpdate"
    const val TAG_CRYPTO = "IronclaxCrypto"
    const val TAG_STORAGE = "IronclaxStorage"
    const val TAG_POLICY = "IronclaxPolicy"
    const val TAG_ASSETS = "IronclaxAssets"
    const val TAG_AUDIO = "IronclaxAudio"

    val ALLOWLISTED_TAGS: Set<String> = setOf(
        TAG_CORE,
        TAG_SYNC,
        TAG_UPDATE,
        TAG_CRYPTO,
        TAG_STORAGE,
        TAG_POLICY,
        TAG_ASSETS,
        TAG_AUDIO
    )

    private const val DIR_NAME = "diagnostics"
    private const val RING_FILE_NAME = "ring_buffer_v1.enc"
    private const val MAX_ENTRIES = 250
    private const val MAX_MESSAGE_CHARS = 220

    private val REDACT_REGEX = Regex(
        """(?i)(token|password|pin|secret|apikey|api_key|authorization|bearer|email|cookie)=([^\s,;]+)"""
    )
    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")

    private val lock = Any()
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ironclax-diag-ring").apply { isDaemon = true }
    }

    @Volatile
    private var appContextRef: Context? = null

    fun init(context: Context) {
        appContextRef = context.applicationContext
    }

    fun recordError(
        context: Context? = appContextRef,
        failure: AppFailure
    ) {
        val safeTag = sanitizeTag(failure.tag)
        val safeMessage = redact(failure.message)
        val line = buildString {
            append(failure.code.name)
            failure.httpStatus?.let { append(" http=").append(it) }
            failure.correlationId?.takeIf { it.isNotBlank() }?.let {
                append(" cid=").append(it.take(36))
            }
            append(" retry=").append(failure.retryable)
            append(" :: ").append(safeMessage)
        }
        Log.w(safeTag, line)
        enqueueRecord(
            context = context,
            level = "W",
            tag = safeTag,
            code = failure.code.name,
            message = safeMessage,
            retryable = failure.retryable,
            httpStatus = failure.httpStatus,
            correlationId = failure.correlationId
        )
    }

    fun recordEvent(
        context: Context? = appContextRef,
        tag: String,
        code: String,
        message: String,
        level: String = "I"
    ) {
        val safeTag = sanitizeTag(tag)
        val safeMessage = redact(message)
        val safeCode = code.trim().uppercase().take(40).ifEmpty { "EVENT" }
        if (level == "E") {
            Log.e(safeTag, "$safeCode :: $safeMessage")
        } else if (level == "W") {
            Log.w(safeTag, "$safeCode :: $safeMessage")
        } else {
            Log.i(safeTag, "$safeCode :: $safeMessage")
        }
        enqueueRecord(
            context = context,
            level = level.take(1),
            tag = safeTag,
            code = safeCode,
            message = safeMessage,
            retryable = false,
            httpStatus = null,
            correlationId = null
        )
    }

    /**
     * Reads and decrypts the current ring buffer snapshot off the caller's convenience
     * (callers should invoke from a background thread).
     */
    fun readSnapshot(context: Context): AppResult<List<JSONObject>> {
        val file = ringFile(context)
        if (!file.exists()) return AppResult.Ok(emptyList())
        return synchronized(lock) {
            val read = AtomicFileStore.readText(file, TAG_STORAGE)
            if (read is AppResult.Err) return@synchronized read
            val encrypted = (read as AppResult.Ok).value
            if (encrypted.isBlank()) return@synchronized AppResult.Ok(emptyList())
            val decrypted = SecurePrefCipher.decryptStrict(encrypted)
            val rawJson = when (decrypted) {
                is AppResult.Ok -> decrypted.value
                is AppResult.Err -> {
                    Log.w(TAG_CRYPTO, "CRYPTO_FAILURE :: ring buffer decrypt failed")
                    return@synchronized decrypted
                }
            }
            try {
                val arr = JSONArray(rawJson)
                val out = ArrayList<JSONObject>(arr.length())
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { out.add(it) }
                }
                AppResult.Ok(out)
            } catch (e: Exception) {
                AppResult.Err(
                    AppFailure(
                        code = ErrorCode.SCHEMA_MISMATCH,
                        tag = TAG_STORAGE,
                        message = "Corrupt diagnostic ring buffer JSON",
                        causeName = e.javaClass.simpleName
                    )
                )
            }
        }
    }

    private fun enqueueRecord(
        context: Context?,
        level: String,
        tag: String,
        code: String,
        message: String,
        retryable: Boolean,
        httpStatus: Int?,
        correlationId: String?
    ) {
        val ctx = context?.applicationContext ?: appContextRef ?: return
        val entry = JSONObject()
            .put("ts", System.currentTimeMillis())
            .put("lvl", level)
            .put("tag", tag)
            .put("code", code)
            .put("msg", message)
            .put("retry", retryable)
        if (httpStatus != null) entry.put("http", httpStatus)
        if (!correlationId.isNullOrBlank()) entry.put("cid", correlationId.take(36))

        ioExecutor.execute {
            appendLocked(ctx, entry)
        }
    }

    private fun appendLocked(context: Context, entry: JSONObject) {
        synchronized(lock) {
            val file = ringFile(context)
            val current = JSONArray()
            if (file.exists()) {
                val existing = AtomicFileStore.readText(file, TAG_STORAGE)
                if (existing is AppResult.Ok && existing.value.isNotBlank()) {
                    val decrypted = SecurePrefCipher.decryptStrict(existing.value)
                    if (decrypted is AppResult.Ok) {
                        try {
                            val parsed = JSONArray(decrypted.value)
                            val start = (parsed.length() - (MAX_ENTRIES - 1)).coerceAtLeast(0)
                            for (i in start until parsed.length()) {
                                parsed.optJSONObject(i)?.let { current.put(it) }
                            }
                        } catch (e: Exception) {
                            Log.w(TAG_STORAGE, "SCHEMA_MISMATCH :: rotating corrupt ring buffer (${e.javaClass.simpleName})")
                        }
                    } else {
                        Log.w(TAG_CRYPTO, "CRYPTO_FAILURE :: rotating unreadable ring buffer")
                    }
                }
            }
            current.put(entry)
            val plaintext = current.toString()
            val encrypted = SecurePrefCipher.encryptStrict(plaintext)
            if (encrypted is AppResult.Ok) {
                val writeRes = AtomicFileStore.writeTextAtomic(
                    target = file,
                    content = encrypted.value,
                    tag = TAG_STORAGE,
                    createBackup = false
                )
                if (writeRes is AppResult.Err) {
                    Log.w(TAG_STORAGE, "STORAGE_FAILURE :: ring buffer persist failed: ${writeRes.failure.causeName}")
                }
            } else {
                val err = (encrypted as AppResult.Err).failure
                Log.w(TAG_CRYPTO, "CRYPTO_FAILURE :: refusing plaintext ring buffer write (${err.causeName})")
            }
        }
    }

    fun sanitizeTag(tag: String): String =
        if (ALLOWLISTED_TAGS.contains(tag)) tag else TAG_CORE

    fun redact(input: String): String {
        if (input.isBlank()) return ""
        return input
            .replace(REDACT_REGEX) { "${it.groupValues[1]}=[REDACTED]" }
            .replace(EMAIL_REGEX, "[REDACTED_EMAIL]")
            .replace("\n", " ")
            .replace("\r", " ")
            .trim()
            .take(MAX_MESSAGE_CHARS)
    }

    private fun ringFile(context: Context): File =
        File(File(context.noBackupFilesDir, DIR_NAME), RING_FILE_NAME)
}
