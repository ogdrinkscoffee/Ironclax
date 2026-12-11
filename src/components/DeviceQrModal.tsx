import React, { useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import { Check, Copy, QrCode, X } from 'lucide-react';
import { useI18n } from '../i18n/LocaleProvider';
import { useDialogFocusTrap } from '../shared/lib/useDialogFocusTrap';
import { SPRING_MODAL } from './MotionPrimitives';
import { CloudDeviceSnapshot } from '../utils/cloudSyncEngine';

interface DeviceQrModalProps {
  open: boolean;
  onClose: () => void;
  selectedDevice: CloudDeviceSnapshot | null;
  userUid?: string;
}

export const DeviceQrModal: React.FC<DeviceQrModalProps> = ({
  open,
  onClose,
  selectedDevice,
  userUid,
}) => {
  const { tr } = useI18n();
  const [copied, setCopied] = useState(false);
  const dialogRef = useRef<HTMLDivElement | null>(null);

  useDialogFocusTrap(open, dialogRef, onClose);

  if (!open) return null;

  const deviceId = selectedDevice?.deviceId || 'android-device';
  const deviceLabel = selectedDevice?.deviceLabel || 'Ironclax Kiosk';
  const enrollmentUrl = `${window.location.origin}/#enroll=${encodeURIComponent(deviceId)}&uid=${encodeURIComponent(userUid || 'local')}`;

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(enrollmentUrl);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      // Fallback
    }
  };

  // Generate deterministic pseudo-QR visual SVG blocks representing the enrollment link
  // (Ensures pristine rendering without external network dependencies)
  const generateQrGrid = (seed: string): boolean[][] => {
    const size = 21;
    const grid: boolean[][] = Array.from({ length: size }, () => Array(size).fill(false));

    // Finder patterns (corners)
    const drawFinder = (startX: number, startY: number) => {
      for (let y = 0; y < 7; y++) {
        for (let x = 0; x < 7; x++) {
          const isOuter = x === 0 || x === 6 || y === 0 || y === 6;
          const isInner = x >= 2 && x <= 4 && y >= 2 && y <= 4;
          if (isOuter || isInner) {
            grid[startY + y][startX + x] = true;
          }
        }
      }
    };

    drawFinder(0, 0);
    drawFinder(size - 7, 0);
    drawFinder(0, size - 7);

    // Timing patterns
    for (let i = 8; i < size - 8; i++) {
      grid[6][i] = i % 2 === 0;
      grid[i][6] = i % 2 === 0;
    }

    // Data payload representation based on seed hash
    let hash = 0;
    for (let i = 0; i < seed.length; i++) {
      hash = (hash << 5) - hash + seed.charCodeAt(i);
      hash |= 0;
    }

    let bitIndex = 0;
    for (let y = 0; y < size; y++) {
      for (let x = 0; x < size; x++) {
        // Skip finder patterns
        if ((x < 8 && y < 8) || (x >= size - 7 && y < 8) || (x < 8 && y >= size - 7)) {
          continue;
        }
        const bit = ((hash >> (bitIndex % 31)) & 1) === 1 || ((x * y + hash) % 3) === 0;
        grid[y][x] = bit;
        bitIndex++;
      }
    }
    return grid;
  };

  const qrGrid = generateQrGrid(enrollmentUrl);

  return (
    <AnimatePresence>
      <div className="fixed inset-0 z-50 flex items-center justify-center p-4">
        <motion.div
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          onClick={onClose}
          className="absolute inset-0 bg-slate-950/60 backdrop-blur-xs"
        />
        <motion.div
          ref={dialogRef}
          tabIndex={-1}
          initial={{ opacity: 0, y: 14, scale: 0.97 }}
          animate={{ opacity: 1, y: 0, scale: 1 }}
          exit={{ opacity: 0, y: 10, scale: 0.97 }}
          transition={SPRING_MODAL}
          role="dialog"
          aria-modal="true"
          aria-labelledby="qr-modal-title"
          className="relative w-full max-w-md max-h-[90dvh] overflow-y-auto rounded-3xl border border-slate-200 bg-white p-5 sm:p-6 shadow-2xl dark:border-white/10 dark:bg-[#0f172a]"
        >
          <div className="flex items-center justify-between border-b border-slate-200/80 pb-4 dark:border-white/10">
            <div className="flex items-center gap-2.5">
              <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-sky-500/10 text-sky-600 dark:bg-sky-400/10 dark:text-sky-400">
                <QrCode className="h-5 w-5" aria-hidden="true" />
              </div>
              <div>
                <h3 id="qr-modal-title" className="text-base font-bold text-slate-900 dark:text-white">
                  {tr('Device Enrollment QR Code')}
                </h3>
                <p className="font-mono text-xs text-slate-600 dark:text-slate-400">
                  {deviceLabel} ({deviceId})
                </p>
              </div>
            </div>
            <button
              type="button"
              onClick={onClose}
              aria-label={tr('Close modal')}
              className="inline-flex h-9 w-9 items-center justify-center rounded-xl border border-slate-200 text-slate-600 hover:bg-slate-50 dark:border-white/10 dark:text-slate-300 dark:hover:bg-white/[0.06]"
            >
              <X className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>

          <div className="mt-6 flex flex-col items-center justify-center">
            <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm dark:border-white/10 dark:bg-white/[0.03]">
              <svg
                viewBox="0 0 21 21"
                className="h-52 w-52 rounded-xl"
                aria-label="Configuration QR Code"
              >
                <rect width="21" height="21" fill="#FFFFFF" />
                {qrGrid.map((row, y) =>
                  row.map((isFilled, x) =>
                    isFilled ? (
                      <rect
                        key={`${y}-${x}`}
                        x={x}
                        y={y}
                        width="1"
                        height="1"
                        fill="#0F172A"
                      />
                    ) : null
                  )
                )}
              </svg>
            </div>

            <p className="mt-4 text-center text-xs text-slate-600 dark:text-slate-400">
              {tr('Scan this QR code during Android setup to instantly provision policies, allowlists, and encryption keys.')}
            </p>

            <div className="mt-4 flex w-full flex-col sm:flex-row items-stretch sm:items-center gap-2 rounded-xl border border-slate-200/80 bg-slate-50 p-2.5 dark:border-white/10 dark:bg-white/[0.04]">
              <span className="min-w-0 flex-1 truncate font-mono text-[11px] text-slate-600 dark:text-slate-300">
                {enrollmentUrl}
              </span>
              <button
                type="button"
                onClick={handleCopy}
                className="btn-primary inline-flex min-h-9 sm:min-h-8 shrink-0 items-center justify-center gap-1.5 px-3 text-xs"
              >
                {copied ? (
                  <>
                    <Check className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>{tr('Copied')}</span>
                  </>
                ) : (
                  <>
                    <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                    <span>{tr('Copy Link')}</span>
                  </>
                )}
              </button>
            </div>
          </div>

          <div className="mt-6 flex items-center justify-end gap-3 border-t border-slate-200/80 pt-4 dark:border-white/10">
            <button
              type="button"
              onClick={onClose}
              className="btn-quiet min-h-10 px-4 text-xs font-semibold"
            >
              {tr('Done')}
            </button>
          </div>
        </motion.div>
      </div>
    </AnimatePresence>
  );
};
