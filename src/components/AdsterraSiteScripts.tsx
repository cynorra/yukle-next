'use client';

import Script from 'next/script';
import { usePathname } from 'next/navigation';
import { useAdsterraAllowed } from '@/hooks/useAdsterraAllowed';
import { isAdExcluded } from '@/lib/adExclusions';

// Site-wide Adsterra formats. Independent kill switches so either one can be
// turned off with a one-line change.
const POPUNDER_ENABLED = false;
const SOCIAL_BAR_ENABLED = false;

export default function AdsterraSiteScripts() {
  const allowed = useAdsterraAllowed();
  const pathname = usePathname() || '';
  if (!allowed || isAdExcluded(pathname)) return null;

  return (
    <>
      {POPUNDER_ENABLED && (
        <Script
          id="adsterra-popunder"
          src="https://abscloud.org/1/f4dddaac2470ebb012700cb95ff9e7e2"
          data-cfasync="false"
          strategy="afterInteractive"
        />
      )}
      {SOCIAL_BAR_ENABLED && (
        <Script
          id="adsterra-social-bar"
          src="https://bauval.org/14/ad18b426eea815688df7e1d24d7a08dd"
          data-cfasync="false"
          strategy="afterInteractive"
        />
      )}
    </>
  );
}
