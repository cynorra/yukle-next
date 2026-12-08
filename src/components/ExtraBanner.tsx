'use client';

import { useEffect, useRef } from 'react';
import { useAdsterraAllowed } from '@/hooks/useAdsterraAllowed';

// Banner zones from a second ad network. Own kill switch; same cookie-consent
// rule as the Adsterra units. The network's loader places the ad next to its
// own script element, so the script is appended inside this container.
const EXTRA_BANNER_ENABLED = false;
const EXTRA_BANNER_SRC = {
  primary:
    'https://fond-appointment.com/bqXYV.s/dkGXlm0bY/WAcv/ReYml9/uGZeUqlLkZP/Tlc/3kMpDbAnx/MzTvc/tlNjz/ckwLM/DVEIyxMIQ-',
  secondary:
    'https://fond-appointment.com/b.XTVns/d/GBlk0uYYWCcS/deKmi9Mu/Z/Uollk-PFTQcU3uMADKAo3/M/TkMwtINDzwciw/MaD/cFxdNxwG',
};

interface Props {
  className?: string;
  zone?: keyof typeof EXTRA_BANNER_SRC;
}

export default function ExtraBanner({ className = '', zone = 'primary' }: Props) {
  const hostRef = useRef<HTMLDivElement>(null);
  const allowed = useAdsterraAllowed();
  const active = EXTRA_BANNER_ENABLED && allowed;

  useEffect(() => {
    if (!active) return;
    const host = hostRef.current;
    if (!host) return;
    const s = document.createElement('script') as HTMLScriptElement & { settings?: unknown };
    s.settings = {};
    s.src = EXTRA_BANNER_SRC[zone];
    s.async = true;
    s.referrerPolicy = 'no-referrer-when-downgrade';
    host.appendChild(s);
    return () => {
      host.innerHTML = '';
    };
  }, [active, zone]);

  if (!active) return null;
  return (
    <div className={`flex justify-center ${className}`}>
      <div ref={hostRef} />
    </div>
  );
}
