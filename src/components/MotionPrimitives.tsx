import React, { useEffect, useRef, useState } from 'react';
import { ShieldCheck } from 'lucide-react';
import {
  Variants,
  motion,
  useReducedMotion,
  useScroll,
  useSpring,
} from 'motion/react';
import { usePowerMode } from '../shared/context/PowerModeContext';

export const EASE_SETTLE = [0.16, 1, 0.3, 1] as const;

export const SCROLL_VIEWPORT = {
  once: true,
  amount: 'some',
} as const;

export function createStaggerContainerVariants(
  staggerChildren = 0.065,
  delayChildren = 0.04
): Variants {
  return {
    hidden: {},
    visible: {
      transition: {
        staggerChildren,
        delayChildren,
      },
    },
  };
}

export function createSlideUpItemVariants(yOffset = 20, duration = 0.42): Variants {
  return {
    hidden: { opacity: 0, y: yOffset },
    visible: {
      opacity: 1,
      y: 0,
      transition: {
        duration,
        ease: EASE_SETTLE,
      },
    },
  };
}

export const SPRING_SNAPPY = {
  type: 'spring' as const,
  stiffness: 460,
  damping: 34,
  mass: 0.78,
};

export const SPRING_MODAL = {
  type: 'spring' as const,
  stiffness: 390,
  damping: 30,
  mass: 0.85,
};

interface MotionWorkspacePanelProps {
  children: React.ReactNode;
  className?: string;
}

export const MotionWorkspacePanel: React.FC<MotionWorkspacePanelProps> = ({
  children,
  className,
}) => {
  const shouldReduceMotion = useReducedMotion();
  const { isLowBattery } = usePowerMode();
  const skip = Boolean(shouldReduceMotion || isLowBattery);
  const containerRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    const root = containerRef.current;
    if (!root) return;

    const targets = Array.from(root.querySelectorAll<HTMLElement>('.surface')).filter(
      (el) => !el.closest('[role="dialog"]') && !el.hasAttribute('data-no-reveal')
    );

    if (skip || typeof IntersectionObserver === 'undefined') {
      targets.forEach((el) => {
        el.removeAttribute('data-welcome-reveal');
        el.style.removeProperty('--welcome-reveal-delay');
      });
      return;
    }

    const viewportH = window.innerHeight || 900;
    let aboveFoldIndex = 0;

    const observer = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          if (!entry.isIntersecting) return;
          const el = entry.target as HTMLElement;
          el.dataset.welcomeReveal = 'visible';
          observer.unobserve(el);
        });
      },
      { threshold: 0.01, rootMargin: '0px 0px -16px 0px' }
    );

    targets.forEach((el) => {
      if (el.dataset.welcomeReveal === 'visible') return;
      const rect = el.getBoundingClientRect();
      if (rect.top < viewportH && rect.bottom > 0) {
        const delayMs = Math.min(aboveFoldIndex * 55, 220);
        aboveFoldIndex += 1;
        el.style.setProperty('--welcome-reveal-delay', `${delayMs}ms`);
        el.dataset.welcomeReveal = 'visible';
      } else {
        el.style.setProperty('--welcome-reveal-delay', '0ms');
        el.dataset.welcomeReveal = 'pending';
        observer.observe(el);
      }
    });

    return () => {
      observer.disconnect();
    };
  }, [skip, children]);

  return (
    <motion.div
      ref={containerRef}
      initial={skip ? false : { opacity: 0, y: 14, scale: 0.99 }}
      animate={{ opacity: 1, y: 0, scale: 1 }}
      exit={skip ? { opacity: 1 } : { opacity: 0, y: -8, scale: 0.995 }}
      transition={skip ? { duration: 0 } : { duration: 0.24, ease: EASE_SETTLE }}
      className={className}
    >
      {children}
    </motion.div>
  );
};

/**
 * Reusable welcome-page element entrance (`opacity: 0 -> 1`, `y: 20 -> 0`, EASE_SETTLE).
 * Skips motion cleanly when Low Battery Mode or OS reduced motion is active.
 */
