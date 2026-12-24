import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Bold,
  Calendar,
  CheckSquare,
  Code,
  Compass,
  Heading1,
  Heading2,
  Info,
  Italic,
  List,
  ListOrdered,
  Loader2,
  Maximize2,
  Minimize2,
  Minus,
  PanelLeftClose,
  PanelLeftOpen,
  Pin,
  Plus,
  Quote,
  RefreshCw,
  Search,
  Sparkles,
  Strikethrough,
  Table,
  Tag,
  Trash2,
  Underline,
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
import { escapeHtml, sanitizeRichHtml } from '../utils/validation';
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

const NOTEBOOKS: Array<NoteNotebook | 'All'> = [
  'All',
  'Diary',
  'Goals & Vision',
  'Urge Reflection',
  'Notes',
];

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
  const plain = html.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim();
  if (!plain) return '';
  return plain.length > maxLen ? `${plain.slice(0, maxLen)}…` : plain;
}

function countWords(html: string): number {
  const plain = html.replace(/<[^>]+>/g, ' ').trim();
  if (!plain) return 0;
  return plain.split(/\s+/).filter(Boolean).length;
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
  const [notebookFilter, setNotebookFilter] = useState<NoteNotebook | 'All'>('All');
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
  const aiAbortRef = useRef<AbortController | null>(null);
  const aiCooldownUntilRef = useRef<number>(0);
  const isMountedRef = useRef(true);

  useEffect(() => {
    isMountedRef.current = true;
    return () => {
      isMountedRef.current = false;
      aiAbortRef.current?.abort();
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
    if (!distractionFree) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape' && !slashOpen) {
        setDistractionFree(false);
      }
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [distractionFree, slashOpen]);

  const allTags = useMemo(() => collectAllNoteTags(notes), [notes]);

  const visibleNotes = useMemo(
    () => filterNotes(notes, notebookFilter, searchQuery, tagFilter),
    [notes, notebookFilter, searchQuery, tagFilter]
  );

  const notesPagination = useMemo(
    () => paginateItems(visibleNotes, notesPage, Math.max(DEFAULT_PAGE_SIZE, 12)),
    [visibleNotes, notesPage]
  );

  useEffect(() => {
    setNotesPage(1);
  }, [notebookFilter, searchQuery, tagFilter]);

  const activeNote = useMemo(
    () => notes.find((n) => n.id === selectedNoteId) ?? visibleNotes[0] ?? notes[0] ?? null,
    [notes, selectedNoteId, visibleNotes]
  );

  const activeNoteTags = useMemo(
    () => normalizeNoteTags(activeNote?.tags),
    [activeNote?.tags]
  );

  const wordCount = useMemo(
    () => (activeNote ? countWords(activeNote.htmlContent) : 0),
    [activeNote]
  );

  useEffect(() => {
    if (editorRef.current && activeNote) {
      if (editorRef.current.dataset.noteId !== activeNote.id) {
        editorRef.current.innerHTML = sanitizeRichHtml(activeNote.htmlContent);
        editorRef.current.dataset.noteId = activeNote.id;
      }
    }
  }, [activeNote]);

  const syncHtmlFromEditor = () => {
    if (!editorRef.current || !activeNote) return;
    onUpdateNote(activeNote.id, { htmlContent: sanitizeRichHtml(editorRef.current.innerHTML) });
  };

  const runCommand = (command: string, value?: string) => {
    if (!editorRef.current || !activeNote) return;
    editorRef.current.focus();
    document.execCommand(command, false, value);
    syncHtmlFromEditor();
  };

  const insertHtmlAtCursor = (html: string) => {
    if (!editorRef.current || !activeNote) return;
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
          insertHtmlAtCursor(`<p><input type="checkbox" /> <span>${tr('Action item')}</span></p>`),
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

  const handleEditorInput = () => {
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
    if (!slashOpen) return;
    if (e.key === 'Escape') {
      e.preventDefault();
      setSlashOpen(false);
      setSlashQuery('');
    } else if (e.key === 'ArrowDown') {
      e.preventDefault();
      setSlashIndex((i) =>
        filteredSlashCommands.length === 0 ? 0 : (i + 1) % filteredSlashCommands.length
      );
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setSlashIndex((i) =>
        filteredSlashCommands.length === 0
          ? 0
          : (i - 1 + filteredSlashCommands.length) % filteredSlashCommands.length
      );
    } else if (e.key === 'Enter' && filteredSlashCommands.length > 0) {
      e.preventDefault();
      executeSlashCommand(filteredSlashCommands[slashIndex] ?? filteredSlashCommands[0]);
    }
  };

  const handleInsertTemplate = (type: 'journal' | 'goals' | 'reflection') => {
    const todayStr = formatIsoDate();
    if (type === 'journal') {
      onCreateNote(
        'Diary',
        tr('Daily Journal — {date}', { date: todayStr }),
        `<h2>${tr('Morning intention')}</h2>` +
          `<p>${tr('What single outcome would make today feel complete?')}</p>` +
          `<h2>${tr('Key priorities')}</h2>` +
          `<p><input type="checkbox" /> <span>${tr('Priority 1')}</span></p>` +
          `<p><input type="checkbox" /> <span>${tr('Priority 2')}</span></p>` +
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
    if (tagFilter === tagToRemove && !notes.some((n) => n.id !== activeNote.id && normalizeNoteTags(n.tags).includes(tagToRemove))) {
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

  const editorShell = (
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
                onClick={() =>
                  onCreateNote(
                    notebookFilter === 'All' ? 'Diary' : notebookFilter,
                    tr('Untitled Note')
                  )
                }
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

          {/* One-Click Templates */}
          <div className="grid grid-cols-3 gap-2">
            {(
              [
                { id: 'journal', label: tr('Journal') },
                { id: 'goals', label: tr('Goals') },
                { id: 'reflection', label: tr('Reflection') },
              ] as const
            ).map((tpl) => (
              <button
                key={tpl.id}
                type="button"
                onClick={() => handleInsertTemplate(tpl.id)}
                className="min-h-10 rounded-xl bg-slate-100/90 px-2 text-xs font-semibold text-slate-700 transition-colors hover:bg-sky-50 hover:text-sky-700 dark:bg-white/[0.05] dark:text-slate-200 dark:hover:bg-sky-500/15 dark:hover:text-sky-300"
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
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder={tr('Search notes, content, or tags...')}
              className="h-11 w-full rounded-xl bg-slate-100 ps-10 pe-3 text-sm text-slate-900 placeholder:text-slate-400 focus:outline-2 focus:outline-sky-500 dark:bg-white/[0.05] dark:text-slate-100 dark:placeholder:text-slate-500"
            />
          </div>

          {/* Notebook Filter */}
          <div className="flex flex-wrap gap-1.5">
            {NOTEBOOKS.map((nb) => {
              const active = notebookFilter === nb;
              return (
                <button
                  key={nb}
                  type="button"
                  aria-pressed={active}
                  onClick={() => setNotebookFilter(nb)}
                  className={`min-h-9 rounded-lg px-3 text-xs font-semibold transition-colors ${
                    active
                      ? 'bg-sky-600 text-white'
                      : 'bg-slate-100/80 text-slate-600 hover:bg-slate-200/80 dark:bg-white/[0.04] dark:text-slate-300 dark:hover:bg-white/[0.1]'
                  }`}
                >
                  {tr(nb)}
                </button>
              );
            })}
          </div>

          {/* Tag Filter Bar */}
          {allTags.length > 0 && (
            <div className="flex flex-wrap items-center gap-1.5">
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
          <div className="flex-1 space-y-2.5 overflow-y-auto pe-1 lg:max-h-[calc(100vh-24rem)]">
            {notesPagination.totalItems === 0 ? (
              <div className="rounded-2xl bg-slate-50 px-4 py-8 text-center text-sm text-slate-500 dark:bg-white/[0.03] dark:text-slate-400">
                <p>
                  {searchQuery.trim() || notebookFilter !== 'All' || tagFilter
                    ? tr('No notes match your current filter.')
                    : tr('No notes yet. Pick a template above to start writing.')}
                </p>
                {(searchQuery.trim() || notebookFilter !== 'All' || tagFilter) && (
                  <button
                    type="button"
                    onClick={() => {
                      setSearchQuery('');
                      setNotebookFilter('All');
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
                          <span>{tr(note.notebook)}</span>
                          <span aria-hidden="true">/</span>
                          <span className="font-mono tabular-nums">{note.updatedAt}</span>
                          {noteTags.slice(0, 2).map((t) => (
                            <span key={t} className="text-sky-700 dark:text-sky-400">
                              #{t}
                            </span>
                          ))}
                        </div>
                      </button>
                      <div className="flex shrink-0 flex-col gap-0.5">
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
                onClick={() => handleInsertTemplate('reflection')}
                className="btn-quiet min-h-11 px-5 text-sm"
              >
                {tr('New Reflection')}
              </button>
            </div>
          </div>
        ) : (
          <>
            {/* Top Canvas Bar */}
            <div className="space-y-3 border-b border-slate-100 px-6 pt-5 pb-4 sm:px-8 dark:border-white/[0.06]">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  {!distractionFree && listCollapsed && (
                    <button
                      type="button"
                      onClick={() => setListCollapsed(false)}
                      aria-label={tr('Expand notes list')}
                      title={tr('Expand notes list')}
                      className="inline-flex h-10 w-10 items-center justify-center rounded-xl bg-slate-100 text-slate-600 hover:bg-slate-200 dark:bg-white/[0.06] dark:text-slate-300 dark:hover:bg-white/[0.12]"
                    >
                      <PanelLeftOpen className="h-4 w-4" aria-hidden="true" />
                    </button>
                  )}
                  <select
                    id="active-note-notebook"
                    aria-label={tr('Notebook')}
                    value={activeNote.notebook}
                    onChange={(e) =>
                      onUpdateNote(activeNote.id, {
                        notebook: e.target.value as NoteNotebook,
                      })
                    }
                    className="h-9 rounded-xl bg-slate-100 px-3 text-xs font-semibold text-slate-700 dark:bg-white/[0.06] dark:text-slate-200"
                  >
                    <option value="Diary">{tr('Diary')}</option>
                    <option value="Goals & Vision">{tr('Goals & Vision')}</option>
                    <option value="Urge Reflection">{tr('Urge Reflection')}</option>
                    <option value="Notes">{tr('Notes')}</option>
                  </select>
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
                </div>

                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => setAiPanelOpen((v) => !v)}
                    className="inline-flex h-9 items-center gap-1.5 rounded-xl bg-slate-100 px-3 text-xs font-semibold text-slate-700 hover:bg-sky-50 hover:text-sky-700 dark:bg-white/[0.06] dark:text-slate-200 dark:hover:bg-sky-500/15 dark:hover:text-sky-300"
                  >
                    <Sparkles className="h-3.5 w-3.5 text-sky-600 dark:text-sky-400" aria-hidden="true" />
                    <span className="hidden sm:inline">{tr('Daily prompt')}</span>
                  </button>
                  <button
                    type="button"
                    data-testid="notes-fullscreen-toggle"
                    onClick={() => setDistractionFree((v) => !v)}
                    className="inline-flex h-9 items-center gap-1.5 rounded-xl bg-slate-100 px-3 text-xs font-semibold text-slate-700 hover:bg-slate-200 dark:bg-white/[0.06] dark:text-slate-200 dark:hover:bg-white/[0.12]"
                  >
                    {distractionFree ? (
                      <>
                        <Minimize2 className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>{tr('Exit focus')}</span>
                      </>
                    ) : (
                      <>
                        <Maximize2 className="h-3.5 w-3.5" aria-hidden="true" />
                        <span className="hidden sm:inline">{tr('Full screen')}</span>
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

              {/* Clean Compact Formatting Toolbar */}
              <div
                role="toolbar"
                aria-label={tr('Note formatting controls')}
                className="flex flex-wrap items-center gap-1 pt-1"
              >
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
                          `<p><input type="checkbox" /> <span>${tr('Action item')}</span></p>`
                        ),
                    },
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

            {/* Wide Calm Writing Area + Slash Commands Menu */}
            <div className="relative flex flex-1 flex-col overflow-y-auto px-6 py-5 sm:px-8 sm:py-6">
              <div
                ref={editorRef}
                role="textbox"
                aria-label={tr('Rich note editor')}
                aria-multiline="true"
                contentEditable
                suppressContentEditableWarning
                onInput={handleEditorInput}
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
                    aria-label={tr('Insert block menu')}
                    className="surface-elevated absolute bottom-16 start-8 z-30 w-64 overflow-hidden p-1.5"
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

            {/* Quiet Canvas Footer */}
            <div className="flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 px-6 py-3 text-xs text-slate-500 sm:px-8 dark:border-white/[0.06] dark:text-slate-400">
              <span>{tr('Type / for quick formatting blocks')}</span>
              <div className="flex items-center gap-3 font-mono tabular-nums">
                <span>{tr('{n} words', { n: wordCount })}</span>
                <span aria-hidden="true">/</span>
                <span>{activeNote.updatedAt}</span>
              </div>
            </div>
          </>
        )}
      </section>
    </div>
  );

  return editorShell;
};
