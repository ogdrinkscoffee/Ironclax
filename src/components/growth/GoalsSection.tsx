import React, { useMemo, useRef, useState } from 'react';
import {
  BookOpen,
  Calendar,
  Check,
  ChevronDown,
  ChevronUp,
  Download,
  Gift,
  LayoutGrid,
  Plus,
  Search,
  Share2,
  Sparkles,
  Star,
  Table2,
  Target,
  Trash2,
  X,
} from 'lucide-react';
import { AnimatePresence, motion } from 'motion/react';
import {
  GoalHorizon,
  GoalItem,
  GoalMilestone,
  GoalStatus,
  GoalTemplate,
  NoteNotebook,
  SelfImprovementState,
} from '../../utils/selfImprovementEngine';
import {
  ACCENT_SWATCHES,
  BUILT_IN_GOAL_BLUEPRINTS,
  COVER_BANNER_PRESETS,
  computeGoalPacing,
  exportGoalToMarkdown,
  exportGoalsToJson,
  getGoalCompositeProgress,
  getLinkedRelationsForGoal,
  resolveCoverBannerCss,
  sanitizeCoverBanner,
} from '../../utils/growthEngines';
import { escapeHtml } from '../../utils/validation';
import { EASE_SETTLE, SPRING_MODAL } from '../MotionPrimitives';
import { useI18n } from '../../i18n/LocaleProvider';

interface GoalsSectionProps {
  state: SelfImprovementState;
  today: string;
  onUpdateState: (updater: (prev: SelfImprovementState) => SelfImprovementState) => void;
  onNotify: (message: string, undo?: () => void) => void;
  onCreateNote: (notebook: NoteNotebook, title?: string, htmlContent?: string, tags?: string[]) => string;
  onOpenNoteInTab?: (noteId: string) => void;
}

type GoalLayoutView = 'cards' | 'roadmap' | 'table';

