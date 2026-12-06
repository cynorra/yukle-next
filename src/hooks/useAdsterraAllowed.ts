'use client';

import { useEffect, useState } from 'react';
import { COOKIE_CONSENT_EVENT, getStoredCookieConsent } from '@/components/CookieConsent';

/**
 * Adsterra tags set advertising cookies, so they must not load once the
 * visitor has rejected cookies. Undecided and accepting visitors are allowed.
 * Starts false so nothing loads before the stored choice has been read.
 */
export function useAdsterraAllowed(): boolean {
  const [allowed, setAllowed] = useState(false);

  useEffect(() => {
    const sync = () => setAllowed(getStoredCookieConsent() !== 'rejected');
    sync();
    window.addEventListener(COOKIE_CONSENT_EVENT, sync);
    return () => window.removeEventListener(COOKIE_CONSENT_EVENT, sync);
  }, []);

  return allowed;
}
