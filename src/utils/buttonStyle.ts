import { useCallback, useEffect, useState } from 'react';
import { logRecoverableError } from './safeLog';

export type ButtonStyleMode = '3d' | '2d';

export const BUTTON_STYLE_STORAGE_KEY = 'kioskos_button_style_v1';
const BUTTON_STYLE_EVENT = 'ironclax:button-style-change';

export function loadInitialButtonStyle(): ButtonStyleMode {
  if (typeof window === 'undefined') return '3d';
  try {
    const saved = window.localStorage.getItem(BUTTON_STYLE_STORAGE_KEY);
    return saved === '2d' ? '2d' : '3d';
  } catch (err) {
    logRecoverableError('buttonStyle:load', err);
    return '3d';
  }
}

export function applyButtonStyleToDocument(mode: ButtonStyleMode): void {
  if (typeof document === 'undefined') return;
  document.documentElement.dataset.buttonStyle = mode;
}

export function useButtonStyle(): {
  buttonStyle: ButtonStyleMode;
  is3d: boolean;
  setButtonStyle: (mode: ButtonStyleMode) => void;
  toggleButtonStyle: () => void;
} {
  const [buttonStyle, setButtonStyleState] = useState<ButtonStyleMode>(() => loadInitialButtonStyle());

  useEffect(() => {
    applyButtonStyleToDocument(buttonStyle);
  }, [buttonStyle]);

  useEffect(() => {
    const handleCustomEvent = (event: Event) => {
      const next = (event as CustomEvent<ButtonStyleMode>).detail;
      if (next === '3d' || next === '2d') {
        setButtonStyleState(next);
      }
    };
    const handleStorage = (event: StorageEvent) => {
      if (event.key === BUTTON_STYLE_STORAGE_KEY) {
        const next: ButtonStyleMode = event.newValue === '2d' ? '2d' : '3d';
        setButtonStyleState(next);
      }
    };
    window.addEventListener(BUTTON_STYLE_EVENT, handleCustomEvent);
    window.addEventListener('storage', handleStorage);
    return () => {
      window.removeEventListener(BUTTON_STYLE_EVENT, handleCustomEvent);
      window.removeEventListener('storage', handleStorage);
    };
  }, []);

  const setButtonStyle = useCallback((mode: ButtonStyleMode) => {
    setButtonStyleState(mode);
    applyButtonStyleToDocument(mode);
    try {
      window.localStorage.setItem(BUTTON_STYLE_STORAGE_KEY, mode);
    } catch (err) {
      logRecoverableError('buttonStyle:save', err);
    }
    window.dispatchEvent(new CustomEvent<ButtonStyleMode>(BUTTON_STYLE_EVENT, { detail: mode }));
  }, []);

  const toggleButtonStyle = useCallback(() => {
    setButtonStyle(buttonStyle === '3d' ? '2d' : '3d');
  }, [buttonStyle, setButtonStyle]);

  return {
    buttonStyle,
    is3d: buttonStyle === '3d',
    setButtonStyle,
    toggleButtonStyle,
  };
}
