import React from 'react';
import { Layers, Square } from 'lucide-react';
import { useI18n } from '../i18n/LocaleProvider';
import { useButtonStyle } from '../utils/buttonStyle';

interface ButtonStyleToggleProps {
  className?: string;
}

export const ButtonStyleToggle: React.FC<ButtonStyleToggleProps> = ({ className = '' }) => {
  const { tr } = useI18n();
  const { is3d, toggleButtonStyle } = useButtonStyle();

  const label = is3d
    ? tr('Button style: 3D Tactile. Switch to 2D Flat.')
    : tr('Button style: 2D Flat. Switch to 3D Tactile.');

  return (
    <button
      type="button"
      data-testid="button-style-toggle"
      aria-pressed={is3d}
      aria-label={label}
      title={label}
      onClick={toggleButtonStyle}
      className={`inline-flex h-10 shrink-0 items-center justify-center gap-1.5 rounded-xl border px-2.5 text-xs font-semibold transition-colors ${
        is3d
          ? 'border-sky-300/90 bg-sky-50/90 text-sky-800 hover:bg-sky-100/90 dark:border-sky-500/40 dark:bg-sky-950/50 dark:text-sky-200 dark:hover:bg-sky-950/80'
          : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-200 dark:hover:bg-white/[0.08]'
      } ${className}`.trim()}
    >
      {is3d ? (
        <Layers className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
      ) : (
        <Square className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
      )}
      <span className="font-mono text-[11px] font-bold tracking-normal">
        {is3d ? tr('3D') : tr('2D')}
      </span>
    </button>
  );
};
