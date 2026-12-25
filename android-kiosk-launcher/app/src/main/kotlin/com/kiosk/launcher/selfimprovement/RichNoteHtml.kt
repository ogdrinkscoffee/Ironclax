package com.kiosk.launcher.selfimprovement

import java.net.URI
import java.util.Locale

/**
 * Pure rich-note HTML helper keeping Android note storage, previews, search, word count,
 * legacy plain-text upgrades, and cloud sync in full parity with the website editor.
 */
object RichNoteHtml {

    const val FONT_SANS = "sans"
    const val FONT_SERIF = "serif"
    const val FONT_MONO = "mono"

    const val SIZE_SM = "sm"
    const val SIZE_BASE = "base"
    const val SIZE_LG = "lg"
    const val SIZE_XL = "xl"

    const val MAX_HTML_LENGTH = 16_000

    val FONT_FAMILIES = listOf(FONT_SANS, FONT_SERIF, FONT_MONO)
    val FONT_SIZES = listOf(SIZE_SM, SIZE_BASE, SIZE_LG, SIZE_XL)

    private val CONTROL_CHARS_RE = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")
    private val HTML_COMMENT_RE = Regex("<!--[\\s\\S]*?-->")
    private val DANGEROUS_BLOCK_TAG_RE = Regex(
        "<(script|style|iframe|object|embed|svg|math|noscript|template|textarea|title|form)\\b[^>]*>[\\s\\S]*?</\\1\\s*>",
        RegexOption.IGNORE_CASE
    )
    private val DANGEROUS_SINGLE_TAG_RE = Regex(
        "</?(script|style|iframe|object|embed|svg|math|noscript|template|textarea|title|form|base|meta|link|img)\\b[^>]*?/?>",
        RegexOption.IGNORE_CASE
    )
    private val TAG_RE = Regex("<(/?)([a-zA-Z0-9-]+)([^>]*)>")
    private val HREF_ATTR_RE = Regex(
        "\\bhref\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))",
        RegexOption.IGNORE_CASE
    )
    private val CHECKBOX_TYPE_RE = Regex(
        "\\btype\\s*=\\s*(?:\"checkbox\"|'checkbox'|checkbox)",
        RegexOption.IGNORE_CASE
    )
    private val CHECKED_ATTR_RE = Regex(
        "\\bchecked(?:\\s*=|\\s|$)",
        RegexOption.IGNORE_CASE
    )
    private val HTML_HINT_RE = Regex(
        "<(p|h[1-4]|ul|ol|li|blockquote|table|thead|tbody|tr|th|td|hr|br|strong|b|em|i|u|s|strike|del|code|pre|div|span|input|a)(\\s|/?>)",
        RegexOption.IGNORE_CASE
    )
    private val BLOCK_BREAK_RE = Regex(
        "</?(p|h[1-6]|div|li|tr|blockquote|br|hr|ul|ol|table|thead|tbody|pre)\\b[^>]*>",
        RegexOption.IGNORE_CASE
    )
    private val ORDERED_LIST_LINE_RE = Regex("^\\d+\\.\\s+(.*)$")
    private val MULTI_SPACE_RE = Regex("\\s+")

    private val ALLOWED_RICH_TAGS = setOf(
        "p", "h1", "h2", "h3", "h4", "br", "hr",
        "strong", "b", "em", "i", "u", "s", "strike", "del",
        "ul", "ol", "li", "blockquote", "code", "pre",
        "table", "thead", "tbody", "tr", "th", "td",
        "span", "div", "input", "a"
    )

    private val VOID_TAGS = setOf("br", "hr", "input")

    fun normalizeFontFamily(raw: String?): String = when (raw?.trim()?.lowercase(Locale.ROOT)) {
        FONT_SERIF -> FONT_SERIF
        FONT_MONO -> FONT_MONO
        else -> FONT_SANS
    }

