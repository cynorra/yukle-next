'use client';

import { useEffect } from 'react';
import { usePathname } from 'next/navigation';
import { useAdsterraAllowed } from '@/hooks/useAdsterraAllowed';

// In-page push zone from the second ad network. Loads only on the home page,
// blog and tools, once per page load (client-side navigation keeps the already
// running script). Same cookie-consent rule as the other ad units.
const IN_PAGE_PUSH_ENABLED = false;
const IN_PAGE_PUSH_SRC =
  'https://fond-appointment.com/b/X/Vts.dNGflY0/Y/WKcN/oevmS9au/ZMUwl/kiPOTLc/3/MhD/A_3YM/jnkMtTNWzAcdwDMHDRcXzPMtwA';
const SECTIONS = ['', 'blog', 'tools'];
const SCRIPT_ID = 'hilltop-in-page-push';

export default function InPagePush() {
  const allowed = useAdsterraAllowed();
  const pathname = usePathname() || '';
  const section = pathname.split('/')[2] || '';
  const active = IN_PAGE_PUSH_ENABLED && allowed && SECTIONS.includes(section);

  useEffect(() => {
    if (!active || document.getElementById(SCRIPT_ID)) return;
    const s = document.createElement('script') as HTMLScriptElement & { settings?: unknown };
    s.id = SCRIPT_ID;
    s.settings = {};
    s.src = IN_PAGE_PUSH_SRC;
    s.async = true;
    s.referrerPolicy = 'no-referrer-when-downgrade';
    document.body.appendChild(s);
  }, [active]);

  return null;
}
