package com.kiosk.launcher.update

import com.kiosk.launcher.diagnostics.DiagnosticRingBuffer
import com.kiosk.launcher.diagnostics.ErrorCode
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.util.concurrent.ThreadLocalRandom

/**
 * Hardened HTTPS fetch for the update feed:
 * - Distinct connect timeout, read timeout, and total call deadline.
 * - Bounded retry with jitter on transient network/5xx errors only.
 * - Manual HTTPS-only redirect following (max 5 hops).
 * - Atomic temp-file + fsync + rename for APK downloads.
 */
internal class UpdateHttpClient {

    fun fetchText(
        url: String,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = DEFAULT_READ_TIMEOUT_MS,
        callTimeoutMs: Long = DEFAULT_TEXT_CALL_TIMEOUT_MS
    ): String {
        val deadlineNs = System.nanoTime() + callTimeoutMs * 1_000_000L
        var lastError: Exception? = null
        for (attempt in 1..MAX_FETCH_ATTEMPTS) {
            if (System.nanoTime() >= deadlineNs) {
                throw UpdateException(
                    message = "call_timeout",
                    code = ErrorCode.TRANSPORT_TIMEOUT,
                    retryable = true
                )
            }
            try {
                val connection = openFollowingHttpsRedirects(
                    initialUrl = url,
                    connectTimeoutMs = connectTimeoutMs,
                    readTimeoutMs = readTimeoutMs,
                    deadlineNs = deadlineNs
                )
                return connection.use { conn ->
                    val status = conn.responseCode
                    if (status !in 200..299) {
                        val retryable = status == 429 || status in 500..599
                        throw UpdateException(
                            message = "http_$status",
                            code = ErrorCode.HTTP_FAILURE,
                            httpStatus = status,
                            retryable = retryable
                        )
                    }
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                }
            } catch (e: UpdateException) {
                lastError = e
                if (!e.retryable || attempt >= MAX_FETCH_ATTEMPTS) throw e
            } catch (e: SocketTimeoutException) {
                lastError = UpdateException(
                    message = "read_timeout",
                    code = ErrorCode.TRANSPORT_TIMEOUT,
                    retryable = true,
                    cause = e
                )
                if (attempt >= MAX_FETCH_ATTEMPTS) throw lastError
            } catch (e: Exception) {
                lastError = e
                if (attempt >= MAX_FETCH_ATTEMPTS) throw e
            }
            sleepJittered(attempt, deadlineNs)
        }
        throw lastError ?: UpdateException("network_error", ErrorCode.TRANSPORT_TIMEOUT, retryable = true)
    }

