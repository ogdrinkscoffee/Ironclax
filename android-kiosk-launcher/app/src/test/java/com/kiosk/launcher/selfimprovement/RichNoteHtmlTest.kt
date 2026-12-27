package com.kiosk.launcher.selfimprovement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RichNoteHtmlTest {

    @Test
    fun sanitizePreservesRichFormattingTablesCheckboxesAndSafeLinks() {
        val raw =
            """<h1>Title</h1><p><strong>Bold</strong> <em>Italic</em> <u>Under</u> <s>Strike</s> <code>x = 1</code></p>""" +
                """<ul><li>Bullet</li></ul><ol><li>First</li></ol><blockquote>Quote</blockquote><hr>""" +
                """<p><input type="checkbox" checked="checked" onclick="evil()"> <span>Done</span></p>""" +
                """<table><thead><tr><th style="color:red">Col</th></tr></thead><tbody><tr><td>Cell</td></tr></tbody></table>""" +
                """<a href="https://example.com" onclick="bad()">Link</a>""" +
                """<a href="javascript:alert(1)">BadLink</a>""" +
                """<script>alert(1)</script><img src="x" onerror="alert(2)"><!--secret-->""" +
                """<scr<script>ipt>evil()</script></scr>"""

        val clean = RichNoteHtml.sanitize(raw)

        assertTrue(clean.contains("<h1>Title</h1>"))
        assertTrue(clean.contains("<strong>Bold</strong>"))
        assertTrue(clean.contains("<em>Italic</em>"))
        assertTrue(clean.contains("<u>Under</u>"))
        assertTrue(clean.contains("<s>Strike</s>"))
        assertTrue(clean.contains("<code>x = 1</code>"))
        assertTrue(clean.contains("<ul><li>Bullet</li></ul>"))
        assertTrue(clean.contains("<ol><li>First</li></ol>"))
        assertTrue(clean.contains("<blockquote>Quote</blockquote>"))
        assertTrue(clean.contains("<hr>"))
        assertTrue(clean.contains("<input type=\"checkbox\" checked>"))
        assertTrue(clean.contains("<table><thead><tr><th>Col</th></tr></thead><tbody><tr><td>Cell</td></tr></tbody></table>"))
        assertTrue(clean.contains("<a href=\"https://example.com\" rel=\"noopener noreferrer\">Link</a>"))
        assertFalse(clean.contains("javascript:"))
        assertFalse(clean.contains("onclick"))
        assertFalse(clean.contains("onerror"))
        assertFalse(clean.contains("style="))
        assertFalse(clean.contains("<script"))
        assertFalse(clean.contains("<img"))
        assertFalse(clean.contains("<!--"))
    }

    @Test
    fun ensureHtmlUpgradesLegacyPlainAndMarkdownTextWithEscaping() {
        val legacy = listOf(
            "# Heading",
            "## Sub <tag>",
            "- Bullet A",
            "- Bullet B",
            "1. Step one",
            "[x] Completed item",
            "[ ] Open item",
            "> Wise quote",
            "---",
            "Plain & simple"
        ).joinToString("\n")

        val html = RichNoteHtml.ensureHtml(legacy)

        assertTrue(html.contains("<h1>Heading</h1>"))
        assertTrue(html.contains("<h2>Sub &lt;tag&gt;</h2>"))
        assertTrue(html.contains("<ul><li>Bullet A</li><li>Bullet B</li></ul>"))
        assertTrue(html.contains("<ol><li>Step one</li></ol>"))
        assertTrue(html.contains("<p><input type=\"checkbox\" checked> <span>Completed item</span></p>"))
        assertTrue(html.contains("<p><input type=\"checkbox\"> <span>Open item</span></p>"))
        assertTrue(html.contains("<blockquote>Wise quote</blockquote>"))
        assertTrue(html.contains("<hr>"))
        assertTrue(html.contains("<p>Plain &amp; simple</p>"))
    }

    @Test
    fun plainTextSnippetAndWordCountStripHtmlMarkup() {
        val html = "<h2>Morning &amp; Focus</h2><p><strong>Stay</strong> calm today.</p><table><tr><td>Goal</td></tr></table>"
        assertEquals("Morning & Focus Stay calm today. Goal", RichNoteHtml.toPlainText(html))
        assertEquals(6, RichNoteHtml.wordCount(html))
        assertEquals(6, NoteHelpers.wordCount(html))
        assertTrue(RichNoteHtml.extractSnippet(html, 18).endsWith("…"))
        assertFalse(RichNoteHtml.extractSnippet(html, 180).contains("<"))
    }

    @Test
    fun typographyNormalizersMatchWebsiteSchemaAndLegacyMd() {
        assertEquals("serif", RichNoteHtml.normalizeFontFamily("SERIF"))
        assertEquals("mono", RichNoteHtml.normalizeFontFamily("mono"))
        assertEquals("sans", RichNoteHtml.normalizeFontFamily("unknown"))

        assertEquals("sm", RichNoteHtml.normalizeFontSize("sm"))
        assertEquals("base", RichNoteHtml.normalizeFontSize("md"))
        assertEquals("base", RichNoteHtml.normalizeFontSize("base"))
        assertEquals("lg", RichNoteHtml.normalizeFontSize("lg"))
        assertEquals("xl", RichNoteHtml.normalizeFontSize("XL"))
        assertEquals("base", RichNoteHtml.normalizeFontSize("invalid"))
    }

    @Test
    fun isEmptyContentKeepsCheckboxAndTableNotes() {
        assertTrue(RichNoteHtml.isEmptyContent(""))
        assertTrue(RichNoteHtml.isEmptyContent("<p><br></p>"))
        assertFalse(RichNoteHtml.isEmptyContent("<p><input type=\"checkbox\"></p>"))
        assertFalse(RichNoteHtml.isEmptyContent("<table><tr><td></td></tr></table>"))
        assertFalse(RichNoteHtml.isEmptyContent("<hr>"))
    }

    @Test
    fun healsDoubleEscapedEntitiesAndAvoidsReEscapingBareEntityText() {
        val doubleEscaped = "<p>Sunnah &amp;nbsp;Masjid &amp;amp; Commute &amp;lt;script&amp;gt;</p>"
        val healed = RichNoteHtml.ensureHtml(doubleEscaped)
        assertEquals("<p>Sunnah &nbsp;Masjid &amp; Commute &amp;lt;script&amp;gt;</p>", healed)
        assertFalse(healed.contains("<script>"))

        val bareEntities = "5:00 AM &nbsp;Fajr &amp; Quran"
        val upgraded = RichNoteHtml.ensureHtml(bareEntities)
        assertEquals("<p>5:00 AM  Fajr &amp; Quran</p>", upgraded)
    }

    @Test
    fun sanitizeTruncatesAtTagAndEntityBoundariesAndClosesOpenTags() {
        val input = "<p><strong>Hello world from Ironclax</strong></p>"
        val truncated = RichNoteHtml.sanitize(input, maxLength = 25)
        assertTrue(truncated.length <= 25)
        assertTrue(truncated.endsWith("</strong></p>"))
    }

    @Test
    fun sanitizePreservesTogglesCalloutsAndIndentWhileStrippingXss() {
        val raw = "<details open onclick=\"x()\"><summary>More</summary><div><p>Inside</p></div></details>" +
            "<div data-callout=\"tip\" style=\"color:red\"><p>Helpful</p></div>" +
            "<div data-callout=\"bogus\"><p>Plain</p></div>" +
            "<p data-indent=\"2\"><input type=\"checkbox\" checked> <span>Nested</span></p>" +
            "<p data-indent=\"9\">Out</p>"
        val clean = RichNoteHtml.sanitize(raw)
        assertTrue(clean.contains("<details open><summary>More</summary><div><p>Inside</p></div></details>"))
        assertTrue(clean.contains("<div data-callout=\"tip\"><p>Helpful</p></div>"))
        assertTrue(clean.contains("<div><p>Plain</p></div>"))
        assertTrue(clean.contains("<p data-indent=\"2\"><input type=\"checkbox\" checked> <span>Nested</span></p>"))
        assertTrue(clean.contains("<p>Out</p>"))
        assertFalse(clean.contains("onclick"))
        assertFalse(clean.contains("style="))
    }

    @Test
    fun checklistBulkActionsOutlineReadingTimeAndExportsWork() {
        val html = "<h1>Plan</h1><h2>Morning</h2>" +
            "<p><input type=\"checkbox\" checked> <span>Done</span></p>" +
            "<p data-indent=\"1\"><input type=\"checkbox\"> <span>Open</span></p>" +
            "<div data-callout=\"warning\"><p>Careful</p></div>"

        assertEquals(RichNoteHtml.ChecklistStats(1, 2), RichNoteHtml.checklistStats(html))
        assertEquals(2, RichNoteHtml.extractHeadings(html).size)
        assertEquals(1, RichNoteHtml.readingTimeMinutes(50))
        assertEquals(2, RichNoteHtml.readingTimeMinutes(250))

        val sunk = RichNoteHtml.applyChecklistBulkAction(html, RichNoteHtml.ChecklistBulkAction.SINK_CHECKED)
        assertTrue(sunk.html.indexOf("Open") < sunk.html.indexOf("Done"))

        val md = RichNoteHtml.toMarkdown("Routine", html)
        assertTrue(md.contains("# Routine"))
        assertTrue(md.contains("  - [ ] Open"))
        assertTrue(md.contains("- [x] Done"))
        assertTrue(md.contains("> **Warning:** Careful"))

        val standalone = RichNoteHtml.toStandaloneHtml("Routine <1>", html)
        assertTrue(standalone.contains("<title>Routine &lt;1&gt;</title>"))

        val linked = RichNoteHtml.linkifyPlainText("See https://example.com. javascript:alert(1)")
        assertTrue(linked.contains("<a href=\"https://example.com\" rel=\"noopener noreferrer\">https://example.com</a>."))
        assertFalse(linked.contains("href=\"javascript:"))
    }
}
