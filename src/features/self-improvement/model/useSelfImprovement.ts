import { useCallback, useEffect, useRef, useState } from 'react';
import {
  LOCAL_SAVE_DEBOUNCE_MS,
  SI_STORAGE_KEY,
  loadInitialSelfImprovement,
  writeLocalJson,
} from '../../../shared/lib/storage';
import {
  GoalItem,
  HabitItem,
  NoteNotebook,
  RichNote,
  SelfImprovementState,
  TaskPriority,
  addGoal,
  addGoalMilestone,
  addHabit,
  addTask,
  createInitialSelfImprovementState,
  createNote,
  deleteGoal,
  deleteHabit,
  deleteNote,
  deleteTask,
  formatIsoDate,
  logCleanDay,
  logSlipAndReflect,
  logUrgeVictory,
  recordFocusSession,
  resetCleanStreak,
  toggleGoalMilestone,
  toggleHabitDate,
  toggleTask,
  updateNote,
  updateWhyIStarted,
} from '../../../utils/selfImprovementEngine';

export function useSelfImprovement() {
  const [selfImprovement, setSelfImprovement] = useState<SelfImprovementState>(
    loadInitialSelfImprovement
  );
  const selfImprovementRef = useRef(selfImprovement);
  selfImprovementRef.current = selfImprovement;

  useEffect(() => {
    const timer = window.setTimeout(() => {
      writeLocalJson(SI_STORAGE_KEY, selfImprovement);
    }, LOCAL_SAVE_DEBOUNCE_MS);
    return () => window.clearTimeout(timer);
  }, [selfImprovement]);

  useEffect(() => {
    const flushLocal = () => writeLocalJson(SI_STORAGE_KEY, selfImprovementRef.current);
    window.addEventListener('pagehide', flushLocal);
    return () => {
      window.removeEventListener('pagehide', flushLocal);
      flushLocal();
    };
  }, []);

  const handleLogCleanDay = useCallback(() => {
    setSelfImprovement((prev) => logCleanDay(prev));
  }, []);

  const handleResetCleanStreak = useCallback(() => {
    setSelfImprovement((prev) => resetCleanStreak(prev));
  }, []);

  const handleRecordSlipAndReflect = useCallback((trigger: string, reflection: string) => {
    setSelfImprovement((prev) => logSlipAndReflect(prev, trigger, reflection));
  }, []);

  const handleLogUrgeVictory = useCallback(() => {
    setSelfImprovement((prev) => logUrgeVictory(prev));
  }, []);

  const handleUpdateWhyIStarted = useCallback((text: string) => {
    setSelfImprovement((prev) => updateWhyIStarted(prev, text));
  }, []);

  const handleRecordFocusSession = useCallback((minutes: number, label: string) => {
    setSelfImprovement((prev) => recordFocusSession(prev, minutes, label));
  }, []);

  const handleAddHabit = useCallback((title: string, category: HabitItem['category']) => {
    setSelfImprovement((prev) => addHabit(prev, title, category));
  }, []);

  const handleToggleHabitDate = useCallback((habitId: string, dateIso: string) => {
    setSelfImprovement((prev) => toggleHabitDate(prev, habitId, dateIso));
  }, []);

  const handleToggleHabitToday = useCallback((habitId: string) => {
    setSelfImprovement((prev) => toggleHabitDate(prev, habitId, formatIsoDate()));
  }, []);

  const handleDeleteHabit = useCallback((habitId: string) => {
    setSelfImprovement((prev) => deleteHabit(prev, habitId));
  }, []);

  const handleAddTask = useCallback(
    (title: string, priority: TaskPriority, category: string, dueTime: string, dueDate = '') => {
      setSelfImprovement((prev) => addTask(prev, title, priority, category, dueTime, dueDate));
    },
    []
  );

  const handleToggleTask = useCallback((taskId: string) => {
    setSelfImprovement((prev) => toggleTask(prev, taskId));
  }, []);

  const handleDeleteTask = useCallback((taskId: string) => {
    setSelfImprovement((prev) => deleteTask(prev, taskId));
  }, []);

  const handleAddGoal = useCallback(
    (
      title: string,
      category: GoalItem['category'],
      targetDate: string,
      whyItMatters: string,
      milestones: string[]
    ) => {
      setSelfImprovement((prev) => addGoal(prev, title, category, targetDate, whyItMatters, milestones));
    },
    []
  );

  const handleToggleGoalMilestone = useCallback((goalId: string, milestoneId: string) => {
    setSelfImprovement((prev) => toggleGoalMilestone(prev, goalId, milestoneId));
  }, []);

  const handleAddGoalMilestone = useCallback((goalId: string, title: string) => {
    setSelfImprovement((prev) => addGoalMilestone(prev, goalId, title));
  }, []);

  const handleDeleteGoal = useCallback((goalId: string) => {
    setSelfImprovement((prev) => deleteGoal(prev, goalId));
  }, []);

  const handleCreateNote = useCallback(
    (notebook: NoteNotebook, title?: string, htmlContent?: string, tags?: string[]): string => {
      const { nextState, createdNoteId } = createNote(
        selfImprovementRef.current,
        notebook,
        title,
        htmlContent,
        formatIsoDate(),
        tags
      );
      setSelfImprovement(nextState);
      return createdNoteId;
    },
    []
  );

  const handleUpdateNote = useCallback(
    (
      noteId: string,
      patch: Partial<Pick<RichNote, 'title' | 'notebook' | 'fontFamily' | 'fontSize' | 'htmlContent' | 'pinned' | 'tags'>>
    ) => {
      setSelfImprovement((prev) => updateNote(prev, noteId, patch));
    },
    []
  );

  const handleDeleteNote = useCallback((noteId: string) => {
    setSelfImprovement((prev) => deleteNote(prev, noteId));
  }, []);

  const handleResetSelfImprovement = useCallback(() => {
    setSelfImprovement(createInitialSelfImprovementState());
  }, []);

  return {
    selfImprovement,
    setSelfImprovement,
    selfImprovementRef,
    handleLogCleanDay,
    handleResetCleanStreak,
    handleRecordSlipAndReflect,
    handleLogUrgeVictory,
    handleUpdateWhyIStarted,
    handleRecordFocusSession,
    handleAddHabit,
    handleToggleHabitDate,
    handleToggleHabitToday,
    handleDeleteHabit,
    handleAddTask,
    handleToggleTask,
    handleDeleteTask,
    handleAddGoal,
    handleToggleGoalMilestone,
    handleAddGoalMilestone,
    handleDeleteGoal,
    handleCreateNote,
    handleUpdateNote,
    handleDeleteNote,
    handleResetSelfImprovement,
  };
}
