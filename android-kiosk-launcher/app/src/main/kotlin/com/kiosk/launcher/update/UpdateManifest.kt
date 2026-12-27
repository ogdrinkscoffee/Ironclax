package com.kiosk.launcher.update

import android.util.Log
import org.json.JSONObject
import java.net.URI

/**
 * What the website publishes next to the APK: enough for an installed copy to decide
 * whether it is out of date and to verify what it downloads.
 *
 * `sha256` is required — an update that cannot be verified is refused, so a half-written
 * or substituted file can never be installed over a working kiosk.
 */
data class UpdateManifest(
    val versionName: String,
    val versionCode: Int,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val notes: String? = null,
    val patches: List<PatchInfo> = emptyList()
) {

    /** Verified binary delta patch from one specific previous release APK to this build. */
    data class PatchInfo(
        val fromVersionCode: Int,
        val fromSha256: String,
        val url: String,
        val sha256: String,
        val sizeBytes: Long
    )

    /** Only a strictly higher version code is an update; re-signing the same one is not. */
    fun isNewerThan(installedVersionCode: Int): Boolean = versionCode > installedVersionCode

    /** Finds a worthwhile patch whose source versionCode and SHA-256 match the installed APK. */
    fun findPatch(
        fromVersionCode: Int,
        fromSha256: String,
        maxRatio: Double = MAX_PATCH_RATIO
    ): PatchInfo? {
        val normalized = fromSha256.trim().lowercase()
        if (fromVersionCode <= 0 || normalized.length != 64) return null
        return patches.firstOrNull { patch ->
            patch.fromVersionCode == fromVersionCode &&
                patch.fromSha256 == normalized &&
                patch.sizeBytes > 0L &&
                patch.sizeBytes < sizeBytes * maxRatio
        }
    }

    /** True when the feed lists at least one candidate patch for [fromVersionCode]. */
    fun hasPatchCandidate(fromVersionCode: Int, maxRatio: Double = MAX_PATCH_RATIO): Boolean =
        fromVersionCode > 0 && patches.any { patch ->
            patch.fromVersionCode == fromVersionCode &&
                patch.sizeBytes > 0L &&
                patch.sizeBytes < sizeBytes * maxRatio
        }

    companion object {
        private const val TAG = "UpdateManifest"
        const val MAX_PATCH_RATIO = 0.8

        /**
         * Returns null instead of throwing: the feed is remote input and a malformed
         * document should read as "no update", not as a crash in Admin.
         */
        fun parse(json: String): UpdateManifest? = parse(json, null)

        fun parse(json: String, feedUrl: String?): UpdateManifest? = runCatching {
            val root = JSONObject(json)
            val versionName = root.optString("version").trim()
            val versionCode = root.optInt("versionCode", 0)
            val rawApkUrl = root.optString("apkUrl").trim()
            val apkUrl = resolveApkUrl(rawApkUrl, feedUrl)
            val sha256 = root.optString("sha256").trim().lowercase()
            val sizeBytes = root.optLong("sizeBytes", 0L)
            val notes = root.optString("notes", "").trim().takeIf { it.isNotEmpty() }
            val patches = parsePatches(root.optJSONArray("patches"), feedUrl, versionCode, sizeBytes)

            when {
                versionName.isBlank() -> null
                versionCode <= 0 -> null
                !apkUrl.startsWith("https://") -> null
                !isValidSha256(sha256) -> null
                sizeBytes <= 0L -> null
                else -> UpdateManifest(versionName, versionCode, apkUrl, sha256, sizeBytes, notes, patches)
            }
        }.onFailure {
            Log.w(TAG, "Malformed update manifest: ${it.message}")
        }.getOrNull()

        private fun isValidSha256(value: String): Boolean =
            value.length == 64 && value.all { it.isDigit() || it in 'a'..'f' }

        private fun parsePatches(
            array: org.json.JSONArray?,
            feedUrl: String?,
            targetVersionCode: Int,
            targetSizeBytes: Long
        ): List<PatchInfo> {
            if (array == null || array.length() == 0) return emptyList()
            val result = mutableListOf<PatchInfo>()
            val limit = minOf(array.length(), 20)
            for (i in 0 until limit) {
                val obj = array.optJSONObject(i) ?: continue
                val fromVersionCode = obj.optInt("fromVersionCode", 0)
                val fromSha256 = obj.optString("fromSha256").trim().lowercase()
                val url = resolveApkUrl(obj.optString("url").trim(), feedUrl)
                val sha256 = obj.optString("sha256").trim().lowercase()
                val sizeBytes = obj.optLong("sizeBytes", 0L)
                if (fromVersionCode <= 0 || fromVersionCode >= targetVersionCode) continue
                if (!isValidSha256(fromSha256) || !isValidSha256(sha256)) continue
                if (!url.startsWith("https://")) continue
                if (sizeBytes <= 0L || sizeBytes >= targetSizeBytes) continue
                result += PatchInfo(fromVersionCode, fromSha256, url, sha256, sizeBytes)
            }
            return result
        }

        private fun resolveApkUrl(rawApkUrl: String, feedUrl: String?): String {
            if (rawApkUrl.isEmpty()) return ""
            if (rawApkUrl.startsWith("http://", ignoreCase = true)) return ""
            if (rawApkUrl.startsWith("https://", ignoreCase = true)) {
                return rawApkUrl
            }
            if (feedUrl.isNullOrBlank() || !feedUrl.startsWith("https://", ignoreCase = true)) {
                return ""
            }
            return runCatching { URI(feedUrl).resolve(rawApkUrl).toString() }
                .onFailure { Log.w(TAG, "Failed to resolve relative apkUrl '$rawApkUrl': ${it.message}") }
                .getOrDefault("")
                .takeIf { it.startsWith("https://", ignoreCase = true) }
                .orEmpty()
        }

        /** Accepts a feed URL or a directory URL and always yields the manifest location. */
        fun manifestUrl(feed: String): String {
            val trimmed = feed.trim()
            return when {
                trimmed.isEmpty() -> trimmed
                trimmed.endsWith(".json") -> trimmed
                trimmed.endsWith("/") -> trimmed + "latest.json"
                else -> "$trimmed/latest.json"
            }
        }

        /**
         * Expands a user-entered domain, website root, `/downloads` folder, `.json` feed, or
         * GitHub repository URL into ordered HTTPS manifest candidate URLs.
         */
        fun candidateUrls(feed: String): List<String> {
            val trimmed = feed.trim()
            if (trimmed.isEmpty()) return emptyList()
            val normalized = if (!trimmed.contains("://")) "https://$trimmed" else trimmed
            if (!normalized.startsWith("https://")) return emptyList()

            val candidates = mutableListOf<String>()
            val ghMatch = Regex("^https://github\\.com/([^/]+)/([^/]+)(?:/.*)?$").find(normalized)
            if (ghMatch != null) {
                val owner = ghMatch.groupValues[1]
                val repo = ghMatch.groupValues[2].removeSuffix(".git")
                if (normalized.endsWith("/latest.json")) {
                    candidates += normalized
                }
                candidates += "https://github.com/$owner/$repo/releases/latest/download/latest.json"
                candidates += "https://raw.githubusercontent.com/$owner/$repo/main/public/downloads/latest.json"
                candidates += "https://raw.githubusercontent.com/$owner/$repo/master/public/downloads/latest.json"
                return candidates.distinct()
            }

            if (normalized.endsWith(".json")) {
                candidates += normalized
                return candidates
            }

            val base = normalized.trimEnd('/')
            if (base.endsWith("/downloads")) {
                candidates += "$base/latest.json"
            } else {
                candidates += "$base/downloads/latest.json"
                candidates += "$base/latest.json"
            }
            return candidates.distinct()
        }

        /** Resolves `IronclaxOS.apk` next to [feedUrl] as a verified fallback when `apkUrl` 404s. */
        fun siblingApkUrl(feedUrl: String, fileName: String = "IronclaxOS.apk"): String? =
            runCatching { URI(feedUrl).resolve(fileName).toString() }
                .onFailure { Log.w(TAG, "Failed to resolve sibling APK from '$feedUrl': ${it.message}") }
                .getOrNull()
                ?.takeIf { it.startsWith("https://") }
    }
}
