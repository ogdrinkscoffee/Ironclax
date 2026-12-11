import React, { useEffect, useRef, useState } from 'react';

export interface AnimatedCountUpProps {
  /** The target numerical value to count up to */
  value: number;
  /** Duration of the animation in milliseconds (defaults to 1000ms) */
  duration?: number;
  /** Custom formatter function for rendering the animated number */
  formatter?: (val: number) => string;
  /** Optional CSS classes to pass to the wrapper span */
  className?: string;
  /** Optional accessible label */
  ariaLabel?: string;
}

/**
 * Smooth numerical count-up component with deceleration easing (ease-out cubic).
 * Respects `prefers-reduced-motion` and smoothly transitions whenever the target value updates.
 */
export const AnimatedCountUp: React.FC<AnimatedCountUpProps> = ({
  value,
  duration = 1000,
  formatter = (v) => String(v),
  className = '',
  ariaLabel,
}) => {
  const [displayValue, setDisplayValue] = useState<number>(() => {
    // Check for reduced motion preference synchronously if available
    if (typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      return value;
    }
    return 0;
  });

  const prevValueRef = useRef<number>(0);
  const animFrameRef = useRef<number | null>(null);

  useEffect(() => {
    // If prefers-reduced-motion is active, snap directly without animating
    if (typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      setDisplayValue(value);
      prevValueRef.current = value;
      return;
    }

    const startValue = prevValueRef.current;
    const targetValue = value;

    if (startValue === targetValue && displayValue === targetValue) {
      return;
    }

    const startTime = performance.now();
    const change = targetValue - startValue;

    const tick = (now: number) => {
      const elapsed = now - startTime;
      const progress = Math.min(elapsed / duration, 1);

      // Deceleration easing: f(t) = 1 - (1 - t)^3 (ease-out cubic)
      const easeOut = 1 - Math.pow(1 - progress, 3);
      const current = Math.round(startValue + change * easeOut);

      setDisplayValue(current);

      if (progress < 1) {
        animFrameRef.current = requestAnimationFrame(tick);
      } else {
        setDisplayValue(targetValue);
        prevValueRef.current = targetValue;
      }
    };

    animFrameRef.current = requestAnimationFrame(tick);

    return () => {
      if (animFrameRef.current !== null) {
        cancelAnimationFrame(animFrameRef.current);
      }
    };
  }, [value, duration]);

  return (
    <span
      className={className}
      aria-label={ariaLabel || String(value)}
      aria-live="polite"
    >
      {formatter(displayValue)}
    </span>
  );
};

export default AnimatedCountUp;
