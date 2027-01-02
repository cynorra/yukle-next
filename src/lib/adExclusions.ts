// Site sections (the path segment after the locale, e.g. /en/<section>) where
// the site-wide Adsterra tags must not load:
// the marketplace, the legal pages, contact and the account-deletion flow.
export const AD_EXCLUDED_SECTIONS = [
  'marketplace',
  'contact',
  'privacy',
  'privacy-policy',
  'terms',
  'cookie-policy',
  'editorial-policy',
  'accessibility',
  'delete-account',
];

export function isAdExcluded(pathname: string): boolean {
  const section = pathname.split('/')[2] || '';
  return AD_EXCLUDED_SECTIONS.includes(section);
}

// AdSense is also kept off pages with little publisher content.
const ADSENSE_EXTRA_EXCLUDED = [
  'about',
  'advertise',
  'login',
  'register',
  'reset-password',
  'dashboard',
  'profile',
  'messages',
  'create-load',
  'edit-load',
  'favorites',
  'user',
];

export function isAdSenseExcluded(pathname: string): boolean {
  const parts = pathname.split('/').filter(Boolean);
  if (parts.length === 2 && parts[1] === 'tools') return true;
  return isAdExcluded(pathname) || ADSENSE_EXTRA_EXCLUDED.includes(parts[1] || '');
}
