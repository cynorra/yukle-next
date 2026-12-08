'use client';

import Script from 'next/script';
import { usePathname } from 'next/navigation';
import { useAdsterraAllowed } from '@/hooks/useAdsterraAllowed';
import { isAdExcluded } from '@/lib/adExclusions';

// Second popunder zone (separate ad network from Adsterra). Own kill switch.
// Same rules as the Adsterra tags: not on marketplace pages, and not once the
// visitor has rejected cookies.
const SECOND_POPUNDER_ENABLED = false;

export default function SecondPopunder() {
  const allowed = useAdsterraAllowed();
  const pathname = usePathname() || '';
  if (!SECOND_POPUNDER_ENABLED || !allowed || isAdExcluded(pathname)) return null;

  return (
    <Script
      id="second-popunder"
      src="https://subtle-injury.com/cPD-9S6mb.2-5ulrS-WMQO9BNvzVcMw/MaD/Av3jNkyC0x3eNnzhAiwBMlDDgdxS"
      referrerPolicy="no-referrer-when-downgrade"
      strategy="afterInteractive"
    />
  );
}