interface RevealSectionProps {
  children: React.ReactNode;
  className?: string;
  yOffset?: number;
  duration?: number;
  delay?: number;
  ariaLabel?: string;
  testId?: string;
  onMount?: boolean;
}

export const RevealSection: React.FC<RevealSectionProps> = ({
  children,
  className = '',
  yOffset = 20,
  duration = 0.4,
  delay = 0,
  ariaLabel,
  testId,
  onMount = false,
}) => {
  const shouldReduceMotion = useReducedMotion();
  const { isLowBattery } = usePowerMode();
  const skip = Boolean(shouldReduceMotion || isLowBattery);

  return (
    <motion.section
      aria-label={ariaLabel}
      data-testid={testId}
      initial={skip ? false : { opacity: 0, y: yOffset }}
      animate={onMount ? { opacity: 1, y: 0 } : undefined}
      whileInView={onMount ? undefined : { opacity: 1, y: 0 }}
      viewport={onMount ? undefined : SCROLL_VIEWPORT}
      transition={
        skip
          ? { duration: 0 }
          : {
              duration,
              delay,
              ease: EASE_SETTLE,
            }
      }
      className={className}
    >
      {children}
    </motion.section>
  );
};

interface RevealStaggerProps {
  children: React.ReactNode;
  className?: string;
  staggerChildren?: number;
  delayChildren?: number;
  onMount?: boolean;
}

export const RevealStagger: React.FC<RevealStaggerProps> = ({
  children,
  className = '',
  staggerChildren = 0.06,
  delayChildren = 0.03,
  onMount = false,
}) => {
  const shouldReduceMotion = useReducedMotion();
  const { isLowBattery } = usePowerMode();
  const skip = Boolean(shouldReduceMotion || isLowBattery);

  return (
    <motion.div
      initial={skip ? false : 'hidden'}
      animate={onMount ? 'visible' : undefined}
      whileInView={onMount ? undefined : 'visible'}
      viewport={onMount ? undefined : SCROLL_VIEWPORT}
      variants={createStaggerContainerVariants(staggerChildren, delayChildren)}
      className={className}
    >
      {children}
    </motion.div>
  );
};

interface RevealItemProps {
  children: React.ReactNode;
  className?: string;
  yOffset?: number;
  duration?: number;
}

export const RevealItem: React.FC<RevealItemProps> = ({
  children,
  className = '',
  yOffset = 16,
  duration = 0.36,
}) => (
  <motion.div
    variants={createSlideUpItemVariants(yOffset, duration)}
    className={className}
  >
    {children}
  </motion.div>
);

/**
 * GPU-composited top scroll progress bar matching the Welcome page indicator.
 */
export const ScrollProgressBar: React.FC<{ className?: string }> = ({
  className = '',
}) => {
  const shouldReduceMotion = useReducedMotion();
  const { isLowBattery } = usePowerMode();
  const { scrollYProgress } = useScroll();
  const progressScaleX = useSpring(scrollYProgress, {
    stiffness: 220,
    damping: 32,
    restDelta: 0.001,
  });

  if (shouldReduceMotion || isLowBattery) {
    return null;
  }

  return (
    <motion.div
      aria-hidden="true"
      style={{ scaleX: progressScaleX }}
      className={`h-[2px] w-full origin-left bg-gradient-to-r from-sky-500 via-cyan-400 to-sky-600 rtl:origin-right ${className}`}
    />
  );
};

interface SpatialTiltCardProps {
  children: React.ReactNode;
  className?: string;
  maxTiltDeg?: number;
  index?: number;
  revealOnMount?: boolean;
}

/**
 * Tactile 60fps GPU-accelerated 3D spatial tilt container.
 * Uses rAF-throttled direct style.transform (perspective/rotateX/rotateY/translate3d)
 * with zero React re-renders during pointer movement and automatic reduced-motion opt-out.
 */
