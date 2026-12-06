'use client';

import { useEffect, useRef } from 'react';
import { useAdsterraAllowed } from '@/hooks/useAdsterraAllowed';

// Banner zone from a second ad network. Own kill switch; same cookie-consent
// rule as the Adsterra units. The network's loader places the ad next to its
// own script element, so the script is appended inside this container.
const EXTRA_BANNER_ENABLED = true;
const EXTRA_BANNER_SRC =
  'https://fond-appointment.com/bqXYV.s/dkGXlm0bY/WAcv/ReYml9/uGZeUqlLkZP/Tlc/3kMpDbAnx/MzTvc/tlNjz/ckwLM/DVEIyxMIQ-';

export default function ExtraBanner({ className = '' }: { className?: string }) {
  const hostRef = useRef<HTMLDivElement>(null);
  const allowed = useAdsterraAllowed();
  const active = EXTRA_BANNER_ENABLED && allowed;

  useEffect(() => {
    if (!active) return;
    const host = hostRef.current;
    if (!host) return;
    const s = document.createElement('script') as HTMLScriptElement & { settings?: unknown };
    s.settings = {};
    s.src = EXTRA_BANNER_SRC;
    s.async = true;
    s.referrerPolicy = 'no-referrer-when-downgrade';
    host.appendChild(s);
    return () => {
      host.innerHTML = '';
    };
  }, [active]);

  if (!active) return null;
  return (
    <div className={`flex justify-center ${className}`}>
      <div ref={hostRef} />
    </div>
  );
}
