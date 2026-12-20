import { createRoot } from 'react-dom/client';
import { MotionConfig } from 'motion/react';
import App from './App.tsx';
import { ErrorBoundary } from './components/ErrorBoundary.tsx';
import { LocaleProvider } from './i18n/LocaleProvider.tsx';
import { PowerModeProvider, usePowerMode } from './shared/context/PowerModeContext.tsx';
import './index.css';

function RootShell() {
  const { isLowBattery } = usePowerMode();
  return (
    <MotionConfig reducedMotion={isLowBattery ? 'always' : 'user'}>
      <LocaleProvider>
        <App />
      </LocaleProvider>
    </MotionConfig>
  );
}

createRoot(document.getElementById('root')!).render(
  <ErrorBoundary>
    <PowerModeProvider>
      <RootShell />
    </PowerModeProvider>
  </ErrorBoundary>
);
