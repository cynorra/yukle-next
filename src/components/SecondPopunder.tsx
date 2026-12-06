'use client';

import Script from 'next/script';
import { usePathname } from 'next/navigation';
import { useAdsterraAllowed } from '@/hooks/useAdsterraAllowed';

// Second popunder zone (separate ad network from Adsterra). Own kill switch.
// Same rules as the Adsterra tags: not on marketplace pages, and not once the
// visitor has rejected cookies.
const SECOND_POPUNDER_ENABLED = true;
const EXCLUDED_SECTIONS = ['marketplace'];

export default function SecondPopunder() {
  const allowed = useAdsterraAllowed();
  const pathname = usePathname() || '';
  const section = pathname.split('/')[2] || '';
  if (!SECOND_POPUNDER_ENABLED || !allowed || EXCLUDED_SECTIONS.includes(section)) return null;

  return (
    <Script
      id="second-popunder"
      src="https://subtle-injury.com/cPD-9S6mb.2-5ulrS-WMQO9BNvzVcMw/MaD/Av3jNkyC0x3eNnzhAiwBMlDDgdxS"
      referrerPolicy="no-referrer-when-downgrade"
      strategy="afterInteractive"
    />
  );
}
