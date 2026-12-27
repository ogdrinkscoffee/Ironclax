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

    const val MAX_HTML_LENGTH = 40_000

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
    private val TAG_RE = Regex("<(/?)([a-zA-Z0-9-]+)((?:[^>\"']|\"[^\"]*\"|'[^']*')*)>")
    private val HREF_ATTR_RE = Regex(
        "\\bhref\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))",
        RegexOption.IGNORE_CASE
    )
    private val CHECKBOX_TYPE_RE = Regex(
        "\\btype\\s*=\\s*(?:\"checkbox\"|'checkbox'|checkbox)",
        RegexOption.IGNORE_CASE
    )
    private val CHECKED_ATTR_RE = Regex(
        "\\bchecked(?:\\s*=|\\s|>|/|$)",
        RegexOption.IGNORE_CASE
    )
    private val HTML_HINT_RE = Regex(
        "<(p|h[1-6]|ul|ol|li|blockquote|table|thead|tbody|tr|th|td|hr|br|strong|b|em|i|u|s|strike|del|code|pre|div|span|input|a|details|summary)(?:\\s|/?>)",
        RegexOption.IGNORE_CASE
    )
    private val BASIC_ENTITY_HINT_RE = Regex(
        "&(?:nbsp|amp|lt|gt|quot|#39|#x27|#160);",
        RegexOption.IGNORE_CASE
    )
    private val DOUBLE_ESCAPED_NBSP_RE = Regex("&amp;(nbsp|#160);", RegexOption.IGNORE_CASE)
    private val DOUBLE_ESCAPED_TEXT_ENTITY_RE = Regex(
        "&amp;(amp|quot|#0*39|#x0*27);",
        RegexOption.IGNORE_CASE
    )
    private val TAG_SPLIT_RE = Regex("(?=<)|(?<=>)")
    private val BLOCK_BREAK_RE = Regex(
        "</?(p|h[1-6]|div|li|tr|blockquote|br|hr|ul|ol|table|thead|tbody|pre|details|summary)\\b(?:[^>\"']|\"[^\"]*\"|'[^']*')*>",
        RegexOption.IGNORE_CASE
    )
    private val ORDERED_LIST_LINE_RE = Regex("^\\d+\\.\\s+(.*)$")
    private val MULTI_SPACE_RE = Regex("\\s+")
    private val INDENT_ATTR_RE = Regex(
        "\\bdata-indent\\s*=\\s*(?:\"([1-3])\"|'([1-3])'|([1-3]))(?:\\s|$)",
        RegexOption.IGNORE_CASE
    )
    private val CALLOUT_ATTR_RE = Regex(
        "\\bdata-callout\\s*=\\s*(?:\"([a-z]+)\"|'([a-z]+)'|([a-z]+))(?:\\s|$)",
        RegexOption.IGNORE_CASE
    )
    private val DETAILS_OPEN_RE = Regex("\\bopen(?:\\s*=|\\s|$)", RegexOption.IGNORE_CASE)
    private val CHECKBOX_INPUT_RE = Regex(
        "<input\\b[^>]*type\\s*=\\s*(?:\"checkbox\"|'checkbox'|checkbox)[^>]*>",
        RegexOption.IGNORE_CASE
    )
    private val CHECKLIST_P_RE = Regex(
        "<p(?:\\s+data-indent=\"([1-3])\")?>([\\s\\S]*?)</p>",
        RegexOption.IGNORE_CASE
    )
    private val HEADING_RE = Regex("<h([1-3])>([\\s\\S]*?)</h\\1>", RegexOption.IGNORE_CASE)
    private val URL_TOKEN_RE = Regex("https?://[^\\s<>\"'`]+", RegexOption.IGNORE_CASE)

    private val ALLOWED_CALLOUT_TYPES = setOf("info", "tip", "warning")

    private val ALLOWED_RICH_TAGS = setOf(
        "p", "h1", "h2", "h3", "h4", "br", "hr",
        "strong", "b", "em", "i", "u", "s", "strike", "del",
        "ul", "ol", "li", "blockquote", "code", "pre",
        "table", "thead", "tbody", "tr", "th", "td",
        "span", "div", "input", "a", "details", "summary"
    )

    private val VOID_TAGS = setOf("br", "hr", "input")

    data class ChecklistStats(val checked: Int, val total: Int)
    data class HeadingItem(val index: Int, val level: Int, val text: String)
    data class BulkResult(val html: String, val affected: Int)

    enum class ChecklistBulkAction { CHECK_ALL, UNCHECK_ALL, CLEAR_CHECKED, SINK_CHECKED }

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

    fun decodeBasicEntities(text: String): String {
        if (!text.contains('&')) return text
        var current = text
        repeat(4) {
            if (!current.contains('&')) return current
            val next = current
                .replace("&nbsp;", " ")
                .replace("&#160;", " ")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&#x27;", "'")
                .replace("&amp;", "&")
            if (next == current) return current
            current = next
        }
        return current
    }

    fun healDoubleEscapedTextSegments(html: String): String {
        if (!html.contains("&amp;", ignoreCase = true)) return html
        var current = html
        repeat(4) {
            if (!current.contains("&amp;", ignoreCase = true)) return current
            val next = TAG_SPLIT_RE.split(current).joinToString("") { part ->
                if (part.startsWith("<") && part.endsWith(">")) {
                    part
                } else {
                    val withNbsp = DOUBLE_ESCAPED_NBSP_RE.replace(part) { m -> "&${m.groupValues[1]};" }
                    DOUBLE_ESCAPED_TEXT_ENTITY_RE.replace(withNbsp) { m -> "&${m.groupValues[1]};" }
                }
            }
            if (next == current) return current
            current = next
        }
        return current
    }

    fun truncateSafeHtml(html: String, maxLength: Int = MAX_HTML_LENGTH): String {
        if (html.isEmpty() || maxLength <= 0) return ""
        if (html.length <= maxLength) return html

        var end = maxLength
        val lastOpen = html.lastIndexOf('<', end - 1)
        val lastClose = html.lastIndexOf('>', end - 1)
        if (lastOpen > lastClose) {
            end = lastOpen
        }
        val lastAmp = html.lastIndexOf('&', end - 1)
        val lastSemi = html.lastIndexOf(';', end - 1)
        if (lastAmp > lastSemi && end - lastAmp <= 12) {
            val candidate = html.substring(lastAmp, end)
            if (candidate.matches(Regex("^&[a-zA-Z0-9#]*$"))) {
                end = lastAmp
            }
        }

        val sliced = html.substring(0, end)
        val openStack = ArrayList<String>()
        for (match in TAG_RE.findAll(sliced)) {
            val slash = match.groupValues[1]
            val tag = match.groupValues[2].lowercase(Locale.ROOT)
            if (tag !in ALLOWED_RICH_TAGS || tag in VOID_TAGS) continue
            if (slash.isEmpty()) {
                openStack.add(tag)
            } else {
                val idx = openStack.lastIndexOf(tag)
                if (idx != -1) openStack.removeAt(idx)
            }
        }

        if (openStack.isEmpty()) return sliced
        val closing = buildString {
            for (i in openStack.lastIndex downTo 0) {
                append("</").append(openStack[i]).append(">")
            }
        }
        if (sliced.length + closing.length <= maxLength) return sliced + closing

        val budget = (maxLength - closing.length).coerceAtLeast(0)
        var trimmed = sliced.substring(0, budget)
        val trimOpen = trimmed.lastIndexOf('<')
        val trimClose = trimmed.lastIndexOf('>')
        if (trimOpen > trimClose) trimmed = trimmed.substring(0, trimOpen)
        val trimAmp = trimmed.lastIndexOf('&')
        val trimSemi = trimmed.lastIndexOf(';')
        if (trimAmp > trimSemi && trimmed.length - trimAmp <= 12) {
            trimmed = trimmed.substring(0, trimAmp)
        }
        return trimmed + closing
    }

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
        var cleaned = stripControlChars(rawHtml).take((maxLength * 2).coerceAtLeast(100_000))
        cleaned = cleaned.replace(HTML_COMMENT_RE, "")

        var prev: String
        do {
            prev = cleaned
            cleaned = cleaned.replace(DANGEROUS_BLOCK_TAG_RE, "")
        } while (cleaned != prev)

        cleaned = cleaned.replace(DANGEROUS_SINGLE_TAG_RE, "")

        val sanitized = TAG_RE.replace(cleaned) { match ->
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
                "p" -> {
                    val indent = INDENT_ATTR_RE.find(attrs)?.let { m ->
                        m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }
                    }
                    if (!indent.isNullOrEmpty()) "<p data-indent=\"$indent\">" else "<p>"
                }
                "div" -> {
                    val rawKind = CALLOUT_ATTR_RE.find(attrs)?.let { m ->
                        m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }
                    }?.lowercase(Locale.ROOT)
                    if (rawKind != null && rawKind in ALLOWED_CALLOUT_TYPES) {
                        "<div data-callout=\"$rawKind\">"
                    } else {
                        "<div>"
                    }
                }
                "details" -> {
                    if (DETAILS_OPEN_RE.containsMatchIn(attrs)) "<details open>" else "<details>"
                }
                else -> "<$tag>"
            }
        }
        return truncateSafeHtml(healDoubleEscapedTextSegments(sanitized), maxLength)
    }

    fun looksLikeHtml(raw: String): Boolean = HTML_HINT_RE.containsMatchIn(raw)

    /**
     * Returns safe rich HTML for the editor. Already-HTML notes are sanitized directly;
     * legacy plain-text / markdown-prefixed notes are converted cleanly with escaping.
     */
    fun ensureHtml(raw: String): String {
        if (raw.isBlank()) return ""
        return if (looksLikeHtml(raw)) {
            sanitize(raw)
        } else {
            plainTextToHtml(raw)
        }
    }

    fun plainTextToHtml(raw: String): String {
        val maybeDecoded = if (!looksLikeHtml(raw) && BASIC_ENTITY_HINT_RE.containsMatchIn(raw)) {
            decodeBasicEntities(raw)
        } else {
            raw
        }
        val normalized = stripControlChars(maybeDecoded)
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
        return truncateSafeHtml(out.toString(), MAX_HTML_LENGTH)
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
        return !lower.contains("<table") &&
            !lower.contains("<input") &&
            !lower.contains("<hr") &&
            !lower.contains("<details") &&
            !lower.contains("data-callout")
    }

    fun readingTimeMinutes(words: Int): Int {
        if (words <= 0) return 0
        return ((words + 199) / 200).coerceAtLeast(1)
    }

    fun checklistStats(rawHtml: String): ChecklistStats {
        val safe = sanitize(rawHtml)
        var total = 0
        var checked = 0
        for (m in CHECKBOX_INPUT_RE.findAll(safe)) {
            total += 1
            if (CHECKED_ATTR_RE.containsMatchIn(m.value)) checked += 1
        }
        return ChecklistStats(checked = checked, total = total)
    }

    fun extractHeadings(rawHtml: String): List<HeadingItem> {
        val safe = sanitize(rawHtml)
        val out = ArrayList<HeadingItem>()
        var idx = 0
        for (m in HEADING_RE.findAll(safe)) {
            val level = m.groupValues[1].toIntOrNull() ?: 2
            val text = toPlainText(m.groupValues[2]).trim()
            if (text.isNotEmpty()) out.add(HeadingItem(idx, level, text))
            idx += 1
        }
        return out
    }

    fun applyChecklistBulkAction(rawHtml: String, action: ChecklistBulkAction): BulkResult {
        val safe = sanitize(rawHtml)
        if (safe.isEmpty()) return BulkResult("", 0)
        when (action) {
            ChecklistBulkAction.CHECK_ALL, ChecklistBulkAction.UNCHECK_ALL -> {
                var affected = 0
                val next = CHECKBOX_INPUT_RE.replace(safe) { m ->
                    val isChecked = CHECKED_ATTR_RE.containsMatchIn(m.value)
                    if (action == ChecklistBulkAction.CHECK_ALL && !isChecked) {
                        affected += 1
                        "<input type=\"checkbox\" checked>"
                    } else if (action == ChecklistBulkAction.UNCHECK_ALL && isChecked) {
                        affected += 1
                        "<input type=\"checkbox\">"
                    } else {
                        m.value
                    }
                }
                return BulkResult(next, affected)
            }
            ChecklistBulkAction.CLEAR_CHECKED -> {
                var affected = 0
                val next = CHECKLIST_P_RE.replace(safe) { m ->
                    val cb = CHECKBOX_INPUT_RE.find(m.groupValues[2])
                    if (cb != null && CHECKED_ATTR_RE.containsMatchIn(cb.value)) {
                        affected += 1
                        ""
                    } else {
                        m.value
                    }
                }
                return BulkResult(next, affected)
            }
            ChecklistBulkAction.SINK_CHECKED -> {
                data class Seg(val isCheck: Boolean, val raw: String, val checked: Boolean)
                val segs = ArrayList<Seg>()
                var cursor = 0
                for (m in CHECKLIST_P_RE.findAll(safe)) {
                    if (m.range.first > cursor) {
                        segs.add(Seg(false, safe.substring(cursor, m.range.first), false))
                    }
                    val cb = CHECKBOX_INPUT_RE.find(m.groupValues[2])
                    if (cb != null) {
                        segs.add(Seg(true, m.value, CHECKED_ATTR_RE.containsMatchIn(cb.value)))
                    } else {
                        segs.add(Seg(false, m.value, false))
                    }
                    cursor = m.range.last + 1
                }
                if (cursor < safe.length) segs.add(Seg(false, safe.substring(cursor), false))

                var affected = 0
                val out = StringBuilder(safe.length)
                var i = 0
                while (i < segs.size) {
                    if (!segs[i].isCheck) {
                        out.append(segs[i].raw)
                        i += 1
                        continue
                    }
                    var j = i
                    while (j < segs.size && segs[j].isCheck) j += 1
                    val run = segs.subList(i, j)
                    val reordered = run.filter { !it.checked } + run.filter { it.checked }
                    for (k in run.indices) {
                        if (run[k].raw != reordered[k].raw) affected += 1
                        out.append(reordered[k].raw)
                    }
                    i = j
                }
                return BulkResult(out.toString(), affected)
            }
        }
    }

    private fun inlineToMarkdown(fragment: String): String = fragment
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<(strong|b)>([\\s\\S]*?)</\\1>", RegexOption.IGNORE_CASE), "**$2**")
        .replace(Regex("<(em|i)>([\\s\\S]*?)</\\1>", RegexOption.IGNORE_CASE), "*$2*")
        .replace(Regex("<(s|strike|del)>([\\s\\S]*?)</\\1>", RegexOption.IGNORE_CASE), "~~$2~~")
        .replace(Regex("<code>([\\s\\S]*?)</code>", RegexOption.IGNORE_CASE), "`$1`")
        .replace(Regex("<a\\s+href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE), "[$2]($1)")
        .replace(TAG_RE, "")
        .trim()

    fun toMarkdown(title: String, rawHtml: String): String {
        val safe = sanitize(rawHtml)
        val out = StringBuilder()
        val cleanTitle = title.trim()
        if (cleanTitle.isNotEmpty()) {
            out.append("# ").append(cleanTitle).append("\n\n")
        }
        var md = safe
        md = Regex(
            "<details(?:\\s+open)?>\\s*<summary>([\\s\\S]*?)</summary>([\\s\\S]*?)</details>",
            RegexOption.IGNORE_CASE
        ).replace(md) { m ->
            val sum = decodeBasicEntities(inlineToMarkdown(m.groupValues[1]))
            "\n<details><summary>$sum</summary>\n${m.groupValues[2]}\n</details>\n"
        }
        md = Regex(
            "<div\\s+data-callout=\"(info|tip|warning)\">([\\s\\S]*?)</div>",
            RegexOption.IGNORE_CASE
        ).replace(md) { m ->
            val label = when (m.groupValues[1].lowercase(Locale.ROOT)) {
                "warning" -> "Warning"
                "tip" -> "Tip"
                else -> "Note"
            }
            "\n> **$label:** ${toPlainText(m.groupValues[2])}\n"
        }
        md = Regex("<h([1-4])>([\\s\\S]*?)</h\\1>", RegexOption.IGNORE_CASE).replace(md) { m ->
            val hashes = "#".repeat(m.groupValues[1].toIntOrNull() ?: 2)
            "\n$hashes ${decodeBasicEntities(inlineToMarkdown(m.groupValues[2]))}\n"
        }
        md = md.replace(Regex("<hr\\s*/?>", RegexOption.IGNORE_CASE), "\n---\n")
        md = Regex("<blockquote>([\\s\\S]*?)</blockquote>", RegexOption.IGNORE_CASE).replace(md) { m ->
            "\n> ${decodeBasicEntities(inlineToMarkdown(m.groupValues[1]))}\n"
        }
        md = Regex("<pre>([\\s\\S]*?)</pre>", RegexOption.IGNORE_CASE).replace(md) { m ->
            "\n```\n${decodeBasicEntities(m.groupValues[1].replace(TAG_RE, ""))}\n```\n"
        }
        md = Regex("<ul>([\\s\\S]*?)</ul>", RegexOption.IGNORE_CASE).replace(md) { m ->
            val items = Regex("<li>([\\s\\S]*?)</li>", RegexOption.IGNORE_CASE).findAll(m.groupValues[1])
                .map { "- ${decodeBasicEntities(inlineToMarkdown(it.groupValues[1]))}" }
                .joinToString("\n")
            "\n$items\n"
        }
        md = Regex("<ol>([\\s\\S]*?)</ol>", RegexOption.IGNORE_CASE).replace(md) { m ->
            val items = Regex("<li>([\\s\\S]*?)</li>", RegexOption.IGNORE_CASE).findAll(m.groupValues[1])
                .mapIndexed { idx, it -> "${idx + 1}. ${decodeBasicEntities(inlineToMarkdown(it.groupValues[1]))}" }
                .joinToString("\n")
            "\n$items\n"
        }
        md = CHECKLIST_P_RE.replace(md) { m ->
            val indent = m.groupValues[1].toIntOrNull() ?: 0
            val inner = m.groupValues[2]
            val cb = CHECKBOX_INPUT_RE.find(inner)
            if (cb != null) {
                val mark = if (CHECKED_ATTR_RE.containsMatchIn(cb.value)) "x" else " "
                val pad = "  ".repeat(indent)
                val text = decodeBasicEntities(inlineToMarkdown(inner.replace(cb.value, "")))
                "\n$pad- [$mark] $text\n"
            } else {
                val text = decodeBasicEntities(inlineToMarkdown(inner))
                if (text.isNotEmpty()) "\n$text\n" else "\n"
            }
        }
        md = Regex("<tr\\b[^>]*>([\\s\\S]*?)</tr>", RegexOption.IGNORE_CASE).replace(md) { m ->
            val cells = Regex("<(th|td)\\b[^>]*>([\\s\\S]*?)</\\1>", RegexOption.IGNORE_CASE)
                .findAll(m.groupValues[1])
                .map { decodeBasicEntities(inlineToMarkdown(it.groupValues[2])).replace("|", "\\|") }
                .toList()
            if (cells.isNotEmpty()) "| ${cells.joinToString(" | ")} |\n" else ""
        }
        md = md.replace(Regex("</?(?:table|thead|tbody|span|div)[^>]*>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        if (md.isNotEmpty()) out.append(md)
        return out.toString().trim() + "\n"
    }

    fun toStandaloneHtml(title: String, rawHtml: String): String {
        val safeTitle = escapeHtml(title.trim().ifEmpty { "Untitled Note" })
        val safeBody = sanitize(rawHtml)
        return """<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>$safeTitle</title>
<style>
  body { font-family: system-ui, -apple-system, sans-serif; max-width: 720px; margin: 2.5rem auto; padding: 0 1.25rem; line-height: 1.65; color: #0f172a; background: #fff; }
  p[data-indent="1"] { padding-inline-start: 1.5rem; }
  p[data-indent="2"] { padding-inline-start: 3rem; }
  p[data-indent="3"] { padding-inline-start: 4.5rem; }
  p:has(input[type="checkbox"]:checked) span { opacity: 0.55; text-decoration: line-through; }
  div[data-callout] { padding: 0.85rem 1rem; border-radius: 10px; border: 1px solid #cbd5e1; background: #f8fafc; margin: 0.9rem 0; }
  div[data-callout="tip"] { border-color: #a7f3d0; background: #ecfdf5; }
  div[data-callout="warning"] { border-color: #fde68a; background: #fffbeb; }
  details { border: 1px solid #e2e8f0; border-radius: 10px; padding: 0.7rem 0.95rem; margin: 0.8rem 0; }
  summary { font-weight: 600; cursor: pointer; }
</style>
</head>
<body>
<h1>$safeTitle</h1>
$safeBody
</body>
</html>
"""
    }

    fun linkifyPlainText(rawText: String): String {
        if (rawText.isEmpty()) return ""
        val out = StringBuilder()
        var cursor = 0
        for (m in URL_TOKEN_RE.findAll(rawText)) {
            if (m.range.first > cursor) out.append(escapeHtml(rawText.substring(cursor, m.range.first)))
            var url = m.value
            var trailing = ""
            while (url.isNotEmpty() && url.last() in charArrayOf('.', ',', ';', ':', '!', '?', ')', ']')) {
                trailing = url.last() + trailing
                url = url.dropLast(1)
            }
            val safeHref = runCatching {
                val uri = URI(url)
                val scheme = uri.scheme?.lowercase(Locale.ROOT)
                if (scheme == "https" || scheme == "http") uri.toString() else null
            }.getOrNull()
            if (safeHref != null) {
                out.append("<a href=\"${escapeHtml(safeHref)}\" rel=\"noopener noreferrer\">${escapeHtml(url)}</a>${escapeHtml(trailing)}")
            } else {
                out.append(escapeHtml(m.value))
            }
            cursor = m.range.last + 1
        }
        if (cursor < rawText.length) out.append(escapeHtml(rawText.substring(cursor)))
        return out.toString()
    }
}