export const SpatialTiltCard: React.FC<SpatialTiltCardProps> = ({
  children,
  className = '',
  maxTiltDeg = 6,
  index = 0,
  revealOnMount = true,
}) => {
  const cardRef = useRef<HTMLElement | null>(null);
  const sheenRef = useRef<HTMLDivElement | null>(null);
  const rafRef = useRef<number>(0);
  const shouldReduceMotion = useReducedMotion();
  const { isLowBattery } = usePowerMode();
  const skipMotion = Boolean(shouldReduceMotion || isLowBattery);

  useEffect(() => {
    return () => {
      if (rafRef.current) window.cancelAnimationFrame(rafRef.current);
    };
  }, []);

  const handlePointerMove = (event: React.PointerEvent<HTMLElement>) => {
    if (event.pointerType === 'touch') return;
    if (
      skipMotion ||
      (typeof document !== 'undefined' &&
        document.documentElement.dataset.powerMode === 'low') ||
      (typeof window !== 'undefined' &&
        window.matchMedia?.('(prefers-reduced-motion: reduce)').matches)
    ) {
      return;
    }
    const el = cardRef.current;
    if (!el) return;
    const rect = el.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;

    const nx = (event.clientX - rect.left) / rect.width;
    const ny = (event.clientY - rect.top) / rect.height;
    const rotY = (nx - 0.5) * 2 * maxTiltDeg;
    const rotX = (0.5 - ny) * 2 * maxTiltDeg;

    if (rafRef.current) window.cancelAnimationFrame(rafRef.current);
    rafRef.current = window.requestAnimationFrame(() => {
      el.style.transform = `perspective(1000px) rotateX(${rotX.toFixed(2)}deg) rotateY(${rotY.toFixed(2)}deg) translate3d(0, -3px, 0) scale3d(1.01, 1.01, 1)`;
      if (sheenRef.current) {
        sheenRef.current.style.opacity = '1';
        sheenRef.current.style.background = `radial-gradient(280px circle at ${(nx * 100).toFixed(1)}% ${(ny * 100).toFixed(1)}%, rgba(56, 189, 248, 0.14), transparent 72%)`;
      }
    });
  };

  const handlePointerLeave = () => {
    if (rafRef.current) window.cancelAnimationFrame(rafRef.current);
    const el = cardRef.current;
    if (el) {
      el.style.transform =
        'perspective(1000px) rotateX(0deg) rotateY(0deg) translate3d(0, 0, 0) scale3d(1, 1, 1)';
    }
    if (sheenRef.current) {
      sheenRef.current.style.opacity = '0';
    }
  };

  return (
    <motion.article
      ref={cardRef}
      initial={revealOnMount && !skipMotion ? { opacity: 0, y: 12 } : false}
      animate={revealOnMount ? { opacity: 1, y: 0 } : undefined}
      transition={
        revealOnMount && !skipMotion
          ? {
              duration: 0.24,
              delay: index * 0.04,
              ease: EASE_SETTLE,
            }
          : undefined
      }
      onPointerMove={handlePointerMove}
      onPointerLeave={handlePointerLeave}
      className={`spatial-tilt relative overflow-hidden ${className}`}
    >
      <div
        ref={sheenRef}
        aria-hidden="true"
        className="pointer-events-none absolute inset-0 opacity-0 transition-opacity duration-200"
      />
      <div className="relative z-10 h-full">{children}</div>
    </motion.article>
  );
};

/**
 * 60fps HTML5 Canvas orbital security telemetry overlay for the Hero Shield showcase.
 * Zero React re-renders per frame; respects prefers-reduced-motion and pauses when tab is hidden.
 */
