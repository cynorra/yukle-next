// Site sections (the path segment after the locale, e.g. /en/<section>) where
// the site-wide Adsterra tags and the second popunder must not load:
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
