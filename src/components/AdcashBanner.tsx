'use client';

import { useEffect, useRef } from 'react';

interface AdcashBannerProps {
  zoneId: string;
  className?: string;
}

export default function AdcashBanner({ zoneId, className = '' }: AdcashBannerProps) {
  const hostRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const el = hostRef.current;
    if (!el) return;

    let cancelled = false;
    let attempts = 0;

    const mount = () => {
      if (cancelled || !hostRef.current) return;
      const w = window as unknown as { aclib?: { runBanner?: (opts: { zoneId: string }) => void } };
      if (w.aclib && typeof w.aclib.runBanner === 'function') {
        hostRef.current.innerHTML = '';
        const s = document.createElement('script');
        s.type = 'text/javascript';
        s.textContent = `aclib.runBanner({ zoneId: '${zoneId}' });`;
        hostRef.current.appendChild(s);
      } else if (attempts < 20) {
        attempts++;
        setTimeout(mount, 250);
      }
    };

    mount();
    return () => {
      cancelled = true;
    };
  }, [zoneId]);

  return (
    <div className={`flex justify-center ${className}`}>
      <div ref={hostRef} className="min-h-[280px] w-full max-w-[336px] flex items-center justify-center" />
    </div>
  );
}
