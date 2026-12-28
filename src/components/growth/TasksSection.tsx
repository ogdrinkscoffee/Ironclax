import React, { useMemo, useState } from 'react';
import {
  AlertTriangle,
  Archive,
  Calendar,
  Check,
  ChevronDown,
  ChevronUp,
  Clock,
  ExternalLink,
  Filter,
  Grid,
  Inbox,
  LayoutList,
  Link2,
  Plus,
  Repeat,
  Search,
  Sparkles,
  Trash2,
  X,
} from 'lucide-react';
import { AnimatePresence, motion } from 'motion/react';
import {
  EisenhowerQuadrant,
  SelfImprovementState,
  SmartTaskFilter,
  TaskEnergyLevel,
  TaskItem,
  TaskPriority,
  TaskRecurrenceKind,
  TaskTemplate,
} from '../../utils/selfImprovementEngine';
import {
  addDaysIso,
  applyAutoRolloverOverdue,
  computeNextTaskRecurrenceDate,
  evaluateSmartTaskFilter,
  getChildTasks,
  getLinkedRelationsForTask,
  getSubtaskProgress,
  getUnresolvedBlockers,
  isSafeHttpUrl,
  parseQuickAddTask,
  resolveEisenhowerQuadrant,
} from '../../utils/growthEngines';
import { sanitizeRichHtml } from '../../utils/validation';
import { EASE_SETTLE } from '../MotionPrimitives';
import { useI18n } from '../../i18n/LocaleProvider';

interface TasksSectionProps {
  state: SelfImprovementState;
  today: string;
  onUpdateState: (updater: (prev: SelfImprovementState) => SelfImprovementState) => void;
  onNotify: (message: string, undo?: () => void) => void;
  onOpenNoteInTab?: (noteId: string) => void;
}

type TaskViewMode = 'list' | 'kanban' | 'calendar' | 'eisenhower';
type TaskScope = 'active' | 'inbox' | 'templates' | 'archive';

