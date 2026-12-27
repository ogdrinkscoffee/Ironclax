import assert from 'node:assert/strict';
import test from 'node:test';
import {
  applyChecklistBulkAction,
  buildStandaloneHtmlExport,
  computeChecklistStats,
  computeReadingTimeMinutes,
  countTextOccurrences,
  extractNoteHeadings,
  linkifyPlainTextUrls,
  richHtmlToMarkdown,
  slugifyNoteFilename,
} from './richNoteTools.ts';
import { sanitizeRichHtml } from './validation.ts';

test('sanitizeRichHtml preserves safe details, summary, callout, and indent while stripping XSS', () => {
  const dirty =
    '<details open onclick="evil()"><summary style="color:red">Open me</summary><div><p>Inside</p></div></details>' +
    '<div data-callout="warning" onmouseover="bad()"><p>Watch out</p></div>' +
    '<div data-callout="evil"><p>Fallback</p></div>' +
    '<p data-indent="2"><input type="checkbox" checked onclick="x()"> <span>Sub</span></p>' +
    '<p data-indent="9">Clamped</p>' +
    '<script>alert(1)</script>';
  const clean = sanitizeRichHtml(dirty);
  assert.ok(clean.includes('<details open><summary>Open me</summary><div><p>Inside</p></div></details>'));
  assert.ok(clean.includes('<div data-callout="warning"><p>Watch out</p></div>'));
  assert.ok(clean.includes('<div><p>Fallback</p></div>'));
  assert.ok(clean.includes('<p data-indent="2"><input type="checkbox" checked> <span>Sub</span></p>'));
  assert.ok(clean.includes('<p>Clamped</p>'));
  assert.ok(!clean.includes('onclick'));
  assert.ok(!clean.includes('style='));
  assert.ok(!clean.includes('<script'));
});

test('checklist stats and bulk actions handle nested runs cleanly', () => {
  const sample =
    '<h2>Morning</h2>' +
    '<p><input type="checkbox" checked> <span>Done A</span></p>' +
    '<p data-indent="1"><input type="checkbox"> <span>Open B</span></p>' +
    '<p><input type="checkbox"> <span>Open C</span></p>' +
    '<p>Note separator</p>' +
    '<p><input type="checkbox" checked> <span>Done D</span></p>';

  assert.deepEqual(computeChecklistStats(sample), { checked: 2, total: 4 });

  const sunk = applyChecklistBulkAction(sample, 'sinkChecked');
  assert.ok(sunk.affected > 0);
  const doneAIdx = sunk.html.indexOf('Done A');
  const openBIdx = sunk.html.indexOf('Open B');
  const openCIdx = sunk.html.indexOf('Open C');
  const doneDIdx = sunk.html.indexOf('Done D');
  assert.ok(openBIdx < openCIdx && openCIdx < doneAIdx);
  assert.ok(doneAIdx < doneDIdx);

  const allChecked = applyChecklistBulkAction(sample, 'checkAll');
  assert.equal(allChecked.affected, 2);
  assert.deepEqual(computeChecklistStats(allChecked.html), { checked: 4, total: 4 });

  const allUnchecked = applyChecklistBulkAction(allChecked.html, 'uncheckAll');
  assert.equal(allUnchecked.affected, 4);
  assert.deepEqual(computeChecklistStats(allUnchecked.html), { checked: 0, total: 4 });

  const cleared = applyChecklistBulkAction(sample, 'clearChecked');
  assert.equal(cleared.affected, 2);
  assert.deepEqual(computeChecklistStats(cleared.html), { checked: 0, total: 2 });
  assert.ok(cleared.html.includes('Note separator'));
});

test('reading time, heading outline, and occurrence counter compute accurately', () => {
  assert.equal(computeReadingTimeMinutes(0), 0);
  assert.equal(computeReadingTimeMinutes(120), 1);
  assert.equal(computeReadingTimeMinutes(401), 3);

  const html = '<h1>Plan</h1><p>Body</p><h2>Morning</h2><h3>Fajr</h3><h2>Evening</h2>';
  assert.deepEqual(extractNoteHeadings(html), [
    { index: 0, level: 1, text: 'Plan' },
    { index: 1, level: 2, text: 'Morning' },
    { index: 2, level: 3, text: 'Fajr' },
    { index: 3, level: 2, text: 'Evening' },
  ]);

  assert.equal(countTextOccurrences('Read daily, READ nightly, ready', 'read'), 3);
});

test('Markdown and standalone HTML exports sanitize safely and preserve structure', () => {
  const html =
    '<h2>Checklist</h2>' +
    '<p><input type="checkbox"> <span>Task 1</span></p>' +
    '<p data-indent="1"><input type="checkbox" checked> <span>Sub 1</span></p>' +
    '<div data-callout="tip"><p>Stay steady</p></div>' +
    '<details><summary>More</summary><p>Hidden</p></details>' +
    '<script>evil()</script>';

  const md = richHtmlToMarkdown('Daily Plan', html);
  assert.ok(md.includes('# Daily Plan'));
  assert.ok(md.includes('## Checklist'));
  assert.ok(md.includes('- [ ] Task 1'));
  assert.ok(md.includes('  - [x] Sub 1'));
  assert.ok(md.includes('> **Tip:** Stay steady'));
  assert.ok(!md.includes('evil()'));

  const exported = buildStandaloneHtmlExport('Daily <Plan>', html);
  assert.ok(exported.includes('<title>Daily &lt;Plan&gt;</title>'));
  assert.ok(!exported.includes('<script>evil()'));
  assert.equal(slugifyNoteFilename('Daily Plan: Friday!', 'md'), 'daily-plan-friday.md');
  assert.equal(slugifyNoteFilename('!!!', 'html'), 'ironclax-note.html');
});

test('linkifyPlainTextUrls wraps only http/https URLs and escapes surrounding text', () => {
  const out = linkifyPlainTextUrls('Visit https://example.com/a, <tag> & javascript:alert(1)');
  assert.ok(
    out.includes('<a href="https://example.com/a" rel="noopener noreferrer">https://example.com/a</a>,')
  );
  assert.ok(out.includes('&lt;tag&gt; &amp; javascript:alert(1)'));
  assert.ok(!out.includes('href="javascript:'));
});

test('sanitizeRichHtml heals multi-escaped nbsp and amp entities without unescaping lt/gt tags', () => {
  const dirty = '<p>Morning &amp;amp;nbsp; Routine &amp;amp;amp; Focus &amp;lt;script&amp;gt;x&amp;lt;/script&amp;gt;</p>';
  const clean = sanitizeRichHtml(dirty);
  assert.ok(clean.includes('&nbsp;'));
  assert.ok(!clean.includes('&amp;nbsp;'));
  assert.ok(!clean.includes('&amp;amp;'));
  assert.ok(clean.includes('&amp;lt;script&amp;gt;'));
});

