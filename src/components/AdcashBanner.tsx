'use client';

import { useEffect, useId, useRef } from 'react';

interface AdcashBannerProps {
  zoneId: string;
  className?: string;
}

const ADCASH_ENABLED = false;

export default function AdcashBanner({ zoneId, className = '' }: AdcashBannerProps) {
  const hostRef = useRef<HTMLDivElement>(null);
  const reactId = useId().replace(/:/g, '');
  const containerId = `adcash-banner-${zoneId}-${reactId}`;

  useEffect(() => {
    if (!ADCASH_ENABLED) return;
    const el = hostRef.current;
    if (!el) return;

    let cancelled = false;
    let attempts = 0;

    const mount = () => {
      if (cancelled || !hostRef.current) return;
      // If SSR script already rendered an ad iframe/container inside, don't duplicate
      if (hostRef.current.querySelector('iframe, a, img, div')) return;
      const w = window as unknown as {
        aclib?: { runBanner?: (opts: { zoneId: string; renderIn?: string; width?: number; height?: number }) => void };
      };
      if (w.aclib && typeof w.aclib.runBanner === 'function') {
        try {
          w.aclib.runBanner({ zoneId, renderIn: `#${containerId}`, width: 336, height: 280 });
        } catch {
          const s = document.createElement('script');
          s.type = 'text/javascript';
          s.textContent = `aclib.runBanner({ zoneId: '${zoneId}' });`;
          hostRef.current.appendChild(s);
        }
      } else if (attempts < 20) {
        attempts++;
        setTimeout(mount, 250);
      }
    };

    const timer = setTimeout(mount, 400);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [zoneId, containerId]);

  if (!ADCASH_ENABLED) return null;

  return (
    <div className={`flex justify-center ${className}`}>
      <div
        id={containerId}
        ref={hostRef}
        className="min-h-[280px] w-full max-w-[336px] flex items-center justify-center"
        suppressHydrationWarning
      >
        <script
          type="text/javascript"
          dangerouslySetInnerHTML={{
            __html: `if (typeof aclib !== 'undefined') { aclib.runBanner({ zoneId: '${zoneId}' }); }`,
          }}
        />
      </div>
    </div>
  );
}