export const HeroSecurityCanvas: React.FC<{
  pointerRef?: React.MutableRefObject<{ x: number; y: number }>;
  className?: string;
}> = ({ pointerRef: externalPointerRef, className = '' }) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const fallbackPointerRef = useRef({ x: 0.5, y: 0.5 });

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const reduceMotionQuery =
      typeof window !== 'undefined' && window.matchMedia
        ? window.matchMedia('(prefers-reduced-motion: reduce)')
        : null;

    let width = 0;
    let height = 0;
    let dpr = 1;
    let rafId = 0;
    let startTs = performance.now();
    let inViewport = true;
    let cachedGlow: CanvasGradient | null = null;

    const isLowPower = () =>
      Boolean(reduceMotionQuery?.matches) ||
      document.documentElement.dataset.powerMode === 'low';

    const shouldAnimate = () =>
      inViewport && document.visibilityState === 'visible' && !isLowPower();

    const rebuildGlow = () => {
      if (width <= 0 || height <= 0) {
        cachedGlow = null;
        return;
      }
      const cx = width * 0.5;
      const cy = height * 0.5;
      const baseR = Math.min(width, height) * 0.36;
      const glow = ctx.createRadialGradient(cx, cy, baseR * 0.1, cx, cy, baseR * 1.45);
      glow.addColorStop(0, 'rgba(56, 189, 248, 0.16)');
      glow.addColorStop(0.55, 'rgba(14, 165, 233, 0.05)');
      glow.addColorStop(1, 'rgba(10, 18, 32, 0)');
      cachedGlow = glow;
    };

    const resize = () => {
      const rect = canvas.getBoundingClientRect();
      if (rect.width <= 0 || rect.height <= 0) return;
      dpr = Math.min(window.devicePixelRatio || 1, 1.75);
      width = rect.width;
      height = rect.height;
      canvas.width = Math.round(width * dpr);
      canvas.height = Math.round(height * dpr);
      rebuildGlow();
    };

    const drawFrame = (now: number) => {
      if (width <= 0 || height <= 0) return;
      const frozen = isLowPower();
      const elapsed = frozen ? 0 : (now - startTs) * 0.001;
      const ptr = externalPointerRef?.current ?? fallbackPointerRef.current;
      const px = frozen ? 0 : (ptr.x - 0.5) * 10;
      const py = frozen ? 0 : (ptr.y - 0.5) * 10;

      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, width, height);

      const cx = width * 0.5 + px;
      const cy = height * 0.5 + py;
      const baseR = Math.min(width, height) * 0.36;

      if (cachedGlow) {
        ctx.save();
        ctx.translate(px, py);
        ctx.fillStyle = cachedGlow;
        ctx.fillRect(-px, -py, width, height);
        ctx.restore();
      }

      // Luminous scanning radar arc (CW rotation)
      ctx.save();
      ctx.translate(cx, cy);
      ctx.rotate(elapsed * 0.65);
      const sweepGrad = ctx.createRadialGradient(0, 0, baseR * 0.2, 0, 0, baseR * 1.12);
      sweepGrad.addColorStop(0, 'rgba(56, 189, 248, 0)');
      sweepGrad.addColorStop(0.65, 'rgba(56, 189, 248, 0.10)');
      sweepGrad.addColorStop(1, 'rgba(56, 189, 248, 0.22)');
      ctx.beginPath();
      ctx.moveTo(0, 0);
      ctx.arc(0, 0, baseR * 1.12, -0.55, 0.25);
      ctx.closePath();
      ctx.fillStyle = sweepGrad;
      ctx.fill();
      ctx.restore();

      // Outer dashed telemetry ring (CW rotation)
      ctx.save();
      ctx.translate(cx, cy);
      ctx.rotate(elapsed * 0.34);
      ctx.beginPath();
      ctx.setLineDash([5, 8]);
      ctx.arc(0, 0, baseR * 1.14, 0, Math.PI * 2);
      ctx.strokeStyle = 'rgba(125, 211, 252, 0.48)';
      ctx.lineWidth = 1.5;
      ctx.stroke();

      // Cardinal perimeter ticks
      ctx.setLineDash([]);
      for (let i = 0; i < 12; i += 1) {
        const a = (i / 12) * Math.PI * 2;
        const inner = baseR * (i % 3 === 0 ? 1.02 : 1.07);
        const outer = baseR * 1.18;
        ctx.beginPath();
        ctx.moveTo(Math.cos(a) * inner, Math.sin(a) * inner);
        ctx.lineTo(Math.cos(a) * outer, Math.sin(a) * outer);
        ctx.strokeStyle =
          i % 3 === 0 ? 'rgba(56, 189, 248, 0.85)' : 'rgba(148, 163, 184, 0.38)';
        ctx.lineWidth = i % 3 === 0 ? 1.8 : 1.1;
        ctx.stroke();
      }
      ctx.restore();

      // Inner lock arc (CCW rotation)
      ctx.save();
      ctx.translate(cx, cy);
      ctx.rotate(-elapsed * 0.52);
      for (let s = 0; s < 3; s += 1) {
        const startA = (s * Math.PI * 2) / 3;
        ctx.beginPath();
        ctx.arc(0, 0, baseR * 0.88, startA, startA + 1.02);
        ctx.strokeStyle = 'rgba(56, 189, 248, 0.68)';
        ctx.lineWidth = 2;
        ctx.lineCap = 'round';
        ctx.stroke();
      }

      // Orbiting defense satellites (3 nodes with soft halo)
      const dotR = Math.max(1.8, Math.min(3.2, width * 0.011));
      for (let n = 0; n < 3; n += 1) {
        const nodeA = (n * Math.PI * 2) / 3 + 0.45;
        const nx = Math.cos(nodeA) * baseR * 0.88;
        const ny = Math.sin(nodeA) * baseR * 0.88;
        ctx.beginPath();
        ctx.arc(nx, ny, dotR * 2.1, 0, Math.PI * 2);
        ctx.fillStyle = 'rgba(56, 189, 248, 0.28)';
        ctx.fill();
        ctx.beginPath();
        ctx.arc(nx, ny, dotR, 0, Math.PI * 2);
        ctx.fillStyle = 'rgba(224, 242, 254, 0.96)';
        ctx.fill();
      }
      ctx.restore();
    };

    const stopLoop = () => {
      if (rafId) {
        window.cancelAnimationFrame(rafId);
        rafId = 0;
      }
    };

    const tick = (now: number) => {
      rafId = 0;
      if (!shouldAnimate()) return;
      drawFrame(now);
      rafId = window.requestAnimationFrame(tick);
    };

    const syncLoop = () => {
      stopLoop();
      drawFrame(performance.now());
      if (shouldAnimate()) {
        startTs = performance.now();
        rafId = window.requestAnimationFrame(tick);
      }
    };

    resize();
    syncLoop();

    const resizeObserver =
      typeof ResizeObserver !== 'undefined' ? new ResizeObserver(resize) : null;
    resizeObserver?.observe(canvas);

    const intersectionObserver =
      typeof IntersectionObserver !== 'undefined'
        ? new IntersectionObserver(
            (entries) => {
              inViewport = entries.some((e) => e.isIntersecting);
              syncLoop();
            },
            { threshold: 0.05 }
          )
        : null;
    intersectionObserver?.observe(canvas);

    document.addEventListener('visibilitychange', syncLoop);
    window.addEventListener('ironclax:power-mode-change', syncLoop);
    reduceMotionQuery?.addEventListener?.('change', syncLoop);

    return () => {
      stopLoop();
      resizeObserver?.disconnect();
      intersectionObserver?.disconnect();
      document.removeEventListener('visibilitychange', syncLoop);
      window.removeEventListener('ironclax:power-mode-change', syncLoop);
      reduceMotionQuery?.removeEventListener?.('change', syncLoop);
    };
  }, [externalPointerRef]);

  return (
    <canvas
      ref={canvasRef}
      data-testid="hero-security-canvas"
      aria-hidden="true"
      className={`pointer-events-none select-none ${className}`}
    />
  );
};

