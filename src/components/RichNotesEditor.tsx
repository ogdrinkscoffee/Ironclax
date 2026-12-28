import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  ArrowDown,
  ArrowUp,
  Bold,
  Calendar,
  CheckSquare,
  ChevronDown,
  ChevronRight,
  ChevronUp,
  Code,
  Compass,
  Copy,
  Download,
  FileCode2,
  Heading1,
  Heading2,
  Heading3,
  IndentDecrease,
  IndentIncrease,
  Info,
  Italic,
  Lightbulb,
  List,
  ListOrdered,
  ListTree,
  Loader2,
  Maximize2,
  Minimize2,
  Minus,
  PanelLeftClose,
  PanelLeftOpen,
  Pin,
  Plus,
  Quote,
  Redo2,
  RefreshCw,
  Replace,
  Search,
  Sparkles,
  SquareCode,
  Strikethrough,
  Table,
  Tag,
  Trash2,
  Underline,
  Undo2,
  X,
} from 'lucide-react';
import { AnimatePresence, motion } from 'motion/react';
import { EASE_SETTLE } from './MotionPrimitives';
import {
  AiDailyPrompt,
  NoteFontFamily,
  NoteFontSize,
  NoteNotebook,
  RichNote,
  collectAllNoteTags,
  filterNotes,
  formatIsoDate,
  normalizeNoteTags,
} from '../utils/selfImprovementEngine';
import { useI18n } from '../i18n/LocaleProvider';
import { DEFAULT_PAGE_SIZE, paginateItems } from '../utils/pagination';
import { TURNSTILE_SITE_KEY, TurnstileChallenge } from './TurnstileChallenge';
import {
  decodeHtmlEntities,
  ensureRichHtml,
  escapeHtml,
  plainTextToRichHtml,
  richHtmlToPlainText,
  sanitizeRichHtml,
} from '../utils/validation';
import {
  ChecklistBulkAction,
  applyChecklistBulkAction,
  buildStandaloneHtmlExport,
  computeChecklistStats,
  computeReadingTimeMinutes,
  countTextOccurrences,
  extractNoteHeadings,
  linkifyPlainTextUrls,
  richHtmlToMarkdown,
  slugifyNoteFilename,
} from '../utils/richNoteTools';
import { extractApiErrorMessage } from '../shared/api/problemDetails';
import { logRecoverableError } from '../utils/safeLog';
import { SkeletonPromptCard } from './ui/Skeleton';

export interface DailyPromptContext {
  cleanStreakDays: number;
  longestCleanStreakDays: number;
  urgeVictories: number;
  todayHabitPercent: number;
  habitsCompletedToday: number;
  habitsTotal: number;
  focusSessionsToday: number;
  focusMinutesToday: number;
  whyIStarted: string;
  goals: Array<{
    title: string;
    category: string;
    progressPercent: number;
    targetDate: string;
  }>;
}

interface RichNotesEditorProps {
  notes: RichNote[];
  selectedNoteId: string | null;
  promptContext: DailyPromptContext;
  onSelectNote: (id: string) => void;
  onCreateNote: (
    notebook: NoteNotebook,
    title?: string,
    htmlContent?: string,
    tags?: string[]
  ) => void;
  onUpdateNote: (
    noteId: string,
    patch: Partial<
      Pick<RichNote, 'title' | 'notebook' | 'fontFamily' | 'fontSize' | 'htmlContent' | 'pinned' | 'tags'>
    >
  ) => void;
  onDeleteNote: (noteId: string) => void;
}

interface SlashCommandItem {
  id: string;
  label: string;
  hint: string;
  Icon: typeof Heading1;
  action: () => void;
}

type TemplateId = 'journal' | 'goals' | 'reflection' | 'routine' | 'study' | 'weekly';

