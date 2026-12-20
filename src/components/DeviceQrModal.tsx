import React, { useMemo, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import { AlertCircle, Check, Copy, QrCode, X } from 'lucide-react';
import { useI18n } from '../i18n/LocaleProvider';
import { useDialogFocusTrap } from '../shared/lib/useDialogFocusTrap';
import { buildQrMatrix } from '../utils/qrCode';
import { logRecoverableError } from '../utils/safeLog';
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
  const [copyError, setCopyError] = useState<string | null>(null);
  const dialogRef = useRef<HTMLDivElement | null>(null);

  useDialogFocusTrap(open, dialogRef, onClose);

  const deviceId = selectedDevice?.deviceId || 'android-device';
  const deviceLabel = selectedDevice?.deviceLabel || 'Ironclax Kiosk';
  const origin = typeof window !== 'undefined' ? window.location.origin : 'https://ironclax-os.freecode.page';
  const enrollmentUrl = `${origin}/#enroll=${encodeURIComponent(deviceId)}&uid=${encodeURIComponent(userUid || 'local')}`;

  const qrResult = useMemo(() => {
    try {
      return { ok: true as const, matrix: buildQrMatrix(enrollmentUrl, 2) };
    } catch (error) {
      logRecoverableError('DeviceQrModal:qr', error);
      return { ok: false as const, error: tr('Unable to generate enrollment QR code.') };
    }
  }, [enrollmentUrl, tr]);

  if (!open) return null;

  const handleCopy = async () => {
    setCopyError(null);
    if (!navigator.clipboard?.writeText) {
      setCopyError(tr('Clipboard access is unavailable in this browser. Copy the link manually.'));
      return;
    }
    try {
      await navigator.clipboard.writeText(enrollmentUrl);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch (error) {
      logRecoverableError('DeviceQrModal:copy', error);
      setCopyError(tr('Clipboard permission denied. Select and copy the link manually.'));
    }
  };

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
            <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm dark:border-white/10">
              {qrResult.ok ? (
                <svg
                  data-testid="enrollment-qr-svg"
                  viewBox={`0 0 ${qrResult.matrix.viewBoxSize} ${qrResult.matrix.viewBoxSize}`}
                  className="h-52 w-52 rounded-lg"
                  role="img"
                  aria-label={tr('Configuration QR Code')}
                  shapeRendering="crispEdges"
                >
                  <rect
                    width={qrResult.matrix.viewBoxSize}
                    height={qrResult.matrix.viewBoxSize}
                    fill="#FFFFFF"
                  />
                  <path d={qrResult.matrix.pathData} fill="#0F172A" />
                </svg>
              ) : (
                <div
                  role="alert"
                  className="flex h-52 w-52 flex-col items-center justify-center gap-2 rounded-lg bg-slate-50 p-4 text-center text-xs text-red-700"
                >
                  <AlertCircle className="h-5 w-5" aria-hidden="true" />
                  <span>{qrResult.error}</span>
                </div>
              )}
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
            {copyError && (
              <p
                role="alert"
                className="mt-2 w-full text-center text-[11px] font-medium text-red-700 dark:text-red-400"
              >
                {copyError}
              </p>
            )}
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
