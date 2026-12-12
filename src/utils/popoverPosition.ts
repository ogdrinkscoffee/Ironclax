export interface MobilePopoverBoundsInput {
  triggerRect: {
    left: number;
    right: number;
    bottom: number;
    width: number;
  };
  viewportWidth: number;
  preferredWidth?: number;
  edgeMargin?: number;
  verticalGap?: number;
}

export interface MobilePopoverPosition {
  top: number;
  left: number;
  width: number;
}

/**
 * Computes viewport-clamped `fixed` coordinates for a mobile popover so it stays
 * centered beneath its trigger where possible without ever clipping off the left
 * or right edge of narrow viewports (in either LTR or RTL layouts).
 */
export function computeMobilePopoverPosition({
  triggerRect,
  viewportWidth,
  preferredWidth = 288,
  edgeMargin = 12,
  verticalGap = 8,
}: MobilePopoverBoundsInput): MobilePopoverPosition {
  const safeViewportWidth = Math.max(viewportWidth, edgeMargin * 2 + 120);
  const maxWidth = safeViewportWidth - edgeMargin * 2;
  const width = Math.min(preferredWidth, maxWidth);

  const triggerCenter = triggerRect.left + triggerRect.width / 2;
  const centeredLeft = Math.round(triggerCenter - width / 2);
  const minLeft = edgeMargin;
  const maxLeft = safeViewportWidth - width - edgeMargin;
  const left = Math.max(minLeft, Math.min(centeredLeft, maxLeft));

  const top = Math.max(edgeMargin, Math.round(triggerRect.bottom + verticalGap));

  return { top, left, width };
}
