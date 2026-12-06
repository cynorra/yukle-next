'use client';

import { useEffect, useRef, useState } from 'react';

// Master switch: set to false (or remove the <AdsterraBanner> usages) to
// take every Adsterra unit off the site.
const ADSTERRA_ENABLED = true;

type Unit =
  | { kind: 'iframe'; key: string; width: number; height: number }
  | { kind: 'native'; key: string };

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

export default function AdsterraBanner({ unit, className = '', mobileOnly = false }: Props) {
  const u: Unit = ADSTERRA_UNITS[unit];
  const nativeRef = useRef<HTMLDivElement>(null);
  const [matches, setMatches] = useState(!mobileOnly);

  useEffect(() => {
    if (!mobileOnly) return;
    const mq = window.matchMedia('(max-width: 639px)');
    const update = () => setMatches(mq.matches);
    update();
    mq.addEventListener('change', update);
    return () => mq.removeEventListener('change', update);
  }, [mobileOnly]);

  // Native banner renders into its own container, so it is injected in-page.
  useEffect(() => {
    if (!ADSTERRA_ENABLED || u.kind !== 'native') return;
    const host = nativeRef.current;
    if (!host) return;
    const s = document.createElement('script');
    s.async = true;
    s.setAttribute('data-cfasync', 'false');
    s.src = `https://bauval.org/21/${u.key}`;
    host.appendChild(s);
    return () => {
      host.innerHTML = '';
    };
  }, [u]);

  if (!ADSTERRA_ENABLED || !matches) return null;

  if (u.kind === 'native') {
    return (
      <div className={className}>
        <div ref={nativeRef} id={`container-${u.key}`} />
      </div>
    );
  }

  // Fixed-size units use a global `atOptions`, so each one lives in its own
  // sandboxed iframe: no clashes between units, and ad clicks cannot
  // redirect the parent page (no allow-top-navigation).
  const srcDoc =
    `<!doctype html><html><body style="margin:0;overflow:hidden">` +
    `<script>atOptions={'key':'${u.key}','format':'iframe','height':${u.height},'width':${u.width},'params':{}};</script>` +
    `<script data-cfasync="false" src="https://bauval.org/22/${u.key}"></script>` +
    `</body></html>`;

  return (
    <div className={`flex justify-center ${className}`}>
      <iframe
        title="Advertisement"
        srcDoc={srcDoc}
        width={u.width}
        height={u.height}
        loading="eager"
        scrolling="no"
        style={{ border: 0, maxWidth: '100%' }}
        sandbox="allow-scripts allow-popups allow-popups-to-escape-sandbox allow-same-origin allow-top-navigation-by-user-activation"
      />
    </div>
  );
}
