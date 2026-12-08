'use client';

import { useEffect, useRef, useState } from 'react';
import { useAdsterraAllowed } from '@/hooks/useAdsterraAllowed';

// Master switch: set to false (or remove the <AdsterraBanner> usages) to
// take every Adsterra unit off the site.
const ADSTERRA_ENABLED = false;

type IframeUnit = { kind: 'iframe'; key: string; width: number; height: number };
type NativeUnit = { kind: 'native'; key: string };
type Unit = IframeUnit | NativeUnit;

export const ADSTERRA_UNITS = {
  banner300x250: { kind: 'iframe', key: '50c039cd0cd329b51c8a89d2eeaba1ea', width: 300, height: 250 },
  banner320x50: { kind: 'iframe', key: '992fe91aeb24f85ce88e9ce12a527dd2', width: 320, height: 50 },
  native: { kind: 'native', key: '235cae250d181dbd10600066a81fc53a' },
} as const satisfies Record<string, Unit>;

interface Props {
  unit: keyof typeof ADSTERRA_UNITS;
  className?: string;
  /** Render only below Tailwind's `sm` breakpoint (640px); nothing is mounted or loaded above it. */
  mobileOnly?: boolean;
}

// Adsterra's tag must be placed directly in the page (their terms forbid
// wrapping it in an iframe) and the unmodified tag reads a global `atOptions`
// when it runs. Fixed-size units therefore load one after another: each sets
// `atOptions`, appends its own script, and the next waits until that script
// has executed (or failed, or timed out).
let fixedUnitQueue: Promise<void> = Promise.resolve();

function loadFixedUnit(host: HTMLElement, u: IframeUnit): Promise<void> {
  return new Promise((resolve) => {
    (window as unknown as { atOptions: unknown }).atOptions = {
      key: u.key,
      format: 'iframe',
      height: u.height,
      width: u.width,
      params: {},
    };
    const s = document.createElement('script');
    s.setAttribute('data-cfasync', 'false');
    s.src = `https://bauval.org/22/${u.key}`;
    const done = () => resolve();
    s.onload = done;
    s.onerror = done;
    setTimeout(done, 5000);
    host.appendChild(s);
  });
}

export default function AdsterraBanner({ unit, className = '', mobileOnly = false }: Props) {
  const u: Unit = ADSTERRA_UNITS[unit];
  const hostRef = useRef<HTMLDivElement>(null);
  const allowed = useAdsterraAllowed();
  const [matches, setMatches] = useState(!mobileOnly);

  useEffect(() => {
    if (!mobileOnly) return;
    const mq = window.matchMedia('(max-width: 639px)');
    const update = () => setMatches(mq.matches);
    update();
    mq.addEventListener('change', update);
    return () => mq.removeEventListener('change', update);
  }, [mobileOnly]);

  const active = ADSTERRA_ENABLED && allowed && matches;

  useEffect(() => {
    if (!active) return;
    const host = hostRef.current;
    if (!host) return;
    let cancelled = false;

    if (u.kind === 'native') {
      const s = document.createElement('script');
      s.async = true;
      s.setAttribute('data-cfasync', 'false');
      s.src = `https://bauval.org/21/${u.key}`;
      host.appendChild(s);
    } else {
      fixedUnitQueue = fixedUnitQueue.then(() => (cancelled ? undefined : loadFixedUnit(host, u)));
    }

    return () => {
      cancelled = true;
      host.innerHTML = '';
    };
  }, [active, u]);

  if (!active) return null;

  if (u.kind === 'native') {
    return (
      <div className={className}>
        <div ref={hostRef} id={`container-${u.key}`} />
      </div>
    );
  }

  return (
    <div className={`flex justify-center ${className}`}>
      <div ref={hostRef} style={{ width: u.width, height: u.height, maxWidth: '100%' }} />
    </div>
  );
}
