import Logo from '@/components/Logo';
import CookieSettingsButton from '@/components/CookieSettingsButton';
import { Link000 } from '@/components/ui/skiper-ui/skiper40';
import { TRANSLATIONS } from '@/utils/translations';
import type { Locale } from '@/utils/translations';

export default function Footer({ locale }: { locale: Locale }) {
  const t = TRANSLATIONS[locale] ?? TRANSLATIONS.en;
  const isTr = locale === 'tr';

  return (
    <footer className="py-20 px-4 border-t border-border-light dark:border-border-dark bg-surface-light/30 dark:bg-surface-dark/30">
      <div className="max-w-6xl mx-auto flex flex-col md:flex-row items-center justify-between gap-12">
        <div className="flex flex-col items-center md:items-start gap-4">
          <Logo size="small" />
          <p className="text-sm text-muted font-medium">
            {t.home.footerCopyright}
          </p>
          <p className="text-xs text-muted/50 font-medium tracking-wider">loadlyapp.com</p>
        </div>
        <div className="flex flex-wrap justify-center gap-8 text-sm font-bold text-muted uppercase tracking-widest">
          <Link000 href={`/en/about`} className="hover:text-accent transition-colors">
            {t.nav.about}
          </Link000>
          <Link000 href={`/en/contact`} className="hover:text-accent transition-colors">
            {t.nav.contact}
          </Link000>
          {/* The separate KVKK/GDPR link (/privacy-policy) is dropped: on the English-only
              site it just 307s to /privacy, so it was a duplicate of the link below. */}
          <Link000 href={`/en/privacy`} className="hover:text-accent transition-colors">
            {locale === 'en' ? 'Privacy Policy' : t.nav.privacy}
          </Link000>
          <Link000 href={`/en/terms`} className="hover:text-accent transition-colors">
            {locale === 'en' ? 'Terms of Service' : t.nav.terms}
          </Link000>
          <Link000 href={`/en/advertise`} className="hover:text-accent transition-colors">
            {t.nav.reklam}
          </Link000>
          <Link000 href={`/en/tools`} className="hover:text-accent transition-colors">
            {isTr ? 'Araçlar' : 'Free Tools'}
          </Link000>
          <Link000 href={`/en/editorial-policy`} className="hover:text-accent transition-colors">
            {isTr ? 'Editoryal Politika' : 'Editorial Policy'}
          </Link000>
          <Link000 href={`/en/accessibility`} className="hover:text-accent transition-colors">
            {isTr ? 'Erişilebilirlik' : 'Accessibility'}
          </Link000>
          <Link000 href={`/en/cookie-policy`} className="hover:text-accent transition-colors">
            {isTr ? 'Çerez Politikası' : 'Cookie Policy'}
          </Link000>
          <Link000 href={`/en/sitemap`} className="hover:text-accent transition-colors">
            {isTr ? 'Site Haritası' : 'Sitemap'}
          </Link000>
          <CookieSettingsButton label={isTr ? 'Çerez Ayarları' : 'Cookie Settings'} />
        </div>
      </div>
    </footer>
  );
}
