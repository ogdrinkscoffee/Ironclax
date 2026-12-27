import { SetStateAction, useCallback, useEffect, useRef, useState } from 'react';
import {
  LOCAL_SAVE_DEBOUNCE_MS,
  SI_STORAGE_KEY,
  SI_SYNCED_AT_STORAGE_KEY,
  SI_UPDATED_AT_STORAGE_KEY,
  loadInitialSelfImprovement,
  readLocalTimestamp,
  writeLocalJson,
  writeLocalTimestamp,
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
  const localUpdatedAtMsRef = useRef<number>(readLocalTimestamp(SI_UPDATED_AT_STORAGE_KEY));

  useEffect(() => {
    const timer = window.setTimeout(() => {
      writeLocalJson(SI_STORAGE_KEY, selfImprovement);
    }, LOCAL_SAVE_DEBOUNCE_MS);
    return () => window.clearTimeout(timer);
  }, [selfImprovement]);

  useEffect(() => {
    const flushLocal = () => {
      writeLocalJson(SI_STORAGE_KEY, selfImprovementRef.current);
      if (localUpdatedAtMsRef.current > 0) {
        writeLocalTimestamp(SI_UPDATED_AT_STORAGE_KEY, localUpdatedAtMsRef.current);
      }
    };
    window.addEventListener('pagehide', flushLocal);
    return () => {
      window.removeEventListener('pagehide', flushLocal);
      flushLocal();
    };
  }, []);

  const commitSelfImprovement = useCallback((action: SetStateAction<SelfImprovementState>) => {
    const now = Date.now();
    localUpdatedAtMsRef.current = now;
    writeLocalTimestamp(SI_UPDATED_AT_STORAGE_KEY, now);
    setSelfImprovement((prev) => {
      const next = typeof action === 'function' ? action(prev) : action;
      selfImprovementRef.current = next;
      return next;
    });
  }, []);

  const applyRemoteSelfImprovement = useCallback((next: SelfImprovementState, remoteUpdatedAtMs = 0) => {
    const syncedTs = remoteUpdatedAtMs > 0 ? remoteUpdatedAtMs : Date.now();
    writeLocalJson(SI_STORAGE_KEY, next);
    writeLocalTimestamp(SI_SYNCED_AT_STORAGE_KEY, syncedTs);
    if (localUpdatedAtMsRef.current < syncedTs) {
      localUpdatedAtMsRef.current = syncedTs;
      writeLocalTimestamp(SI_UPDATED_AT_STORAGE_KEY, syncedTs);
    }
    selfImprovementRef.current = next;
    setSelfImprovement(next);
  }, []);

  const handleLogCleanDay = useCallback(() => {
    commitSelfImprovement((prev) => logCleanDay(prev));
  }, [commitSelfImprovement]);

  const handleResetCleanStreak = useCallback(() => {
    commitSelfImprovement((prev) => resetCleanStreak(prev));
  }, [commitSelfImprovement]);

  const handleRecordSlipAndReflect = useCallback((trigger: string, reflection: string) => {
    commitSelfImprovement((prev) => logSlipAndReflect(prev, trigger, reflection));
  }, [commitSelfImprovement]);

  const handleLogUrgeVictory = useCallback(() => {
    commitSelfImprovement((prev) => logUrgeVictory(prev));
  }, [commitSelfImprovement]);

  const handleUpdateWhyIStarted = useCallback((text: string) => {
    commitSelfImprovement((prev) => updateWhyIStarted(prev, text));
  }, [commitSelfImprovement]);

  const handleRecordFocusSession = useCallback((minutes: number, label: string) => {
    commitSelfImprovement((prev) => recordFocusSession(prev, minutes, label));
  }, [commitSelfImprovement]);

  const handleAddHabit = useCallback((title: string, category: HabitItem['category']) => {
    commitSelfImprovement((prev) => addHabit(prev, title, category));
  }, [commitSelfImprovement]);

  const handleToggleHabitDate = useCallback((habitId: string, dateIso: string) => {
    commitSelfImprovement((prev) => toggleHabitDate(prev, habitId, dateIso));
  }, [commitSelfImprovement]);

  const handleToggleHabitToday = useCallback((habitId: string) => {
    commitSelfImprovement((prev) => toggleHabitDate(prev, habitId, formatIsoDate()));
  }, [commitSelfImprovement]);

  const handleDeleteHabit = useCallback((habitId: string) => {
    commitSelfImprovement((prev) => deleteHabit(prev, habitId));
  }, [commitSelfImprovement]);

  const handleAddTask = useCallback(
    (title: string, priority: TaskPriority, category: string, dueTime: string, dueDate = '') => {
      commitSelfImprovement((prev) => addTask(prev, title, priority, category, dueTime, dueDate));
    },
    [commitSelfImprovement]
  );

  const handleToggleTask = useCallback((taskId: string) => {
    commitSelfImprovement((prev) => toggleTask(prev, taskId));
  }, [commitSelfImprovement]);

  const handleDeleteTask = useCallback((taskId: string) => {
    commitSelfImprovement((prev) => deleteTask(prev, taskId));
  }, [commitSelfImprovement]);

  const handleAddGoal = useCallback(
    (
      title: string,
      category: GoalItem['category'],
      targetDate: string,
      whyItMatters: string,
      milestones: string[]
    ) => {
      commitSelfImprovement((prev) => addGoal(prev, title, category, targetDate, whyItMatters, milestones));
    },
    [commitSelfImprovement]
  );

  const handleToggleGoalMilestone = useCallback((goalId: string, milestoneId: string) => {
    commitSelfImprovement((prev) => toggleGoalMilestone(prev, goalId, milestoneId));
  }, [commitSelfImprovement]);

  const handleAddGoalMilestone = useCallback((goalId: string, title: string) => {
    commitSelfImprovement((prev) => addGoalMilestone(prev, goalId, title));
  }, [commitSelfImprovement]);

  const handleDeleteGoal = useCallback((goalId: string) => {
    commitSelfImprovement((prev) => deleteGoal(prev, goalId));
  }, [commitSelfImprovement]);

  const handleCreateNote = useCallback(
    (notebook: NoteNotebook, title?: string, htmlContent?: string, tags?: string[]): string => {
      let createdId = '';
      commitSelfImprovement((prev) => {
        const { nextState, createdNoteId } = createNote(
          prev,
          notebook,
          title,
          htmlContent,
          formatIsoDate(),
          tags
        );
        createdId = createdNoteId;
        return nextState;
      });
      return createdId;
    },
    [commitSelfImprovement]
  );

  const handleUpdateNote = useCallback(
    (
      noteId: string,
      patch: Partial<Pick<RichNote, 'title' | 'notebook' | 'fontFamily' | 'fontSize' | 'htmlContent' | 'pinned' | 'tags'>>
    ) => {
      commitSelfImprovement((prev) => updateNote(prev, noteId, patch));
    },
    [commitSelfImprovement]
  );

  const handleDeleteNote = useCallback((noteId: string) => {
    commitSelfImprovement((prev) => deleteNote(prev, noteId));
  }, [commitSelfImprovement]);

  const handleResetSelfImprovement = useCallback(() => {
    commitSelfImprovement(createInitialSelfImprovementState());
  }, [commitSelfImprovement]);

  return {
    selfImprovement,
    setSelfImprovement: commitSelfImprovement,
    applyRemoteSelfImprovement,
    localUpdatedAtMsRef,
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