export const TasksSection: React.FC<TasksSectionProps> = ({
  state,
  today,
  onUpdateState,
  onNotify,
  onOpenNoteInTab,
}) => {
  const { tr } = useI18n();
  const [viewMode, setViewMode] = useState<TaskViewMode>('list');
  const [scope, setScope] = useState<TaskScope>('active');
  const [quickInput, setQuickInput] = useState('');
  const [searchQuery, setSearchQuery] = useState('');
  const [activeFilterId, setActiveFilterId] = useState<string | null>(null);
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [detailTaskId, setDetailTaskId] = useState<string | null>(null);
  const [newSubtaskTitle, setNewSubtaskTitle] = useState('');
  const [newLinkTitle, setNewLinkTitle] = useState('');
  const [newLinkUrl, setNewLinkUrl] = useState('');
  const [newFilterName, setNewFilterName] = useState('');
  const [showFilterSave, setShowFilterSave] = useState(false);
  const [quickDateMode, setQuickDateMode] = useState<'none' | 'today' | 'tomorrow' | 'pick'>('none');
  const [quickDate, setQuickDate] = useState('');
  const [quickTime, setQuickTime] = useState('');
  const [quickPriority, setQuickPriority] = useState<TaskPriority | 'auto'>('auto');
  const [showDrawerAdvanced, setShowDrawerAdvanced] = useState(false);

  // Template creator
  const [tplName, setTplName] = useState('');
  const [tplTitle, setTplTitle] = useState('');
  const [tplSubtasks, setTplSubtasks] = useState('');

  const parsedPreview = useMemo(() => parseQuickAddTask(quickInput, today), [quickInput, today]);

  const activeSmartFilter = useMemo(
    () => (state.smartTaskFilters ?? []).find((f) => f.id === activeFilterId) ?? null,
    [state.smartTaskFilters, activeFilterId]
  );

  const visibleTasks = useMemo(() => {
    let base = state.tasks.filter((t) => !t.parentTaskId); // top-level only; subtasks render nested
    if (scope === 'archive') {
      base = state.tasks.filter((t) => t.completed || t.archived);
    } else if (scope === 'inbox') {
      base = base.filter((t) => t.isInbox && !t.completed && !t.archived);
    } else if (scope === 'active') {
      base = base.filter((t) => !t.completed && !t.archived && !t.isInbox);
    }

    if (activeSmartFilter) {
      return evaluateSmartTaskFilter(base, { ...activeSmartFilter.criteria, query: searchQuery }, today);
    }
    if (!searchQuery.trim()) return base;
    const q = searchQuery.toLowerCase();
    return base.filter((t) =>
      `${t.title} ${t.category} ${(t.tags ?? []).join(' ')} ${t.contextTag ?? ''}`.toLowerCase().includes(q)
    );
  }, [state.tasks, scope, activeSmartFilter, searchQuery, today]);

  const detailTask = useMemo(
    () => state.tasks.find((t) => t.id === detailTaskId) ?? null,
    [state.tasks, detailTaskId]
  );

  const handleQuickAdd = (e: React.FormEvent) => {
    e.preventDefault();
    if (!quickInput.trim()) return;
    const parsed = parseQuickAddTask(quickInput, today);
    if (!parsed.title) return;
    const resolvedDate =
      quickDateMode === 'today'
        ? today
        : quickDateMode === 'tomorrow'
        ? addDaysIso(today, 1)
        : quickDateMode === 'pick' && quickDate
        ? quickDate
        : parsed.dueDate;
    const resolvedTime = quickTime || parsed.dueTime || '';
    const resolvedPriority: TaskPriority =
      quickPriority !== 'auto' ? quickPriority : parsed.priority ?? 'Medium';
    const created: TaskItem = {
      id: `task-${Date.now()}-${state.tasks.length}`,
      title: parsed.title,
      priority: resolvedPriority,
      category: parsed.tags[0] ? parsed.tags[0] : 'Focus',
      dueTime: resolvedTime,
      ...(resolvedDate ? { dueDate: resolvedDate } : {}),
      completed: false,
      isInbox: scope === 'inbox' || (!resolvedDate && parsed.tags.length === 0 && !resolvedTime && scope !== 'active'),
      ...(parsed.tags.length > 0 ? { tags: parsed.tags } : {}),
      ...(parsed.contextTag ? { contextTag: parsed.contextTag } : {}),
      ...(parsed.estimatedMinutes ? { estimatedMinutes: parsed.estimatedMinutes } : {}),
      ...(parsed.energyLevel ? { energyLevel: parsed.energyLevel } : {}),
    };
    onUpdateState((prev) => ({ ...prev, tasks: [created, ...prev.tasks] }));
    setQuickInput('');
    setQuickDateMode('none');
    setQuickDate('');
    setQuickTime('');
    setQuickPriority('auto');
    onNotify(tr('Task added.'));
  };

  const handleToggleTask = (task: TaskItem) => {
    const prevSnapshot = state.tasks;
    const completing = !task.completed;
    onUpdateState((prev) => {
      const nextTasks = prev.tasks.map((t) =>
        t.id === task.id
          ? {
              ...t,
              completed: completing,
              ...(completing ? { completedAtIso: today } : { completedAtIso: undefined, archived: false }),
            }
          : t
      );
      if (completing && task.recurrenceRule && task.recurrenceRule !== 'none') {
        const nextDue = computeNextTaskRecurrenceDate(
          task.recurrenceRule,
          task.dueDate,
          today,
          task.recurrenceIntervalDays ?? 3
        );
        if (nextDue) {
          nextTasks.unshift({
            ...task,
            id: `task-${Date.now()}-rec`,
            completed: false,
            archived: false,
            completedAtIso: undefined,
            dueDate: nextDue,
            actualMinutes: 0,
          });
        }
      }
      return { ...prev, tasks: nextTasks };
    });
    onNotify(completing ? tr('Task completed.') : tr('Task reopened.'), () =>
      onUpdateState((prev) => ({ ...prev, tasks: prevSnapshot }))
    );
  };

  const handleSnooze = (taskId: string, days: number) => {
    const nextDate = addDaysIso(today, days);
    onUpdateState((prev) => ({
      ...prev,
      tasks: prev.tasks.map((t) => (t.id === taskId ? { ...t, dueDate: nextDate, isInbox: false } : t)),
    }));
    onNotify(tr('Rescheduled to {d}.', { d: nextDate }));
  };

  const updateTask = (taskId: string, patch: Partial<TaskItem>) => {
    onUpdateState((prev) => ({
      ...prev,
      tasks: prev.tasks.map((t) => (t.id === taskId ? { ...t, ...patch } : t)),
    }));
  };

  const handleBulkAction = (action: 'complete' | 'tomorrow' | 'high' | 'delete') => {
    if (selectedIds.length === 0) return;
    const prevSnapshot = state.tasks;
    const idSet = new Set(selectedIds);
    onUpdateState((prev) => ({
      ...prev,
      tasks:
        action === 'delete'
          ? prev.tasks.filter((t) => !idSet.has(t.id))
          : prev.tasks.map((t) => {
              if (!idSet.has(t.id)) return t;
              if (action === 'complete') return { ...t, completed: true, completedAtIso: today };
              if (action === 'tomorrow') return { ...t, dueDate: addDaysIso(today, 1), isInbox: false };
              if (action === 'high') return { ...t, priority: 'High' };
              return t;
            }),
    }));
    setSelectedIds([]);
    onNotify(tr('Updated {n} tasks.', { n: idSet.size }), () =>
      onUpdateState((prev) => ({ ...prev, tasks: prevSnapshot }))
    );
  };

  const handleToggleSelect = (taskId: string) => {
    setSelectedIds((prev) =>
      prev.includes(taskId) ? prev.filter((id) => id !== taskId) : [...prev, taskId]
    );
  };

  const handleAddSubtask = (parentId: string) => {
    const title = newSubtaskTitle.trim();
    if (!title) return;
    const child: TaskItem = {
      id: `task-${Date.now()}-sub`,
      title: title.slice(0, 140),
      priority: 'Medium',
      category: detailTask?.category ?? 'Focus',
      dueTime: '',
      completed: false,
      parentTaskId: parentId,
    };
    onUpdateState((prev) => ({ ...prev, tasks: [...prev.tasks, child] }));
    setNewSubtaskTitle('');
  };

  const handleRunRollover = () => {
    const { tasks, rolledCount } = applyAutoRolloverOverdue(state.tasks, today);
    if (rolledCount > 0) {
      onUpdateState((prev) => ({ ...prev, tasks }));
      onNotify(tr('Rolled over {n} overdue tasks to today.', { n: rolledCount }));
    } else {
      onNotify(tr('No overdue tasks to roll over.'));
    }
  };

  const renderTaskCard = (task: TaskItem, compact = false) => {
    const sub = getSubtaskProgress(state.tasks, task.id);
    const blockers = getUnresolvedBlockers(task, state.tasks);
    const selected = selectedIds.includes(task.id);
    const overdue = !task.completed && Boolean(task.dueDate && task.dueDate < today);
    const prioColor =
      task.priority === 'High'
        ? 'text-red-700 dark:text-red-400'
        : task.priority === 'Medium'
        ? 'text-amber-700 dark:text-amber-400'
        : 'text-slate-500 dark:text-slate-400';

    return (
      <div
        key={task.id}
        className={`rounded-xl border transition-colors ${
          selected
            ? 'border-sky-500 bg-sky-50/40 dark:bg-sky-500/10'
            : 'border-slate-200/80 bg-white hover:bg-slate-50/80 dark:border-white/[0.08] dark:bg-[#111926] dark:hover:bg-white/[0.04]'
        } ${compact ? 'p-3' : 'px-3.5 py-3'}`}
      >
        <div className="flex items-start gap-2.5">
          {!compact && (
            <input
              type="checkbox"
              checked={selected}
              onChange={() => handleToggleSelect(task.id)}
              aria-label={tr('Select task')}
              className="mt-1.5 h-4 w-4 shrink-0 accent-sky-600"
            />
          )}
          <button
            type="button"
            onClick={() => handleToggleTask(task)}
            aria-label={task.completed ? tr('Reopen task') : tr('Complete task')}
            className={`mt-0.5 flex h-9 w-9 shrink-0 items-center justify-center rounded-full border transition-colors ${
              task.completed
                ? 'border-emerald-600 bg-emerald-600 text-white'
                : 'border-slate-300 bg-white text-transparent hover:border-sky-500 hover:text-sky-500 dark:border-white/20 dark:bg-white/5'
            }`}
          >
            <Check className="h-4 w-4" />
          </button>
          <button
            type="button"
            onClick={() => setDetailTaskId(task.id)}
            className="min-w-0 flex-1 text-start"
          >
            <div
              className={`text-sm font-semibold ${
                task.completed ? 'line-through text-slate-400 dark:text-slate-500' : 'text-slate-900 dark:text-white'
              }`}
            >
              {task.title}
            </div>
            <div className="mt-1 flex flex-wrap items-center gap-x-2.5 gap-y-0.5 text-xs text-slate-500 dark:text-slate-400">
              <span className={`font-semibold ${prioColor}`}>{tr(task.priority)}</span>
              {task.dueDate && (
                <span className={`font-mono tabular-nums ${overdue ? 'text-red-600 font-semibold dark:text-red-400' : ''}`}>
                  {task.dueDate}
                </span>
              )}
              {task.timeBlockStart && (
                <span className="font-mono tabular-nums text-sky-700 dark:text-sky-400">
                  {task.timeBlockStart}–{task.timeBlockEnd || '...'}
                </span>
              )}
              {task.estimatedMinutes && (
                <span className="font-mono tabular-nums">
                  {task.actualMinutes ?? 0}/{task.estimatedMinutes}m
                </span>
              )}
              {task.recurrenceRule && task.recurrenceRule !== 'none' && (
                <span className="inline-flex items-center gap-0.5">
                  <Repeat className="h-3 w-3" />{' '}
                  {tr(
                    task.recurrenceRule
                      .replace(/_/g, ' ')
                      .replace(/^./, (c) => c.toUpperCase())
                  )}
                </span>
              )}
              {task.energyLevel && task.energyLevel !== 'none' && (
                <span className="capitalize">{tr(task.energyLevel)} {tr('energy')}</span>
              )}
              {task.contextTag && <span className="font-mono">{task.contextTag}</span>}
              {(task.tags ?? []).map((tag) => (
                <span key={tag} className="text-sky-700 dark:text-sky-400">#{tag}</span>
              ))}
              {blockers.length > 0 && (
                <span className="inline-flex items-center gap-1 font-semibold text-amber-700 dark:text-amber-400">
                  <AlertTriangle className="h-3 w-3" />
                  {tr('Blocked by {n}', { n: blockers.length })}
                </span>
              )}
            </div>
            {sub.total > 0 && (
              <div className="mt-2 flex items-center gap-2">
                <div className="h-1.5 flex-1 overflow-hidden rounded-full bg-slate-200 dark:bg-white/10">
                  <div className="h-full rounded-full bg-sky-600 transition-all" style={{ width: `${sub.percent}%` }} />
                </div>
                <span className="font-mono text-[11px] tabular-nums text-slate-500">
                  {sub.done}/{sub.total}
                </span>
              </div>
            )}
          </button>
          {!compact && !task.completed && (
            <button
              type="button"
              onClick={() => handleSnooze(task.id, 1)}
              title={tr('Snooze to tomorrow')}
              className="hidden sm:inline-flex min-h-8 items-center rounded-lg border border-slate-200 px-2 text-[11px] font-medium text-slate-500 hover:bg-slate-100 hover:text-slate-900 dark:border-white/10 dark:text-slate-400 dark:hover:bg-white/10"
            >
              +1d
            </button>
          )}
        </div>
      </div>
    );
  };

  // Kanban columns
  const kanbanBuckets = useMemo(() => {
    const overdue: TaskItem[] = [];
    const dueToday: TaskItem[] = [];
    const upcoming: TaskItem[] = [];
    const unscheduled: TaskItem[] = [];
    for (const t of visibleTasks) {
      if (!t.dueDate) unscheduled.push(t);
      else if (t.dueDate < today) overdue.push(t);
      else if (t.dueDate === today) dueToday.push(t);
      else upcoming.push(t);
    }
    return [
      { id: 'overdue', title: 'Overdue', items: overdue },
      { id: 'today', title: 'Today', items: dueToday },
      { id: 'upcoming', title: 'Upcoming', items: upcoming },
      { id: 'unscheduled', title: 'Backlog', items: unscheduled },
    ];
  }, [visibleTasks, today]);

  // 7-day calendar columns
  const calendarDays = useMemo(() => Array.from({ length: 7 }, (_, i) => addDaysIso(today, i)), [today]);

  return (
    <div className="space-y-5">
      {/* Quick-add Compact Sheet */}
      <section className="rounded-2xl border border-slate-200 bg-white p-4 sm:p-5 dark:border-white/[0.08] dark:bg-[#111926]">
        <form onSubmit={handleQuickAdd} className="space-y-3">
          <div className="flex items-center gap-2.5">
            <input
              type="text"
              value={quickInput}
              onChange={(e) => setQuickInput(e.target.value)}
              placeholder={tr('What needs to get done?')}
              aria-label={tr('Quick add task')}
              className="min-h-11 min-w-0 flex-1 rounded-xl border border-slate-200 bg-slate-50 px-3.5 text-sm text-slate-900 focus:border-sky-500 focus:outline-none dark:border-white/10 dark:bg-white/[0.04] dark:text-white"
            />
            <button type="submit" className="btn-primary min-h-11 shrink-0 px-4 sm:px-5 text-sm">
              <Plus className="h-4 w-4" />
              <span className="hidden sm:inline">{tr('Add task')}</span>
              <span className="sm:hidden">{tr('Add')}</span>
            </button>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            {(
              [
                { id: 'none', label: 'No date' },
                { id: 'today', label: 'Today' },
                { id: 'tomorrow', label: 'Tomorrow' },
              ] as const
            ).map((chip) => (
              <button
                key={chip.id}
                type="button"
                onClick={() => setQuickDateMode(chip.id)}
                className={`min-h-9 rounded-xl border px-3 text-xs font-semibold transition-colors ${
                  quickDateMode === chip.id
                    ? 'border-sky-600 bg-sky-600 text-white'
                    : 'border-slate-200 bg-slate-50 text-slate-600 hover:bg-slate-100 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-300'
                }`}
              >
                {tr(chip.label)}
              </button>
            ))}
            <input
              type="date"
              value={quickDate}
              onChange={(e) => {
                setQuickDate(e.target.value);
                setQuickDateMode(e.target.value ? 'pick' : 'none');
              }}
              aria-label={tr('Pick due date')}
              className="min-h-9 rounded-xl border border-slate-200 bg-slate-50 px-2.5 font-mono text-xs text-slate-700 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-200"
            />
            <input
              type="time"
              value={quickTime}
              onChange={(e) => setQuickTime(e.target.value)}
              aria-label={tr('Due time')}
              className="min-h-9 rounded-xl border border-slate-200 bg-slate-50 px-2.5 font-mono text-xs text-slate-700 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-200"
            />
            <select
              value={quickPriority}
              onChange={(e) => setQuickPriority(e.target.value as TaskPriority | 'auto')}
              aria-label={tr('Task priority')}
              className="min-h-9 rounded-xl border border-slate-200 bg-slate-50 px-2.5 text-xs font-semibold text-slate-700 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-200"
            >
              <option value="auto">{tr('Priority')}</option>
              <option value="High">{tr('High')}</option>
              <option value="Medium">{tr('Medium')}</option>
              <option value="Low">{tr('Low')}</option>
            </select>
          </div>
          {quickInput.trim() && (
            <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-slate-500 dark:text-slate-400">
              <span>{tr('Preview:')}</span>
              <span className="font-semibold text-slate-800 dark:text-slate-200">{parsedPreview.title || '...'}</span>
              {(quickDateMode === 'today' ? today : quickDateMode === 'tomorrow' ? addDaysIso(today, 1) : quickDateMode === 'pick' ? quickDate : parsedPreview.dueDate) && (
                <span className="font-mono">
                  {quickDateMode === 'today' ? today : quickDateMode === 'tomorrow' ? addDaysIso(today, 1) : quickDateMode === 'pick' ? quickDate : parsedPreview.dueDate}
                </span>
              )}
              {(quickTime || parsedPreview.dueTime) && <span className="font-mono">{quickTime || parsedPreview.dueTime}</span>}
              {(quickPriority !== 'auto' ? quickPriority : parsedPreview.priority) && (
                <span className="font-semibold text-amber-600">
                  {quickPriority !== 'auto' ? quickPriority : parsedPreview.priority}
                </span>
              )}
              {parsedPreview.estimatedMinutes && <span className="font-mono">~{parsedPreview.estimatedMinutes}m</span>}
              {parsedPreview.contextTag && <span className="font-mono">{parsedPreview.contextTag}</span>}
              {parsedPreview.tags.map((tag) => (
                <span key={tag} className="text-sky-600">#{tag}</span>
              ))}
            </div>
          )}
        </form>
      </section>

      {/* Toolbar: Scope + View Switcher + Rollover + Search */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-1.5">
          {(
            [
              { id: 'active', label: 'Tasks', icon: LayoutList },
              { id: 'inbox', label: 'Inbox', icon: Inbox },
              { id: 'templates', label: 'Templates', icon: Sparkles },
              { id: 'archive', label: 'Archive', icon: Archive },
            ] as const
          ).map((item) => {
            const Icon = item.icon;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setScope(item.id)}
                className={`inline-flex min-h-9 items-center gap-1.5 rounded-lg border px-3 text-xs font-semibold transition-colors ${
                  scope === item.id
                    ? 'border-sky-600 bg-sky-600 text-white'
                    : 'border-slate-200 bg-white text-slate-600 dark:border-white/10 dark:bg-[#111926] dark:text-slate-300'
                }`}
              >
                <Icon className="h-3.5 w-3.5" />
                <span>{tr(item.label)}</span>
              </button>
            );
          })}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="relative">
            <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder={tr('Search tasks...')}
              className="min-h-9 w-44 rounded-lg border border-slate-200 bg-white pl-8 pr-2.5 text-xs dark:border-white/10 dark:bg-[#111926] dark:text-white"
            />
          </div>
          <button
            type="button"
            onClick={handleRunRollover}
            className="inline-flex min-h-9 items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 text-xs font-semibold text-slate-700 hover:bg-slate-50 dark:border-white/10 dark:bg-[#111926] dark:text-slate-200"
          >
            <Clock className="h-3.5 w-3.5" />
            <span>{tr('Rollover overdue')}</span>
          </button>
          <button
            type="button"
            onClick={() => setShowFilterSave((v) => !v)}
            className="inline-flex min-h-9 items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 text-xs font-semibold text-slate-700 dark:border-white/10 dark:bg-[#111926] dark:text-slate-200"
          >
            <Filter className="h-3.5 w-3.5" />
            <span>{tr('Filters')}</span>
          </button>
        </div>
      </div>

      {/* Saved Smart Filter Views */}
      {(showFilterSave || (state.smartTaskFilters ?? []).length > 0) && (
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => setActiveFilterId(null)}
            className={`rounded-lg border px-2.5 py-1 text-xs font-medium ${
              activeFilterId === null
                ? 'border-slate-900 bg-slate-900 text-white dark:border-white dark:bg-white dark:text-slate-900'
                : 'border-slate-200 text-slate-600 dark:border-white/10 dark:text-slate-300'
            }`}
          >
            {tr('All')}
          </button>
          {(state.smartTaskFilters ?? []).map((f) => (
            <div key={f.id} className="inline-flex items-center rounded-lg border border-slate-200 dark:border-white/10">
              <button
                type="button"
                onClick={() => setActiveFilterId(activeFilterId === f.id ? null : f.id)}
                className={`px-2.5 py-1 text-xs font-medium ${
                  activeFilterId === f.id ? 'text-sky-700 font-bold dark:text-sky-300' : 'text-slate-600 dark:text-slate-300'
                }`}
              >
                {f.name}
              </button>
              <button
                type="button"
                onClick={() =>
                  onUpdateState((prev) => ({
                    ...prev,
                    smartTaskFilters: (prev.smartTaskFilters ?? []).filter((x) => x.id !== f.id),
                  }))
                }
                aria-label={tr('Delete filter')}
                className="px-1.5 text-slate-400 hover:text-red-500"
              >
                <X className="h-3 w-3" />
              </button>
            </div>
          ))}
          {showFilterSave && (
            <div className="flex items-center gap-1.5">
              <input
                type="text"
                value={newFilterName}
                onChange={(e) => setNewFilterName(e.target.value)}
                placeholder={tr('Save current search as view...')}
                className="h-8 rounded-lg border border-slate-200 bg-white px-2.5 text-xs dark:border-white/10 dark:bg-[#111926] dark:text-white"
              />
              <button
                type="button"
                onClick={() => {
                  const name = newFilterName.trim();
                  if (!name) return;
                  const f: SmartTaskFilter = {
                    id: `flt-${Date.now()}`,
                    name: name.slice(0, 32),
                    criteria: { query: searchQuery, status: scope === 'inbox' ? 'inbox' : 'active' },
                  };
                  onUpdateState((prev) => ({
                    ...prev,
                    smartTaskFilters: [...(prev.smartTaskFilters ?? []), f],
                  }));
                  setNewFilterName('');
                  setShowFilterSave(false);
                }}
                className="h-8 rounded-lg bg-sky-600 px-3 text-xs font-semibold text-white"
              >
                {tr('Save')}
              </button>
            </div>
          )}
        </div>
      )}

      {/* Multi-Select Bulk Action Bar */}
      {selectedIds.length > 0 && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-sky-300 bg-sky-50 px-4 py-2.5 text-xs dark:border-sky-500/40 dark:bg-sky-500/15">
          <span className="font-bold text-sky-900 dark:text-sky-200">
            {tr('{n} selected', { n: selectedIds.length })}
          </span>
          <div className="flex flex-wrap items-center gap-2">
            <button type="button" onClick={() => handleBulkAction('complete')} className="rounded-lg bg-emerald-600 px-3 py-1.5 font-semibold text-white">
              {tr('Complete')}
            </button>
            <button type="button" onClick={() => handleBulkAction('tomorrow')} className="rounded-lg bg-white px-3 py-1.5 font-semibold text-slate-700 dark:bg-[#0f172a] dark:text-slate-200">
              {tr('Tomorrow')}
            </button>
            <button type="button" onClick={() => handleBulkAction('high')} className="rounded-lg bg-white px-3 py-1.5 font-semibold text-amber-700 dark:bg-[#0f172a] dark:text-amber-300">
              {tr('Set High')}
            </button>
            <button type="button" onClick={() => handleBulkAction('delete')} className="rounded-lg bg-red-600 px-3 py-1.5 font-semibold text-white">
              {tr('Delete')}
            </button>
            <button type="button" onClick={() => setSelectedIds([])} className="px-2 font-medium text-slate-600 dark:text-slate-300">
              {tr('Clear')}
            </button>
          </div>
        </div>
      )}

      {/* View Mode Switcher (List / Kanban / Calendar / Eisenhower) */}
      {scope === 'active' && (
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="inline-flex rounded-lg border border-slate-200 bg-white p-1 dark:border-white/10 dark:bg-[#111926]">
            {(
              [
                { id: 'list', label: 'List', icon: LayoutList },
                { id: 'kanban', label: 'Kanban', icon: Grid },
                { id: 'calendar', label: 'Calendar', icon: Calendar },
                { id: 'eisenhower', label: 'Eisenhower', icon: Grid },
              ] as const
            ).map((vm) => {
              const Icon = vm.icon;
              return (
                <button
                  key={vm.id}
                  type="button"
                  onClick={() => setViewMode(vm.id)}
                  className={`inline-flex min-h-8 items-center gap-1.5 rounded-md px-3 text-xs font-semibold transition-colors ${
                    viewMode === vm.id
                      ? 'bg-slate-900 text-white dark:bg-sky-600'
                      : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
                  }`}
                >
                  <Icon className="h-3.5 w-3.5" />
                  <span>{tr(vm.label)}</span>
                </button>
              );
            })}
          </div>
          <label className="inline-flex items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
            <input
              type="checkbox"
              checked={Boolean(state.autoRolloverOverdue)}
              onChange={(e) => onUpdateState((prev) => ({ ...prev, autoRolloverOverdue: e.target.checked }))}
              className="accent-sky-600"
            />
            <span>{tr('Auto-rollover overdue')}</span>
          </label>
        </div>
      )}

      {/* TEMPLATES SCOPE */}
      {scope === 'templates' ? (
        <div className="space-y-4">
          <section className="rounded-xl border border-slate-200 bg-white p-5 dark:border-white/[0.08] dark:bg-[#111926]">
            <h3 className="mb-3 text-sm font-bold text-slate-900 dark:text-white">{tr('Save reusable task template')}</h3>
            <div className="grid grid-cols-1 gap-2.5 md:grid-cols-3">
              <input
                type="text"
                value={tplName}
                onChange={(e) => setTplName(e.target.value)}
                placeholder={tr('Template name')}
                className="min-h-10 rounded-lg border border-slate-200 bg-slate-50 px-3 text-xs dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
              />
              <input
                type="text"
                value={tplTitle}
                onChange={(e) => setTplTitle(e.target.value)}
                placeholder={tr('Task title')}
                className="min-h-10 rounded-lg border border-slate-200 bg-slate-50 px-3 text-xs dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
              />
              <input
                type="text"
                value={tplSubtasks}
                onChange={(e) => setTplSubtasks(e.target.value)}
                placeholder={tr('Subtasks separated by commas')}
                className="min-h-10 rounded-lg border border-slate-200 bg-slate-50 px-3 text-xs dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
              />
            </div>
            <button
              type="button"
              onClick={() => {
                if (!tplName.trim() || !tplTitle.trim()) return;
                const tpl: TaskTemplate = {
                  id: `tpl-${Date.now()}`,
                  name: tplName.trim(),
                  title: tplTitle.trim(),
                  priority: 'Medium',
                  category: 'Focus',
                  subtaskTitles: tplSubtasks.split(',').map((s) => s.trim()).filter(Boolean),
                };
                onUpdateState((prev) => ({ ...prev, taskTemplates: [...(prev.taskTemplates ?? []), tpl] }));
                setTplName('');
                setTplTitle('');
                setTplSubtasks('');
                onNotify(tr('Template saved.'));
              }}
              className="btn-primary mt-3 min-h-9 px-4 text-xs"
            >
              {tr('Save template')}
            </button>
          </section>
          <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
            {(state.taskTemplates ?? []).map((tpl) => (
              <div key={tpl.id} className="flex items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white p-4 dark:border-white/[0.08] dark:bg-[#111926]">
                <div>
                  <div className="text-sm font-bold text-slate-900 dark:text-white">{tpl.name}</div>
                  <div className="text-xs text-slate-500">
                    {tpl.title}, {tpl.subtaskTitles.length} {tr('subtasks')}
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => {
                    const parentId = `task-${Date.now()}`;
                    const parent: TaskItem = {
                      id: parentId,
                      title: tpl.title,
                      priority: tpl.priority,
                      category: tpl.category,
                      dueTime: '',
                      dueDate: today,
                      completed: false,
                    };
                    const subs: TaskItem[] = tpl.subtaskTitles.map((st, idx) => ({
                      id: `${parentId}-s${idx}`,
                      title: st,
                      priority: 'Medium',
                      category: tpl.category,
                      dueTime: '',
                      completed: false,
                      parentTaskId: parentId,
                    }));
                    onUpdateState((prev) => ({ ...prev, tasks: [parent, ...subs, ...prev.tasks] }));
                    setScope('active');
                    onNotify(tr('Created task from template.'));
                  }}
                  className="btn-primary min-h-9 px-3 text-xs"
                >
                  {tr('Use')}
                </button>
              </div>
            ))}
          </div>
        </div>
      ) : scope !== 'active' || viewMode === 'list' ? (
        <div className="space-y-2.5">
          {visibleTasks.length === 0 ? (
            <div className="rounded-xl border border-slate-200 bg-white p-10 text-center text-sm text-slate-500 dark:border-white/[0.08] dark:bg-[#111926]">
              {tr('No tasks match this view.')}
            </div>
          ) : (
            visibleTasks.map((t) => renderTaskCard(t))
          )}
        </div>
      ) : viewMode === 'kanban' ? (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2 xl:grid-cols-4">
          {kanbanBuckets.map((col) => (
            <div key={col.id} className="space-y-2.5 rounded-xl border border-slate-200 bg-slate-50/60 p-3 dark:border-white/[0.08] dark:bg-white/[0.02]">
              <div className="flex items-center justify-between px-1">
                <span className="text-xs font-bold uppercase tracking-wider text-slate-600 dark:text-slate-300">
                  {tr(col.title)}
                </span>
                <span className="font-mono text-xs tabular-nums text-slate-400">{col.items.length}</span>
              </div>
              <div className="space-y-2">{col.items.map((t) => renderTaskCard(t, true))}</div>
            </div>
          ))}
        </div>
      ) : viewMode === 'calendar' ? (
        <div className="grid grid-cols-1 gap-3 md:grid-cols-7">
          {calendarDays.map((dayIso) => {
            const items = visibleTasks
              .filter((t) => t.dueDate === dayIso)
              .sort((a, b) => (a.timeBlockStart ?? a.dueTime).localeCompare(b.timeBlockStart ?? b.dueTime));
            return (
              <div
                key={dayIso}
                className={`space-y-2 rounded-xl border p-3 ${
                  dayIso === today
                    ? 'border-sky-400 bg-sky-50/40 dark:border-sky-500/50 dark:bg-sky-500/10'
                    : 'border-slate-200 bg-white dark:border-white/[0.08] dark:bg-[#111926]'
                }`}
              >
                <div className="font-mono text-xs font-bold tabular-nums text-slate-700 dark:text-slate-200">
                  {dayIso.slice(5)}
                </div>
                <div className="space-y-1.5">
                  {items.map((t) => (
                    <button
                      key={t.id}
                      type="button"
                      onClick={() => setDetailTaskId(t.id)}
                      className="block w-full rounded-lg border border-slate-200 bg-slate-50 p-2 text-start text-xs dark:border-white/10 dark:bg-white/[0.05]"
                    >
                      {t.timeBlockStart && (
                        <div className="font-mono text-[10px] text-sky-600 dark:text-sky-400">
                          {t.timeBlockStart}
                        </div>
                      )}
                      <div className="font-semibold text-slate-900 dark:text-white">{t.title}</div>
                    </button>
                  ))}
                </div>
              </div>
            );
          })}
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
          {(
            [
              { q: 'do', title: 'Do First (Urgent & Important)', tone: 'border-red-200 dark:border-red-500/30' },
              { q: 'schedule', title: 'Schedule (Important)', tone: 'border-sky-200 dark:border-sky-500/30' },
              { q: 'delegate', title: 'Quick / Delegate (Urgent)', tone: 'border-amber-200 dark:border-amber-500/30' },
              { q: 'eliminate', title: 'Later / Eliminate', tone: 'border-slate-200 dark:border-white/10' },
            ] as const
          ).map((cell) => {
            const list = visibleTasks.filter((t) => resolveEisenhowerQuadrant(t, today) === cell.q);
            return (
              <div key={cell.q} className={`space-y-2.5 rounded-xl border bg-white p-4 dark:bg-[#111926] ${cell.tone}`}>
                <div className="flex items-center justify-between">
                  <span className="text-xs font-bold text-slate-800 dark:text-slate-100">{tr(cell.title)}</span>
                  <span className="font-mono text-xs tabular-nums text-slate-400">{list.length}</span>
                </div>
                <div className="space-y-2">{list.map((t) => renderTaskCard(t, true))}</div>
              </div>
            );
          })}
        </div>
      )}

      {/* NOTION-STYLE TASK DETAIL DRAWER */}
      <AnimatePresence>
        {detailTask && (
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            onClick={() => setDetailTaskId(null)}
            className="fixed inset-0 z-50 flex justify-end bg-slate-950/50 backdrop-blur-xs"
          >
            <motion.div
              initial={{ x: '100%' }}
              animate={{ x: 0 }}
              exit={{ x: '100%' }}
              transition={{ duration: 0.22, ease: EASE_SETTLE }}
              onClick={(e) => e.stopPropagation()}
              className="flex h-full w-full max-w-lg flex-col overflow-y-auto border-l border-slate-200 bg-white p-6 dark:border-white/10 dark:bg-[#0f172a]"
            >
              <div className="flex items-start justify-between gap-2 pb-4 border-b border-slate-200 dark:border-white/10">
                <input
                  type="text"
                  value={detailTask.title}
                  onChange={(e) => updateTask(detailTask.id, { title: e.target.value })}
                  className="font-display w-full bg-transparent text-xl font-bold text-slate-900 focus:outline-none dark:text-white"
                />
                <button
                  type="button"
                  onClick={() => setDetailTaskId(null)}
                  className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-lg text-slate-400 hover:bg-slate-100 dark:hover:bg-white/10"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>

              <div className="flex-1 space-y-5 py-5 text-xs">
                {/* Core schedule & priority card */}
                <div className="space-y-3 rounded-2xl border border-slate-200 bg-slate-50/70 p-4 dark:border-white/[0.08] dark:bg-white/[0.03]">
                  <div className="font-semibold text-slate-800 dark:text-slate-100">{tr('Schedule and priority')}</div>
                  <div className="grid grid-cols-2 gap-3">
                    <label className="space-y-1">
                      <span className="text-slate-500 dark:text-slate-400">{tr('Priority')}</span>
                      <select
                        value={detailTask.priority}
                        onChange={(e) => updateTask(detailTask.id, { priority: e.target.value as TaskPriority })}
                        className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2.5 dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                      >
                        <option value="High">{tr('High')}</option>
                        <option value="Medium">{tr('Medium')}</option>
                        <option value="Low">{tr('Low')}</option>
                      </select>
                    </label>
                    <label className="space-y-1">
                      <span className="text-slate-500 dark:text-slate-400">{tr('Due date')}</span>
                      <input
                        type="date"
                        value={detailTask.dueDate ?? ''}
                        onChange={(e) => updateTask(detailTask.id, { dueDate: e.target.value, isInbox: false })}
                        className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2.5 font-mono dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                      />
                    </label>
                    <label className="space-y-1">
                      <span className="text-slate-500 dark:text-slate-400">{tr('Time-block start')}</span>
                      <input
                        type="time"
                        value={detailTask.timeBlockStart ?? ''}
                        onChange={(e) => updateTask(detailTask.id, { timeBlockStart: e.target.value })}
                        className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2.5 font-mono dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                      />
                    </label>
                    <label className="space-y-1">
                      <span className="text-slate-500 dark:text-slate-400">{tr('Time-block end')}</span>
                      <input
                        type="time"
                        value={detailTask.timeBlockEnd ?? ''}
                        onChange={(e) => updateTask(detailTask.id, { timeBlockEnd: e.target.value })}
                        className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2.5 font-mono dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                      />
                    </label>
                    <label className="col-span-2 space-y-1">
                      <span className="text-slate-500 dark:text-slate-400">{tr('Reminder')}</span>
                      <input
                        type="datetime-local"
                        value={detailTask.reminderAtIso ? detailTask.reminderAtIso.slice(0, 16) : ''}
                        onChange={(e) => updateTask(detailTask.id, { reminderAtIso: e.target.value ? e.target.value : undefined })}
                        className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2.5 font-mono dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                      />
                    </label>
                  </div>
                  <div className="flex flex-wrap gap-1.5 pt-1">
                    <button type="button" onClick={() => updateTask(detailTask.id, { dueDate: today, isInbox: false })} className="min-h-9 rounded-xl border border-slate-200 bg-white px-3 font-medium dark:border-white/10 dark:bg-[#0f172a]">{tr('Today')}</button>
                    <button type="button" onClick={() => handleSnooze(detailTask.id, 1)} className="min-h-9 rounded-xl border border-slate-200 bg-white px-3 font-medium dark:border-white/10 dark:bg-[#0f172a]">{tr('Tomorrow')}</button>
                    <button type="button" onClick={() => handleSnooze(detailTask.id, 7)} className="min-h-9 rounded-xl border border-slate-200 bg-white px-3 font-medium dark:border-white/10 dark:bg-[#0f172a]">{tr('Next week')}</button>
                  </div>
                </div>

                {/* Collapsible advanced details */}
                <div className="space-y-3">
                  <button
                    type="button"
                    onClick={() => setShowDrawerAdvanced((v) => !v)}
                    className="flex min-h-10 w-full items-center justify-between rounded-xl border border-slate-200 bg-slate-50 px-3.5 text-xs font-semibold text-slate-700 hover:bg-slate-100 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-200"
                  >
                    <span>{tr('Advanced details')}</span>
                    {showDrawerAdvanced ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />}
                  </button>
                  {showDrawerAdvanced && (
                    <div className="grid grid-cols-2 gap-3 rounded-2xl border border-slate-200 bg-slate-50/40 p-4 dark:border-white/[0.08] dark:bg-white/[0.02]">
                      <label className="space-y-1">
                        <span className="text-slate-500">{tr('Start date')}</span>
                        <input
                          type="date"
                          value={detailTask.startDate ?? ''}
                          onChange={(e) => updateTask(detailTask.id, { startDate: e.target.value })}
                          className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2 font-mono dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                        />
                      </label>
                      <label className="space-y-1">
                        <span className="text-slate-500">{tr('Eisenhower Quadrant')}</span>
                        <select
                          value={detailTask.eisenhowerQuadrant ?? 'auto'}
                          onChange={(e) => updateTask(detailTask.id, { eisenhowerQuadrant: e.target.value as EisenhowerQuadrant })}
                          className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2 dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                        >
                          <option value="auto">{tr('Auto')}</option>
                          <option value="do">{tr('Do First')}</option>
                          <option value="schedule">{tr('Schedule')}</option>
                          <option value="delegate">{tr('Delegate')}</option>
                          <option value="eliminate">{tr('Later')}</option>
                        </select>
                      </label>
                      <label className="space-y-1">
                        <span className="text-slate-500">{tr('Estimate (mins)')}</span>
                        <input
                          type="number"
                          min={0}
                          value={detailTask.estimatedMinutes ?? ''}
                          onChange={(e) => updateTask(detailTask.id, { estimatedMinutes: Number(e.target.value) || 0 })}
                          className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2 font-mono dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                        />
                      </label>
                      <label className="space-y-1">
                        <span className="text-slate-500">{tr('Actual (mins)')}</span>
                        <input
                          type="number"
                          min={0}
                          value={detailTask.actualMinutes ?? ''}
                          onChange={(e) => updateTask(detailTask.id, { actualMinutes: Number(e.target.value) || 0 })}
                          className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2 font-mono dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                        />
                      </label>
                      <label className="space-y-1">
                        <span className="text-slate-500">{tr('Recurrence')}</span>
                        <select
                          value={detailTask.recurrenceRule ?? 'none'}
                          onChange={(e) => updateTask(detailTask.id, { recurrenceRule: e.target.value as TaskRecurrenceKind })}
                          className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2 dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                        >
                          <option value="none">{tr('None')}</option>
                          <option value="daily">{tr('Daily')}</option>
                          <option value="weekdays">{tr('Weekdays')}</option>
                          <option value="weekly">{tr('Weekly')}</option>
                          <option value="monthly">{tr('Monthly')}</option>
                          <option value="interval">{tr('Every N days')}</option>
                          <option value="after_completion">{tr('After completion')}</option>
                        </select>
                      </label>
                      <label className="space-y-1">
                        <span className="text-slate-500">{tr('Energy level')}</span>
                        <select
                          value={detailTask.energyLevel ?? 'none'}
                          onChange={(e) => updateTask(detailTask.id, { energyLevel: e.target.value as TaskEnergyLevel })}
                          className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2 dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                        >
                          <option value="none">{tr('Any energy')}</option>
                          <option value="low">{tr('Low energy')}</option>
                          <option value="medium">{tr('Medium energy')}</option>
                          <option value="high">{tr('High energy')}</option>
                        </select>
                      </label>
                      {(detailTask.recurrenceRule === 'interval' || detailTask.recurrenceRule === 'after_completion') && (
                        <label className="space-y-1">
                          <span className="text-slate-500">{tr('Interval (days)')}</span>
                          <input
                            type="number"
                            min={1}
                            max={365}
                            value={detailTask.recurrenceIntervalDays ?? 3}
                            onChange={(e) => updateTask(detailTask.id, { recurrenceIntervalDays: Math.max(1, Math.min(365, Number(e.target.value) || 1)) })}
                            className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2 font-mono tabular-nums dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                          />
                        </label>
                      )}
                      <label className="space-y-1">
                        <span className="text-slate-500">{tr('Context tag')}</span>
                        <input
                          type="text"
                          value={detailTask.contextTag ?? ''}
                          onChange={(e) => updateTask(detailTask.id, { contextTag: e.target.value.slice(0, 24) })}
                          placeholder="@desk / @phone"
                          className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2 font-mono dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                        />
                      </label>
                      <label className="col-span-2 space-y-1">
                        <span className="text-slate-500">{tr('Tags (comma-separated)')}</span>
                        <input
                          type="text"
                          value={(detailTask.tags ?? []).join(', ')}
                          onChange={(e) =>
                            updateTask(detailTask.id, {
                              tags: e.target.value
                                .split(',')
                                .map((s) => s.trim().toLowerCase().replace(/^#/, ''))
                                .filter(Boolean)
                                .slice(0, 8),
                            })
                          }
                          placeholder="work, deep"
                          className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2 dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                        />
                      </label>
                    </div>
                  )}
                </div>

                {/* Nested Subtasks */}
                <div className="space-y-2 border-t border-slate-200 pt-4 dark:border-white/10">
                  <div className="font-bold uppercase tracking-wider text-slate-500">{tr('Nested subtasks')}</div>
                  {getChildTasks(state.tasks, detailTask.id).map((sub) => (
                    <div key={sub.id} className="flex items-center gap-2 rounded-lg border border-slate-200 p-2 dark:border-white/10">
                      <button
                        type="button"
                        onClick={() => handleToggleTask(sub)}
                        className={`flex h-5 w-5 items-center justify-center rounded-full border ${
                          sub.completed ? 'border-emerald-600 bg-emerald-600 text-white' : 'border-slate-300'
                        }`}
                      >
                        <Check className="h-3 w-3" />
                      </button>
                      <button
                        type="button"
                        onClick={() => setDetailTaskId(sub.id)}
                        className={`flex-1 text-start ${sub.completed ? 'line-through text-slate-400' : ''}`}
                      >
                        {sub.title}
                      </button>
                    </div>
                  ))}
                  <div className="flex gap-2">
                    <input
                      type="text"
                      value={newSubtaskTitle}
                      onChange={(e) => setNewSubtaskTitle(e.target.value)}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter') {
                          e.preventDefault();
                          handleAddSubtask(detailTask.id);
                        }
                      }}
                      placeholder={tr('Add subtask...')}
                      className="min-h-9 flex-1 rounded-lg border border-slate-200 bg-slate-50 px-3 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                    />
                    <button type="button" onClick={() => handleAddSubtask(detailTask.id)} className="rounded-lg bg-sky-600 px-3 font-semibold text-white">
                      {tr('Add')}
                    </button>
                  </div>
                </div>

                {/* Blocked-by dependencies */}
                <div className="space-y-2 border-t border-slate-200 pt-4 dark:border-white/10">
                  <div className="font-bold uppercase tracking-wider text-slate-500">{tr('Blocked by (soft warning)')}</div>
                  <div className="flex flex-wrap gap-1.5">
                    {state.tasks
                      .filter((t) => t.id !== detailTask.id && !t.completed)
                      .slice(0, 8)
                      .map((cand) => {
                        const blocked = (detailTask.blockedByIds ?? []).includes(cand.id);
                        return (
                          <button
                            key={cand.id}
                            type="button"
                            onClick={() => {
                              const cur = detailTask.blockedByIds ?? [];
                              updateTask(detailTask.id, {
                                blockedByIds: blocked ? cur.filter((x) => x !== cand.id) : [...cur, cand.id],
                              });
                            }}
                            className={`rounded-lg border px-2 py-1 ${
                              blocked ? 'border-amber-500 bg-amber-50 text-amber-800 dark:bg-amber-500/20 dark:text-amber-200' : 'border-slate-200 dark:border-white/10'
                            }`}
                          >
                            {cand.title.slice(0, 24)}
                          </button>
                        );
                      })}
                  </div>
                </div>

                {/* Rich notes & safe URL links */}
                <div className="space-y-2 border-t border-slate-200 pt-4 dark:border-white/10">
                  <div className="font-bold uppercase tracking-wider text-slate-500">{tr('Notes & links')}</div>
                  <textarea
                    rows={4}
                    value={detailTask.notesHtml ?? ''}
                    onChange={(e) => updateTask(detailTask.id, { notesHtml: sanitizeRichHtml(e.target.value, 6000) })}
                    placeholder={tr('Write task notes, checklist items, or context...')}
                    className="w-full rounded-lg border border-slate-200 bg-slate-50 p-3 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                  />
                  {(detailTask.links ?? []).map((lnk, idx) => (
                    <div key={`${lnk.url}-${idx}`} className="flex items-center justify-between gap-2 rounded-lg border border-slate-200 px-3 py-2 dark:border-white/10">
                      <a
                        href={lnk.url}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="inline-flex items-center gap-1.5 truncate font-semibold text-sky-600 hover:underline dark:text-sky-400"
                      >
                        <ExternalLink className="h-3 w-3 shrink-0" />
                        <span className="truncate">{lnk.title || lnk.url}</span>
                      </a>
                      <button
                        type="button"
                        onClick={() => updateTask(detailTask.id, { links: (detailTask.links ?? []).filter((_, i) => i !== idx) })}
                        className="text-slate-400 hover:text-red-500"
                      >
                        <X className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  ))}
                  <div className="flex gap-2">
                    <input
                      type="text"
                      value={newLinkTitle}
                      onChange={(e) => setNewLinkTitle(e.target.value)}
                      placeholder={tr('Label')}
                      className="min-h-9 w-24 rounded-lg border border-slate-200 bg-slate-50 px-2 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                    />
                    <input
                      type="url"
                      value={newLinkUrl}
                      onChange={(e) => setNewLinkUrl(e.target.value)}
                      placeholder="https://..."
                      className="min-h-9 flex-1 rounded-lg border border-slate-200 bg-slate-50 px-2 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                    />
                    <button
                      type="button"
                      onClick={() => {
                        if (!isSafeHttpUrl(newLinkUrl)) {
                          onNotify(tr('Enter a valid http:// or https:// URL.'));
                          return;
                        }
                        updateTask(detailTask.id, {
                          links: [...(detailTask.links ?? []), { title: newLinkTitle.trim() || newLinkUrl, url: newLinkUrl.trim() }],
                        });
                        setNewLinkTitle('');
                        setNewLinkUrl('');
                      }}
                      className="rounded-lg bg-sky-600 px-3 font-semibold text-white"
                    >
                      {tr('Link')}
                    </button>
                  </div>
                </div>

                {/* Bidirectional Relations (Goals, Habits, Notes) */}
                <div className="space-y-2 border-t border-slate-200 pt-4 dark:border-white/10">
                  <div className="flex items-center gap-1.5 font-bold uppercase tracking-wider text-slate-500">
                    <Link2 className="h-3.5 w-3.5" />
                    <span>{tr('Linked goals, habits & notes')}</span>
                  </div>
                  <div className="flex flex-wrap gap-1.5">
                    {state.goals.map((g) => {
                      const linked = (detailTask.linkedGoalIds ?? []).includes(g.id);
                      return (
                        <button
                          key={g.id}
                          type="button"
                          onClick={() => {
                            const cur = detailTask.linkedGoalIds ?? [];
                            updateTask(detailTask.id, {
                              linkedGoalIds: linked ? cur.filter((id) => id !== g.id) : [...cur, g.id],
                            });
                          }}
                          className={`rounded-lg border px-2 py-1 ${
                            linked ? 'border-emerald-600 bg-emerald-50 text-emerald-800 dark:bg-emerald-500/20 dark:text-emerald-200' : 'border-slate-200 dark:border-white/10'
                          }`}
                        >
                          {g.title.slice(0, 22)}
                        </button>
                      );
                    })}
                    {state.habits.slice(0, 6).map((h) => {
                      const linked = (detailTask.linkedHabitIds ?? []).includes(h.id);
                      return (
                        <button
                          key={h.id}
                          type="button"
                          onClick={() => {
                            const cur = detailTask.linkedHabitIds ?? [];
                            updateTask(detailTask.id, {
                              linkedHabitIds: linked ? cur.filter((id) => id !== h.id) : [...cur, h.id],
                            });
                          }}
                          className={`rounded-lg border px-2 py-1 ${
                            linked ? 'border-sky-600 bg-sky-50 text-sky-800 dark:bg-sky-500/20 dark:text-sky-200' : 'border-slate-200 dark:border-white/10'
                          }`}
                        >
                          {h.title.slice(0, 18)}
                        </button>
                      );
                    })}
                    {state.notes.slice(0, 6).map((n) => {
                      const linked = (detailTask.linkedNoteIds ?? []).includes(n.id);
                      return (
                        <button
                          key={n.id}
                          type="button"
                          onClick={() => {
                            const cur = detailTask.linkedNoteIds ?? [];
                            updateTask(detailTask.id, {
                              linkedNoteIds: linked ? cur.filter((id) => id !== n.id) : [...cur, n.id],
                            });
                          }}
                          className={`rounded-lg border px-2 py-1 ${
                            linked ? 'border-indigo-600 bg-indigo-50 text-indigo-800 dark:bg-indigo-500/20 dark:text-indigo-200' : 'border-slate-200 dark:border-white/10'
                          }`}
                        >
                          {n.title.slice(0, 20)}
                        </button>
                      );
                    })}
                  </div>
                  {getLinkedRelationsForTask(detailTask, state).notes.map((n) => (
                    <button
                      key={n.id}
                      type="button"
                      onClick={() => onOpenNoteInTab?.(n.id)}
                      className="text-sky-600 underline dark:text-sky-400"
                    >
                      {n.title}
                    </button>
                  ))}
                </div>
              </div>

              <div className="flex justify-between gap-2 border-t border-slate-200 pt-4 dark:border-white/10">
                <button
                  type="button"
                  onClick={() => {
                    const snap = detailTask;
                    onUpdateState((prev) => ({ ...prev, tasks: prev.tasks.filter((t) => t.id !== snap.id) }));
                    setDetailTaskId(null);
                    onNotify(tr('Task deleted.'), () =>
                      onUpdateState((prev) => ({ ...prev, tasks: [snap, ...prev.tasks] }))
                    );
                  }}
                  className="inline-flex min-h-11 items-center gap-1.5 rounded-xl bg-red-50 px-3.5 text-xs font-semibold text-red-700 hover:bg-red-100 dark:bg-red-950/50 dark:text-red-300"
                >
                  <Trash2 className="h-3.5 w-3.5" />
                  <span>{tr('Delete')}</span>
                </button>
                <button type="button" onClick={() => setDetailTaskId(null)} className="btn-primary min-h-11 px-5 text-xs">
                  {tr('Done')}
                </button>
              </div>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
};
