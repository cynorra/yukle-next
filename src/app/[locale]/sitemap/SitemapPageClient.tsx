'use client';

import Link from 'next/link';
import { useT } from '@/hooks/useT';
import { Map } from 'lucide-react';
import AdsterraBanner from '@/components/AdsterraBanner';
import ExtraBanner from '@/components/ExtraBanner';

interface LinkItem { href: string; label: string }
interface Group { title: string; links: LinkItem[] }

const CONTENT: Record<string, { pageTitle: string; description: string; groups: Group[] }> = {
  en: {
    pageTitle: 'Sitemap',
    description: 'Every section of Loadly, in one place.',
    groups: [
      {
        title: 'Content',
        links: [
          { href: '/blog', label: 'Blog — all articles' },
          { href: '/tools', label: 'Free freight calculators' },
          { href: '/tools/dimensional-weight-calculator', label: 'Dimensional Weight Calculator' },
          { href: '/tools/ltl-density-calculator', label: 'LTL Density Calculator' },
          { href: '/tools/bridge-formula-calculator', label: 'Federal Bridge Formula Calculator' },
          { href: '/tools/rate-per-mile-calculator', label: 'Rate Per Mile Calculator' },
          { href: '/tools/fuel-cost-calculator', label: 'Fuel Cost Calculator' },
          { href: '/tools/detention-fee-calculator', label: 'Detention Fee Calculator' },
          { href: '/author/eren-simsir', label: 'About the author' },
        ],
      },
      {
        title: 'Get Started',
        links: [
          { href: '/register', label: 'Create an account' },
          { href: '/login', label: 'Sign in' },
        ],
      },
      {
        title: 'Company',
        links: [
          { href: '/about', label: 'About Loadly' },
          { href: '/contact', label: 'Contact' },
          { href: '/advertise', label: 'Advertise with us' },
          { href: '/editorial-policy', label: 'Editorial Policy' },
          { href: '/accessibility', label: 'Accessibility Statement' },
        ],
      },
      {
        title: 'Legal',
        links: [
          { href: '/privacy', label: 'Privacy Policy' },
          { href: '/cookie-policy', label: 'Cookie Policy' },
          { href: '/terms', label: 'Terms of Service' },
        ],
      },
    ],
  },
  tr: {
    pageTitle: 'Site Haritası',
    description: "Loadly'nin her bölümü tek bir yerde.",
    groups: [
      {
        title: 'İçerik',
        links: [
          { href: '/blog', label: 'Blog — tüm makaleler' },
          { href: '/author/eren-simsir', label: 'Yazar hakkında' },
        ],
      },
      {
        title: 'Hemen Başlayın',
        links: [
          { href: '/register', label: 'Hesap oluşturun' },
          { href: '/login', label: 'Giriş yapın' },
        ],
      },
      {
        title: 'Kurumsal',
        links: [
          { href: '/about', label: 'Loadly Hakkında' },
          { href: '/contact', label: 'İletişim' },
          { href: '/advertise', label: 'Bizimle Reklam Verin' },
          { href: '/editorial-policy', label: 'Editoryal Politika' },
          { href: '/accessibility', label: 'Erişilebilirlik Beyanı' },
        ],
      },
      {
        title: 'Yasal',
        links: [
          { href: '/privacy', label: 'Gizlilik Politikası' },
          { href: '/privacy-policy', label: 'KVKK Aydınlatma Metni' },
          { href: '/cookie-policy', label: 'Çerez Politikası' },
          { href: '/terms', label: 'Kullanım Koşulları' },
        ],
      },
    ],
  },
};

export function SitemapPageClient({ locale, posts = [] }: { locale: string; posts?: { slug: string; title: string }[] }) {
  const t = useT();
  const c = CONTENT[locale] || CONTENT.en;

  return (
    <div className={t.pageFull}>
      <div className="max-w-3xl mx-auto px-4 py-8">
        <div className="mb-8">
          <h1 className={`text-2xl font-bold ${t.heading} flex items-center gap-3`}>
            <Map size={28} className="text-[#A66700]" />
            {c.pageTitle}
          </h1>
          <p className={`text-sm ${t.muted} mt-1`}>{c.description}</p>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          {c.groups.map((group) => (
            <div key={group.title} className={`p-6 rounded-2xl ${t.card}`}>
              <h2 className={`text-sm font-bold uppercase tracking-widest text-[#A66700] mb-4`}>
                {group.title}
              </h2>
              <ul className="space-y-2.5">
                {group.links.map((link) => (
                  <li key={link.href}>
                    <Link
                      href={`/${locale}${link.href}`}
                      className={`text-sm ${t.sub} hover:text-[#A66700] transition-colors`}
                    >
                      {link.label}
                    </Link>
                  </li>
                ))}
              </ul>
            </div>
          ))}
        </div>

        {posts.length > 0 && (
          <div className={`p-6 rounded-2xl ${t.card} mt-4`}>
            <h2 className="text-sm font-bold uppercase tracking-widest text-[#A66700] mb-4">
              {locale === 'tr' ? 'Makaleler' : 'Articles'}
            </h2>
            <ul className="space-y-2.5">
              {posts.map((post) => (
                <li key={post.slug}>
                  <Link
                    href={`/en/blog/${post.slug}`}
                    className={`text-sm ${t.sub} hover:text-[#A66700] transition-colors`}
                  >
                    {post.title}
                  </Link>
                </li>
              ))}
            </ul>
          </div>
        )}
        <AdsterraBanner unit="banner300x250" className="mt-10" />
        <AdsterraBanner unit="native" className="mt-8" />
        <ExtraBanner className="mt-8" />
      </div>
    </div>
  );
}