interface PhoneLockShieldShowcaseProps {
  size?: 'xs' | 'sm' | 'md';
  className?: string;
}

const SHOWCASE_SIZE_CLASSES = {
  xs: 'h-11 w-11 rounded-xl',
  sm: 'h-16 w-16 rounded-2xl',
  md: 'h-20 w-20 rounded-2xl',
} as const;

/**
 * Compact, interactive Phone + Lock Shield vault showcase carrying the welcome page's
 * live orbital canvas & ambient float animation into every signed-in and modal view.
 * Automatically freezes under Low Battery Mode or prefers-reduced-motion.
 */
export const PhoneLockShieldShowcase: React.FC<PhoneLockShieldShowcaseProps> = ({
  size = 'sm',
  className = '',
}) => {
  const shouldReduceMotion = useReducedMotion();
  const { isLowBattery } = usePowerMode();
  const skipMotion = Boolean(shouldReduceMotion || isLowBattery);
  const pointerRef = useRef({ x: 0.5, y: 0.5 });
  const tiltRef = useRef<HTMLDivElement | null>(null);
  const [imgError, setImgError] = useState(false);

  return (
    <div
      data-testid="phone-lock-showcase"
      onPointerMove={(e) => {
        if (skipMotion || e.pointerType === 'touch') return;
        const rect = e.currentTarget.getBoundingClientRect();
        if (rect.width <= 0 || rect.height <= 0) return;
        const nx = (e.clientX - rect.left) / rect.width;
        const ny = (e.clientY - rect.top) / rect.height;
        pointerRef.current.x = nx;
        pointerRef.current.y = ny;
        if (tiltRef.current) {
          tiltRef.current.style.transform = `perspective(700px) rotateX(${(
            (0.5 - ny) *
            10
          ).toFixed(2)}deg) rotateY(${((nx - 0.5) * 10).toFixed(2)}deg)`;
        }
      }}
      onPointerLeave={() => {
        pointerRef.current.x = 0.5;
        pointerRef.current.y = 0.5;
        if (tiltRef.current) {
          tiltRef.current.style.transform = 'perspective(700px) rotateX(0deg) rotateY(0deg)';
        }
      }}
      className={`relative shrink-0 select-none ${SHOWCASE_SIZE_CLASSES[size]} ${className}`}
    >
      <div
        ref={tiltRef}
        style={
          skipMotion
            ? undefined
            : {
                transform: 'perspective(700px) rotateX(0deg) rotateY(0deg)',
                transition: 'transform 220ms cubic-bezier(0.16, 1, 0.3, 1)',
              }
        }
        className="relative h-full w-full overflow-hidden rounded-[inherit] border border-slate-300/60 bg-[#0a1220] shadow-md dark:border-white/15"
      >
        {!imgError ? (
          <img
            src="/brand/ironclax-shield.jpg"
            alt=""
            width={1024}
            height={1024}
            loading="lazy"
            onError={() => setImgError(true)}
            className={`h-full w-full object-cover opacity-90 ${
              skipMotion ? '' : 'gpu-phone-float'
            }`}
          />
        ) : (
          <div className="flex h-full w-full items-center justify-center bg-gradient-to-br from-slate-900 to-[#060b14]">
            <ShieldCheck className="h-1/2 w-1/2 text-sky-400/85" aria-hidden="true" />
          </div>
        )}
        <HeroSecurityCanvas pointerRef={pointerRef} className="absolute inset-0 h-full w-full" />
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-0 rounded-[inherit] ring-1 ring-inset ring-white/20"
        />
      </div>
    </div>
  );
};