    /** Streams the body to a sibling temp file, fsyncs, then atomically renames to [target]. */
    fun download(
        url: String,
        target: File,
        onProgress: (percent: Int, bytesDownloaded: Long, totalBytes: Long) -> Unit
    ) {
        val deadlineNs = System.nanoTime() + DEFAULT_DOWNLOAD_CALL_TIMEOUT_MS * 1_000_000L
        val parent = target.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw UpdateException("storage_mkdir_failed", ErrorCode.STORAGE_FAILURE)
        }
        val tmp = File(target.parentFile, "${target.name}.${System.nanoTime()}.part")
        try {
            val connection = openFollowingHttpsRedirects(
                initialUrl = url,
                connectTimeoutMs = DEFAULT_CONNECT_TIMEOUT_MS,
                readTimeoutMs = DEFAULT_DOWNLOAD_READ_TIMEOUT_MS,
                deadlineNs = deadlineNs
            )
            connection.use { conn ->
                val status = conn.responseCode
                if (status !in 200..299) {
                    throw UpdateException(
                        message = "http_$status",
                        code = ErrorCode.HTTP_FAILURE,
                        httpStatus = status,
                        retryable = status == 429 || status in 500..599
                    )
                }
                val total = conn.contentLengthLong
                var written = 0L
                var lastPercent = -1
                var lastEmitBytes = 0L

                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (System.nanoTime() >= deadlineNs) {
                                throw UpdateException(
                                    message = "download_call_timeout",
                                    code = ErrorCode.TRANSPORT_TIMEOUT,
                                    retryable = true
                                )
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            written += read
                            if (total > 0) {
                                val percent = ((written * 100) / total).toInt().coerceIn(0, 100)
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress(percent, written, total)
                                }
                            } else if (written - lastEmitBytes >= 128 * 1024) {
                                lastEmitBytes = written
                                onProgress(-1, written, -1L)
                            }
                        }
                        output.flush()
                        output.fd.sync()
                    }
                }
                if (total > 0 && lastPercent < 100) {
                    onProgress(100, written, total)
                }
            }
            if (target.exists() && !target.delete()) {
                throw UpdateException("atomic_replace_failed", ErrorCode.STORAGE_FAILURE)
            }
            if (!tmp.renameTo(target)) {
                throw UpdateException("atomic_rename_failed", ErrorCode.STORAGE_FAILURE)
            }
        } finally {
            if (tmp.exists()) {
                tmp.delete()
            }
        }
    }

    private fun openFollowingHttpsRedirects(
        initialUrl: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        deadlineNs: Long
    ): HttpURLConnection {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECT_HOPS) {
            if (System.nanoTime() >= deadlineNs) {
                throw UpdateException("call_timeout", ErrorCode.TRANSPORT_TIMEOUT, retryable = true)
            }
            if (!currentUrl.startsWith("https://", ignoreCase = true)) {
                throw UpdateException("insecure_url", ErrorCode.SCHEMA_MISMATCH)
            }
            val parsed = try {
                URI(currentUrl)
            } catch (e: Exception) {
                android.util.Log.w(TAG, "SCHEMA_MISMATCH :: invalid update URL")
                throw UpdateException("invalid_url", ErrorCode.SCHEMA_MISMATCH, cause = e)
            }
            if (parsed.scheme?.equals("https", ignoreCase = true) != true || parsed.host.isNullOrBlank()) {
                throw UpdateException("insecure_url", ErrorCode.SCHEMA_MISMATCH)
            }

            val remainingMs = ((deadlineNs - System.nanoTime()) / 1_000_000L).coerceAtLeast(1_000L)
            val connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = minOf(connectTimeoutMs.toLong(), remainingMs).toInt()
                readTimeout = minOf(readTimeoutMs.toLong(), remainingMs).toInt()
                instanceFollowRedirects = false
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Cache-Control", "no-cache")
            }

            val code = try {
                connection.responseCode
            } catch (e: Exception) {
                connection.disconnect()
                throw e
            }

            if (code in REDIRECT_CODES) {
                val location = connection.getHeaderField("Location")?.trim().orEmpty()
                connection.disconnect()
                if (location.isEmpty()) {
                    throw UpdateException("empty_redirect", ErrorCode.HTTP_FAILURE, httpStatus = code)
                }
                val resolved = try {
                    parsed.resolve(location).toString()
                } catch (e: Exception) {
                    android.util.Log.w(TAG, "SCHEMA_MISMATCH :: invalid redirect target")
                    throw UpdateException("invalid_redirect", ErrorCode.SCHEMA_MISMATCH, cause = e)
                }
                if (!resolved.startsWith("https://", ignoreCase = true)) {
                    throw UpdateException("insecure_redirect", ErrorCode.SCHEMA_MISMATCH)
                }
                currentUrl = resolved
                continue
            }

            if (!connection.url.protocol.equals("https", ignoreCase = true)) {
                connection.disconnect()
                throw UpdateException("insecure_redirect", ErrorCode.SCHEMA_MISMATCH)
            }
            return connection
        }
        throw UpdateException("too_many_redirects", ErrorCode.HTTP_FAILURE)
    }

    private fun sleepJittered(attempt: Int, deadlineNs: Long) {
        val base = 600L * (1L shl (attempt - 1))
        val jittered = (base * ThreadLocalRandom.current().nextDouble(0.8, 1.2)).toLong()
        val remainingMs = ((deadlineNs - System.nanoTime()) / 1_000_000L)
        if (remainingMs <= jittered) return
        try {
            Thread.sleep(jittered)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private companion object {
        const val TAG = DiagnosticRingBuffer.TAG_UPDATE
        const val MAX_REDIRECT_HOPS = 5
        const val MAX_FETCH_ATTEMPTS = 3
        const val DEFAULT_CONNECT_TIMEOUT_MS = 10_000
        const val DEFAULT_READ_TIMEOUT_MS = 20_000
        const val DEFAULT_DOWNLOAD_READ_TIMEOUT_MS = 30_000
        const val DEFAULT_TEXT_CALL_TIMEOUT_MS = 45_000L
        const val DEFAULT_DOWNLOAD_CALL_TIMEOUT_MS = 180_000L
        val REDIRECT_CODES = setOf(
            HttpURLConnection.HTTP_MOVED_PERM,
            HttpURLConnection.HTTP_MOVED_TEMP,
            HttpURLConnection.HTTP_SEE_OTHER,
            307,
            308
        )
    }
}

internal class UpdateException(
    message: String,
    val code: ErrorCode = ErrorCode.UNEXPECTED,
    val httpStatus: Int? = null,
    val retryable: Boolean = false,
    cause: Throwable? = null
) : Exception(message, cause)

private inline fun <T> HttpURLConnection.use(block: (HttpURLConnection) -> T): T =
    try {
        block(this)
    } finally {
        disconnect()
    }