function downloadBlob(filename: string, content: string, mime: string) {
  const blob = new Blob([content], { type: mime });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function formatHorizonLabel(horizon?: string): string {
  const h = (horizon ?? 'quarterly').toLowerCase();
  if (h === 'sprint_90') return '90-day Sprint';
  return h.replace(/_/g, ' ').replace(/^./, (c) => c.toUpperCase());
}

export const GoalsSection: React.FC<GoalsSectionProps> = ({
  state,
  today,
  onUpdateState,
  onNotify,
  onCreateNote,
  onOpenNoteInTab,
}) => {
  const { tr } = useI18n();
  const [layout, setLayout] = useState<GoalLayoutView>('cards');
  const [horizonFilter, setHorizonFilter] = useState<GoalHorizon | 'all'>('all');
  const [statusFilter, setStatusFilter] = useState<GoalStatus | 'all'>('all');
  const [goalSearch, setGoalSearch] = useState('');
  const [showCreateForm, setShowCreateForm] = useState(false);
  const [showBlueprints, setShowBlueprints] = useState(false);
  const [selectedGoalId, setSelectedGoalId] = useState<string | null>(null);
  const [pendingDeleteGoalId, setPendingDeleteGoalId] = useState<string | null>(null);
  const [celebratingGoal, setCelebratingGoal] = useState<GoalItem | null>(null);
  const [shareCardGoal, setShareCardGoal] = useState<GoalItem | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const msInputRef = useRef<HTMLInputElement | null>(null);

  // Create form
  const [newTitle, setNewTitle] = useState('');
  const [newCat, setNewCat] = useState<GoalItem['category']>('Recovery');
  const [newHorizon, setNewHorizon] = useState<GoalHorizon>('quarterly');
  const [newTarget, setNewTarget] = useState('');
  const [newWhy, setNewWhy] = useState('');
  const [newBanner, setNewBanner] = useState('preset:sky');
  const [newReward, setNewReward] = useState('');
  const [newMilestones, setNewMilestones] = useState('');
  const [showCreateAdvanced, setShowCreateAdvanced] = useState(false);
  const [showGoalWoop, setShowGoalWoop] = useState(false);

  // Inline milestone/OKR form inside drawer
  const [msTitle, setMsTitle] = useState('');
  const [msKind, setMsKind] = useState<'checklist' | 'key_result'>('checklist');
  const [msTargetVal, setMsTargetVal] = useState('10');
  const [msUnit, setMsUnit] = useState('units');
  const [msWeight, setMsWeight] = useState('1');
  const [msDue, setMsDue] = useState('');

  // Weekly check-in draft
  const [checkInConfidence, setCheckInConfidence] = useState(7);
  const [checkInNote, setCheckInNote] = useState('');

  const filteredGoals = useMemo(() => {
    const q = goalSearch.trim().toLowerCase();
    return state.goals.filter((g) => {
      if (horizonFilter !== 'all' && (g.horizon ?? 'quarterly') !== horizonFilter) return false;
      if (statusFilter !== 'all' && (g.status ?? 'active') !== statusFilter) return false;
      if (!q) return true;
      const msText = g.milestones.map((m) => m.title).join(' ');
      return `${g.title} ${g.category} ${g.whyItMatters} ${msText}`.toLowerCase().includes(q);
    });
  }, [state.goals, horizonFilter, statusFilter, goalSearch]);

  const selectedGoal = useMemo(
    () => state.goals.find((g) => g.id === selectedGoalId) ?? null,
    [state.goals, selectedGoalId]
  );

  const northStarIds = useMemo(() => state.northStarGoalIds ?? [], [state.northStarGoalIds]);

  const appendActivity = (goal: GoalItem, summary: string) => [
    { atIso: today, summary: summary.slice(0, 120) },
    ...(goal.activityLog ?? []),
  ].slice(0, 40);

  const updateGoal = (goalId: string, updater: (g: GoalItem) => GoalItem) => {
    onUpdateState((prev) => ({
      ...prev,
      goals: prev.goals.map((g) => (g.id === goalId ? updater(g) : g)),
    }));
  };

  const toggleNorthStar = (goalId: string) => {
    const pinned = northStarIds.includes(goalId);
    if (!pinned && northStarIds.length >= 3) {
      onNotify(tr('You can pin up to 3 North Star goals.'));
      return;
    }
    onUpdateState((prev) => {
      const cur = prev.northStarGoalIds ?? [];
      const next = pinned ? cur.filter((id) => id !== goalId) : [...cur, goalId].slice(0, 3);
      return {
        ...prev,
        northStarGoalIds: next,
        goals: prev.goals.map((g) => (g.id === goalId ? { ...g, isNorthStar: !pinned } : g)),
      };
    });
  };

  const createGoalFromFields = (fields: {
    title: string;
    category: GoalItem['category'];
    horizon: GoalHorizon;
    targetDate: string;
    whyItMatters: string;
    milestoneTitles: string[];
    coverBanner?: string;
    accentColor?: string;
    woop?: GoalItem['woop'];
    rewardNote?: string;
  }) => {
    const goal: GoalItem = {
      id: `goal-${Date.now()}-${state.goals.length}`,
      title: fields.title.slice(0, 140),
      category: fields.category,
      horizon: fields.horizon,
      status: 'active',
      targetDate: fields.targetDate || 'Ongoing',
      whyItMatters: fields.whyItMatters.slice(0, 400),
      coverBanner: sanitizeCoverBanner(fields.coverBanner),
      accentColor: fields.accentColor || '#0284c7',
      rewardNote: fields.rewardNote?.slice(0, 240),
      ...(fields.woop ? { woop: fields.woop } : {}),
      milestones: fields.milestoneTitles.map((m, idx) => ({
        id: `ms-${Date.now()}-${idx}`,
        title: m.slice(0, 120),
        done: false,
        kind: 'checklist',
        weight: 1,
      })),
      autoRollup: { includeLinkedHabits: true, includeLinkedTasks: true },
      activityLog: [{ atIso: today, summary: 'Goal created' }],
    };
    onUpdateState((prev) => ({ ...prev, goals: [goal, ...prev.goals] }));
    onNotify(tr('Goal created.'));
  };

  const handleSubmitNewGoal = (e: React.FormEvent) => {
    e.preventDefault();
    if (!newTitle.trim()) return;
    createGoalFromFields({
      title: newTitle.trim(),
      category: newCat,
      horizon: newHorizon,
      targetDate: newTarget,
      whyItMatters: newWhy.trim(),
      milestoneTitles: newMilestones.split(',').map((s) => s.trim()).filter(Boolean),
      coverBanner: newBanner,
      rewardNote: newReward.trim(),
    });
    setNewTitle('');
    setNewWhy('');
    setNewMilestones('');
    setNewReward('');
    setShowCreateForm(false);
  };

  const pacingColor = (pacing: ReturnType<typeof computeGoalPacing>) =>
    pacing === 'Completed' || pacing === 'On Track'
      ? 'text-emerald-700 dark:text-emerald-400'
      : pacing === 'Behind'
      ? 'text-amber-700 dark:text-amber-400'
      : pacing === 'At Risk'
      ? 'text-red-600 dark:text-red-400'
      : 'text-slate-500 dark:text-slate-400';

  const drawShareCard = (goal: GoalItem) => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    const prog = getGoalCompositeProgress(goal, state);
    const pacing = computeGoalPacing(goal, prog.percent, today);

    ctx.fillStyle = '#0f172a';
    ctx.fillRect(0, 0, canvas.width, canvas.height);

    ctx.fillStyle = goal.accentColor || '#0284c7';
    ctx.fillRect(0, 0, canvas.width, 14);

    ctx.fillStyle = '#94a3b8';
    ctx.font = '600 22px system-ui, sans-serif';
    ctx.fillText(`Ironclax OS | ${formatHorizonLabel(goal.horizon)}`, 56, 86);

    ctx.fillStyle = '#ffffff';
    ctx.font = '700 44px system-ui, sans-serif';
    ctx.fillText(goal.title.slice(0, 38), 56, 152);

    ctx.fillStyle = '#cbd5e1';
    ctx.font = '400 24px system-ui, sans-serif';
    ctx.fillText(`${goal.category}, ${pacing}, Target ${goal.targetDate}`, 56, 204);

    // Progress bar
    ctx.fillStyle = '#1e293b';
    ctx.fillRect(56, 260, 688, 28);
    ctx.fillStyle = goal.accentColor || '#0284c7';
    ctx.fillRect(56, 260, Math.round((688 * prog.percent) / 100), 28);

    ctx.fillStyle = '#ffffff';
    ctx.font = '700 64px ui-monospace, monospace';
    ctx.fillText(`${prog.percent}%`, 56, 372);

    ctx.fillStyle = '#94a3b8';
    ctx.font = '500 20px system-ui, sans-serif';
    ctx.fillText(`${goal.milestones.filter((m) => m.done).length}/${goal.milestones.length} milestones, updated ${today}`, 56, 412);
  };

  React.useEffect(() => {
    if (shareCardGoal) drawShareCard(shareCardGoal);
  }, [shareCardGoal]);

  return (
    <div className="space-y-5">
      {/* Top Toolbar */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2">
          <div className="inline-flex rounded-lg border border-slate-200 bg-white p-1 dark:border-white/10 dark:bg-[#111926]">
            {(
              [
                { id: 'cards', label: 'Cards', icon: LayoutGrid },
                { id: 'roadmap', label: 'Roadmap', icon: Calendar },
                { id: 'table', label: 'Table', icon: Table2 },
              ] as const
            ).map((v) => {
              const Icon = v.icon;
              return (
                <button
                  key={v.id}
                  type="button"
                  onClick={() => setLayout(v.id)}
                  className={`inline-flex min-h-8 items-center gap-1.5 rounded-md px-3 text-xs font-semibold ${
                    layout === v.id
                      ? 'bg-slate-900 text-white dark:bg-sky-600'
                      : 'text-slate-500 hover:text-slate-900 dark:text-slate-400'
                  }`}
                >
                  <Icon className="h-3.5 w-3.5" />
                  <span>{tr(v.label)}</span>
                </button>
              );
            })}
          </div>
          <select
            value={horizonFilter}
            onChange={(e) => setHorizonFilter(e.target.value as GoalHorizon | 'all')}
            className="min-h-9 rounded-lg border border-slate-200 bg-white px-2.5 text-xs dark:border-white/10 dark:bg-[#111926] dark:text-white"
          >
            <option value="all">{tr('All horizons')}</option>
            <option value="annual">{tr('Annual')}</option>
            <option value="quarterly">{tr('Quarterly')}</option>
            <option value="monthly">{tr('Monthly')}</option>
            <option value="sprint_90">{tr('90-day Sprint')}</option>
          </select>
          <select
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value as GoalStatus | 'all')}
            className="min-h-9 rounded-lg border border-slate-200 bg-white px-2.5 text-xs dark:border-white/10 dark:bg-[#111926] dark:text-white"
          >
            <option value="all">{tr('All statuses')}</option>
            <option value="active">{tr('Active')}</option>
            <option value="paused">{tr('Paused')}</option>
            <option value="completed">{tr('Completed')}</option>
            <option value="archived">{tr('Archived')}</option>
          </select>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="relative">
            <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400" />
            <input
              type="text"
              value={goalSearch}
              onChange={(e) => setGoalSearch(e.target.value)}
              placeholder={tr('Search goals...')}
              aria-label={tr('Search goals')}
              className="min-h-9 w-44 rounded-lg border border-slate-200 bg-white pl-8 pr-7 text-xs dark:border-white/10 dark:bg-[#111926] dark:text-white"
            />
            {goalSearch && (
              <button
                type="button"
                onClick={() => setGoalSearch('')}
                aria-label={tr('Clear search')}
                className="absolute right-1.5 top-1/2 inline-flex h-6 w-6 -translate-y-1/2 items-center justify-center rounded-md text-slate-400 hover:bg-slate-100 hover:text-slate-700 dark:hover:bg-white/10 dark:hover:text-slate-200"
              >
                <X className="h-3.5 w-3.5" />
              </button>
            )}
          </div>
          <button
            type="button"
            onClick={() => setShowBlueprints((v) => !v)}
            className="inline-flex min-h-9 items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 text-xs font-semibold text-slate-700 dark:border-white/10 dark:bg-[#111926] dark:text-slate-200"
          >
            <Sparkles className="h-3.5 w-3.5" />
            <span>{tr('Blueprints')}</span>
          </button>
          <button
            type="button"
            onClick={() => {
              downloadBlob(`ironclax-goals-${today}.json`, exportGoalsToJson(state.goals), 'application/json');
              onNotify(tr('Exported goals JSON.'));
            }}
            className="inline-flex min-h-9 items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 text-xs font-semibold text-slate-700 dark:border-white/10 dark:bg-[#111926] dark:text-slate-200"
          >
            <Download className="h-3.5 w-3.5" />
            <span>JSON</span>
          </button>
          <button type="button" onClick={() => setShowCreateForm((v) => !v)} className="btn-primary min-h-9 px-4 text-xs">
            <Plus className="h-3.5 w-3.5" />
            <span>{tr('New goal')}</span>
          </button>
        </div>
      </div>

      {/* Blueprints Gallery */}
      {showBlueprints && (
        <section className="rounded-xl border border-slate-200 bg-white p-5 dark:border-white/[0.08] dark:bg-[#111926]">
          <div className="mb-3 text-sm font-bold text-slate-900 dark:text-white">
            {tr('Goal blueprints & custom templates')}
          </div>
          <div className="grid grid-cols-1 gap-3 md:grid-cols-2 lg:grid-cols-4">
            {[...BUILT_IN_GOAL_BLUEPRINTS, ...(state.goalTemplates ?? [])].map((bp) => (
              <div key={bp.id} className="flex flex-col justify-between gap-3 rounded-xl border border-slate-200 p-4 dark:border-white/10">
                <div>
                  <div className="text-[11px] font-semibold uppercase text-slate-400">
                    {tr(formatHorizonLabel(bp.horizon))} ({bp.isBuiltIn ? tr('Blueprint') : tr('Custom')})
                  </div>
                  <div className="mt-0.5 text-sm font-bold text-slate-900 dark:text-white">{bp.name}</div>
                  <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">{bp.whyItMatters}</p>
                </div>
                <button
                  type="button"
                  onClick={() => {
                    createGoalFromFields({
                      title: bp.name,
                      category: bp.category,
                      horizon: bp.horizon,
                      targetDate: '',
                      whyItMatters: bp.whyItMatters,
                      milestoneTitles: bp.milestoneTitles,
                      coverBanner: bp.coverBanner,
                      accentColor: bp.accentColor,
                      woop: bp.woop
                        ? {
                            wish: bp.woop.wish ?? '',
                            outcome: bp.woop.outcome ?? '',
                            obstacle: bp.woop.obstacle ?? '',
                            ifThenPlan: bp.woop.ifThenPlan ?? '',
                          }
                        : undefined,
                    });
                    setShowBlueprints(false);
                  }}
                  className="btn-primary min-h-9 w-full text-xs"
                >
                  {tr('Use blueprint')}
                </button>
              </div>
            ))}
          </div>
        </section>
      )}

      {/* Create Goal Form */}
      {showCreateForm && (
        <section className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-white/[0.08] dark:bg-[#111926]">
          <form onSubmit={handleSubmitNewGoal} className="space-y-3.5">
            <div className="grid grid-cols-1 gap-3 md:grid-cols-3">
              <input
                type="text"
                value={newTitle}
                onChange={(e) => setNewTitle(e.target.value)}
                placeholder={tr('Goal title')}
                className="min-h-11 rounded-xl border border-slate-200 bg-slate-50 px-3.5 text-sm md:col-span-2 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
              />
              <select
                value={newCat}
                onChange={(e) => setNewCat(e.target.value as GoalItem['category'])}
                className="min-h-11 rounded-xl border border-slate-200 bg-slate-50 px-3 text-xs font-medium dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
              >
                <option value="Recovery">{tr('Recovery')}</option>
                <option value="Fitness">{tr('Fitness')}</option>
                <option value="Career & Study">{tr('Career & Study')}</option>
                <option value="Mindset">{tr('Mindset')}</option>
              </select>
            </div>
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <select
                value={newHorizon}
                onChange={(e) => setNewHorizon(e.target.value as GoalHorizon)}
                className="min-h-10 rounded-xl border border-slate-200 bg-slate-50 px-3 text-xs font-medium dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
              >
                <option value="annual">{tr('Annual')}</option>
                <option value="quarterly">{tr('Quarterly')}</option>
                <option value="monthly">{tr('Monthly')}</option>
                <option value="sprint_90">{tr('90-day Sprint')}</option>
              </select>
              <input
                type="date"
                value={newTarget}
                onChange={(e) => setNewTarget(e.target.value)}
                className="min-h-10 rounded-xl border border-slate-200 bg-slate-50 px-3 font-mono text-xs dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
              />
            </div>
            <input
              type="text"
              value={newWhy}
              onChange={(e) => setNewWhy(e.target.value)}
              placeholder={tr('Why it matters')}
              className="min-h-10 w-full rounded-xl border border-slate-200 bg-slate-50 px-3 text-xs dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
            />
            <input
              type="text"
              value={newMilestones}
              onChange={(e) => setNewMilestones(e.target.value)}
              placeholder={tr('Initial milestones separated by commas')}
              className="min-h-10 w-full rounded-xl border border-slate-200 bg-slate-50 px-3 text-xs dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
            />
            <button
              type="button"
              onClick={() => setShowCreateAdvanced((v) => !v)}
              className="inline-flex min-h-9 items-center gap-1 rounded-xl border border-slate-200 bg-slate-50 px-3 text-xs font-semibold text-slate-600 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-300"
            >
              <span>{tr('Banner and reward')}</span>
              {showCreateAdvanced ? <ChevronUp className="h-3.5 w-3.5" /> : <ChevronDown className="h-3.5 w-3.5" />}
            </button>
            {showCreateAdvanced && (
              <div className="space-y-3 rounded-xl border border-slate-200 bg-slate-50/50 p-3 dark:border-white/[0.08] dark:bg-white/[0.02]">
                <input
                  type="text"
                  value={newReward}
                  onChange={(e) => setNewReward(e.target.value)}
                  placeholder={tr('Reward when complete (optional)')}
                  className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-3 text-xs dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                />
                <div className="flex flex-wrap items-center gap-2">
                  {COVER_BANNER_PRESETS.map((bp) => (
                    <button
                      key={bp.id}
                      type="button"
                      onClick={() => setNewBanner(`preset:${bp.id}`)}
                      className={`h-7 w-12 rounded-md border-2 ${newBanner === `preset:${bp.id}` ? 'border-slate-900 dark:border-white' : 'border-transparent'}`}
                      style={{ background: bp.css }}
                      title={bp.label}
                    />
                  ))}
                </div>
              </div>
            )}
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setShowCreateForm(false)} className="btn-quiet min-h-10 px-4 text-xs">
                {tr('Cancel')}
              </button>
              <button type="submit" className="btn-primary min-h-10 px-5 text-xs">
                {tr('Save goal')}
              </button>
            </div>
          </form>
        </section>
      )}

      {/* LAYOUT: CARDS */}
      {layout === 'cards' && (
        <div className="grid grid-cols-1 gap-5 xl:grid-cols-2">
          {filteredGoals.map((goal) => {
            const prog = getGoalCompositeProgress(goal, state);
            const pacing = computeGoalPacing(goal, prog.percent, today);
            const bannerCss = resolveCoverBannerCss(goal.coverBanner);
            const isPinned = northStarIds.includes(goal.id);
            return (
              <article
                key={goal.id}
                className="overflow-hidden rounded-xl border border-slate-200 bg-white dark:border-white/[0.08] dark:bg-[#111926]"
              >
                {bannerCss && <div className="h-14 w-full" style={{ background: bannerCss }} />}
                <div className="space-y-4 p-5">
                  <div className="flex items-start justify-between gap-2">
                    <button type="button" onClick={() => setSelectedGoalId(goal.id)} className="min-w-0 flex-1 text-start">
                      <div className="flex flex-wrap items-center gap-x-2 text-xs text-slate-500 dark:text-slate-400">
                        <span className="font-semibold" style={{ color: goal.accentColor || '#0284c7' }}>
                          {tr(goal.category)}
                        </span>
                        <span>/</span>
                        <span>{tr(formatHorizonLabel(goal.horizon))}</span>
                        <span>/</span>
                        <span className={`font-semibold ${pacingColor(pacing)}`}>{tr(pacing)}</span>
                      </div>
                      <h3 className="font-display mt-1 text-lg font-bold text-slate-900 dark:text-white">
                        {goal.icon ? `${goal.icon} ` : ''}{goal.title}
                      </h3>
                      {goal.whyItMatters && (
                        <p className="mt-1 line-clamp-2 text-xs text-slate-500 dark:text-slate-400">{goal.whyItMatters}</p>
                      )}
                    </button>
                    <button
                      type="button"
                      onClick={() => toggleNorthStar(goal.id)}
                      title={isPinned ? tr('Unpin North Star') : tr('Pin as North Star (max 3)')}
                      aria-label={tr('Pin North Star')}
                      className={`inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-lg ${
                        isPinned ? 'text-amber-500 bg-amber-50 dark:bg-amber-500/15' : 'text-slate-400 hover:bg-slate-100 dark:hover:bg-white/10'
                      }`}
                    >
                      <Star className={`h-4 w-4 ${isPinned ? 'fill-current' : ''}`} />
                    </button>
                  </div>

                  <div className="space-y-1.5">
                    <div className="flex justify-between text-xs font-semibold">
                      <span className="text-slate-500 tabular-nums">
                        {goal.milestones.filter((m) => m.done).length}/{goal.milestones.length} {tr('milestones')}
                      </span>
                      <span className="font-mono tabular-nums text-slate-900 dark:text-white">{prog.percent}%</span>
                    </div>
                    <div className="h-2.5 w-full overflow-hidden rounded-full bg-slate-100 dark:bg-white/10">
                      <div
                        className="h-full rounded-full transition-all duration-300"
                        style={{ width: `${prog.percent}%`, backgroundColor: goal.accentColor || '#0284c7' }}
                      />
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center justify-between gap-2 border-t border-slate-100 pt-3 text-xs dark:border-white/[0.06]">
                    <span className="font-mono tabular-nums text-slate-500">{goal.targetDate}</span>
                    <div className="flex items-center gap-1.5">
                      <button
                        type="button"
                        onClick={() => setShareCardGoal(goal)}
                        className="inline-flex h-8 items-center gap-1 rounded-lg border border-slate-200 px-2.5 font-medium text-slate-600 dark:border-white/10 dark:text-slate-300"
                      >
                        <Share2 className="h-3 w-3" />
                        <span>{tr('Card')}</span>
                      </button>
                      <button
                        type="button"
                        onClick={() => setSelectedGoalId(goal.id)}
                        className="inline-flex h-8 items-center gap-1 rounded-lg bg-sky-50 px-3 font-semibold text-sky-700 dark:bg-sky-500/15 dark:text-sky-300"
                      >
                        {tr('Open')}
                      </button>
                    </div>
                  </div>
                </div>
              </article>
            );
          })}
        </div>
      )}

      {/* LAYOUT: ROADMAP TIMELINE */}
      {layout === 'roadmap' && (
        <div className="space-y-4">
          {(['monthly', 'sprint_90', 'quarterly', 'annual'] as GoalHorizon[]).map((h) => {
            const list = filteredGoals.filter((g) => (g.horizon ?? 'quarterly') === h);
            if (list.length === 0) return null;
            return (
              <section key={h} className="space-y-2 rounded-xl border border-slate-200 bg-white p-4 dark:border-white/[0.08] dark:bg-[#111926]">
                <h3 className="text-xs font-bold text-slate-600 dark:text-slate-300">{tr(formatHorizonLabel(h))}</h3>
                <div className="space-y-2.5">
                  {list.map((goal) => {
                    const prog = getGoalCompositeProgress(goal, state);
                    const pacing = computeGoalPacing(goal, prog.percent, today);
                    return (
                      <button
                        key={goal.id}
                        type="button"
                        onClick={() => setSelectedGoalId(goal.id)}
                        className="flex w-full items-center gap-4 rounded-lg border border-slate-100 p-3 text-start hover:bg-slate-50 dark:border-white/[0.06] dark:hover:bg-white/[0.04]"
                      >
                        <div className="min-w-0 flex-1">
                          <div className="truncate text-sm font-semibold text-slate-900 dark:text-white">{goal.title}</div>
                          <div className="text-xs text-slate-500 font-mono">{goal.targetDate}</div>
                        </div>
                        <div className="h-2.5 w-32 sm:w-56 overflow-hidden rounded-full bg-slate-100 dark:bg-white/10">
                          <div className="h-full rounded-full" style={{ width: `${prog.percent}%`, backgroundColor: goal.accentColor || '#0284c7' }} />
                        </div>
                        <span className={`w-20 text-end text-xs font-semibold ${pacingColor(pacing)}`}>{tr(pacing)}</span>
                      </button>
                    );
                  })}
                </div>
              </section>
            );
          })}
        </div>
      )}

      {/* LAYOUT: NOTION-STYLE TABLE */}
      {layout === 'table' && (
        <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white dark:border-white/[0.08] dark:bg-[#111926]">
          <table className="w-full min-w-[680px] text-left text-xs">
            <thead className="border-b border-slate-200 bg-slate-50 text-slate-500 dark:border-white/10 dark:bg-white/[0.03]">
              <tr>
                <th className="px-4 py-3 font-semibold">{tr('Goal')}</th>
                <th className="px-3 py-3 font-semibold">{tr('Horizon')}</th>
                <th className="px-3 py-3 font-semibold">{tr('Status')}</th>
                <th className="px-3 py-3 font-semibold">{tr('Pacing')}</th>
                <th className="px-3 py-3 font-semibold text-right">{tr('Progress')}</th>
                <th className="px-4 py-3 font-semibold text-right">{tr('Target')}</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 dark:divide-white/[0.06]">
              {filteredGoals.map((goal) => {
                const prog = getGoalCompositeProgress(goal, state);
                const pacing = computeGoalPacing(goal, prog.percent, today);
                return (
                  <tr
                    key={goal.id}
                    onClick={() => setSelectedGoalId(goal.id)}
                    className="h-11 cursor-pointer hover:bg-slate-50 dark:hover:bg-white/[0.04]"
                  >
                    <td className="px-4 font-semibold text-slate-900 dark:text-white">{goal.title}</td>
                    <td className="px-3 text-slate-600 dark:text-slate-300">{tr(formatHorizonLabel(goal.horizon))}</td>
                    <td className="px-3 capitalize text-slate-600 dark:text-slate-300">{tr(goal.status ?? 'active')}</td>
                    <td className={`px-3 font-semibold ${pacingColor(pacing)}`}>{tr(pacing)}</td>
                    <td className="px-3 text-right font-mono tabular-nums font-bold">{prog.percent}%</td>
                    <td className="px-4 text-right font-mono tabular-nums text-slate-500">{goal.targetDate}</td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {/* GOAL DETAIL DRAWER (OKRs, WOOP, Check-Ins, Auto-Rollup, Activity, Export) */}
      <AnimatePresence>
        {selectedGoal && (() => {
          const prog = getGoalCompositeProgress(selectedGoal, state);
          const pacing = computeGoalPacing(selectedGoal, prog.percent, today);
          const rels = getLinkedRelationsForGoal(selectedGoal, state);
          const bannerCss = resolveCoverBannerCss(selectedGoal.coverBanner);

          return (
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              onClick={() => setSelectedGoalId(null)}
              className="fixed inset-0 z-50 flex justify-end bg-slate-950/50 backdrop-blur-xs"
            >
              <motion.div
                initial={{ x: '100%' }}
                animate={{ x: 0 }}
                exit={{ x: '100%' }}
                transition={{ duration: 0.22, ease: EASE_SETTLE }}
                onClick={(e) => e.stopPropagation()}
                className="flex h-full w-full max-w-xl flex-col border-l border-slate-200 bg-white dark:border-white/10 dark:bg-[#0f172a]"
              >
                {bannerCss && <div className="h-20 w-full shrink-0" style={{ background: bannerCss }} />}
                <div className="flex-1 space-y-6 overflow-y-auto p-6 text-xs">
                  <div className="flex items-start justify-between gap-2">
                    <div className="space-y-1">
                      <span className={`font-bold ${pacingColor(pacing)}`}>{tr(pacing)} ({prog.percent}%)</span>
                      <h3 className="font-display text-2xl font-bold text-slate-900 dark:text-white">{selectedGoal.title}</h3>
                    </div>
                    <button type="button" onClick={() => setSelectedGoalId(null)} aria-label={tr('Close drawer')} className="inline-flex h-10 w-10 items-center justify-center rounded-xl text-slate-400 hover:bg-slate-100 dark:hover:bg-white/10">
                      <X className="h-4 w-4" />
                    </button>
                  </div>

                  {/* Status + Actions */}
                  <div className="flex flex-wrap items-center gap-2">
                    <select
                      value={selectedGoal.status ?? 'active'}
                      onChange={(e) => {
                        const nextStatus = e.target.value as GoalStatus;
                        updateGoal(selectedGoal.id, (g) => ({
                          ...g,
                          status: nextStatus,
                          activityLog: appendActivity(g, `Status changed to ${nextStatus}`),
                        }));
                        if (nextStatus === 'completed') setCelebratingGoal(selectedGoal);
                      }}
                      className="min-h-9 rounded-lg border border-slate-200 bg-slate-50 px-2.5 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                    >
                      <option value="active">{tr('Active')}</option>
                      <option value="paused">{tr('Paused')}</option>
                      <option value="completed">{tr('Completed')}</option>
                      <option value="archived">{tr('Archived')}</option>
                    </select>
                    <button
                      type="button"
                      onClick={() =>
                        downloadBlob(
                          `${selectedGoal.title.toLowerCase().replace(/\s+/g, '-')}.md`,
                          exportGoalToMarkdown(selectedGoal, state),
                          'text/markdown;charset=utf-8'
                        )
                      }
                      className="inline-flex min-h-9 items-center gap-1 rounded-lg border border-slate-200 px-3 font-semibold dark:border-white/10"
                    >
                      <Download className="h-3.5 w-3.5" /> Markdown
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        const tpl: GoalTemplate = {
                          id: `gtpl-${Date.now()}`,
                          name: selectedGoal.title,
                          category: selectedGoal.category,
                          horizon: selectedGoal.horizon ?? 'quarterly',
                          whyItMatters: selectedGoal.whyItMatters,
                          milestoneTitles: selectedGoal.milestones.map((m) => m.title),
                          coverBanner: selectedGoal.coverBanner,
                          accentColor: selectedGoal.accentColor,
                        };
                        onUpdateState((prev) => ({ ...prev, goalTemplates: [...(prev.goalTemplates ?? []), tpl] }));
                        onNotify(tr('Saved as custom blueprint.'));
                      }}
                      className="inline-flex min-h-9 items-center gap-1 rounded-lg border border-slate-200 px-3 font-semibold dark:border-white/10"
                    >
                      <Sparkles className="h-3.5 w-3.5" /> {tr('Save template')}
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        const html = `<h2>${escapeHtml(selectedGoal.title)}</h2><p>${escapeHtml(selectedGoal.whyItMatters)}</p>`;
                        const id = onCreateNote('Goals & Vision', `${tr('Goal')}: ${selectedGoal.title}`, html, ['goals']);
                        updateGoal(selectedGoal.id, (g) => ({
                          ...g,
                          linkedNoteIds: [...new Set([...(g.linkedNoteIds ?? []), id])],
                        }));
                        onOpenNoteInTab?.(id);
                      }}
                      className="inline-flex min-h-9 items-center gap-1 rounded-lg bg-sky-50 px-3 font-semibold text-sky-700 dark:bg-sky-500/15 dark:text-sky-300"
                    >
                      <BookOpen className="h-3.5 w-3.5" /> {tr('New reflection note')}
                    </button>
                  </div>

                  {/* Auto-Rollup Breakdown */}
                  <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
                    <div className="rounded-lg border border-slate-200 p-2.5 dark:border-white/10">
                      <div className="text-[10px] text-slate-400">{tr('Milestones')}</div>
                      <div className="font-mono text-base font-bold tabular-nums">{prog.milestonesPercent}%</div>
                    </div>
                    <div className="rounded-lg border border-slate-200 p-2.5 dark:border-white/10">
                      <div className="text-[10px] text-slate-400">{tr('Sub-goals')}</div>
                      <div className="font-mono text-base font-bold tabular-nums">{prog.subGoalsPercent ?? '—'}%</div>
                    </div>
                    <div className="rounded-lg border border-slate-200 p-2.5 dark:border-white/10">
                      <div className="text-[10px] text-slate-400">{tr('Linked habits')}</div>
                      <div className="font-mono text-base font-bold tabular-nums">{prog.linkedHabitsPercent ?? '—'}%</div>
                    </div>
                    <div className="rounded-lg border border-slate-200 p-2.5 dark:border-white/10">
                      <div className="text-[10px] text-slate-400">{tr('Linked tasks')}</div>
                      <div className="font-mono text-base font-bold tabular-nums">{prog.linkedTasksPercent ?? '—'}%</div>
                    </div>
                  </div>

                  {/* Weighted Milestones & OKR Key Results */}
                  <div className="space-y-2.5 border-t border-slate-200 pt-4 dark:border-white/10">
                    <div className="text-xs font-semibold text-slate-700 dark:text-slate-200">{tr('Milestones and key results')}</div>
                    {selectedGoal.milestones.map((m) => (
                      <div key={m.id} className="space-y-1.5 rounded-xl border border-slate-200 p-3 dark:border-white/10">
                        <div className="flex items-center justify-between gap-2">
                          <button
                            type="button"
                            onClick={() =>
                              updateGoal(selectedGoal.id, (g) => ({
                                ...g,
                                milestones: g.milestones.map((x) => (x.id === m.id ? { ...x, done: !x.done } : x)),
                                activityLog: appendActivity(g, `Toggled milestone: ${m.title}`),
                              }))
                            }
                            className="flex items-center gap-2 text-start font-semibold text-slate-900 dark:text-white"
                          >
                            <span className={`flex h-5 w-5 items-center justify-center rounded-full border ${m.done ? 'border-emerald-600 bg-emerald-600 text-white' : 'border-slate-300'}`}>
                              <Check className="h-3 w-3" />
                            </span>
                            <span className={m.done ? 'line-through text-slate-400' : ''}>{m.title}</span>
                          </button>
                          <span className="font-mono text-[11px] text-slate-400">w{m.weight ?? 1}{m.dueDate ? `, ${m.dueDate}` : ''}</span>
                        </div>
                        {m.kind === 'key_result' && (
                          <div className="flex items-center gap-2 pt-1">
                            <input
                              type="number"
                              value={m.currentValue ?? 0}
                              onChange={(e) => {
                                const val = Math.max(0, Number(e.target.value) || 0);
                                updateGoal(selectedGoal.id, (g) => ({
                                  ...g,
                                  milestones: g.milestones.map((x) =>
                                    x.id === m.id
                                      ? { ...x, currentValue: val, done: val >= (x.targetValue ?? 1) }
                                      : x
                                  ),
                                }));
                              }}
                              className="h-8 w-20 rounded border border-slate-200 bg-slate-50 px-2 font-mono tabular-nums dark:border-white/10 dark:bg-white/[0.05]"
                            />
                            <span className="font-mono text-slate-500">/ {m.targetValue ?? 1} {m.unit ?? ''}</span>
                          </div>
                        )}
                      </div>
                    ))}
                    <div className="flex flex-wrap gap-2">
                      <input
                        ref={msInputRef}
                        type="text"
                        value={msTitle}
                        onChange={(e) => setMsTitle(e.target.value)}
                        autoCapitalize="sentences"
                        enterKeyHint="done"
                        onKeyDown={(e) => {
                          if (e.key === 'Enter' && msTitle.trim()) {
                            e.preventDefault();
                            const ms: GoalMilestone = {
                              id: `ms-${Date.now()}`,
                              title: msTitle.trim(),
                              done: false,
                              kind: msKind,
                              weight: Math.max(1, Number(msWeight) || 1),
                              ...(msDue ? { dueDate: msDue } : {}),
                              ...(msKind === 'key_result' ? { currentValue: 0, targetValue: Math.max(1, Number(msTargetVal) || 10), unit: msUnit.trim() || 'units' } : {}),
                            };
                            updateGoal(selectedGoal.id, (g) => ({
                              ...g,
                              milestones: [...g.milestones, ms],
                              activityLog: appendActivity(g, `Added milestone: ${ms.title}`),
                            }));
                            setMsTitle('');
                            window.requestAnimationFrame(() => msInputRef.current?.focus());
                          }
                        }}
                        placeholder={tr('Milestone or Key Result title')}
                        className="min-h-9 flex-1 rounded-lg border border-slate-200 bg-slate-50 px-2.5 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                      />
                      <select
                        value={msKind}
                        onChange={(e) => setMsKind(e.target.value as 'checklist' | 'key_result')}
                        className="min-h-9 rounded-lg border border-slate-200 bg-slate-50 px-2 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                      >
                        <option value="checklist">{tr('Checklist')}</option>
                        <option value="key_result">{tr('Numeric OKR')}</option>
                      </select>
                      {msKind === 'key_result' && (
                        <>
                          <input type="number" value={msTargetVal} onChange={(e) => setMsTargetVal(e.target.value)} className="h-9 w-16 rounded-lg border border-slate-200 px-2 font-mono dark:border-white/10 dark:bg-white/[0.05]" />
                          <input type="text" value={msUnit} onChange={(e) => setMsUnit(e.target.value)} placeholder="unit" className="h-9 w-16 rounded-lg border border-slate-200 px-2 dark:border-white/10 dark:bg-white/[0.05]" />
                        </>
                      )}
                      <input type="number" min={1} max={10} value={msWeight} onChange={(e) => setMsWeight(e.target.value)} title={tr('Weight')} className="h-9 w-12 rounded-lg border border-slate-200 px-1.5 font-mono dark:border-white/10 dark:bg-white/[0.05]" />
                      <input type="date" value={msDue} onChange={(e) => setMsDue(e.target.value)} className="h-9 rounded-lg border border-slate-200 px-2 font-mono dark:border-white/10 dark:bg-white/[0.05]" />
                      <button
                        type="button"
                        onClick={() => {
                          if (!msTitle.trim()) return;
                          const ms: GoalMilestone = {
                            id: `ms-${Date.now()}`,
                            title: msTitle.trim(),
                            done: false,
                            kind: msKind,
                            weight: Math.max(1, Number(msWeight) || 1),
                            ...(msDue ? { dueDate: msDue } : {}),
                            ...(msKind === 'key_result' ? { currentValue: 0, targetValue: Math.max(1, Number(msTargetVal) || 10), unit: msUnit.trim() || 'units' } : {}),
                          };
                          updateGoal(selectedGoal.id, (g) => ({
                            ...g,
                            milestones: [...g.milestones, ms],
                            activityLog: appendActivity(g, `Added milestone: ${ms.title}`),
                          }));
                          setMsTitle('');
                          window.requestAnimationFrame(() => msInputRef.current?.focus());
                        }}
                        className="rounded-lg bg-sky-600 px-3 font-semibold text-white"
                      >
                        {tr('Add')}
                      </button>
                    </div>
                  </div>

                  {/* WOOP Plan (Collapsible) */}
                  <div className="space-y-2 border-t border-slate-200 pt-4 dark:border-white/10">
                    <button
                      type="button"
                      onClick={() => setShowGoalWoop((v) => !v)}
                      className="flex min-h-10 w-full items-center justify-between rounded-xl border border-slate-200 bg-slate-50 px-3.5 text-xs font-semibold text-slate-700 hover:bg-slate-100 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-200"
                    >
                      <span>{tr('WOOP reflection plan')}</span>
                      {showGoalWoop ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />}
                    </button>
                    {showGoalWoop && (
                      <div className="space-y-2 pt-1">
                    {(['wish', 'outcome', 'obstacle', 'ifThenPlan'] as const).map((field) => (
                      <input
                        key={field}
                        type="text"
                        value={selectedGoal.woop?.[field] ?? ''}
                        onChange={(e) =>
                          updateGoal(selectedGoal.id, (g) => ({
                            ...g,
                            woop: {
                              wish: g.woop?.wish ?? '',
                              outcome: g.woop?.outcome ?? '',
                              obstacle: g.woop?.obstacle ?? '',
                              ifThenPlan: g.woop?.ifThenPlan ?? '',
                              [field]: e.target.value,
                            },
                          }))
                        }
                        placeholder={
                          field === 'ifThenPlan'
                            ? tr('If [obstacle], then I will [action]...')
                            : tr(field.charAt(0).toUpperCase() + field.slice(1))
                        }
                        className="min-h-10 w-full rounded-xl border border-slate-200 bg-slate-50 px-3 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                      />
                    ))}
                      </div>
                    )}
                  </div>

                  {/* Linked Habits & Tasks + Accent Color */}
                  <div className="space-y-2 border-t border-slate-200 pt-4 dark:border-white/10">
                    <div className="text-xs font-semibold text-slate-700 dark:text-slate-200">{tr('Auto-rollup links')}</div>
                    <div className="flex flex-wrap gap-1.5">
                      {state.habits.slice(0, 8).map((h) => {
                        const linked = (selectedGoal.linkedHabitIds ?? []).includes(h.id);
                        return (
                          <button
                            key={h.id}
                            type="button"
                            onClick={() =>
                              updateGoal(selectedGoal.id, (g) => ({
                                ...g,
                                linkedHabitIds: linked
                                  ? (g.linkedHabitIds ?? []).filter((id) => id !== h.id)
                                  : [...(g.linkedHabitIds ?? []), h.id],
                              }))
                            }
                            className={`rounded-lg border px-2 py-1 ${linked ? 'border-emerald-600 bg-emerald-50 text-emerald-800 dark:bg-emerald-500/20' : 'border-slate-200 dark:border-white/10'}`}
                          >
                            {h.title.slice(0, 20)}
                          </button>
                        );
                      })}
                    </div>
                    <div className="space-y-1.5 pt-2">
                      <div className="text-[11px] font-semibold text-slate-500">{tr('Linked tasks')}</div>
                      <div className="flex flex-wrap gap-1.5">
                        {state.tasks.filter((t) => !t.parentTaskId).slice(0, 8).map((t) => {
                          const linked = (selectedGoal.linkedTaskIds ?? []).includes(t.id);
                          return (
                            <button
                              key={t.id}
                              type="button"
                              onClick={() =>
                                updateGoal(selectedGoal.id, (g) => ({
                                  ...g,
                                  linkedTaskIds: linked
                                    ? (g.linkedTaskIds ?? []).filter((id) => id !== t.id)
                                    : [...(g.linkedTaskIds ?? []), t.id],
                                }))
                              }
                              className={`rounded-lg border px-2 py-1 ${linked ? 'border-sky-600 bg-sky-50 text-sky-800 dark:bg-sky-500/20 dark:text-sky-200' : 'border-slate-200 dark:border-white/10'}`}
                            >
                              {t.title.slice(0, 20)}
                            </button>
                          );
                        })}
                      </div>
                    </div>
                    <div className="grid grid-cols-1 gap-2 pt-2 sm:grid-cols-2">
                      <label className="space-y-1">
                        <span className="text-slate-500">{tr('Parent goal (nested sub-goal)')}</span>
                        <select
                          value={selectedGoal.parentGoalId ?? ''}
                          onChange={(e) => updateGoal(selectedGoal.id, (g) => ({ ...g, parentGoalId: e.target.value || undefined }))}
                          className="min-h-9 w-full rounded-lg border border-slate-200 bg-slate-50 px-2 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                        >
                          <option value="">{tr('None (top-level)')}</option>
                          {state.goals
                            .filter((g) => g.id !== selectedGoal.id)
                            .map((g) => (
                              <option key={g.id} value={g.id}>{g.title.slice(0, 32)}</option>
                            ))}
                        </select>
                      </label>
                      <label className="space-y-1">
                        <span className="text-slate-500">{tr('Cover banner (preset or https:// URL)')}</span>
                        <input
                          type="text"
                          value={selectedGoal.coverBanner ?? ''}
                          onChange={(e) => updateGoal(selectedGoal.id, (g) => ({ ...g, coverBanner: sanitizeCoverBanner(e.target.value) ?? e.target.value }))}
                          onBlur={(e) => updateGoal(selectedGoal.id, (g) => ({ ...g, coverBanner: sanitizeCoverBanner(e.target.value) }))}
                          placeholder="preset:sky or https://..."
                          className="min-h-9 w-full rounded-lg border border-slate-200 bg-slate-50 px-2 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                        />
                      </label>
                    </div>
                    <div className="flex flex-wrap items-center gap-3 pt-1 text-[11px] text-slate-600 dark:text-slate-300">
                      <label className="inline-flex items-center gap-1.5">
                        <input
                          type="checkbox"
                          checked={selectedGoal.autoRollup?.includeLinkedHabits ?? true}
                          onChange={(e) =>
                            updateGoal(selectedGoal.id, (g) => ({
                              ...g,
                              autoRollup: {
                                includeLinkedHabits: e.target.checked,
                                includeLinkedTasks: g.autoRollup?.includeLinkedTasks ?? true,
                                targetFocusHours: g.autoRollup?.targetFocusHours,
                              },
                            }))
                          }
                          className="accent-sky-600"
                        />
                        <span>{tr('Roll up habits')}</span>
                      </label>
                      <label className="inline-flex items-center gap-1.5">
                        <input
                          type="checkbox"
                          checked={selectedGoal.autoRollup?.includeLinkedTasks ?? true}
                          onChange={(e) =>
                            updateGoal(selectedGoal.id, (g) => ({
                              ...g,
                              autoRollup: {
                                includeLinkedHabits: g.autoRollup?.includeLinkedHabits ?? true,
                                includeLinkedTasks: e.target.checked,
                                targetFocusHours: g.autoRollup?.targetFocusHours,
                              },
                            }))
                          }
                          className="accent-sky-600"
                        />
                        <span>{tr('Roll up tasks')}</span>
                      </label>
                      <label className="inline-flex items-center gap-1.5">
                        <span>{tr('Target focus hrs')}:</span>
                        <input
                          type="number"
                          min={0}
                          max={1000}
                          value={selectedGoal.autoRollup?.targetFocusHours ?? ''}
                          onChange={(e) =>
                            updateGoal(selectedGoal.id, (g) => ({
                              ...g,
                              autoRollup: {
                                includeLinkedHabits: g.autoRollup?.includeLinkedHabits ?? true,
                                includeLinkedTasks: g.autoRollup?.includeLinkedTasks ?? true,
                                targetFocusHours: Number(e.target.value) || undefined,
                              },
                            }))
                          }
                          className="h-7 w-16 rounded border border-slate-200 bg-slate-50 px-1.5 font-mono tabular-nums dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                        />
                      </label>
                    </div>
                    <div className="flex items-center gap-2 pt-1">
                      {ACCENT_SWATCHES.map((sw) => (
                        <button
                          key={sw.id}
                          type="button"
                          onClick={() => updateGoal(selectedGoal.id, (g) => ({ ...g, accentColor: sw.hex }))}
                          className="h-6 w-6 rounded-full"
                          style={{ backgroundColor: sw.hex }}
                        />
                      ))}
                    </div>
                  </div>

                  {/* Weekly Check-In Ritual */}
                  <div className="space-y-2 border-t border-slate-200 pt-4 dark:border-white/10">
                    <div className="font-bold uppercase tracking-wider text-slate-500">{tr('Weekly check-in ritual')}</div>
                    <div className="flex items-center gap-3">
                      <span className="text-slate-500">{tr('Confidence')}:</span>
                      <input
                        type="range"
                        min={1}
                        max={10}
                        value={checkInConfidence}
                        onChange={(e) => setCheckInConfidence(Number(e.target.value))}
                        className="flex-1 accent-sky-600"
                      />
                      <span className="font-mono font-bold tabular-nums">{checkInConfidence}/10</span>
                    </div>
                    <div className="flex gap-2">
                      <input
                        type="text"
                        value={checkInNote}
                        onChange={(e) => setCheckInNote(e.target.value)}
                        autoCapitalize="sentences"
                        enterKeyHint="done"
                        onKeyDown={(e) => {
                          if (e.key === 'Enter') {
                            e.preventDefault();
                            updateGoal(selectedGoal.id, (g) => ({
                              ...g,
                              weeklyCheckIns: [
                                { date: today, confidence: checkInConfidence, progressPercent: prog.percent, note: checkInNote.trim() },
                                ...(g.weeklyCheckIns ?? []),
                              ].slice(0, 24),
                              activityLog: appendActivity(g, `Weekly check-in (${checkInConfidence}/10)`),
                            }));
                            setCheckInNote('');
                            onNotify(tr('Check-in recorded.'));
                          }
                        }}
                        placeholder={tr('Quick progress reflection...')}
                        className="min-h-9 flex-1 rounded-lg border border-slate-200 bg-slate-50 px-3 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                      />
                      <button
                        type="button"
                        onClick={() => {
                          updateGoal(selectedGoal.id, (g) => ({
                            ...g,
                            weeklyCheckIns: [
                              { date: today, confidence: checkInConfidence, progressPercent: prog.percent, note: checkInNote.trim() },
                              ...(g.weeklyCheckIns ?? []),
                            ].slice(0, 24),
                            activityLog: appendActivity(g, `Weekly check-in (${checkInConfidence}/10)`),
                          }));
                          setCheckInNote('');
                          onNotify(tr('Check-in recorded.'));
                        }}
                        className="rounded-lg bg-emerald-600 px-3 font-semibold text-white"
                      >
                        {tr('Log')}
                      </button>
                    </div>
                    {(selectedGoal.weeklyCheckIns ?? []).length > 0 && (
                      <div className="space-y-1 pt-1">
                        {(selectedGoal.weeklyCheckIns ?? []).slice(0, 3).map((ci, idx) => (
                          <div key={`${ci.date}-${idx}`} className="flex items-center justify-between gap-2 text-[11px] text-slate-500">
                            <span className="truncate">{ci.note || tr('Check-in')}</span>
                            <span className="shrink-0 font-mono tabular-nums">{ci.progressPercent}% ({ci.confidence}/10) {ci.date}</span>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>

                  {/* Activity Log & Linked Notes */}
                  <div className="space-y-2 border-t border-slate-200 pt-4 dark:border-white/10">
                    <div className="font-bold uppercase tracking-wider text-slate-500">{tr('Activity & linked notes')}</div>
                    {rels.notes.map((n) => (
                      <button
                        key={n.id}
                        type="button"
                        onClick={() => onOpenNoteInTab?.(n.id)}
                        className="block text-sky-600 underline dark:text-sky-400"
                      >
                        {n.title}
                      </button>
                    ))}
                    <div className="space-y-1">
                      {(selectedGoal.activityLog ?? []).slice(0, 6).map((evt, idx) => (
                        <div key={idx} className="flex justify-between text-slate-500">
                          <span>{evt.summary}</span>
                          <span className="font-mono">{evt.atIso}</span>
                        </div>
                      ))}
                    </div>
                  </div>

                </div>

                {/* Pinned Footer Bar */}
                <div className="flex shrink-0 justify-between border-t border-slate-200 bg-white px-6 py-4 dark:border-white/10 dark:bg-[#0f172a]">
                  <button
                    type="button"
                    onClick={() => {
                      if (selectedGoal.milestones.length > 0) {
                        setPendingDeleteGoalId(selectedGoal.id);
                        return;
                      }
                      const snap = selectedGoal;
                      onUpdateState((prev) => ({ ...prev, goals: prev.goals.filter((g) => g.id !== snap.id) }));
                      setSelectedGoalId(null);
                      onNotify(tr('Goal deleted.'), () =>
                        onUpdateState((prev) => ({ ...prev, goals: [snap, ...prev.goals] }))
                      );
                    }}
                    className="inline-flex min-h-11 items-center gap-1.5 rounded-xl bg-red-50 px-3.5 text-xs font-semibold text-red-700 hover:bg-red-100 dark:bg-red-950/40 dark:text-red-300"
                  >
                    <Trash2 className="h-3.5 w-3.5" /> {tr('Delete')}
                  </button>
                  <button type="button" onClick={() => setSelectedGoalId(null)} className="btn-primary min-h-11 px-5 text-xs">
                    {tr('Done')}
                  </button>
                </div>
              </motion.div>
            </motion.div>
          );
        })()}
      </AnimatePresence>

      {/* Safe Delete Confirmation Modal for Goals with Milestones */}
      <AnimatePresence>
        {pendingDeleteGoalId && (() => {
          const target = state.goals.find((g) => g.id === pendingDeleteGoalId);
          if (!target) return null;
          const count = target.milestones.length;
          return (
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              onClick={() => setPendingDeleteGoalId(null)}
              className="fixed inset-0 z-[60] flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-xs"
            >
              <motion.div
                initial={{ scale: 0.96, opacity: 0 }}
                animate={{ scale: 1, opacity: 1 }}
                exit={{ scale: 0.96, opacity: 0 }}
                onClick={(e) => e.stopPropagation()}
                role="alertdialog"
                aria-modal="true"
                className="w-full max-w-sm space-y-4 rounded-2xl border border-slate-200 bg-white p-6 dark:border-white/10 dark:bg-[#0f172a]"
              >
                <h3 className="font-display text-lg font-bold text-slate-900 dark:text-white">
                  {count === 1
                    ? tr('Delete goal and 1 milestone?')
                    : tr('Delete goal and {n} milestones?', { n: count })}
                </h3>
                <p className="text-xs text-slate-600 dark:text-slate-300">
                  {tr('You can undo immediately after deleting.')}
                </p>
                <div className="flex justify-end gap-2">
                  <button type="button" onClick={() => setPendingDeleteGoalId(null)} className="btn-quiet min-h-10 px-4 text-xs">
                    {tr('Cancel')}
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      const snap = target;
                      onUpdateState((prev) => ({ ...prev, goals: prev.goals.filter((g) => g.id !== snap.id) }));
                      setSelectedGoalId(null);
                      setPendingDeleteGoalId(null);
                      onNotify(tr('Goal deleted.'), () =>
                        onUpdateState((prev) => ({ ...prev, goals: [snap, ...prev.goals] }))
                      );
                    }}
                    className="inline-flex min-h-10 items-center gap-1.5 rounded-xl bg-red-600 px-4 text-xs font-semibold text-white hover:bg-red-700"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    <span>{tr('Delete all')}</span>
                  </button>
                </div>
              </motion.div>
            </motion.div>
          );
        })()}
      </AnimatePresence>

      {/* CELEBRATION OVERLAY */}
      <AnimatePresence>
        {celebratingGoal && (
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            onClick={() => setCelebratingGoal(null)}
            className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-xs"
          >
            <motion.div
              initial={{ scale: 0.9, opacity: 0 }}
              animate={{ scale: 1, opacity: 1 }}
              exit={{ scale: 0.9, opacity: 0 }}
              transition={SPRING_MODAL}
              onClick={(e) => e.stopPropagation()}
              className="w-full max-w-sm space-y-4 rounded-2xl border border-emerald-300 bg-white p-7 text-center dark:border-emerald-500/40 dark:bg-[#0f172a]"
            >
              <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-full bg-emerald-100 text-emerald-700 dark:bg-emerald-500/20 dark:text-emerald-300">
                <Gift className="h-7 w-7" />
              </div>
              <h3 className="font-display text-2xl font-bold text-slate-900 dark:text-white">{tr('Goal Complete')}</h3>
              <p className="text-sm font-semibold text-emerald-700 dark:text-emerald-300">{celebratingGoal.title}</p>
              {celebratingGoal.rewardNote && (
                <p className="rounded-xl bg-slate-50 p-3 text-xs text-slate-700 dark:bg-white/[0.05] dark:text-slate-200">
                  {tr('Your reward')}: {celebratingGoal.rewardNote}
                </p>
              )}
              <button type="button" onClick={() => setCelebratingGoal(null)} className="btn-primary min-h-10 w-full text-xs">
                {tr('Continue')}
              </button>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>

      {/* SHAREABLE SUMMARY CARD MODAL */}
      <AnimatePresence>
        {shareCardGoal && (
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            onClick={() => setShareCardGoal(null)}
            className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4 backdrop-blur-xs"
          >
            <motion.div
              initial={{ scale: 0.95, opacity: 0 }}
              animate={{ scale: 1, opacity: 1 }}
              exit={{ scale: 0.95, opacity: 0 }}
              onClick={(e) => e.stopPropagation()}
              className="w-full max-w-2xl space-y-4 rounded-2xl border border-slate-200 bg-white p-5 dark:border-white/10 dark:bg-[#0f172a]"
            >
              <div className="flex items-center justify-between">
                <h3 className="font-display text-lg font-bold text-slate-900 dark:text-white">
                  {tr('Shareable progress card')}
                </h3>
                <button type="button" onClick={() => setShareCardGoal(null)} className="h-9 w-9 rounded-lg text-slate-400">
                  <X className="h-4 w-4 mx-auto" />
                </button>
              </div>
              <canvas ref={canvasRef} width={800} height={460} className="w-full rounded-xl border border-slate-800" />
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => {
                    const url = canvasRef.current?.toDataURL('image/png');
                    if (!url) return;
                    const a = document.createElement('a');
                    a.href = url;
                    a.download = `${shareCardGoal.title.toLowerCase().replace(/\s+/g, '-')}-card.png`;
                    a.click();
                  }}
                  className="btn-primary min-h-10 px-4 text-xs"
                >
                  <Download className="h-4 w-4" />
                  <span>{tr('Download PNG')}</span>
                </button>
              </div>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>

      {filteredGoals.length === 0 && (
        <div className="rounded-xl border border-slate-200 bg-white p-10 text-center text-sm text-slate-500 dark:border-white/[0.08] dark:bg-[#111926]">
          <Target className="mx-auto mb-2 h-6 w-6 text-slate-400" />
          <p>{tr('No goals match these filters. Try a blueprint or create a new goal.')}</p>
        </div>
      )}
    </div>
  );
};