interface SvgProgressRingProps {
  progress: number; // 0..1
  size?: number;
  strokeWidth?: number;
  trackClassName?: string;
  progressClassName?: string;
  children?: React.ReactNode;
}

export const SvgProgressRing: React.FC<SvgProgressRingProps> = ({
  progress,
  size = 112,
  strokeWidth = 5,
  trackClassName = 'stroke-slate-700/60',
  progressClassName = 'stroke-sky-400',
  children,
}) => {
  const clamped = Math.max(0, Math.min(1, progress));
  const r = (size - strokeWidth) / 2;
  const circumference = 2 * Math.PI * r;
  const dashOffset = circumference * (1 - clamped);

  return (
    <div
      className="relative inline-flex items-center justify-center"
      style={{ width: size, height: size }}
    >
      <svg
        width={size}
        height={size}
        viewBox={`0 0 ${size} ${size}`}
        className="-rotate-90"
        aria-hidden="true"
      >
        <circle
          cx={size / 2}
          cy={size / 2}
          r={r}
          fill="none"
          strokeWidth={strokeWidth}
          className={trackClassName}
        />
        <circle
          cx={size / 2}
          cy={size / 2}
          r={r}
          fill="none"
          strokeWidth={strokeWidth}
          strokeLinecap="round"
          strokeDasharray={circumference}
          strokeDashoffset={dashOffset}
          style={{
            transition: 'stroke-dashoffset 280ms cubic-bezier(0.16, 1, 0.3, 1)',
          }}
          className={progressClassName}
        />
      </svg>
      <div className="absolute inset-0 flex flex-col items-center justify-center">
        {children}
      </div>
    </div>
  );
};