const MAX_UNDO_STATES = 50;
const UNDO_TYPING_THROTTLE_MS = 700;
const URL_PRESENCE_RE = /https?:\/\/[^\s<>"'`]+/i;

const FONT_CLASS: Record<NoteFontFamily, string> = {
  sans: 'font-sans',
  serif: 'font-serif',
  mono: 'font-mono',
};

const SIZE_STYLE: Record<NoteFontSize, string> = {
  sm: '15px',
  base: '17px',
  lg: '20px',
  xl: '24px',
};

function extractPlainSnippet(html: string, maxLen = 110): string {
  const plain = richHtmlToPlainText(html);
  if (!plain) return '';
  return plain.length > maxLen ? `${plain.slice(0, maxLen).trimEnd()}…` : plain;
}

function countWords(html: string): number {
  const plain = richHtmlToPlainText(html);
  if (!plain) return 0;
  return plain.split(/\s+/).filter(Boolean).length;
}

function syncCheckboxAttributesAndReadHtml(container: HTMLElement): string {
  const checkboxes = container.querySelectorAll<HTMLInputElement>('input[type="checkbox"]');
  checkboxes.forEach((cb) => {
    if (cb.checked) {
      cb.setAttribute('checked', '');
    } else {
      cb.removeAttribute('checked');
    }
  });
  return container.innerHTML;
}

/**
 * Wraps plain-text http/https URLs strictly in text nodes outside anchors and code tags.
 */
function linkifyHtmlTextNodes(html: string): string {
  if (!URL_PRESENCE_RE.test(html)) return html;
  const parts = html.split(/(<[^>]*>)/g);
  let skipDepth = 0;
  return parts
    .map((part) => {
      if (part.startsWith('<') && part.endsWith('>')) {
        if (/^<(a|code|pre)\b/i.test(part)) skipDepth += 1;
        else if (/^<\/(a|code|pre)\s*>/i.test(part)) skipDepth = Math.max(0, skipDepth - 1);
        return part;
      }
      if (skipDepth > 0 || !URL_PRESENCE_RE.test(part)) return part;
      return linkifyPlainTextUrls(decodeHtmlEntities(part));
    })
    .join('');
}

function findDirectBlock(container: HTMLElement, node: Node | null): HTMLElement | null {
  let curr: Node | null = node;
  while (curr && curr !== container) {
    if (curr.parentElement === container && curr instanceof HTMLElement) {
      return curr;
    }
    curr = curr.parentNode;
  }
  return null;
}

function findChecklistParagraph(container: HTMLElement, node: Node | null): HTMLParagraphElement | null {
  let curr: Node | null = node;
  while (curr && curr !== container) {
    if (curr instanceof HTMLParagraphElement && curr.querySelector('input[type="checkbox"]')) {
      return curr;
    }
    curr = curr.parentNode;
  }
  return null;
}

function ensureChecklistSpan(p: HTMLParagraphElement): HTMLSpanElement {
  let span = p.querySelector<HTMLSpanElement>(':scope > span');
  if (!span) {
    span = document.createElement('span');
    const cb = p.querySelector('input[type="checkbox"]');
    const toMove: Node[] = [];
    Array.from(p.childNodes).forEach((child) => {
      if (child !== cb) toMove.push(child);
    });
    toMove.forEach((child) => span!.appendChild(child));
    p.appendChild(span);
  }
  return span;
}

function placeCaretAtStart(el: HTMLElement) {
  const sel = window.getSelection();
  if (!sel) return;
  const range = document.createRange();
  if (el.firstChild && el.firstChild.nodeType === Node.TEXT_NODE) {
    range.setStart(el.firstChild, 0);
  } else {
    range.setStart(el, 0);
  }
  range.collapse(true);
  sel.removeAllRanges();
  sel.addRange(range);
}

function placeCaretAtEnd(el: HTMLElement) {
  const sel = window.getSelection();
  if (!sel) return;
  const range = document.createRange();
  range.selectNodeContents(el);
  range.collapse(false);
  sel.removeAllRanges();
  sel.addRange(range);
}

function getIndentLevel(el: HTMLElement): number {
  const raw = Number(el.getAttribute('data-indent') ?? '0');
  if (!Number.isFinite(raw)) return 0;
  return Math.max(0, Math.min(3, Math.round(raw)));
}

function setIndentLevel(el: HTMLElement, level: number) {
  const clamped = Math.max(0, Math.min(3, level));
  if (clamped === 0) {
    el.removeAttribute('data-indent');
  } else {
    el.setAttribute('data-indent', String(clamped));
  }
}

function collectTextNodes(root: HTMLElement): Text[] {
  const nodes: Text[] = [];
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  let node: Node | null;
  while ((node = walker.nextNode()) !== null) {
    nodes.push(node as Text);
  }
  return nodes;
}

function selectOccurrenceInEditor(root: HTMLElement, query: string, targetIndex: number): boolean {
  const q = query.trim();
  if (!q) return false;
  const needle = q.toLowerCase();
  const nodes = collectTextNodes(root);
  let seen = 0;
  for (const textNode of nodes) {
    const content = textNode.nodeValue ?? '';
    const hay = content.toLowerCase();
    let from = 0;
    while (from <= hay.length - needle.length) {
      const idx = hay.indexOf(needle, from);
      if (idx === -1) break;
      if (seen === targetIndex) {
        const range = document.createRange();
        range.setStart(textNode, idx);
        range.setEnd(textNode, idx + q.length);
        const sel = window.getSelection();
        if (sel) {
          sel.removeAllRanges();
          sel.addRange(range);
        }
        const parentEl = textNode.parentElement;
        if (parentEl && typeof parentEl.scrollIntoView === 'function') {
          parentEl.scrollIntoView({ behavior: 'smooth', block: 'center' });
        }
        return true;
      }
      seen += 1;
      from = idx + needle.length;
    }
  }
  return false;
}

function triggerFileDownload(filename: string, content: string, mimeType: string) {
  const blob = new Blob([content], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.rel = 'noopener';
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export const RichNotesEditor: React.FC<RichNotesEditorProps> = ({
  notes,
  selectedNoteId,
  promptContext,
  onSelectNote,
  onCreateNote,
  onUpdateNote,
  onDeleteNote,
}) => {
  const { tr } = useI18n();
  const [tagFilter, setTagFilter] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [notesPage, setNotesPage] = useState(1);
  const [listCollapsed, setListCollapsed] = useState<boolean>(() => {
    try {
      return window.localStorage.getItem('ironclax_notes_list_collapsed') === '1';
    } catch {
      return false;
    }
  });
  const [distractionFree, setDistractionFree] = useState(false);
  const [tagDraft, setTagDraft] = useState('');
  const [slashOpen, setSlashOpen] = useState(false);
  const [slashIndex, setSlashIndex] = useState(0);
  const [slashQuery, setSlashQuery] = useState('');

  // Menus & panels
  const [checklistMenuOpen, setChecklistMenuOpen] = useState(false);
  const [calloutMenuOpen, setCalloutMenuOpen] = useState(false);
  const [exportMenuOpen, setExportMenuOpen] = useState(false);
  const [outlineOpen, setOutlineOpen] = useState(false);
  const [findOpen, setFindOpen] = useState(false);
  const [findQuery, setFindQuery] = useState('');
  const [replaceQuery, setReplaceQuery] = useState('');
  const [activeMatchIdx, setActiveMatchIdx] = useState(0);
  const [editorToast, setEditorToast] = useState<string | null>(null);

  // Undo / Redo state (bounded 50-state snapshot stack)
  const undoStackRef = useRef<string[]>([]);
  const redoStackRef = useRef<string[]>([]);
  const lastUndoAtRef = useRef<number>(0);
  const [historyMeta, setHistoryMeta] = useState({ canUndo: false, canRedo: false });

  // Optional collapsible AI Daily Prompt panel
  const [aiPanelOpen, setAiPanelOpen] = useState(false);
  const [aiPrompt, setAiPrompt] = useState<AiDailyPrompt | null>(null);
  const [aiLoading, setAiLoading] = useState(false);
  const [aiError, setAiError] = useState<string | null>(null);
  const [captchaToken, setCaptchaToken] = useState<string | null>(null);
  const [honeypot, setHoneypot] = useState('');
  const [turnstileResetKey, setTurnstileResetKey] = useState(0);
  const [aiDisclosureOpen, setAiDisclosureOpen] = useState(false);

  const editorRef = useRef<HTMLDivElement | null>(null);
  const findInputRef = useRef<HTMLInputElement | null>(null);
  const aiAbortRef = useRef<AbortController | null>(null);
  const aiCooldownUntilRef = useRef<number>(0);
  const toastTimerRef = useRef<number | null>(null);
  const isMountedRef = useRef(true);
  const lastSyncedNoteIdRef = useRef<string | null>(null);
  const lastEmittedHtmlRef = useRef<string>('');
  const activeNoteRef = useRef<RichNote | null>(null);
  const onUpdateNoteRef = useRef(onUpdateNote);
  onUpdateNoteRef.current = onUpdateNote;

  const showToast = (msg: string) => {
    setEditorToast(msg);
    if (toastTimerRef.current !== null) {
      window.clearTimeout(toastTimerRef.current);
    }
    toastTimerRef.current = window.setTimeout(() => {
      if (isMountedRef.current) setEditorToast(null);
    }, 2600);
  };

  const syncHistoryMeta = () => {
    setHistoryMeta({
      canUndo: undoStackRef.current.length > 0,
      canRedo: redoStackRef.current.length > 0,
    });
  };

  const resetHistory = () => {
    undoStackRef.current = [];
    redoStackRef.current = [];
    lastUndoAtRef.current = 0;
    syncHistoryMeta();
  };

  const pushUndoSnapshot = (force = true) => {
    const editorEl = editorRef.current;
    if (!editorEl) return;
    const now = Date.now();
    if (!force && now - lastUndoAtRef.current < UNDO_TYPING_THROTTLE_MS) return;
    const snapshot = ensureRichHtml(syncCheckboxAttributesAndReadHtml(editorEl));
    const top = undoStackRef.current[undoStackRef.current.length - 1];
    if (top === snapshot) return;
    undoStackRef.current.push(snapshot);
    if (undoStackRef.current.length > MAX_UNDO_STATES) {
      undoStackRef.current.shift();
    }
    redoStackRef.current = [];
    lastUndoAtRef.current = now;
    syncHistoryMeta();
  };

  useEffect(() => {
    isMountedRef.current = true;
    return () => {
      isMountedRef.current = false;
      aiAbortRef.current?.abort();
      if (toastTimerRef.current !== null) window.clearTimeout(toastTimerRef.current);
    };
  }, []);

  useEffect(() => {
    try {
      window.localStorage.setItem('ironclax_notes_list_collapsed', listCollapsed ? '1' : '0');
    } catch {
      // Ignore storage quota errors in private browsing.
    }
  }, [listCollapsed]);

  useEffect(() => {
    if (!checklistMenuOpen && !calloutMenuOpen && !exportMenuOpen) return;
    const onDocClick = (e: MouseEvent) => {
      const target = e.target as HTMLElement | null;
      if (!target?.closest('[data-editor-popover="true"]')) {
        setChecklistMenuOpen(false);
        setCalloutMenuOpen(false);
        setExportMenuOpen(false);
      }
    };
    document.addEventListener('mousedown', onDocClick);
    return () => document.removeEventListener('mousedown', onDocClick);
  }, [checklistMenuOpen, calloutMenuOpen, exportMenuOpen]);

  useEffect(() => {
    const onGlobalKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        if (checklistMenuOpen || calloutMenuOpen || exportMenuOpen) {
          setChecklistMenuOpen(false);
          setCalloutMenuOpen(false);
          setExportMenuOpen(false);
        } else if (findOpen) {
          setFindOpen(false);
        } else if (distractionFree && !slashOpen) {
          setDistractionFree(false);
        }
      }
    };
    document.addEventListener('keydown', onGlobalKey);
    return () => document.removeEventListener('keydown', onGlobalKey);
  }, [distractionFree, slashOpen, findOpen, checklistMenuOpen, calloutMenuOpen, exportMenuOpen]);

  useEffect(() => {
    if (findOpen) {
      window.setTimeout(() => findInputRef.current?.focus(), 20);
    }
  }, [findOpen]);

  const allTags = useMemo(() => collectAllNoteTags(notes), [notes]);

  const visibleNotes = useMemo(
    () => filterNotes(notes, 'All', searchQuery, tagFilter),
    [notes, searchQuery, tagFilter]
  );

  const notesPagination = useMemo(
    () => paginateItems(visibleNotes, notesPage, Math.max(DEFAULT_PAGE_SIZE, 12)),
    [visibleNotes, notesPage]
  );

  useEffect(() => {
    setNotesPage(1);
  }, [searchQuery, tagFilter]);

  const activeNote = useMemo(
    () => notes.find((n) => n.id === selectedNoteId) ?? visibleNotes[0] ?? notes[0] ?? null,
    [notes, selectedNoteId, visibleNotes]
  );
  activeNoteRef.current = activeNote;

  const activeNoteTags = useMemo(
    () => normalizeNoteTags(activeNote?.tags),
    [activeNote?.tags]
  );

  const wordCount = useMemo(
    () => (activeNote ? countWords(activeNote.htmlContent ?? '') : 0),
    [activeNote]
  );

  const readingMinutes = useMemo(() => computeReadingTimeMinutes(wordCount), [wordCount]);

  const checklistStats = useMemo(
    () => (activeNote ? computeChecklistStats(activeNote.htmlContent ?? '') : { checked: 0, total: 0 }),
    [activeNote]
  );

  const headings = useMemo(
    () => (activeNote ? extractNoteHeadings(activeNote.htmlContent ?? '') : []),
    [activeNote]
  );

  const findMatchCount = useMemo(() => {
    if (!activeNote || !findQuery.trim()) return 0;
    return countTextOccurrences(richHtmlToPlainText(activeNote.htmlContent ?? ''), findQuery);
  }, [activeNote, findQuery]);

  useEffect(() => {
    setActiveMatchIdx(0);
  }, [findQuery, activeNote?.id]);

  useEffect(() => {
    const editorEl = editorRef.current;
    if (!editorEl || !activeNote) return;
    const nextHtml = ensureRichHtml(activeNote.htmlContent ?? '');
    const noteChanged = lastSyncedNoteIdRef.current !== activeNote.id;

    if (noteChanged) {
      editorEl.innerHTML = nextHtml;
      editorEl.dataset.noteId = activeNote.id;
      lastSyncedNoteIdRef.current = activeNote.id;
      lastEmittedHtmlRef.current = nextHtml;
      resetHistory();
      return;
    }

    if (nextHtml !== lastEmittedHtmlRef.current) {
      const isFocused = document.activeElement === editorEl || editorEl.contains(document.activeElement);
      const currentDomHtml = ensureRichHtml(syncCheckboxAttributesAndReadHtml(editorEl));
      if (!isFocused || currentDomHtml === lastEmittedHtmlRef.current) {
        editorEl.innerHTML = nextHtml;
        lastEmittedHtmlRef.current = nextHtml;
      }
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activeNote]);

  const syncHtmlFromEditor = () => {
    const editorEl = editorRef.current;
    const currentNote = activeNoteRef.current;
    if (!editorEl || !currentNote) return;
    const cleaned = ensureRichHtml(syncCheckboxAttributesAndReadHtml(editorEl));
    if (cleaned === lastEmittedHtmlRef.current && cleaned === (currentNote.htmlContent ?? '')) {
      return;
    }
    lastEmittedHtmlRef.current = cleaned;
    onUpdateNoteRef.current(currentNote.id, { htmlContent: cleaned });
  };

  const applyHtmlProgrammatically = (nextHtml: string, options?: { recordUndo?: boolean }) => {
    const editorEl = editorRef.current;
    const currentNote = activeNoteRef.current;
    if (!editorEl || !currentNote) return;
    if (options?.recordUndo !== false) pushUndoSnapshot(true);
    const cleaned = ensureRichHtml(nextHtml);
    editorEl.innerHTML = cleaned;
    lastEmittedHtmlRef.current = cleaned;
    onUpdateNoteRef.current(currentNote.id, { htmlContent: cleaned });
  };

  const handleUndo = () => {
    const editorEl = editorRef.current;
    const currentNote = activeNoteRef.current;
    if (!editorEl || !currentNote || undoStackRef.current.length === 0) return;
    const currentHtml = ensureRichHtml(syncCheckboxAttributesAndReadHtml(editorEl));
    const prevHtml = undoStackRef.current.pop()!;
    redoStackRef.current.push(currentHtml);
    if (redoStackRef.current.length > MAX_UNDO_STATES) redoStackRef.current.shift();
    editorEl.innerHTML = prevHtml;
    lastEmittedHtmlRef.current = prevHtml;
    onUpdateNoteRef.current(currentNote.id, { htmlContent: prevHtml });
    syncHistoryMeta();
  };

  const handleRedo = () => {
    const editorEl = editorRef.current;
    const currentNote = activeNoteRef.current;
    if (!editorEl || !currentNote || redoStackRef.current.length === 0) return;
    const currentHtml = ensureRichHtml(syncCheckboxAttributesAndReadHtml(editorEl));
    const nextHtml = redoStackRef.current.pop()!;
    undoStackRef.current.push(currentHtml);
    if (undoStackRef.current.length > MAX_UNDO_STATES) undoStackRef.current.shift();
    editorEl.innerHTML = nextHtml;
    lastEmittedHtmlRef.current = nextHtml;
    onUpdateNoteRef.current(currentNote.id, { htmlContent: nextHtml });
    syncHistoryMeta();
  };

  useEffect(() => {
    const flushEditor = () => {
      const editorEl = editorRef.current;
      const currentNote = activeNoteRef.current;
      if (!editorEl || !currentNote) return;
      if (editorEl.dataset.noteId !== currentNote.id) return;
      const cleaned = ensureRichHtml(syncCheckboxAttributesAndReadHtml(editorEl));
      if (cleaned !== lastEmittedHtmlRef.current) {
        lastEmittedHtmlRef.current = cleaned;
        onUpdateNoteRef.current(currentNote.id, { htmlContent: cleaned });
      }
    };
    window.addEventListener('pagehide', flushEditor);
    return () => {
      window.removeEventListener('pagehide', flushEditor);
      flushEditor();
    };
  }, []);

  const runCommand = (command: string, value?: string) => {
    if (!editorRef.current || !activeNote) return;
    pushUndoSnapshot(true);
    editorRef.current.focus();
    document.execCommand(command, false, value);
    syncHtmlFromEditor();
  };

  const insertHtmlAtCursor = (html: string) => {
    if (!editorRef.current || !activeNote) return;
    pushUndoSnapshot(true);
    const safeHtml = sanitizeRichHtml(html);
    editorRef.current.focus();
    const sel = window.getSelection();
    if (sel && sel.rangeCount > 0 && editorRef.current.contains(sel.anchorNode)) {
      document.execCommand('insertHTML', false, safeHtml);
    } else {
      editorRef.current.insertAdjacentHTML('beforeend', safeHtml);
    }
    syncHtmlFromEditor();
  };

  const handleInsertCallout = (kind: 'info' | 'tip' | 'warning') => {
    const placeholder =
      kind === 'warning'
        ? tr('Important warning or boundary to keep in mind.')
        : kind === 'tip'
        ? tr('Helpful tip or quick shortcut.')
        : tr('Key note or context.');
    insertHtmlAtCursor(`<div data-callout="${kind}"><p>${escapeHtml(placeholder)}</p></div><p><br></p>`);
    setCalloutMenuOpen(false);
  };

  const handleInsertToggle = () => {
    insertHtmlAtCursor(
      `<details open><summary>${escapeHtml(tr('Toggle heading'))}</summary><div><p>${escapeHtml(
        tr('Hidden details go here.')
      )}</p></div></details><p><br></p>`
    );
  };

  const handleInsertCodeBlock = () => {
    insertHtmlAtCursor(`<pre><code>${escapeHtml(tr('// Code or snippet'))}</code></pre><p><br></p>`);
  };

  const handleAdjustIndent = (delta: 1 | -1) => {
    const editorEl = editorRef.current;
    if (!editorEl || !activeNote) return;
    const sel = window.getSelection();
    const block =
      findChecklistParagraph(editorEl, sel?.anchorNode ?? null) ??
      findDirectBlock(editorEl, sel?.anchorNode ?? null);
    if (!block || !(block instanceof HTMLParagraphElement)) return;
    const next = Math.max(0, Math.min(3, getIndentLevel(block) + delta));
    if (next === getIndentLevel(block)) return;
    pushUndoSnapshot(true);
    setIndentLevel(block, next);
    syncHtmlFromEditor();
  };

  const handleDuplicateCurrentBlock = () => {
    const editorEl = editorRef.current;
    if (!editorEl || !activeNote) return;
    const sel = window.getSelection();
    const block =
      findChecklistParagraph(editorEl, sel?.anchorNode ?? null) ??
      findDirectBlock(editorEl, sel?.anchorNode ?? null);
    if (!block || !block.parentElement) return;
    pushUndoSnapshot(true);
    const clone = block.cloneNode(true) as HTMLElement;
    block.parentElement.insertBefore(clone, block.nextSibling);
    if (clone instanceof HTMLParagraphElement && clone.querySelector('input[type="checkbox"]')) {
      const span = ensureChecklistSpan(clone);
      placeCaretAtEnd(span);
    } else {
      placeCaretAtEnd(clone);
    }
    syncHtmlFromEditor();
  };

  const handleMoveCurrentBlock = (direction: -1 | 1) => {
    const editorEl = editorRef.current;
    if (!editorEl || !activeNote) return;
    const sel = window.getSelection();
    const block = findDirectBlock(editorEl, sel?.anchorNode ?? null);
    if (!block) return;
    const sibling =
      direction === -1
        ? (block.previousElementSibling as HTMLElement | null)
        : (block.nextElementSibling as HTMLElement | null);
    if (!sibling) return;
    pushUndoSnapshot(true);
    if (direction === -1) {
      editorEl.insertBefore(block, sibling);
    } else {
      editorEl.insertBefore(sibling, block);
    }
    syncHtmlFromEditor();
  };

  const handleBulkChecklistAction = (action: ChecklistBulkAction) => {
    const editorEl = editorRef.current;
    if (!editorEl || !activeNote) return;
    const currentHtml = ensureRichHtml(syncCheckboxAttributesAndReadHtml(editorEl));
    const { html, affected } = applyChecklistBulkAction(currentHtml, action);
    setChecklistMenuOpen(false);
    if (affected === 0 && html === currentHtml) {
      showToast(tr('Nothing to update in checklists.'));
      return;
    }
    applyHtmlProgrammatically(html, { recordUndo: true });
    if (action === 'sinkChecked') showToast(tr('Moved {n} checked items below.', { n: affected }));
    else if (action === 'checkAll') showToast(tr('Checked {n} items.', { n: affected }));
    else if (action === 'uncheckAll') showToast(tr('Unchecked {n} items.', { n: affected }));
    else showToast(tr('Cleared {n} checked items.', { n: affected }));
  };

  const handleDuplicateNote = (source: RichNote) => {
    const copyTitle = `${source.title} (${tr('Copy')})`.slice(0, 160);
    onCreateNote(source.notebook, copyTitle, ensureRichHtml(source.htmlContent ?? ''), [
      ...normalizeNoteTags(source.tags),
    ]);
    showToast(tr('Note duplicated.'));
  };

  const handleExport = (format: 'md' | 'html') => {
    if (!activeNote) return;
    const currentHtml = editorRef.current
      ? ensureRichHtml(syncCheckboxAttributesAndReadHtml(editorRef.current))
      : ensureRichHtml(activeNote.htmlContent ?? '');
    if (format === 'md') {
      const md = richHtmlToMarkdown(activeNote.title, currentHtml);
      triggerFileDownload(
        slugifyNoteFilename(activeNote.title, 'md'),
        md,
        'text/markdown;charset=utf-8'
      );
      showToast(tr('Exported as Markdown (.md).'));
    } else {
      const html = buildStandaloneHtmlExport(activeNote.title, currentHtml);
      triggerFileDownload(
        slugifyNoteFilename(activeNote.title, 'html'),
        html,
        'text/html;charset=utf-8'
      );
      showToast(tr('Exported as HTML (.html).'));
    }
    setExportMenuOpen(false);
  };

  const handleJumpToHeading = (headingIndex: number) => {
    const editorEl = editorRef.current;
    if (!editorEl) return;
    const els = editorEl.querySelectorAll<HTMLElement>('h1, h2, h3');
    const target = els[headingIndex];
    if (target) {
      target.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }
  };

  const handleFindNavigate = (delta: 1 | -1) => {
    const editorEl = editorRef.current;
    if (!editorEl || findMatchCount === 0) return;
    const nextIdx = (activeMatchIdx + delta + findMatchCount) % findMatchCount;
    setActiveMatchIdx(nextIdx);
    selectOccurrenceInEditor(editorEl, findQuery, nextIdx);
  };

  const handleReplaceCurrent = () => {
    const editorEl = editorRef.current;
    const q = findQuery.trim();
    if (!editorEl || !q || findMatchCount === 0) return;
    const needle = q.toLowerCase();
    const nodes = collectTextNodes(editorEl);
    let seen = 0;
    for (const node of nodes) {
      const val = node.nodeValue ?? '';
      const hay = val.toLowerCase();
      let from = 0;
      while (from <= hay.length - needle.length) {
        const idx = hay.indexOf(needle, from);
        if (idx === -1) break;
        if (seen === activeMatchIdx) {
          pushUndoSnapshot(true);
          node.nodeValue = val.slice(0, idx) + replaceQuery + val.slice(idx + q.length);
          syncHtmlFromEditor();
          showToast(tr('Replaced 1 match.'));
          return;
        }
        seen += 1;
        from = idx + needle.length;
      }
    }
  };

  const handleReplaceAll = () => {
    const editorEl = editorRef.current;
    const q = findQuery.trim();
    if (!editorEl || !q) return;
    const needle = q.toLowerCase();
    const nodes = collectTextNodes(editorEl);
    let replaced = 0;
    const updates: Array<{ node: Text; nextVal: string }> = [];
    for (const node of nodes) {
      const val = node.nodeValue ?? '';
      const hay = val.toLowerCase();
      let pos = 0;
      let built = '';
      let matchedHere = false;
      while (pos <= hay.length) {
        const idx = hay.indexOf(needle, pos);
        if (idx === -1) {
          built += val.slice(pos);
          break;
        }
        built += val.slice(pos, idx) + replaceQuery;
        pos = idx + needle.length;
        replaced += 1;
        matchedHere = true;
      }
      if (matchedHere) updates.push({ node, nextVal: built });
    }
    if (replaced === 0) {
      showToast(tr('No matches found.'));
      return;
    }
    pushUndoSnapshot(true);
    updates.forEach(({ node, nextVal }) => {
      node.nodeValue = nextVal;
    });
    syncHtmlFromEditor();
    setActiveMatchIdx(0);
    showToast(tr('Replaced {n} matches.', { n: replaced }));
  };

  const handleEditorPaste = (e: React.ClipboardEvent<HTMLDivElement>) => {
    if (!editorRef.current || !activeNote) return;
    const clipboard = e.clipboardData;
    if (!clipboard) return;
    const rawHtml = clipboard.getData('text/html');
    const rawPlain = clipboard.getData('text/plain');

    if (rawHtml && rawHtml.trim()) {
      e.preventDefault();
      pushUndoSnapshot(true);
      const cleaned = linkifyHtmlTextNodes(sanitizeRichHtml(rawHtml));
      if (cleaned) {
        document.execCommand('insertHTML', false, cleaned);
      } else if (rawPlain) {
        document.execCommand('insertText', false, rawPlain);
      }
      syncHtmlFromEditor();
      return;
    }

    if (rawPlain) {
      const isStructured =
        rawPlain.includes('\n') ||
        rawPlain.includes('\r') ||
        /^(?:#{1,3}\s|[-*]\s|\d+\.\s|>\s|\[[ xX]\]\s?|---|[*]{3})/.test(rawPlain.trimStart());
      if (isStructured) {
        e.preventDefault();
        pushUndoSnapshot(true);
        const structured = linkifyHtmlTextNodes(plainTextToRichHtml(rawPlain));
        if (structured) {
          document.execCommand('insertHTML', false, structured);
        } else {
          document.execCommand('insertText', false, rawPlain);
        }
        syncHtmlFromEditor();
        return;
      }
      if (URL_PRESENCE_RE.test(rawPlain)) {
        e.preventDefault();
        pushUndoSnapshot(true);
        document.execCommand('insertHTML', false, linkifyPlainTextUrls(rawPlain));
        syncHtmlFromEditor();
      }
    }
  };

  const removeTrailingSlashToken = () => {
    const sel = window.getSelection();
    if (!sel || sel.rangeCount === 0 || !editorRef.current?.contains(sel.anchorNode)) return;
    const node = sel.anchorNode;
    if (node && node.nodeType === Node.TEXT_NODE) {
      const text = node.textContent ?? '';
      const offset = sel.anchorOffset;
      const before = text.slice(0, offset);
      const match = before.match(/(?:^|\s)(\/[^\s]*)$/);
      if (match) {
        const tokenLen = match[1].length;
        const range = document.createRange();
        range.setStart(node, Math.max(0, offset - tokenLen));
        range.setEnd(node, offset);
        sel.removeAllRanges();
        sel.addRange(range);
        document.execCommand('delete', false);
      }
    }
  };

  const handleInsertTable = () => {
    insertHtmlAtCursor(
      `<table><thead><tr><th>${tr('Item / Trigger')}</th><th>${tr('Plan / Metric')}</th><th>${tr('Status')}</th></tr></thead>` +
        `<tbody><tr><td>${tr('Entry 1')}</td><td>${tr('Detail')}</td><td>${tr('Active')}</td></tr>` +
        `<tr><td>${tr('Entry 2')}</td><td>${tr('Detail')}</td><td>${tr('Planned')}</td></tr></tbody></table><p><br></p>`
    );
  };

  const handleAddTableRow = () => {
    if (!editorRef.current || !activeNote) return;
    const tables = editorRef.current.querySelectorAll('table');
    if (tables.length === 0) {
      handleInsertTable();
      return;
    }
    pushUndoSnapshot(true);
    const targetTable = tables[tables.length - 1];
    const tbody = targetTable.querySelector('tbody') ?? targetTable;
    const colCount = targetTable.rows[0]?.cells.length || 3;
    const rowEl = document.createElement('tr');
    for (let i = 0; i < colCount; i++) {
      const td = document.createElement('td');
      td.textContent = tr('New cell');
      rowEl.appendChild(td);
    }
    tbody.appendChild(rowEl);
    syncHtmlFromEditor();
  };

  const handleAddTableColumn = () => {
    if (!editorRef.current || !activeNote) return;
    const tables = editorRef.current.querySelectorAll('table');
    if (tables.length === 0) {
      handleInsertTable();
      return;
    }
    pushUndoSnapshot(true);
    const targetTable = tables[tables.length - 1];
    Array.from(targetTable.rows).forEach((row, idx) => {
      const cell = document.createElement(idx === 0 ? 'th' : 'td');
      cell.textContent = idx === 0 ? tr('Column') : tr('Value');
      row.appendChild(cell);
    });
    syncHtmlFromEditor();
  };

  const slashCommands: SlashCommandItem[] = useMemo(
    () => [
      {
        id: 'h1',
        label: tr('Heading 1'),
        hint: 'h1',
        Icon: Heading1,
        action: () => runCommand('formatBlock', 'H1'),
      },
      {
        id: 'h2',
        label: tr('Heading 2'),
        hint: 'h2',
        Icon: Heading2,
        action: () => runCommand('formatBlock', 'H2'),
      },
      {
        id: 'h3',
        label: tr('Heading 3'),
        hint: 'h3',
        Icon: Heading3,
        action: () => runCommand('formatBlock', 'H3'),
      },
      {
        id: 'bullet',
        label: tr('Bullet list'),
        hint: 'list',
        Icon: List,
        action: () => runCommand('insertUnorderedList'),
      },
      {
        id: 'numbered',
        label: tr('Numbered list'),
        hint: '1.',
        Icon: ListOrdered,
        action: () => runCommand('insertOrderedList'),
      },
      {
        id: 'check',
        label: tr('Checklist item'),
        hint: 'todo',
        Icon: CheckSquare,
        action: () =>
          insertHtmlAtCursor(`<p><input type="checkbox"> <span>${escapeHtml(tr('Action item'))}</span></p>`),
      },
      {
        id: 'toggle',
        label: tr('Toggle section'),
        hint: 'toggle',
        Icon: ChevronRight,
        action: handleInsertToggle,
      },
      {
        id: 'callout',
        label: tr('Note callout'),
        hint: 'note',
        Icon: Info,
        action: () => handleInsertCallout('info'),
      },
      {
        id: 'tip',
        label: tr('Tip callout'),
        hint: 'tip',
        Icon: Lightbulb,
        action: () => handleInsertCallout('tip'),
      },
      {
        id: 'warning',
        label: tr('Warning callout'),
        hint: 'warn',
        Icon: AlertTriangle,
        action: () => handleInsertCallout('warning'),
      },
      {
        id: 'quote',
        label: tr('Quote block'),
        hint: 'quote',
        Icon: Quote,
        action: () => runCommand('formatBlock', 'BLOCKQUOTE'),
      },
      {
        id: 'code',
        label: tr('Inline code'),
        hint: 'code',
        Icon: Code,
        action: () => insertHtmlAtCursor('<code>code</code>'),
      },
      {
        id: 'codeblock',
        label: tr('Code block'),
        hint: 'pre',
        Icon: SquareCode,
        action: handleInsertCodeBlock,
      },
      {
        id: 'table',
        label: tr('Table'),
        hint: 'table',
        Icon: Table,
        action: handleInsertTable,
      },
      {
        id: 'divider',
        label: tr('Divider'),
        hint: 'hr',
        Icon: Minus,
        action: () => runCommand('insertHorizontalRule'),
      },
      {
        id: 'date',
        label: tr("Today's date"),
        hint: 'date',
        Icon: Calendar,
        action: () => insertHtmlAtCursor(`<span>${formatIsoDate()}</span> `),
      },
    ],
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [tr, activeNote?.id]
  );

  const filteredSlashCommands = useMemo(() => {
    const q = slashQuery.trim().toLowerCase();
    if (!q) return slashCommands;
    return slashCommands.filter(
      (cmd) =>
        cmd.label.toLowerCase().includes(q) ||
        cmd.id.includes(q) ||
        cmd.hint.toLowerCase().includes(q)
    );
  }, [slashCommands, slashQuery]);

  const executeSlashCommand = (cmd: SlashCommandItem) => {
    removeTrailingSlashToken();
    setSlashOpen(false);
    setSlashQuery('');
    setSlashIndex(0);
    cmd.action();
  };

  /**
   * Handles live Markdown prefixes typed at the start of a plain block (space or enter trigger).
   */
  const tryApplyMarkdownShortcut = (trigger: ' ' | 'Enter'): boolean => {
    const editorEl = editorRef.current;
    if (!editorEl) return false;
    const sel = window.getSelection();
    if (!sel || sel.rangeCount === 0 || !sel.isCollapsed || !editorEl.contains(sel.anchorNode)) {
      return false;
    }
    const anchor = sel.anchorNode;
    if (!anchor || anchor.nodeType !== Node.TEXT_NODE) return false;
    const block = findDirectBlock(editorEl, anchor);
    if (!block || !(block instanceof HTMLParagraphElement || block.tagName === 'DIV')) {
      return false;
    }
    if (block.querySelector('input[type="checkbox"]') || block.hasAttribute('data-callout')) {
      return false;
    }
    const before = (anchor.textContent ?? '').slice(0, sel.anchorOffset);
    const fullText = (block.textContent ?? '').trim();

    if (trigger === 'Enter') {
      if (fullText === '---' || fullText === '***') {
        pushUndoSnapshot(true);
        const hr = document.createElement('hr');
        const nextP = document.createElement('p');
        nextP.innerHTML = '<br>';
        block.replaceWith(hr);
        hr.after(nextP);
        placeCaretAtStart(nextP);
        syncHtmlFromEditor();
        return true;
      }
      return false;
    }

    const after = (anchor.textContent ?? '').slice(sel.anchorOffset);

    if (before === '[]' || before === '[ ]' || before === '[x]' || before === '[X]') {
      pushUndoSnapshot(true);
      const isChecked = before.toLowerCase() === '[x]';
      const p = document.createElement('p');
      const cb = document.createElement('input');
      cb.type = 'checkbox';
      if (isChecked) {
        cb.checked = true;
        cb.setAttribute('checked', '');
      }
      const span = document.createElement('span');
      span.textContent = after.replace(/^\s+/, '');
      p.appendChild(cb);
      p.appendChild(document.createTextNode(' '));
      p.appendChild(span);
      block.replaceWith(p);
      placeCaretAtStart(span);
      syncHtmlFromEditor();
      return true;
    }

    const headingMap: Record<string, 'h1' | 'h2' | 'h3'> = {
      '#': 'h1',
      '##': 'h2',
      '###': 'h3',
    };
    if (headingMap[before]) {
      pushUndoSnapshot(true);
      const h = document.createElement(headingMap[before]);
      h.textContent = after;
      block.replaceWith(h);
      placeCaretAtStart(h);
      syncHtmlFromEditor();
      return true;
    }

    if (before === '>' ) {
      pushUndoSnapshot(true);
      const bq = document.createElement('blockquote');
      bq.textContent = after;
      block.replaceWith(bq);
      placeCaretAtStart(bq);
      syncHtmlFromEditor();
      return true;
    }

    if (before === '-' || before === '*') {
      pushUndoSnapshot(true);
      const ul = document.createElement('ul');
      const li = document.createElement('li');
      li.textContent = after;
      ul.appendChild(li);
      block.replaceWith(ul);
      placeCaretAtStart(li);
      syncHtmlFromEditor();
      return true;
    }

    if (before === '1.') {
      pushUndoSnapshot(true);
      const ol = document.createElement('ol');
      const li = document.createElement('li');
      li.textContent = after;
      ol.appendChild(li);
      block.replaceWith(ol);
      placeCaretAtStart(li);
      syncHtmlFromEditor();
      return true;
    }

    return false;
  };

  const handleEditorInput = (e: React.FormEvent<HTMLDivElement>) => {
    const target = e.target as HTMLElement | null;
    if (target instanceof HTMLInputElement && target.type === 'checkbox') {
      syncHtmlFromEditor();
      return;
    }
    syncHtmlFromEditor();
    const sel = window.getSelection();
    if (sel && sel.rangeCount > 0 && editorRef.current?.contains(sel.anchorNode)) {
      const node = sel.anchorNode;
      if (node && node.nodeType === Node.TEXT_NODE) {
        const before = (node.textContent ?? '').slice(0, sel.anchorOffset);
        const match = before.match(/(?:^|\s)\/([a-zA-Z0-9]*)$/);
        if (match) {
          setSlashQuery(match[1]);
          setSlashIndex(0);
          setSlashOpen(true);
          return;
        }
      }
    }
    if (slashOpen) {
      setSlashOpen(false);
      setSlashQuery('');
    }
  };

  const handleEditorKeyDown = (e: React.KeyboardEvent<HTMLDivElement>) => {
    const isMod = e.metaKey || e.ctrlKey;

    // Undo / Redo shortcuts synced with snapshot stack
    if (isMod && e.key.toLowerCase() === 'z' && !e.altKey) {
      e.preventDefault();
      if (e.shiftKey) handleRedo();
      else handleUndo();
      return;
    }
    if (isMod && e.key.toLowerCase() === 'y' && !e.altKey) {
      e.preventDefault();
      handleRedo();
      return;
    }

    // Find & Replace shortcut
    if (isMod && e.key.toLowerCase() === 'f' && !e.altKey && !e.shiftKey) {
      e.preventDefault();
      setFindOpen(true);
      return;
    }

    // Duplicate line/block: Ctrl/Cmd+Shift+D or Alt+Shift+ArrowDown
    if (
      (isMod && e.shiftKey && e.key.toLowerCase() === 'd') ||
      (e.altKey && e.shiftKey && e.key === 'ArrowDown')
    ) {
      e.preventDefault();
      handleDuplicateCurrentBlock();
      return;
    }

    // Reorder line/block: Alt+ArrowUp / Alt+ArrowDown
    if (e.altKey && !e.shiftKey && !isMod && (e.key === 'ArrowUp' || e.key === 'ArrowDown')) {
      e.preventDefault();
      handleMoveCurrentBlock(e.key === 'ArrowUp' ? -1 : 1);
      return;
    }

    if (slashOpen) {
      if (e.key === 'Escape') {
        e.preventDefault();
        setSlashOpen(false);
        setSlashQuery('');
        return;
      } else if (e.key === 'ArrowDown') {
        e.preventDefault();
        setSlashIndex((i) =>
          filteredSlashCommands.length === 0 ? 0 : (i + 1) % filteredSlashCommands.length
        );
        return;
      } else if (e.key === 'ArrowUp') {
        e.preventDefault();
        setSlashIndex((i) =>
          filteredSlashCommands.length === 0
            ? 0
            : (i - 1 + filteredSlashCommands.length) % filteredSlashCommands.length
        );
        return;
      } else if (e.key === 'Enter' && filteredSlashCommands.length > 0) {
        e.preventDefault();
        executeSlashCommand(filteredSlashCommands[slashIndex] ?? filteredSlashCommands[0]);
        return;
      }
    }

    const editorEl = editorRef.current;
    if (!editorEl) return;
    const sel = window.getSelection();
    const checkP = findChecklistParagraph(editorEl, sel?.anchorNode ?? null);

    // Checklist Tab / Shift+Tab indentation
    if (e.key === 'Tab' && checkP) {
      e.preventDefault();
      const delta = e.shiftKey ? -1 : 1;
      const curr = getIndentLevel(checkP);
      const next = Math.max(0, Math.min(3, curr + delta));
      if (next !== curr) {
        pushUndoSnapshot(true);
        setIndentLevel(checkP, next);
        syncHtmlFromEditor();
      }
      return;
    }

    // Checklist Enter: duplicate empty unchecked item, or exit/outdent on blank item
    if (e.key === 'Enter' && !e.shiftKey && checkP) {
      e.preventDefault();
      const span = ensureChecklistSpan(checkP);
      const currentText = (span.textContent ?? '').replace(/\u200B/g, '');
      const indent = getIndentLevel(checkP);

      pushUndoSnapshot(true);
      if (!currentText.trim()) {
        if (indent > 0) {
          setIndentLevel(checkP, indent - 1);
          placeCaretAtStart(span);
        } else {
          const plainP = document.createElement('p');
          plainP.innerHTML = '<br>';
          checkP.replaceWith(plainP);
          placeCaretAtStart(plainP);
        }
        syncHtmlFromEditor();
        return;
      }

      // Split text at caret strictly inside the checklist span
      let trailingText = '';
      if (sel && sel.rangeCount > 0 && span.contains(sel.anchorNode)) {
        const afterRange = document.createRange();
        afterRange.setStart(sel.anchorNode!, sel.anchorOffset);
        afterRange.setEnd(span, span.childNodes.length);
        const extracted = afterRange.extractContents();
        trailingText = extracted.textContent ?? '';
      }

      const newP = document.createElement('p');
      setIndentLevel(newP, indent);
      const cb = document.createElement('input');
      cb.type = 'checkbox';
      const newSpan = document.createElement('span');
      if (trailingText) {
        newSpan.textContent = trailingText;
      } else {
        newSpan.innerHTML = '<br>';
      }
      newP.appendChild(cb);
      newP.appendChild(document.createTextNode(' '));
      newP.appendChild(newSpan);
      checkP.after(newP);
      placeCaretAtStart(newSpan);
      if (typeof newP.scrollIntoView === 'function') {
        newP.scrollIntoView({ block: 'nearest' });
      }
      syncHtmlFromEditor();
      return;
    }

    // Live Markdown prefixes
    if (e.key === ' ' && !isMod && !e.altKey) {
      if (tryApplyMarkdownShortcut(' ')) {
        e.preventDefault();
        return;
      }
    }
    if (e.key === 'Enter' && !isMod && !e.altKey && !e.shiftKey) {
      if (tryApplyMarkdownShortcut('Enter')) {
        e.preventDefault();
        return;
      }
    }

    // Record throttled undo snapshot before typing/deleting mutates the DOM
    if (!isMod && !e.altKey && (e.key.length === 1 || e.key === 'Backspace' || e.key === 'Delete' || e.key === 'Enter')) {
      pushUndoSnapshot(false);
    }
  };

  const handleInsertTemplate = (type: TemplateId) => {
    const todayStr = formatIsoDate();
    if (type === 'journal') {
      onCreateNote(
        'Diary',
        tr('Daily Journal — {date}', { date: todayStr }),
        `<h2>${tr('Morning intention')}</h2>` +
          `<p>${tr('What single outcome would make today feel complete?')}</p>` +
          `<h2>${tr('Key priorities')}</h2>` +
          `<p><input type="checkbox"> <span>${tr('Priority 1')}</span></p>` +
          `<p><input type="checkbox"> <span>${tr('Priority 2')}</span></p>` +
          `<h2>${tr('Evening wrap-up')}</h2>` +
          `<p>${tr('One win worth remembering and one lesson to carry forward.')}</p>`,
        ['journal', 'daily']
      );
    } else if (type === 'goals') {
      onCreateNote(
        'Goals & Vision',
        tr('Goal Blueprint — {date}', { date: todayStr }),
        `<h2>${tr('Vision & Target')}</h2>` +
          `<p>${tr('Describe what success looks like in concrete terms.')}</p>` +
          `<table><thead><tr><th>${tr('Milestone')}</th><th>${tr('Target date')}</th><th>${tr('Status')}</th></tr></thead><tbody>` +
          `<tr><td>${tr('Step 1')}</td><td>${todayStr}</td><td>${tr('Planned')}</td></tr>` +
          `<tr><td>${tr('Step 2')}</td><td></td><td>${tr('Planned')}</td></tr></tbody></table>` +
          `<h2>${tr('Obstacles & safeguards')}</h2><p></p>`,
        ['goals', 'planning']
      );
    } else if (type === 'routine') {
      onCreateNote(
        'Diary',
        tr('Daily Routine — {date}', { date: todayStr }),
        `<div data-callout="tip"><p>${tr('Check off tasks as you go. Press Enter for a new row or Tab to add a subtask.')}</p></div>` +
          `<h2>${tr('Morning')}</h2>` +
          `<p><input type="checkbox"> <span>${tr('Wake up on time & hydrate')}</span></p>` +
          `<p><input type="checkbox"> <span>${tr('Top priority focus block')}</span></p>` +
          `<p data-indent="1"><input type="checkbox"> <span>${tr('Set phone aside for 45 min')}</span></p>` +
          `<h2>${tr('Afternoon & Evening')}</h2>` +
          `<p><input type="checkbox"> <span>${tr('Movement or walk')}</span></p>` +
          `<p><input type="checkbox"> <span>${tr('Wind down & plan tomorrow')}</span></p>`,
        ['routine', 'checklist']
      );
    } else if (type === 'study') {
      onCreateNote(
        'Notes',
        tr('Study & Review Plan — {date}', { date: todayStr }),
        `<h2>${tr('Topic & Goal')}</h2>` +
          `<p>${tr('What concept or passage am I mastering today?')}</p>` +
          `<h2>${tr('Action checklist')}</h2>` +
          `<p><input type="checkbox"> <span>${tr('Review previous notes (10 min)')}</span></p>` +
          `<p><input type="checkbox"> <span>${tr('New material deep session (30 min)')}</span></p>` +
          `<p><input type="checkbox"> <span>${tr('Active recall self-test')}</span></p>` +
          `<details open><summary>${tr('Key takeaways & tricky spots')}</summary><div><p>${tr('Write summaries in your own words.')}</p></div></details>`,
        ['study', 'review']
      );
    } else if (type === 'weekly') {
      onCreateNote(
        'Notes',
        tr('Weekly Reset — {date}', { date: todayStr }),
        `<h2>${tr('Wins this week')}</h2>` +
          `<ul><li></li><li></li></ul>` +
          `<h2>${tr('Lessons & adjustments')}</h2>` +
          `<div data-callout="info"><p>${tr('Pick one friction point to simplify next week.')}</p></div>` +
          `<h2>${tr('Top 3 priorities for next week')}</h2>` +
          `<p><input type="checkbox"> <span>${tr('Priority 1')}</span></p>` +
          `<p><input type="checkbox"> <span>${tr('Priority 2')}</span></p>` +
          `<p><input type="checkbox"> <span>${tr('Priority 3')}</span></p>`,
        ['weekly', 'planning']
      );
    } else {
      onCreateNote(
        'Urge Reflection',
        tr('Reflection & Reset — {date}', { date: todayStr }),
        `<h2>${tr('Check-in reflection')}</h2>` +
          `<blockquote>${tr('Pause, name the trigger, and pick the next steady step.')}</blockquote>` +
          `<ul><li><strong>${tr('What happened / trigger:')}</strong> </li>` +
          `<li><strong>${tr('How I felt in the moment:')}</strong> </li>` +
          `<li><strong>${tr('What I will do differently next time:')}</strong> </li></ul>`,
        ['reflection']
      );
    }
  };

  const handleAddTag = (raw: string) => {
    if (!activeNote) return;
    const clean = raw.replace(/^#+/, '').replace(/,/g, '').trim().toLowerCase().slice(0, 24);
    if (!clean) return;
    const next = normalizeNoteTags([...activeNoteTags, clean]);
    onUpdateNote(activeNote.id, { tags: next });
    setTagDraft('');
  };

  const handleRemoveTag = (tagToRemove: string) => {
    if (!activeNote) return;
    const next = activeNoteTags.filter((t) => t !== tagToRemove);
    onUpdateNote(activeNote.id, { tags: next });
    if (
      tagFilter === tagToRemove &&
      !notes.some((n) => n.id !== activeNote.id && normalizeNoteTags(n.tags).includes(tagToRemove))
    ) {
      setTagFilter(null);
    }
  };

  const handleGenerateDailyPrompt = async (e?: React.FormEvent) => {
    e?.preventDefault();
    if (aiLoading) return;
    if (honeypot.trim().length > 0) {
      setAiError(tr('Automated submission rejected.'));
      setTurnstileResetKey((k) => k + 1);
      return;
    }
    if (TURNSTILE_SITE_KEY && !captchaToken) {
      setAiError(tr('Please complete the Turnstile verification challenge first.'));
      return;
    }
    const now = Date.now();
    if (now < aiCooldownUntilRef.current) {
      const waitSecs = Math.max(1, Math.ceil((aiCooldownUntilRef.current - now) / 1000));
      setAiError(tr('Please wait {s}s before requesting another prompt.', { s: waitSecs }));
      return;
    }

    aiAbortRef.current?.abort();
    const controller = new AbortController();
    aiAbortRef.current = controller;
    const timeoutId = window.setTimeout(() => controller.abort(), 15_000);

    setAiLoading(true);
    setAiError(null);
    try {
      const response = await fetch('/api/notes/daily-prompt', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        signal: controller.signal,
        body: JSON.stringify({
          ...promptContext,
          recentNoteTitles: notes.slice(0, 4).map((n) => n.title),
          captchaToken: captchaToken ?? 'no-turnstile-configured',
          website: honeypot,
        }),
      });
      const rawText = await response.text();
      let data: Partial<AiDailyPrompt> & Record<string, unknown> = {};
      if (rawText) {
        try {
          data = JSON.parse(rawText) as Partial<AiDailyPrompt> & Record<string, unknown>;
        } catch (parseErr) {
          logRecoverableError('RichNotesEditor.parseDailyPromptJson', parseErr);
          data = {};
        }
      }
      if (!isMountedRef.current) return;
      if (!response.ok || !data.question) {
        setAiError(
          extractApiErrorMessage(data, tr('Request failed ({status}).', { status: response.status }))
        );
        return;
      }
      setAiPrompt({
        question: data.question,
        focusTheme: data.focusTheme ?? tr('Daily Reflection'),
        goalReferenced:
          data.goalReferenced ?? tr('{d}-day streak', { d: promptContext.cleanStreakDays }),
        writingStarter: data.writingStarter ?? tr('Today I noticed that'),
      });
    } catch (err: unknown) {
      if (!isMountedRef.current) return;
      if (err instanceof DOMException && err.name === 'AbortError') {
        setAiError(tr('AI prompt request timed out or was cancelled.'));
      } else {
        setAiError(
          err instanceof Error ? err.message : tr('Unable to reach AI Daily Prompt service.')
        );
      }
    } finally {
      window.clearTimeout(timeoutId);
      if (aiAbortRef.current === controller) aiAbortRef.current = null;
      aiCooldownUntilRef.current = Date.now() + 2_000;
      if (isMountedRef.current) {
        setAiLoading(false);
        setCaptchaToken(null);
        setTurnstileResetKey((k) => k + 1);
      }
    }
  };

  const handleInsertPromptIntoNote = () => {
    if (!aiPrompt || !activeNote) return;
    const html =
      `<blockquote><strong>${tr('AI Daily Prompt')} (${escapeHtml(aiPrompt.focusTheme)}):</strong> ${escapeHtml(aiPrompt.question)}</blockquote>` +
      `<p>${escapeHtml(aiPrompt.writingStarter)} </p>`;
    insertHtmlAtCursor(html);
  };

  const handleNewNoteFromPrompt = () => {
    if (!aiPrompt) return;
    const todayStr = formatIsoDate();
    const html =
      `<h2>${escapeHtml(aiPrompt.focusTheme)}</h2>` +
      `<blockquote><strong>${tr('Prompt:')}</strong> ${escapeHtml(aiPrompt.question)}</blockquote>` +
      `<p>${escapeHtml(aiPrompt.writingStarter)} </p>`;
    onCreateNote('Diary', `${aiPrompt.focusTheme} — ${todayStr}`, html, ['reflection', 'prompt']);
  };

  return (
    <div
      className={
        distractionFree
          ? 'fixed inset-0 z-50 flex flex-col bg-[#fafbfc] p-4 sm:p-8 dark:bg-[#090f18]'
          : 'flex flex-col gap-5 lg:min-h-[calc(100vh-11rem)] lg:flex-row lg:items-stretch'
      }
    >
      {/* Collapsible Roomy Notes List Panel */}
      {!distractionFree && !listCollapsed && (
        <aside className="surface flex w-full shrink-0 flex-col gap-4 p-5 lg:w-[340px] xl:w-[380px]">
          <div className="flex items-center justify-between gap-2">
            <div>
              <h2 className="font-display text-xl font-bold text-slate-900 dark:text-white">
                {tr('Notes')}
              </h2>
              <p className="text-xs text-slate-500 tabular-nums dark:text-slate-400">
                {tr('{n} entries', { n: visibleNotes.length })}
              </p>
            </div>
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={() => onCreateNote('Diary', tr('Untitled Note'))}
                className="btn-primary min-h-10 px-3.5 text-xs"
              >
                <Plus className="h-3.5 w-3.5" aria-hidden="true" />
                <span>{tr('New note')}</span>
              </button>
              <button
                type="button"
                onClick={() => setListCollapsed(true)}
                aria-label={tr('Collapse notes list')}
                title={tr('Collapse notes list')}
                className="hidden h-10 w-10 items-center justify-center rounded-xl text-slate-500 hover:bg-slate-100 hover:text-slate-900 lg:inline-flex dark:text-slate-400 dark:hover:bg-white/[0.08] dark:hover:text-white"
              >
                <PanelLeftClose className="h-4 w-4" aria-hidden="true" />
              </button>
            </div>
          </div>

          {/* Starter Templates */}
          <div data-no-keycap-scope="true" className="grid grid-cols-3 gap-1.5">
            {(
              [
                { id: 'journal', label: tr('Journal') },
                { id: 'routine', label: tr('Routine') },
                { id: 'study', label: tr('Study') },
                { id: 'goals', label: tr('Goals') },
                { id: 'weekly', label: tr('Weekly') },
                { id: 'reflection', label: tr('Reflection') },
              ] as const
            ).map((tpl) => (
              <button
                key={tpl.id}
                type="button"
                onClick={() => handleInsertTemplate(tpl.id)}
                className="min-h-9 rounded-xl bg-slate-100/90 px-2 text-xs font-semibold text-slate-700 transition-colors hover:bg-sky-50 hover:text-sky-700 dark:bg-white/[0.05] dark:text-slate-200 dark:hover:bg-sky-500/15 dark:hover:text-sky-300"
              >
                + {tpl.label}
              </button>
            ))}
          </div>

          {/* Search */}
          <div className="relative">
            <Search
              className="absolute start-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
              aria-hidden="true"
            />
            <label htmlFor="notes-search-input" className="sr-only">
              {tr('Search notes')}
            </label>
            <input
              id="notes-search-input"
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder={tr('Search notes, content, or tags...')}
              className="h-11 w-full rounded-xl bg-slate-100 ps-10 pe-9 text-sm text-slate-900 placeholder:text-slate-400 focus:outline-2 focus:outline-sky-500 dark:bg-white/[0.05] dark:text-slate-100 dark:placeholder:text-slate-500"
            />
            {searchQuery && (
              <button
                type="button"
                aria-label={tr('Clear search')}
                onClick={() => setSearchQuery('')}
                className="absolute end-2 top-1/2 inline-flex h-7 w-7 -translate-y-1/2 items-center justify-center rounded-lg text-slate-400 hover:bg-slate-200 hover:text-slate-700 dark:hover:bg-white/10 dark:hover:text-slate-200"
              >
                <X className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            )}
          </div>

          {/* Tag Filter Bar */}
          {allTags.length > 0 && (
            <div data-no-keycap-scope="true" className="flex flex-wrap items-center gap-1.5">
              <Tag className="me-0.5 h-3.5 w-3.5 text-slate-400" aria-hidden="true" />
              {allTags.slice(0, 10).map((tag) => {
                const active = tagFilter === tag;
                return (
                  <button
                    key={tag}
                    type="button"
                    aria-pressed={active}
                    onClick={() => setTagFilter((prev) => (prev === tag ? null : tag))}
                    className={`rounded-md px-2 py-1 text-[11px] font-medium transition-colors ${
                      active
                        ? 'bg-slate-900 text-white dark:bg-white dark:text-slate-900'
                        : 'bg-slate-100 text-slate-600 hover:bg-slate-200 dark:bg-white/[0.05] dark:text-slate-300 dark:hover:bg-white/[0.1]'
                    }`}
                  >
                    #{tag}
                  </button>
                );
              })}
            </div>
          )}

          {/* Roomy Preview Cards */}
          <div className="flex-1 space-y-2.5 overflow-y-auto pe-1 lg:max-h-[calc(100vh-26rem)]">
            {notesPagination.totalItems === 0 ? (
              <div className="rounded-2xl bg-slate-50 px-4 py-8 text-center text-sm text-slate-500 dark:bg-white/[0.03] dark:text-slate-400">
                <p>
                  {searchQuery.trim() || tagFilter
                    ? tr('No notes match your current filter.')
                    : tr('No notes yet. Pick a template above to start writing.')}
                </p>
                {(searchQuery.trim() || tagFilter) && (
                  <button
                    type="button"
                    onClick={() => {
                      setSearchQuery('');
                      setTagFilter(null);
                    }}
                    className="btn-quiet mt-3 min-h-9 px-3 text-xs"
                  >
                    {tr('Reset filters')}
                  </button>
                )}
              </div>
            ) : (
              notesPagination.items.map((note) => {
                const selected = activeNote?.id === note.id;
                const snippet = extractPlainSnippet(note.htmlContent);
                const noteTags = normalizeNoteTags(note.tags);
                return (
                  <div
                    key={note.id}
                    className={`rounded-2xl p-4 transition-colors ${
                      selected
                        ? 'bg-sky-50 dark:bg-sky-500/15'
                        : 'bg-slate-50/80 hover:bg-slate-100/90 dark:bg-white/[0.03] dark:hover:bg-white/[0.06]'
                    }`}
                  >
                    <div className="flex items-start justify-between gap-2">
                      <button
                        type="button"
                        data-no-keycap
                        onClick={() => onSelectNote(note.id)}
                        className="min-w-0 flex-1 text-start"
                      >
                        <div className="flex items-center gap-1.5">
                          {note.pinned && (
                            <Pin className="h-3.5 w-3.5 shrink-0 text-sky-600 dark:text-sky-400" aria-hidden="true" />
                          )}
                          <span className="truncate text-[15px] font-semibold text-slate-900 dark:text-white">
                            {note.title}
                          </span>
                        </div>
                        {snippet && (
                          <p className="mt-1 line-clamp-2 text-xs leading-relaxed text-slate-600 dark:text-slate-400">
                            {snippet}
                          </p>
                        )}
                        <div className="mt-2 flex flex-wrap items-center gap-x-2 gap-y-1 text-[11px] text-slate-500 dark:text-slate-400">
                          <span className="font-mono tabular-nums">{note.updatedAt}</span>
                          {noteTags.slice(0, 2).map((t) => (
                            <span key={t} className="text-sky-700 dark:text-sky-400">
                              #{t}
                            </span>
                          ))}
                        </div>
                      </button>
                      <div data-no-keycap-scope="true" className="flex shrink-0 flex-col gap-0.5">
                        <button
                          type="button"
                          aria-label={
                            note.pinned
                              ? tr('Unpin {title}', { title: note.title })
                              : tr('Pin {title}', { title: note.title })
                          }
                          onClick={() => onUpdateNote(note.id, { pinned: !note.pinned })}
                          className={`inline-flex h-8 w-8 items-center justify-center rounded-lg hover:bg-white/80 dark:hover:bg-white/10 ${
                            note.pinned
                              ? 'text-sky-600 dark:text-sky-400'
                              : 'text-slate-400 dark:text-slate-500'
                          }`}
                        >
                          <Pin className="h-3.5 w-3.5" aria-hidden="true" />
                        </button>
                        <button
                          type="button"
                          aria-label={tr('Duplicate {title}', { title: note.title })}
                          title={tr('Duplicate note')}
                          onClick={() => handleDuplicateNote(note)}
                          className="inline-flex h-8 w-8 items-center justify-center rounded-lg text-slate-400 hover:bg-white/80 hover:text-slate-700 dark:text-slate-500 dark:hover:bg-white/10 dark:hover:text-slate-200"
                        >
                          <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                        </button>
                        <button
                          type="button"
                          aria-label={tr('Delete {title}', { title: note.title })}
                          onClick={() => onDeleteNote(note.id)}
                          className="inline-flex h-8 w-8 items-center justify-center rounded-lg text-slate-400 hover:bg-red-50 hover:text-red-600 dark:text-slate-500 dark:hover:bg-red-950/50 dark:hover:text-red-400"
                        >
                          <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                        </button>
                      </div>
                    </div>
                  </div>
                );
              })
            )}
          </div>

          {notesPagination.totalPages > 1 && (
            <div className="flex items-center justify-between pt-2 text-xs text-slate-500 dark:text-slate-400">
              <button
                type="button"
                disabled={!notesPagination.hasPrev}
                onClick={() => setNotesPage((p) => Math.max(1, p - 1))}
                className="btn-quiet min-h-9 px-3 disabled:opacity-40"
              >
                {tr('Previous')}
              </button>
              <span className="tabular-nums">
                {notesPagination.page}/{notesPagination.totalPages}
              </span>
              <button
                type="button"
                disabled={!notesPagination.hasNext}
                onClick={() => setNotesPage((p) => p + 1)}
                className="btn-quiet min-h-9 px-3 disabled:opacity-40"
              >
                {tr('Next')}
              </button>
            </div>
          )}
        </aside>
      )}

      {/* Full-Width Distraction-Free Writing Canvas */}
      <section
        className={`flex min-w-0 flex-1 flex-col overflow-hidden ${
          distractionFree
            ? 'mx-auto h-full w-full max-w-4xl rounded-3xl bg-white shadow-2xl dark:bg-[#101824]'
            : 'surface'
        }`}
      >
        {!activeNote ? (
          <div className="flex flex-1 flex-col items-center justify-center gap-4 p-12 text-center">
            <p className="text-base text-slate-500 dark:text-slate-400">
              {tr('Select a note or start a fresh page.')}
            </p>
            <div className="flex flex-wrap justify-center gap-2">
              <button
                type="button"
                onClick={() => handleInsertTemplate('journal')}
                className="btn-primary min-h-11 px-5 text-sm"
              >
                {tr('New Journal Entry')}
              </button>
              <button
                type="button"
                onClick={() => handleInsertTemplate('routine')}
                className="btn-quiet min-h-11 px-5 text-sm"
              >
                {tr('New Routine Checklist')}
              </button>
            </div>
          </div>
        ) : (
          <>
            {/* Top Canvas Bar */}
            <div
              data-no-keycap-scope="true"
              className="space-y-3 border-b border-slate-100 px-5 pt-5 pb-4 sm:px-8 dark:border-white/[0.06]"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex flex-wrap items-center gap-1.5">
                  {!distractionFree && listCollapsed && (
                    <button
                      type="button"
                      onClick={() => setListCollapsed(false)}
                      aria-label={tr('Expand notes list')}
                      title={tr('Expand notes list')}
                      className="inline-flex h-9 w-9 items-center justify-center rounded-xl bg-slate-100 text-slate-600 hover:bg-slate-200 dark:bg-white/[0.06] dark:text-slate-300 dark:hover:bg-white/[0.12]"
                    >
                      <PanelLeftOpen className="h-4 w-4" aria-hidden="true" />
                    </button>
                  )}
                  <button
                    type="button"
                    aria-pressed={activeNote.pinned}
                    onClick={() => onUpdateNote(activeNote.id, { pinned: !activeNote.pinned })}
                    className={`inline-flex h-9 items-center gap-1 rounded-xl px-3 text-xs font-semibold transition-colors ${
                      activeNote.pinned
                        ? 'bg-sky-50 text-sky-700 dark:bg-sky-500/15 dark:text-sky-300'
                        : 'bg-slate-100 text-slate-600 hover:bg-slate-200 dark:bg-white/[0.06] dark:text-slate-300'
                    }`}
                  >
                    <Pin className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>{activeNote.pinned ? tr('Pinned') : tr('Pin')}</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => handleDuplicateNote(activeNote)}
                    aria-label={tr('Duplicate note')}
                    title={tr('Duplicate note')}
                    className="inline-flex h-9 items-center gap-1.5 rounded-xl bg-slate-100 px-3 text-xs font-semibold text-slate-600 hover:bg-slate-200 dark:bg-white/[0.06] dark:text-slate-300 dark:hover:bg-white/[0.12]"
                  >
                    <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                    <span className="hidden sm:inline">{tr('Duplicate')}</span>
                  </button>
                </div>

                <div className="flex flex-wrap items-center gap-1.5">
                  <button
                    type="button"
                    aria-pressed={findOpen}
                    onClick={() => setFindOpen((v) => !v)}
                    aria-label={tr('Find and replace')}
                    title={tr('Find and replace (Ctrl+F)')}
                    className={`inline-flex h-9 items-center gap-1.5 rounded-xl px-2.5 text-xs font-semibold transition-colors ${
                      findOpen
                        ? 'bg-sky-50 text-sky-700 dark:bg-sky-500/15 dark:text-sky-300'
                        : 'bg-slate-100 text-slate-700 hover:bg-slate-200 dark:bg-white/[0.06] dark:text-slate-200 dark:hover:bg-white/[0.12]'
                    }`}
                  >
                    <Search className="h-3.5 w-3.5" aria-hidden="true" />
                    <span className="hidden md:inline">{tr('Find')}</span>
                  </button>
                  <button
                    type="button"
                    aria-pressed={outlineOpen}
                    onClick={() => setOutlineOpen((v) => !v)}
                    aria-label={tr('Heading outline')}
                    title={tr('Heading outline')}
                    className={`inline-flex h-9 items-center gap-1.5 rounded-xl px-2.5 text-xs font-semibold transition-colors ${
                      outlineOpen
                        ? 'bg-sky-50 text-sky-700 dark:bg-sky-500/15 dark:text-sky-300'
                        : 'bg-slate-100 text-slate-700 hover:bg-slate-200 dark:bg-white/[0.06] dark:text-slate-200 dark:hover:bg-white/[0.12]'
                    }`}
                  >
                    <ListTree className="h-3.5 w-3.5" aria-hidden="true" />
                    <span className="hidden md:inline">{tr('Outline')}</span>
                  </button>

                  {/* Export Dropdown */}
                  <div className="relative" data-editor-popover="true">
                    <button
                      type="button"
                      aria-expanded={exportMenuOpen}
                      onClick={() => {
                        setExportMenuOpen((v) => !v);
                        setChecklistMenuOpen(false);
                        setCalloutMenuOpen(false);
                      }}
                      className="inline-flex h-9 items-center gap-1.5 rounded-xl bg-slate-100 px-2.5 text-xs font-semibold text-slate-700 hover:bg-slate-200 dark:bg-white/[0.06] dark:text-slate-200 dark:hover:bg-white/[0.12]"
                    >
                      <Download className="h-3.5 w-3.5" aria-hidden="true" />
                      <span className="hidden md:inline">{tr('Export')}</span>
                    </button>
                    {exportMenuOpen && (
                      <div
                        role="menu"
                        className="absolute end-0 top-11 z-30 w-44 rounded-xl border border-slate-200 bg-white p-1.5 shadow-xl dark:border-white/10 dark:bg-[#131d2c]"
                      >
                        <button
                          type="button"
                          role="menuitem"
                          onClick={() => handleExport('md')}
                          className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-start text-xs font-medium text-slate-700 hover:bg-slate-100 dark:text-slate-200 dark:hover:bg-white/[0.08]"
                        >
                          <Download className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>{tr('Markdown (.md)')}</span>
                        </button>
                        <button
                          type="button"
                          role="menuitem"
                          onClick={() => handleExport('html')}
                          className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-start text-xs font-medium text-slate-700 hover:bg-slate-100 dark:text-slate-200 dark:hover:bg-white/[0.08]"
                        >
                          <FileCode2 className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>{tr('HTML (.html)')}</span>
                        </button>
                      </div>
                    )}
                  </div>

                  <button
                    type="button"
                    onClick={() => setAiPanelOpen((v) => !v)}
                    className="inline-flex h-9 items-center gap-1.5 rounded-xl bg-slate-100 px-2.5 text-xs font-semibold text-slate-700 hover:bg-sky-50 hover:text-sky-700 dark:bg-white/[0.06] dark:text-slate-200 dark:hover:bg-sky-500/15 dark:hover:text-sky-300"
                  >
                    <Sparkles className="h-3.5 w-3.5 text-sky-600 dark:text-sky-400" aria-hidden="true" />
                    <span className="hidden lg:inline">{tr('Daily prompt')}</span>
                  </button>
                  <button
                    type="button"
                    data-testid="notes-fullscreen-toggle"
                    onClick={() => setDistractionFree((v) => !v)}
                    className="inline-flex h-9 items-center gap-1.5 rounded-xl bg-slate-100 px-2.5 text-xs font-semibold text-slate-700 hover:bg-slate-200 dark:bg-white/[0.06] dark:text-slate-200 dark:hover:bg-white/[0.12]"
                  >
                    {distractionFree ? (
                      <>
                        <Minimize2 className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>{tr('Exit focus')}</span>
                      </>
                    ) : (
                      <>
                        <Maximize2 className="h-3.5 w-3.5" aria-hidden="true" />
                        <span className="hidden xl:inline">{tr('Full screen')}</span>
                      </>
                    )}
                  </button>
                </div>
              </div>

              {/* Optional Collapsible AI Daily Prompt Drawer */}
              <AnimatePresence>
                {aiPanelOpen && (
                  <motion.div
                    initial={{ opacity: 0, y: -6 }}
                    animate={{ opacity: 1, y: 0 }}
                    exit={{ opacity: 0, y: -6 }}
                    transition={{ duration: 0.16, ease: EASE_SETTLE }}
                    className="surface-muted space-y-3 p-4"
                  >
                    <form
                      onSubmit={(e) => void handleGenerateDailyPrompt(e)}
                      className="flex flex-wrap items-center justify-between gap-2"
                    >
                      <div className="flex items-center gap-2 text-xs font-semibold text-sky-700 dark:text-sky-400">
                        <Compass className="h-4 w-4" aria-hidden="true" />
                        <span>{tr('AI Daily Prompt')}</span>
                        <button
                          type="button"
                          onClick={() => setAiDisclosureOpen((v) => !v)}
                          aria-label={tr('AI prompt transparency disclosure')}
                          className="inline-flex h-6 w-6 items-center justify-center rounded-md text-slate-500 hover:bg-white/60 dark:hover:bg-white/10"
                        >
                          <Info className="h-3.5 w-3.5" />
                        </button>
                      </div>
                      <div className="flex items-center gap-2">
                        <TurnstileChallenge
                          honeypot={honeypot}
                          onHoneypotChange={setHoneypot}
                          onTokenChange={setCaptchaToken}
                          resetCounter={turnstileResetKey}
                          compact
                        />
                        <button
                          type="submit"
                          disabled={aiLoading}
                          className="btn-primary min-h-9 px-3.5 text-xs disabled:opacity-60"
                        >
                          {aiLoading ? (
                            <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" />
                          ) : (
                            <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
                          )}
                          <span>{aiPrompt ? tr('New prompt') : tr('Suggest prompt')}</span>
                        </button>
                      </div>
                    </form>
                    {aiDisclosureOpen && (
                      <p className="text-xs text-slate-600 dark:text-slate-400">
                        {tr('Generated from your current streak, habit rate, and goal titles.')}
                      </p>
                    )}
                    {aiLoading && <SkeletonPromptCard label={tr('Generating Prompt...')} />}
                    {aiError && (
                      <p className="text-xs font-medium text-red-600 dark:text-red-400">{aiError}</p>
                    )}
                    {aiPrompt && !aiLoading && (
                      <div className="space-y-2 rounded-xl bg-white p-4 dark:bg-[#101824]">
                        <p className="text-sm font-semibold text-slate-900 dark:text-white">
                          {aiPrompt.question}
                        </p>
                        <p className="text-xs text-slate-500 italic dark:text-slate-400">
                          {aiPrompt.writingStarter}
                        </p>
                        <div className="flex flex-wrap gap-2 pt-1">
                          <button
                            type="button"
                            onClick={handleInsertPromptIntoNote}
                            className="btn-quiet min-h-8 px-3 text-xs"
                          >
                            {tr('Insert into note')}
                          </button>
                          <button
                            type="button"
                            onClick={handleNewNoteFromPrompt}
                            className="btn-quiet min-h-8 px-3 text-xs"
                          >
                            {tr('New note from prompt')}
                          </button>
                        </div>
                      </div>
                    )}
                  </motion.div>
                )}
              </AnimatePresence>

              {/* Big Editorial Title */}
              <label htmlFor="active-note-title" className="sr-only">
                {tr('Note title')}
              </label>
              <input
                id="active-note-title"
                type="text"
                autoCapitalize="sentences"
                enterKeyHint="next"
                maxLength={160}
                value={activeNote.title}
                onChange={(e) => onUpdateNote(activeNote.id, { title: e.target.value })}
                placeholder={tr('Untitled note')}
                className="font-display w-full bg-transparent text-2xl font-bold tracking-tight text-slate-900 placeholder:text-slate-300 focus:outline-none sm:text-3xl dark:text-white dark:placeholder:text-slate-600"
              />

              {/* Inline Tags Row */}
              <div className="flex flex-wrap items-center gap-2">
                {activeNoteTags.map((tag) => (
                  <span
                    key={tag}
                    className="inline-flex items-center gap-1 rounded-lg bg-slate-100 px-2.5 py-1 text-xs font-medium text-slate-700 dark:bg-white/[0.06] dark:text-slate-300"
                  >
                    <span>#{tag}</span>
                    <button
                      type="button"
                      aria-label={tr('Remove tag {tag}', { tag })}
                      onClick={() => handleRemoveTag(tag)}
                      className="text-slate-400 hover:text-red-500"
                    >
                      <X className="h-3 w-3" />
                    </button>
                  </span>
                ))}
                <input
                  type="text"
                  value={tagDraft}
                  onChange={(e) => setTagDraft(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' || e.key === ',') {
                      e.preventDefault();
                      handleAddTag(tagDraft);
                    }
                  }}
                  onBlur={() => {
                    if (tagDraft.trim()) handleAddTag(tagDraft);
                  }}
                  placeholder={tr('+ Add tag')}
                  aria-label={tr('Add tag')}
                  className="h-7 w-24 bg-transparent text-xs text-slate-700 placeholder:text-slate-400 focus:w-32 focus:outline-none dark:text-slate-200"
                />
              </div>

              {/* Clean Compact Formatting & Block Toolbar */}
              <div
                role="toolbar"
                aria-label={tr('Note formatting controls')}
                className="flex flex-nowrap items-center gap-1 overflow-x-auto overscroll-x-contain pt-1 pb-1 sm:flex-wrap sm:overflow-visible [&>*]:shrink-0"
              >
                <button
                  type="button"
                  disabled={!historyMeta.canUndo}
                  aria-label={tr('Undo')}
                  title={tr('Undo (Ctrl+Z)')}
                  onClick={handleUndo}
                  className="inline-flex h-9 w-9 items-center justify-center rounded-lg text-slate-600 transition-colors hover:bg-slate-100 hover:text-slate-900 disabled:opacity-35 dark:text-slate-300 dark:hover:bg-white/[0.08] dark:hover:text-white"
                >
                  <Undo2 className="h-4 w-4" aria-hidden="true" />
                </button>
                <button
                  type="button"
                  disabled={!historyMeta.canRedo}
                  aria-label={tr('Redo')}
                  title={tr('Redo (Ctrl+Shift+Z)')}
                  onClick={handleRedo}
                  className="me-1 inline-flex h-9 w-9 items-center justify-center rounded-lg text-slate-600 transition-colors hover:bg-slate-100 hover:text-slate-900 disabled:opacity-35 dark:text-slate-300 dark:hover:bg-white/[0.08] dark:hover:text-white"
                >
                  <Redo2 className="h-4 w-4" aria-hidden="true" />
                </button>

                <select
                  id="editor-font-family"
                  aria-label={tr('Font type')}
                  value={activeNote.fontFamily}
                  onChange={(e) =>
                    onUpdateNote(activeNote.id, {
                      fontFamily: e.target.value as NoteFontFamily,
                    })
                  }
                  className="h-9 rounded-lg bg-slate-100 px-2.5 text-xs font-medium text-slate-700 dark:bg-white/[0.06] dark:text-slate-200"
                >
                  <option value="sans">{tr('Sans')}</option>
                  <option value="serif">{tr('Serif')}</option>
                  <option value="mono">{tr('Mono')}</option>
                </select>
                <select
                  id="editor-font-size"
                  aria-label={tr('Font size')}
                  value={activeNote.fontSize}
                  onChange={(e) =>
                    onUpdateNote(activeNote.id, {
                      fontSize: e.target.value as NoteFontSize,
                    })
                  }
                  className="me-1 h-9 rounded-lg bg-slate-100 px-2.5 text-xs font-medium text-slate-700 dark:bg-white/[0.06] dark:text-slate-200"
                >
                  <option value="sm">{tr('Small')}</option>
                  <option value="base">{tr('Normal')}</option>
                  <option value="lg">{tr('Large')}</option>
                  <option value="xl">{tr('XL')}</option>
                </select>

                {(
                  [
                    { label: 'Bold', Icon: Bold, onClick: () => runCommand('bold') },
                    { label: 'Italic', Icon: Italic, onClick: () => runCommand('italic') },
                    { label: 'Underline', Icon: Underline, onClick: () => runCommand('underline') },
                    { label: 'Strikethrough', Icon: Strikethrough, onClick: () => runCommand('strikeThrough') },
                    { label: 'Heading 1', Icon: Heading1, onClick: () => runCommand('formatBlock', 'H1') },
                    { label: 'Heading 2', Icon: Heading2, onClick: () => runCommand('formatBlock', 'H2') },
                    { label: 'Bullet list', Icon: List, onClick: () => runCommand('insertUnorderedList') },
                    { label: 'Numbered list', Icon: ListOrdered, onClick: () => runCommand('insertOrderedList') },
                    { label: 'Quote block', Icon: Quote, onClick: () => runCommand('formatBlock', 'BLOCKQUOTE') },
                    {
                      label: 'Checklist item',
                      Icon: CheckSquare,
                      onClick: () =>
                        insertHtmlAtCursor(
                          `<p><input type="checkbox"> <span>${escapeHtml(tr('Action item'))}</span></p>`
                        ),
                    },
                    { label: 'Outdent', Icon: IndentDecrease, onClick: () => handleAdjustIndent(-1) },
                    { label: 'Indent', Icon: IndentIncrease, onClick: () => handleAdjustIndent(1) },
                    { label: 'Toggle section', Icon: ChevronRight, onClick: handleInsertToggle },
                    { label: 'Inline code', Icon: Code, onClick: () => insertHtmlAtCursor('<code>code</code>') },
                    { label: 'Divider', Icon: Minus, onClick: () => runCommand('insertHorizontalRule') },
                    { label: 'Table', Icon: Table, onClick: handleInsertTable },
                  ] as const
                ).map(({ label, Icon, onClick }) => (
                  <button
                    key={label}
                    type="button"
                    aria-label={tr(label)}
                    title={tr(label)}
                    onClick={onClick}
                    className="inline-flex h-9 w-9 items-center justify-center rounded-lg text-slate-600 transition-colors hover:bg-slate-100 hover:text-slate-900 dark:text-slate-300 dark:hover:bg-white/[0.08] dark:hover:text-white"
                  >
                    <Icon className="h-4 w-4" aria-hidden="true" />
                  </button>
                ))}

                {/* Callout Popover */}
                <div className="relative" data-editor-popover="true">
                  <button
                    type="button"
                    aria-expanded={calloutMenuOpen}
                    aria-label={tr('Insert callout box')}
                    title={tr('Insert callout box')}
                    onClick={() => {
                      setCalloutMenuOpen((v) => !v);
                      setChecklistMenuOpen(false);
                      setExportMenuOpen(false);
                    }}
                    className="inline-flex h-9 items-center gap-0.5 rounded-lg px-2 text-xs font-medium text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-white/[0.08]"
                  >
                    <Lightbulb className="h-4 w-4" aria-hidden="true" />
                    <ChevronDown className="h-3 w-3" aria-hidden="true" />
                  </button>
                  {calloutMenuOpen && (
                    <div
                      role="menu"
                      className="absolute start-0 top-10 z-30 w-44 rounded-xl border border-slate-200 bg-white p-1.5 shadow-xl dark:border-white/10 dark:bg-[#131d2c]"
                    >
                      <button
                        type="button"
                        role="menuitem"
                        onClick={() => handleInsertCallout('info')}
                        className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-start text-xs font-medium text-sky-700 hover:bg-sky-50 dark:text-sky-300 dark:hover:bg-sky-500/15"
                      >
                        <Info className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>{tr('Note callout')}</span>
                      </button>
                      <button
                        type="button"
                        role="menuitem"
                        onClick={() => handleInsertCallout('tip')}
                        className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-start text-xs font-medium text-emerald-700 hover:bg-emerald-50 dark:text-emerald-300 dark:hover:bg-emerald-500/15"
                      >
                        <Lightbulb className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>{tr('Tip callout')}</span>
                      </button>
                      <button
                        type="button"
                        role="menuitem"
                        onClick={() => handleInsertCallout('warning')}
                        className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-start text-xs font-medium text-amber-700 hover:bg-amber-50 dark:text-amber-300 dark:hover:bg-amber-500/15"
                      >
                        <AlertTriangle className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>{tr('Warning callout')}</span>
                      </button>
                    </div>
                  )}
                </div>

                {/* Checklist Bulk Actions Popover */}
                <div className="relative" data-editor-popover="true">
                  <button
                    type="button"
                    aria-expanded={checklistMenuOpen}
                    onClick={() => {
                      setChecklistMenuOpen((v) => !v);
                      setCalloutMenuOpen(false);
                      setExportMenuOpen(false);
                    }}
                    className="inline-flex h-9 items-center gap-1 rounded-lg px-2 text-xs font-medium text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-white/[0.08]"
                  >
                    <span>{tr('Checklist')}</span>
                    <ChevronDown className="h-3 w-3" aria-hidden="true" />
                  </button>
                  {checklistMenuOpen && (
                    <div
                      role="menu"
                      className="absolute start-0 top-10 z-30 w-48 rounded-xl border border-slate-200 bg-white p-1.5 shadow-xl dark:border-white/10 dark:bg-[#131d2c]"
                    >
                      <button
                        type="button"
                        role="menuitem"
                        onClick={() => handleBulkChecklistAction('sinkChecked')}
                        className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-start text-xs font-medium text-slate-700 hover:bg-slate-100 dark:text-slate-200 dark:hover:bg-white/[0.08]"
                      >
                        <ArrowDown className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>{tr('Sink checked below')}</span>
                      </button>
                      <button
                        type="button"
                        role="menuitem"
                        onClick={() => handleBulkChecklistAction('checkAll')}
                        className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-start text-xs font-medium text-slate-700 hover:bg-slate-100 dark:text-slate-200 dark:hover:bg-white/[0.08]"
                      >
                        <CheckSquare className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>{tr('Check all')}</span>
                      </button>
                      <button
                        type="button"
                        role="menuitem"
                        onClick={() => handleBulkChecklistAction('uncheckAll')}
                        className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-start text-xs font-medium text-slate-700 hover:bg-slate-100 dark:text-slate-200 dark:hover:bg-white/[0.08]"
                      >
                        <Minus className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>{tr('Uncheck all')}</span>
                      </button>
                      <button
                        type="button"
                        role="menuitem"
                        onClick={() => handleBulkChecklistAction('clearChecked')}
                        className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-start text-xs font-medium text-red-600 hover:bg-red-50 dark:text-red-400 dark:hover:bg-red-950/40"
                      >
                        <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>{tr('Clear checked')}</span>
                      </button>
                    </div>
                  )}
                </div>

                <button
                  type="button"
                  onClick={handleDuplicateCurrentBlock}
                  aria-label={tr('Duplicate line')}
                  title={tr('Duplicate line (Ctrl+Shift+D)')}
                  className="inline-flex h-9 w-9 items-center justify-center rounded-lg text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-white/[0.08]"
                >
                  <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                </button>
                <button
                  type="button"
                  onClick={() => handleMoveCurrentBlock(-1)}
                  aria-label={tr('Move block up')}
                  title={tr('Move block up (Alt+Up)')}
                  className="inline-flex h-9 w-8 items-center justify-center rounded-lg text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-white/[0.08]"
                >
                  <ArrowUp className="h-3.5 w-3.5" aria-hidden="true" />
                </button>
                <button
                  type="button"
                  onClick={() => handleMoveCurrentBlock(1)}
                  aria-label={tr('Move block down')}
                  title={tr('Move block down (Alt+Down)')}
                  className="inline-flex h-9 w-8 items-center justify-center rounded-lg text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-white/[0.08]"
                >
                  <ArrowDown className="h-3.5 w-3.5" aria-hidden="true" />
                </button>
                <button
                  type="button"
                  onClick={handleAddTableRow}
                  className="h-9 rounded-lg px-2 text-xs font-medium text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-white/[0.08]"
                >
                  {tr('+ Row')}
                </button>
                <button
                  type="button"
                  onClick={handleAddTableColumn}
                  className="h-9 rounded-lg px-2 text-xs font-medium text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-white/[0.08]"
                >
                  {tr('+ Col')}
                </button>
              </div>
            </div>

            {/* Collapsible Find & Replace Bar */}
            <AnimatePresence>
              {findOpen && (
                <motion.div
                  initial={{ opacity: 0, height: 0 }}
                  animate={{ opacity: 1, height: 'auto' }}
                  exit={{ opacity: 0, height: 0 }}
                  transition={{ duration: 0.14 }}
                  data-no-keycap-scope="true"
                  className="overflow-hidden border-b border-slate-100 bg-slate-50/80 dark:border-white/[0.06] dark:bg-white/[0.02]"
                >
                  <div className="flex flex-wrap items-center gap-2 px-5 py-2.5 sm:px-8">
                    <div className="relative min-w-[140px] flex-1">
                      <Search className="absolute start-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400" aria-hidden="true" />
                      <input
                        ref={findInputRef}
                        type="text"
                        value={findQuery}
                        onChange={(e) => setFindQuery(e.target.value)}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter') {
                            e.preventDefault();
                            handleFindNavigate(e.shiftKey ? -1 : 1);
                          }
                        }}
                        placeholder={tr('Find in note...')}
                        aria-label={tr('Find in note')}
                        className="h-8 w-full rounded-lg border border-slate-200 bg-white ps-8 pe-2 text-xs text-slate-900 focus:border-sky-500 focus:outline-none dark:border-white/10 dark:bg-[#0f172a] dark:text-slate-100"
                      />
                    </div>
                    <div className="relative min-w-[140px] flex-1">
                      <Replace className="absolute start-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400" aria-hidden="true" />
                      <input
                        type="text"
                        value={replaceQuery}
                        onChange={(e) => setReplaceQuery(e.target.value)}
                        placeholder={tr('Replace with...')}
                        aria-label={tr('Replace with')}
                        className="h-8 w-full rounded-lg border border-slate-200 bg-white ps-8 pe-2 text-xs text-slate-900 focus:border-sky-500 focus:outline-none dark:border-white/10 dark:bg-[#0f172a] dark:text-slate-100"
                      />
                    </div>
                    <span className="font-mono text-[11px] text-slate-500 tabular-nums dark:text-slate-400">
                      {findQuery.trim()
                        ? findMatchCount > 0
                          ? `${activeMatchIdx + 1}/${findMatchCount}`
                          : '0/0'
                        : '—'}
                    </span>
                    <button
                      type="button"
                      disabled={findMatchCount === 0}
                      onClick={() => handleFindNavigate(-1)}
                      aria-label={tr('Previous match')}
                      className="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-white text-slate-600 hover:bg-slate-100 disabled:opacity-40 dark:bg-white/[0.06] dark:text-slate-200"
                    >
                      <ChevronUp className="h-3.5 w-3.5" aria-hidden="true" />
                    </button>
                    <button
                      type="button"
                      disabled={findMatchCount === 0}
                      onClick={() => handleFindNavigate(1)}
                      aria-label={tr('Next match')}
                      className="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-white text-slate-600 hover:bg-slate-100 disabled:opacity-40 dark:bg-white/[0.06] dark:text-slate-200"
                    >
                      <ChevronDown className="h-3.5 w-3.5" aria-hidden="true" />
                    </button>
                    <button
                      type="button"
                      disabled={findMatchCount === 0}
                      onClick={handleReplaceCurrent}
                      className="h-8 rounded-lg bg-white px-2.5 text-xs font-semibold text-slate-700 hover:bg-slate-100 disabled:opacity-40 dark:bg-white/[0.06] dark:text-slate-200"
                    >
                      {tr('Replace')}
                    </button>
                    <button
                      type="button"
                      disabled={findMatchCount === 0}
                      onClick={handleReplaceAll}
                      className="h-8 rounded-lg bg-sky-600 px-2.5 text-xs font-semibold text-white hover:bg-sky-700 disabled:opacity-40"
                    >
                      {tr('All')}
                    </button>
                    <button
                      type="button"
                      onClick={() => setFindOpen(false)}
                      aria-label={tr('Close find and replace')}
                      className="inline-flex h-8 w-8 items-center justify-center rounded-lg text-slate-400 hover:bg-slate-200/70 hover:text-slate-700 dark:hover:bg-white/10"
                    >
                      <X className="h-3.5 w-3.5" aria-hidden="true" />
                    </button>
                  </div>
                </motion.div>
              )}
            </AnimatePresence>

            {/* Writing Area + Optional Heading Outline Panel + Slash Menu */}
            <div className="relative flex min-h-0 flex-1 overflow-hidden">
              <div className="relative flex flex-1 flex-col overflow-y-auto px-5 py-5 sm:px-8 sm:py-6">
                <div
                  ref={editorRef}
                  role="textbox"
                  aria-label={tr('Rich note editor')}
                  aria-multiline="true"
                  contentEditable
                  suppressContentEditableWarning
                  onInput={handleEditorInput}
                  onPaste={handleEditorPaste}
                  onKeyDown={handleEditorKeyDown}
                  onBlur={syncHtmlFromEditor}
                  style={{ fontSize: SIZE_STYLE[activeNote.fontSize] }}
                  className={`kiosk-rich-editor min-h-[260px] w-full flex-1 focus:outline-none ${FONT_CLASS[activeNote.fontFamily]}`}
                />

                <AnimatePresence>
                  {slashOpen && filteredSlashCommands.length > 0 && (
                    <motion.div
                      initial={{ opacity: 0, y: 4, scale: 0.98 }}
                      animate={{ opacity: 1, y: 0, scale: 1 }}
                      exit={{ opacity: 0, y: 4, scale: 0.98 }}
                      transition={{ duration: 0.12 }}
                      role="menu"
                      data-no-keycap-scope="true"
                      aria-label={tr('Insert block menu')}
                      className="surface-elevated absolute bottom-6 start-6 z-30 max-h-72 w-64 overflow-y-auto p-1.5"
                    >
                      <div className="px-2.5 py-1.5 text-[11px] font-semibold text-slate-500 dark:text-slate-400">
                        {tr('Insert block')}
                      </div>
                      {filteredSlashCommands.map((cmd, idx) => {
                        const active = idx === slashIndex;
                        const Icon = cmd.Icon;
                        return (
                          <button
                            key={cmd.id}
                            type="button"
                            role="menuitem"
                            onMouseDown={(e) => {
                              e.preventDefault();
                              executeSlashCommand(cmd);
                            }}
                            className={`flex w-full items-center gap-2.5 rounded-xl px-2.5 py-2 text-start text-sm transition-colors ${
                              active
                                ? 'bg-sky-50 font-semibold text-sky-700 dark:bg-sky-500/15 dark:text-sky-300'
                                : 'text-slate-700 hover:bg-slate-100 dark:text-slate-200 dark:hover:bg-white/[0.06]'
                            }`}
                          >
                            <Icon className="h-4 w-4 shrink-0" aria-hidden="true" />
                            <span className="flex-1 truncate">{cmd.label}</span>
                            <span className="font-mono text-[11px] text-slate-400">/{cmd.hint}</span>
                          </button>
                        );
                      })}
                    </motion.div>
                  )}
                </AnimatePresence>
              </div>

              {outlineOpen && (
                <aside
                  data-no-keycap-scope="true"
                  aria-label={tr('Heading outline')}
                  className="absolute inset-y-0 end-0 z-20 flex w-60 shrink-0 flex-col gap-1 overflow-y-auto border-s border-slate-200 bg-white/95 p-4 shadow-xl backdrop-blur md:static md:w-56 md:bg-slate-50/60 md:shadow-none dark:border-white/[0.08] dark:bg-[#101824]/95 md:dark:bg-white/[0.02]"
                >
                  <div className="mb-1 flex items-center justify-between">
                    <span className="text-xs font-semibold text-slate-600 dark:text-slate-300">
                      {tr('Outline')}
                    </span>
                    <button
                      type="button"
                      onClick={() => setOutlineOpen(false)}
                      aria-label={tr('Close outline')}
                      className="rounded p-0.5 text-slate-400 hover:text-slate-700 dark:hover:text-slate-200"
                    >
                      <X className="h-3.5 w-3.5" aria-hidden="true" />
                    </button>
                  </div>
                  {headings.length === 0 ? (
                    <p className="text-xs text-slate-400 dark:text-slate-500">
                      {tr('Add H1, H2, or H3 headings to navigate quickly.')}
                    </p>
                  ) : (
                    headings.map((h) => (
                      <button
                        key={`${h.index}-${h.text}`}
                        type="button"
                        onClick={() => handleJumpToHeading(h.index)}
                        className={`truncate rounded-lg py-1.5 text-start text-xs transition-colors hover:bg-slate-200/60 dark:hover:bg-white/[0.08] ${
                          h.level === 1
                            ? 'px-2 font-semibold text-slate-900 dark:text-white'
                            : h.level === 2
                            ? 'ps-4 pe-2 font-medium text-slate-700 dark:text-slate-200'
                            : 'ps-6 pe-2 text-slate-500 dark:text-slate-400'
                        }`}
                      >
                        {h.text}
                      </button>
                    ))
                  )}
                </aside>
              )}
            </div>

            {/* Quiet Canvas Footer */}
            <div className="flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 px-5 py-3 text-xs text-slate-500 sm:px-8 dark:border-white/[0.06] dark:text-slate-400">
              <span>
                {editorToast ? (
                  <span className="font-medium text-sky-700 dark:text-sky-400">{editorToast}</span>
                ) : (
                  tr('Type / for blocks, [] for checklist, Tab to indent, Alt+Up/Down to move')
                )}
              </span>
              <div className="flex flex-wrap items-center gap-3 font-mono tabular-nums">
                <span>{tr('{n} words', { n: wordCount })}</span>
                {readingMinutes > 0 && (
                  <span>{tr('{n} min read', { n: readingMinutes })}</span>
                )}
                {checklistStats.total > 0 && (
                  <span>
                    {checklistStats.checked}/{checklistStats.total} {tr('done')}
                  </span>
                )}
                <span>{activeNote.updatedAt}</span>
              </div>
            </div>
          </>
        )}
      </section>
    </div>
  );
};
