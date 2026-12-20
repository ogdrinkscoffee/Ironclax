package com.kiosk.launcher.update

import android.util.Log
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Minimal HTTPS fetch for the update feed. Deliberately tiny and dependency-free: the
 * kiosk has no Google Play Services and must keep working on a bare device.
 *
 * Redirects are followed manually (max 5 hops) so every single hop is verified to stay
 * on HTTPS before sending a follow-up request.
 */
internal class UpdateHttpClient {

    fun fetchText(url: String, timeoutMs: Int = 15_000): String {
        val connection = openFollowingHttpsRedirects(url, timeoutMs)
        return connection.use { conn ->
            if (conn.responseCode !in 200..299) {
                throw UpdateException("http_${conn.responseCode}")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }

    /** Streams the body to [target], reporting progress percent and byte counts. */
    fun download(
        url: String,
        target: File,
        onProgress: (percent: Int, bytesDownloaded: Long, totalBytes: Long) -> Unit
    ) {
        val connection = openFollowingHttpsRedirects(url, timeoutMs = 30_000)
        connection.use { conn ->
            if (conn.responseCode !in 200..299) {
                throw UpdateException("http_${conn.responseCode}")
            }
            val total = conn.contentLengthLong
            var written = 0L
            var lastPercent = -1
            var lastEmitBytes = 0L

            conn.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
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
                }
            }
            if (total > 0 && lastPercent < 100) {
                onProgress(100, written, total)
            }
        }
    }

    private fun openFollowingHttpsRedirects(initialUrl: String, timeoutMs: Int): HttpURLConnection {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECT_HOPS) {
            if (!currentUrl.startsWith("https://", ignoreCase = true)) {
                throw UpdateException("insecure_url")
            }
            val parsed = runCatching { URI(currentUrl) }.getOrElse {
                Log.w(TAG, "Invalid update URL '$currentUrl': ${it.message}")
                throw UpdateException("invalid_url")
            }
            if (parsed.scheme?.equals("https", ignoreCase = true) != true || parsed.host.isNullOrBlank()) {
                throw UpdateException("insecure_url")
            }

            val connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Cache-Control", "no-cache")
            }

            val code = runCatching { connection.responseCode }.getOrElse {
                connection.disconnect()
                throw it
            }

            if (code in REDIRECT_CODES) {
                val location = connection.getHeaderField("Location")?.trim().orEmpty()
                connection.disconnect()
                if (location.isEmpty()) {
                    throw UpdateException("empty_redirect")
                }
                val resolved = runCatching { parsed.resolve(location).toString() }.getOrElse {
                    Log.w(TAG, "Invalid redirect target '$location': ${it.message}")
                    throw UpdateException("invalid_redirect")
                }
                if (!resolved.startsWith("https://", ignoreCase = true)) {
                    throw UpdateException("insecure_redirect")
                }
                currentUrl = resolved
                continue
            }

            if (!connection.url.protocol.equals("https", ignoreCase = true)) {
                connection.disconnect()
                throw UpdateException("insecure_redirect")
            }
            return connection
        }
        throw UpdateException("too_many_redirects")
    }

    private companion object {
        const val TAG = "UpdateHttpClient"
        const val MAX_REDIRECT_HOPS = 5
        val REDIRECT_CODES = setOf(
            HttpURLConnection.HTTP_MOVED_PERM,
            HttpURLConnection.HTTP_MOVED_TEMP,
            HttpURLConnection.HTTP_SEE_OTHER,
            307,
            308
        )
    }
}

internal class UpdateException(message: String) : Exception(message)

private inline fun <T> HttpURLConnection.use(block: (HttpURLConnection) -> T): T =
    try {
        block(this)
    } finally {
        disconnect()
    }
