import { decodeHtmlEntities, escapeHtml, richHtmlToPlainText, sanitizeRichHtml } from './validation.ts';

export type ChecklistBulkAction = 'checkAll' | 'uncheckAll' | 'clearChecked' | 'sinkChecked';

export interface ChecklistStats {
  checked: number;
  total: number;
}

export interface NoteHeadingItem {
  index: number;
  level: 1 | 2 | 3;
  text: string;
}

const CHECKBOX_INPUT_RE = /<input\b[^>]*type\s*=\s*(?:"checkbox"|'checkbox'|checkbox)[^>]*>/gi;
const CHECKED_ATTR_RE = /\bchecked(?:\s*=|\s|>|\/|$)/i;
const CHECKLIST_P_RE = /<p(?:\s+data-indent="([1-3])")?>([\s\S]*?)<\/p>/gi;
const HEADING_TAG_RE = /<h([1-3])>([\s\S]*?)<\/h\1>/gi;
const URL_TOKEN_RE = /https?:\/\/[^\s<>"'`]+/gi;

export function computeReadingTimeMinutes(wordCount: number): number {
  if (!Number.isFinite(wordCount) || wordCount <= 0) return 0;
  return Math.max(1, Math.ceil(wordCount / 200));
}

export function computeChecklistStats(rawHtml: string): ChecklistStats {
  const safe = sanitizeRichHtml(rawHtml);
  let total = 0;
  let checked = 0;
  CHECKBOX_INPUT_RE.lastIndex = 0;
  let m: RegExpExecArray | null;
  while ((m = CHECKBOX_INPUT_RE.exec(safe)) !== null) {
    total += 1;
    if (CHECKED_ATTR_RE.test(m[0])) checked += 1;
  }
  return { checked, total };
}

export function extractNoteHeadings(rawHtml: string): NoteHeadingItem[] {
  const safe = sanitizeRichHtml(rawHtml);
  const headings: NoteHeadingItem[] = [];
  HEADING_TAG_RE.lastIndex = 0;
  let idx = 0;
  let m: RegExpExecArray | null;
  while ((m = HEADING_TAG_RE.exec(safe)) !== null) {
    const level = Number(m[1]) as 1 | 2 | 3;
    const text = richHtmlToPlainText(m[2]).trim();
    if (text) {
      headings.push({ index: idx, level, text });
    }
    idx += 1;
  }
  return headings;
}

export function applyChecklistBulkAction(
  rawHtml: string,
  action: ChecklistBulkAction
): { html: string; affected: number } {
  const safe = sanitizeRichHtml(rawHtml);
  if (!safe) return { html: '', affected: 0 };

  if (action === 'checkAll' || action === 'uncheckAll') {
    let affected = 0;
    const next = safe.replace(CHECKBOX_INPUT_RE, (tag) => {
      const isChecked = CHECKED_ATTR_RE.test(tag);
      if (action === 'checkAll' && !isChecked) {
        affected += 1;
        return '<input type="checkbox" checked>';
      }
      if (action === 'uncheckAll' && isChecked) {
        affected += 1;
        return '<input type="checkbox">';
      }
      return tag;
    });
    return { html: next, affected };
  }

  if (action === 'clearChecked') {
    let affected = 0;
    const next = safe.replace(CHECKLIST_P_RE, (full, _indent, inner: string) => {
      const cbMatch = /<input\b[^>]*type\s*=\s*"checkbox"[^>]*>/i.exec(inner);
      if (cbMatch && CHECKED_ATTR_RE.test(cbMatch[0])) {
        affected += 1;
        return '';
      }
      return full;
    });
    return { html: next, affected };
  }

  // sinkChecked: move contiguous runs of checklist <p> rows so unchecked items stay above checked items,
  // preserving relative order and indentation within each group.
  const segments: Array<{ kind: 'check' | 'other'; raw: string; checked?: boolean }> = [];
  let cursor = 0;
  CHECKLIST_P_RE.lastIndex = 0;
  let match: RegExpExecArray | null;
  while ((match = CHECKLIST_P_RE.exec(safe)) !== null) {
    if (match.index > cursor) {
      segments.push({ kind: 'other', raw: safe.slice(cursor, match.index) });
    }
    const inner = match[2];
    const cbMatch = /<input\b[^>]*type\s*=\s*"checkbox"[^>]*>/i.exec(inner);
    if (cbMatch) {
      segments.push({
        kind: 'check',
        raw: match[0],
        checked: CHECKED_ATTR_RE.test(cbMatch[0]),
      });
    } else {
      segments.push({ kind: 'other', raw: match[0] });
    }
    cursor = match.index + match[0].length;
  }
  if (cursor < safe.length) {
    segments.push({ kind: 'other', raw: safe.slice(cursor) });
  }

  let affected = 0;
  let out = '';
  let i = 0;
  while (i < segments.length) {
    if (segments[i].kind !== 'check') {
      out += segments[i].raw;
      i += 1;
      continue;
    }
    let j = i;
    while (j < segments.length && segments[j].kind === 'check') j += 1;
    const run = segments.slice(i, j);
    const unchecked = run.filter((item) => !item.checked);
    const checked = run.filter((item) => item.checked);
    const reordered = [...unchecked, ...checked];
    for (let k = 0; k < run.length; k += 1) {
      if (run[k].raw !== reordered[k].raw) affected += 1;
      out += reordered[k].raw;
    }
    i = j;
  }
  return { html: out, affected };
}

function inlineHtmlToMarkdown(fragment: string): string {
  return fragment
    .replace(/<br\s*\/?>/gi, '\n')
    .replace(/<(strong|b)>([\s\S]*?)<\/\1>/gi, '**$2**')
    .replace(/<(em|i)>([\s\S]*?)<\/\1>/gi, '*$2*')
    .replace(/<(s|strike|del)>([\s\S]*?)<\/\1>/gi, '~~$2~~')
    .replace(/<code>([\s\S]*?)<\/code>/gi, '`$1`')
    .replace(/<a\s+href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/gi, '[$2]($1)')
    .replace(/<[^>]+>/g, '')
    .trim();
}

export function richHtmlToMarkdown(title: string, rawHtml: string): string {
  const safe = sanitizeRichHtml(rawHtml);
  const lines: string[] = [];
  const cleanTitle = title.trim();
  if (cleanTitle) {
    lines.push(`# ${cleanTitle}`, '');
  }

  let md = safe
    .replace(/<details(?:\s+open)?>\s*<summary>([\s\S]*?)<\/summary>([\s\S]*?)<\/details>/gi, (_f, sum, body) => {
      const sText = decodeHtmlEntities(inlineHtmlToMarkdown(sum));
      return `\n<details><summary>${sText}</summary>\n${body}\n</details>\n`;
    })
    .replace(/<div\s+data-callout="(info|tip|warning)">([\s\S]*?)<\/div>/gi, (_f, kind: string, body) => {
      const label = kind === 'warning' ? 'Warning' : kind === 'tip' ? 'Tip' : 'Note';
      const inner = richHtmlToPlainText(body);
      return `\n> **${label}:** ${inner}\n`;
    })
    .replace(/<h([1-4])>([\s\S]*?)<\/h\1>/gi, (_f, lvl, inner) => {
      return `\n${'#'.repeat(Number(lvl))} ${decodeHtmlEntities(inlineHtmlToMarkdown(inner))}\n`;
    })
    .replace(/<hr\s*\/?>/gi, '\n---\n')
    .replace(/<blockquote>([\s\S]*?)<\/blockquote>/gi, (_f, inner) => {
      return `\n> ${decodeHtmlEntities(inlineHtmlToMarkdown(inner))}\n`;
    })
    .replace(/<pre>([\s\S]*?)<\/pre>/gi, (_f, inner) => {
      return `\n\`\`\`\n${decodeHtmlEntities(inner.replace(/<[^>]+>/g, ''))}\n\`\`\`\n`;
    })
    .replace(/<ul>([\s\S]*?)<\/ul>/gi, (_f, inner) => {
      const items = [...inner.matchAll(/<li>([\s\S]*?)<\/li>/gi)].map(
        (m) => `- ${decodeHtmlEntities(inlineHtmlToMarkdown(m[1]))}`
      );
      return `\n${items.join('\n')}\n`;
    })
    .replace(/<ol>([\s\S]*?)<\/ol>/gi, (_f, inner) => {
      const items = [...inner.matchAll(/<li>([\s\S]*?)<\/li>/gi)].map(
        (m, idx) => `${idx + 1}. ${decodeHtmlEntities(inlineHtmlToMarkdown(m[1]))}`
      );
      return `\n${items.join('\n')}\n`;
    })
    .replace(/<p(?:\s+data-indent="([1-3])")?>([\s\S]*?)<\/p>/gi, (_f, indent, inner: string) => {
      const cbMatch = /<input\b[^>]*type="checkbox"[^>]*>/i.exec(inner);
      if (cbMatch) {
        const mark = CHECKED_ATTR_RE.test(cbMatch[0]) ? 'x' : ' ';
        const pad = indent ? '  '.repeat(Number(indent)) : '';
        const text = decodeHtmlEntities(inlineHtmlToMarkdown(inner.replace(cbMatch[0], '')));
        return `\n${pad}- [${mark}] ${text}\n`;
      }
      const text = decodeHtmlEntities(inlineHtmlToMarkdown(inner));
      return text ? `\n${text}\n` : '\n';
    });

  // Fallback strip for any leftover tables/tags
  md = md
    .replace(/<tr\b[^>]*>([\s\S]*?)<\/tr>/gi, (_f, row: string) => {
      const cells = [...row.matchAll(/<(th|td)\b[^>]*>([\s\S]*?)<\/\1>/gi)].map((m) =>
        decodeHtmlEntities(inlineHtmlToMarkdown(m[2])).replace(/\|/g, '\\|')
      );
      return cells.length ? `| ${cells.join(' | ')} |\n` : '';
    })
    .replace(/<\/?(?:table|thead|tbody|span|div)[^>]*>/gi, '')
    .replace(/\n{3,}/g, '\n\n')
    .trim();

  if (md) lines.push(md);
  return lines.join('\n').trim() + '\n';
}

export function buildStandaloneHtmlExport(title: string, rawHtml: string): string {
  const safeTitle = escapeHtml(title.trim() || 'Untitled Note');
  const safeBody = sanitizeRichHtml(rawHtml);
  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>${safeTitle}</title>
<style>
  body { font-family: system-ui, -apple-system, sans-serif; max-width: 720px; margin: 2.5rem auto; padding: 0 1.25rem; line-height: 1.65; color: #0f172a; background: #fff; }
  h1 { font-size: 1.9rem; margin: 0 0 1rem; }
  h2 { font-size: 1.35rem; margin: 1.4rem 0 0.5rem; }
  p[data-indent="1"] { padding-inline-start: 1.5rem; }
  p[data-indent="2"] { padding-inline-start: 3rem; }
  p[data-indent="3"] { padding-inline-start: 4.5rem; }
  p:has(input[type="checkbox"]:checked) span { opacity: 0.55; text-decoration: line-through; }
  div[data-callout] { padding: 0.85rem 1rem; border-radius: 10px; border: 1px solid #cbd5e1; background: #f8fafc; margin: 0.9rem 0; }
  div[data-callout="tip"] { border-color: #a7f3d0; background: #ecfdf5; }
  div[data-callout="warning"] { border-color: #fde68a; background: #fffbeb; }
  details { border: 1px solid #e2e8f0; border-radius: 10px; padding: 0.7rem 0.95rem; margin: 0.8rem 0; }
  summary { font-weight: 600; cursor: pointer; }
  blockquote { border: 1px solid #e2e8f0; background: #f8fafc; padding: 0.7rem 1rem; border-radius: 10px; margin: 0.8rem 0; }
  table { width: 100%; border-collapse: collapse; margin: 0.9rem 0; }
  th, td { border: 1px solid #cbd5e1; padding: 0.45rem 0.65rem; text-align: start; }
  th { background: #f1f5f9; }
  code { background: #f1f5f9; padding: 0.1rem 0.3rem; border-radius: 4px; font-size: 0.9em; }
  pre { background: #0f172a; color: #e2e8f0; padding: 0.8rem 1rem; border-radius: 8px; overflow-x: auto; }
  hr { border: 0; border-top: 1px solid #e2e8f0; margin: 1.2rem 0; }
</style>
</head>
<body>
<h1>${safeTitle}</h1>
${safeBody}
</body>
</html>
`;
}

/**
 * Safely wraps plain-text http(s) URLs in anchors while escaping all surrounding text
 * and stripping trailing punctuation commonly typed after a URL.
 */
export function linkifyPlainTextUrls(rawText: string): string {
  if (!rawText) return '';
  let result = '';
  let cursor = 0;
  URL_TOKEN_RE.lastIndex = 0;
  let match: RegExpExecArray | null;
  while ((match = URL_TOKEN_RE.exec(rawText)) !== null) {
    if (match.index > cursor) {
      result += escapeHtml(rawText.slice(cursor, match.index));
    }
    let url = match[0];
    let trailing = '';
    while (/[.,;:!?)\]]$/.test(url)) {
      trailing = url.slice(-1) + trailing;
      url = url.slice(0, -1);
    }
    let safeHref: string | null = null;
    try {
      const parsed = new URL(url);
      if (parsed.protocol === 'https:' || parsed.protocol === 'http:') {
        safeHref = parsed.toString();
      }
    } catch {
      safeHref = null;
    }
    if (safeHref) {
      result += `<a href="${escapeHtml(safeHref)}" rel="noopener noreferrer">${escapeHtml(url)}</a>${escapeHtml(trailing)}`;
    } else {
      result += escapeHtml(match[0]);
    }
    cursor = match.index + match[0].length;
  }
  if (cursor < rawText.length) {
    result += escapeHtml(rawText.slice(cursor));
  }
  return result;
}

export function countTextOccurrences(plainText: string, query: string): number {
  const q = query.trim();
  if (!q || !plainText) return 0;
  const hay = plainText.toLowerCase();
  const needle = q.toLowerCase();
  let count = 0;
  let pos = 0;
  while ((pos = hay.indexOf(needle, pos)) !== -1) {
    count += 1;
    pos += needle.length;
  }
  return count;
}

export function slugifyNoteFilename(title: string, ext: 'md' | 'html'): string {
  const base = title
    .toLowerCase()
    .replace(/[^a-z0-9\s-_]/g, '')
    .trim()
    .replace(/\s+/g, '-')
    .slice(0, 60);
  return `${base || 'ironclax-note'}.${ext}`;
}