    fun normalizeFontSize(raw: String?): String = when (raw?.trim()?.lowercase(Locale.ROOT)) {
        SIZE_SM -> SIZE_SM
        SIZE_LG -> SIZE_LG
        SIZE_XL -> SIZE_XL
        "md", SIZE_BASE -> SIZE_BASE
        else -> SIZE_BASE
    }

    fun stripControlChars(input: String): String = input.replace(CONTROL_CHARS_RE, "")

    fun escapeHtml(text: String): String = buildString(text.length + 16) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    fun decodeBasicEntities(text: String): String = text
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
        .replace("&amp;", "&")

    private fun extractSafeHref(attrs: String): String? {
        val match = HREF_ATTR_RE.find(attrs) ?: return null
        val raw = stripControlChars(
            (match.groupValues[1].ifEmpty { match.groupValues[2].ifEmpty { match.groupValues[3] } }).trim()
        )
        if (raw.isEmpty()) return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        return if (scheme == "https" || scheme == "http") uri.toString() else null
    }

    /**
     * Allowlist sanitizer mirroring the website's `sanitizeRichHtml`.
     * Strips dangerous tags, event handlers, inline styles, images, and non-http(s) URIs
     * while preserving rich formatting, lists, tables, and interactive checkboxes.
     */
    fun sanitize(rawHtml: String, maxLength: Int = MAX_HTML_LENGTH): String {
        if (rawHtml.isEmpty()) return ""
        var cleaned = stripControlChars(rawHtml).take(maxLength)
        cleaned = cleaned.replace(HTML_COMMENT_RE, "")

        var prev: String
        do {
            prev = cleaned
            cleaned = cleaned.replace(DANGEROUS_BLOCK_TAG_RE, "")
        } while (cleaned != prev)

        cleaned = cleaned.replace(DANGEROUS_SINGLE_TAG_RE, "")

        return TAG_RE.replace(cleaned) { match ->
            val slash = match.groupValues[1]
            val tag = match.groupValues[2].lowercase(Locale.ROOT)
            val attrs = match.groupValues[3]
            if (tag !in ALLOWED_RICH_TAGS) return@replace ""
            if (slash.isNotEmpty()) {
                return@replace if (tag in VOID_TAGS) "" else "</$tag>"
            }
            when (tag) {
                "input" -> {
                    if (!CHECKBOX_TYPE_RE.containsMatchIn(attrs)) return@replace ""
                    if (CHECKED_ATTR_RE.containsMatchIn(attrs)) {
                        "<input type=\"checkbox\" checked>"
                    } else {
                        "<input type=\"checkbox\">"
                    }
                }
                "a" -> {
                    val safeHref = extractSafeHref(attrs)
                    if (safeHref != null) {
                        "<a href=\"${escapeHtml(safeHref)}\" rel=\"noopener noreferrer\">"
                    } else {
                        "<a>"
                    }
                }
                else -> "<$tag>"
            }
        }
    }

    fun looksLikeHtml(raw: String): Boolean = HTML_HINT_RE.containsMatchIn(raw)

    /**
     * Returns safe rich HTML for the editor. Already-HTML notes are sanitized directly;
     * legacy plain-text / markdown-prefixed notes are converted cleanly with escaping.
     */
    fun ensureHtml(raw: String): String {
        if (raw.isBlank()) return ""
        val sanitizedOrConverted = if (looksLikeHtml(raw)) {
            sanitize(raw)
        } else {
            plainTextToHtml(raw)
        }
        return sanitizedOrConverted.take(MAX_HTML_LENGTH)
    }

    fun plainTextToHtml(raw: String): String {
        val normalized = stripControlChars(raw)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        if (normalized.isBlank()) return ""

        val lines = normalized.split('\n')
        val out = StringBuilder()
        var inUl = false
        var inOl = false

        fun closeLists() {
            if (inUl) {
                out.append("</ul>")
                inUl = false
            }
            if (inOl) {
                out.append("</ol>")
                inOl = false
            }
        }

        for (line in lines) {
            val trimmedEnd = line.trimEnd()
            val trimmed = trimmedEnd.trimStart()
            when {
                trimmed.isEmpty() -> {
                    closeLists()
                }
                trimmed == "---" || trimmed == "***" -> {
                    closeLists()
                    out.append("<hr>")
                }
                trimmed.startsWith("## ") -> {
                    closeLists()
                    out.append("<h2>").append(escapeHtml(trimmed.removePrefix("## ").trim())).append("</h2>")
                }
                trimmed.startsWith("# ") -> {
                    closeLists()
                    out.append("<h1>").append(escapeHtml(trimmed.removePrefix("# ").trim())).append("</h1>")
                }
                trimmed.startsWith("[x] ") || trimmed.startsWith("[X] ") -> {
                    closeLists()
                    val item = trimmed.substring(4)
                    out.append("<p><input type=\"checkbox\" checked> <span>")
                        .append(escapeHtml(item))
                        .append("</span></p>")
                }
                trimmed.startsWith("[ ] ") -> {
                    closeLists()
                    val item = trimmed.substring(4)
                    out.append("<p><input type=\"checkbox\"> <span>")
                        .append(escapeHtml(item))
                        .append("</span></p>")
                }
                trimmed == "[ ]" -> {
                    closeLists()
                    out.append("<p><input type=\"checkbox\"> <span></span></p>")
                }
                trimmed.startsWith("> ") -> {
                    closeLists()
                    out.append("<blockquote>").append(escapeHtml(trimmed.removePrefix("> "))).append("</blockquote>")
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed == "-" -> {
                    if (inOl) {
                        out.append("</ol>")
                        inOl = false
                    }
                    if (!inUl) {
                        out.append("<ul>")
                        inUl = true
                    }
                    val item = if (trimmed == "-") "" else trimmed.substring(2)
                    out.append("<li>").append(escapeHtml(item)).append("</li>")
                }
                ORDERED_LIST_LINE_RE.matches(trimmed) -> {
                    if (inUl) {
                        out.append("</ul>")
                        inUl = false
                    }
                    if (!inOl) {
                        out.append("<ol>")
                        inOl = true
                    }
                    val item = ORDERED_LIST_LINE_RE.find(trimmed)?.groupValues?.get(1).orEmpty()
                    out.append("<li>").append(escapeHtml(item)).append("</li>")
                }
                else -> {
                    closeLists()
                    out.append("<p>").append(escapeHtml(trimmedEnd)).append("</p>")
                }
            }
        }
        closeLists()
        return out.toString().take(MAX_HTML_LENGTH)
    }

    fun toPlainText(raw: String): String {
        if (raw.isEmpty()) return ""
        var cleaned = stripControlChars(raw)
        cleaned = cleaned.replace(HTML_COMMENT_RE, "")
        var prev: String
        do {
            prev = cleaned
            cleaned = cleaned.replace(DANGEROUS_BLOCK_TAG_RE, " ")
        } while (cleaned != prev)
        val withBreaks = BLOCK_BREAK_RE.replace(cleaned, " ")
        val withoutTags = TAG_RE.replace(withBreaks, "")
        val decoded = decodeBasicEntities(withoutTags)
        return MULTI_SPACE_RE.replace(decoded, " ").trim()
    }

    fun extractSnippet(raw: String, maxLen: Int = 140): String {
        val plain = toPlainText(raw)
        if (plain.isEmpty()) return ""
        return if (plain.length > maxLen) plain.take(maxLen).trimEnd() + "…" else plain
    }

    fun wordCount(raw: String): Int {
        val plain = toPlainText(raw)
        if (plain.isEmpty()) return 0
        return plain.split(MULTI_SPACE_RE).count { it.isNotEmpty() }
    }

    fun isEmptyContent(raw: String): Boolean {
        if (raw.isBlank()) return true
        if (toPlainText(raw).isNotEmpty()) return false
        val lower = raw.lowercase(Locale.ROOT)
        return !lower.contains("<table") && !lower.contains("<input") && !lower.contains("<hr")
    }
}
