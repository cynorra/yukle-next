import type { Metadata, Viewport } from 'next';
import { notFound } from 'next/navigation';
import '../globals.css';
import { Providers } from '../providers';
import Navbar from '@/components/Navbar';
import Footer from '@/components/Footer';
import CookieConsent from '@/components/CookieConsent';
import AdSenseScript from '@/components/AdSenseScript';
import AdsterraSiteScripts from '@/components/AdsterraSiteScripts';
import FundingChoices from '@/components/FundingChoices';
import GoogleAnalytics from '@/components/GoogleAnalytics';
import { TRANSLATIONS, RTL_LOCALES } from '@/utils/translations';
import type { Locale } from '@/utils/translations';

const SITE_URL = process.env.NEXT_PUBLIC_SITE_URL || 'https://loadlyapp.com';

export async function generateStaticParams() {
  return (Object.keys(TRANSLATIONS) as Locale[]).map((locale) => ({ locale }));
}

interface Props {
  children: React.ReactNode;
  params: Promise<{ locale: string }>;
}

export async function generateMetadata({ params }: { params: Promise<{ locale: string }> }): Promise<Metadata> {
  const { locale: rawLocale } = await params;
  const locale: Locale = (rawLocale in TRANSLATIONS) ? (rawLocale as Locale) : 'en';
  const t = TRANSLATIONS[locale];

  return {
    metadataBase: new URL(SITE_URL),
    title: {
      default: `${t.home.heroTitle1} ${t.home.heroTitle2} | Loadly`,
      template: `%s | Loadly`,
    },
    description: t.home.heroDesc,
    authors: [{ name: 'Eren Şimşir', url: `${SITE_URL}/en/author/eren-simsir` }],
    alternates: {
      canonical: locale === 'en' ? '/' : `/${locale}`,
      languages: ['en'].reduce((acc, code) => {  // English-only site (2026-09-19): other locales 301 to /en
        acc[code] = code === 'en' ? '/' : `/${code}`;
        return acc;
      }, { 'x-default': '/' } as Record<string, string>),
      types: {
        // Loads RSS (marketplace-backed) was removed along with the
        // marketplace's public surface — don't advertise a feed that 404s.
        'application/rss+xml': [
          { url: `${SITE_URL}/${locale}/feed-1.xml`, title: 'Loadly Blog RSS' },
        ],
      },
    },
    robots: {
      index: true,
      follow: true,
      // Also set on the general "robots" meta tag, not just the
      // googlebot-specific one below — GEO/AEO crawlers (and audit tools)
      // that don't read the googlebot-only tag still need these directives.
      'max-image-preview': 'large',
      'max-snippet': -1,
      'max-video-preview': -1,
      googleBot: {
        index: true,
        follow: true,
        'max-image-preview': 'large',
        'max-snippet': -1,
        'max-video-preview': -1,
      },
    },
    other: {
      'google-adsense-account': process.env.NEXT_PUBLIC_ADSENSE_CLIENT || 'ca-pub-4674211063760769',
      ...(process.env.GOOGLE_VERIFICATION_CODE ? { 'google-site-verification': process.env.GOOGLE_VERIFICATION_CODE } : {}),
      ...(process.env.BING_VERIFICATION_CODE ? { 'msvalidate.01': process.env.BING_VERIFICATION_CODE } : {}),
      ...(process.env.YANDEX_VERIFICATION_CODE ? { 'yandex-verification': process.env.YANDEX_VERIFICATION_CODE } : {}),
      ...(process.env.BAIDU_VERIFICATION_CODE ? { 'baidu-site-verification': process.env.BAIDU_VERIFICATION_CODE } : {}),
      ...(process.env.NAVER_VERIFICATION_CODE ? { 'naver-site-verification': process.env.NAVER_VERIFICATION_CODE } : {}),
      'shenma-site-verification': 'ee683339337a66f36029364d1a4e3c53_1787382219',
    },
    openGraph: {
      type: 'website',
      locale: locale === 'tr' ? 'tr_TR' : 'en_US',
      siteName: 'Loadly',
      title: `${t.home.heroTitle1} ${t.home.heroTitle2}`,
      description: t.home.heroDesc,
      url: locale === 'en' ? SITE_URL : `${SITE_URL}/${locale}`,
      images: [
        {
          url: '/og-image.png',
          width: 1200,
          height: 630,
          alt: 'Loadly',
        },
      ],
    },
    twitter: {
      card: 'summary_large_image',
      title: `${t.home.heroTitle1} ${t.home.heroTitle2}`,
      description: t.home.heroDesc,
      images: ['/og-image.png'],
    },
    // Google's favicon guidelines want a square icon whose size is a multiple of 48px
    // (icon-192.png = 4 x 48) plus a real /favicon.ico, which crawlers and browsers
    // request by default (it used to 404).
    icons: {
      icon: [
        { url: '/favicon.ico', sizes: '48x48' },
        { url: '/icon-192.png', sizes: '192x192', type: 'image/png' },
        { url: '/icon-512.png', sizes: '512x512', type: 'image/png' },
      ],
      apple: [{ url: '/apple-touch-icon.png', sizes: '180x180', type: 'image/png' }],
    },
    appleWebApp: {
      capable: true,
      title: 'Loadly',
      statusBarStyle: 'black-translucent',
    },
  };
}

export const viewport: Viewport = {
  themeColor: '#A66700',
  width: 'device-width',
  initialScale: 1,
  colorScheme: 'dark',
};

export default async function LocalizedLayout({ children, params }: Props) {
  const { locale: rawLocale } = await params;
  // Dead top-level routes that used to be real (e.g. /loads-feed.xml,
  // /sitemap-loads.xml) contain a dot, so middleware's static-asset bypass
  // lets them reach here unredirected — without this check, Next.js falls
  // through to this dynamic segment, treats the dead filename as `locale`,
  // and serves the English homepage with a 200 (a "soft 404").
  if (!(rawLocale in TRANSLATIONS)) notFound();
  const locale: Locale = rawLocale as Locale;
  const isRtl = RTL_LOCALES.includes(locale);
  const t = TRANSLATIONS[locale];

  const websiteJsonLd = {
    '@context': 'https://schema.org',
    '@type': 'WebSite',
    '@id': `${SITE_URL}/#website`,
    name: 'Loadly',
    alternateName: ['Loadly Logistics', 'Loadly App'],
    url: `${SITE_URL}/`,
    description: t.home.heroDesc,
    inLanguage: locale,
  };

  const organizationJsonLd = {
    '@context': 'https://schema.org',
    '@type': 'Organization',
    '@id': `${SITE_URL}/#organization`,
    name: 'Loadly',
    url: `${SITE_URL}/`,
    logo: `${SITE_URL}/logo.png`,
    description: t.home.heroDesc,
    areaServed: { '@type': 'Country', name: 'United States' },
    serviceType: 'Logistics Content Platform',
    knowsAbout: [
      'Trucking regulation',
      'Freight brokerage',
      'LTL shipping',
      'Hours of service',
      'Cargo securement',
    ],
    founder: {
      '@type': 'Person',
      '@id': `${SITE_URL}/#founder`,
      name: 'Eren Şimşir',
      jobTitle: 'Founder and Editor',
      sameAs: ['https://www.linkedin.com/in/ernsmsr/'],
    },
    contactPoint: {
      '@type': 'ContactPoint',
      contactType: 'customer service',
      availableLanguage: ['English'],
    },
  };

  const personJsonLd = {
    '@context': 'https://schema.org',
    '@type': 'Person',
    '@id': `${SITE_URL}/#founder`,
    name: 'Eren Şimşir',
    jobTitle: 'Founder and Editor',
    description: 'Software developer; B.Sc. Computer Engineering, Düzce University (2025); M.Sc. student in Computer Engineering, Kocaeli University. Founder and editor of Loadly.',
    knowsAbout: ['Software engineering', 'Computer engineering', 'Freight and trucking regulation (from primary sources)'],
    worksFor: { '@id': `${SITE_URL}/#organization` },
    sameAs: ['https://www.linkedin.com/in/ernsmsr/'],
  };

  return (
    <html lang={locale} dir={isRtl ? 'rtl' : 'ltr'} suppressHydrationWarning>
      <head>
        <meta name="admaven-placement" content="Bpja5qHgE" />
        <meta name="clckd" content="db99edff48e1694104fca58afe035327" />
        <script id="aclib" type="text/javascript" src="https://acscdn.com/script/aclib.js" />
        <script
          type="text/javascript"
          dangerouslySetInnerHTML={{
            __html: `aclib.runAutoTag({ zoneId: 'j4mouera0w' });`,
          }}
        />
        <script
          type="text/javascript"
          dangerouslySetInnerHTML={{
            __html: `aclib.runPop({ zoneId: '12564766' });`,
          }}
        />
        <script
          dangerouslySetInnerHTML={{
            __html: `(function(s){s.dataset.zone='12501625',s.src='https://al5sm.com/tag.min.js'})([document.documentElement, document.body].filter(Boolean).pop().appendChild(document.createElement('script')))`,
          }}
        />
        <script
          dangerouslySetInnerHTML={{
            __html: `(function(s){s.dataset.zone='12501631',s.src='https://n6wxm.com/vignette.min.js'})([document.documentElement, document.body].filter(Boolean).pop().appendChild(document.createElement('script')))`,
          }}
        />
        <script
          dangerouslySetInnerHTML={{
            __html: `
              (function() {
                try {
                  var t = localStorage.getItem('yukle-theme');
                  if (t !== 'light' && t !== 'dark') t = 'dark';
                  document.documentElement.classList.add(t);
                } catch (e) {
                  document.documentElement.classList.add('dark');
                }
              })();
            `,
          }}
        />
        <script
          dangerouslySetInnerHTML={{
            __html: `
              (function() {
                window.dataLayer = window.dataLayer || [];
                function gtag(){ window.dataLayer.push(arguments); }
                window.gtag = gtag;
                var granted = false;
                try { granted = localStorage.getItem('cookie-consent') === 'accepted'; } catch (e) {}
                gtag('consent', 'default', {
                  ad_storage: granted ? 'granted' : 'denied',
                  ad_user_data: granted ? 'granted' : 'denied',
                  ad_personalization: granted ? 'granted' : 'denied',
                  analytics_storage: granted ? 'granted' : 'denied'
                });
              })();
            `,
          }}
        />
        <script
          type="application/ld+json"
          dangerouslySetInnerHTML={{ __html: JSON.stringify(websiteJsonLd) }}
        />
        <script
          type="application/ld+json"
          dangerouslySetInnerHTML={{ __html: JSON.stringify(organizationJsonLd) }}
        />
        <script
          type="application/ld+json"
          dangerouslySetInnerHTML={{ __html: JSON.stringify(personJsonLd) }}
        />
        <link rel="alternate" type="text/plain" href={`${SITE_URL}/llms.txt`} />
      </head>
      <body className="bg-background-light dark:bg-background-dark transition-colors duration-500">
        <noscript>
          <div style={{ padding: '2rem', textAlign: 'center', fontFamily: 'system-ui, sans-serif' }}>
            Loadly is a logistics and freight content platform. Please enable JavaScript to use the
            full site — or visit{' '}
            <a href={`${SITE_URL}/${locale}/blog`}>{SITE_URL}/{locale}/blog</a> for our latest
            articles.
          </div>
        </noscript>
        <AdSenseScript />
        <AdsterraSiteScripts />
        <FundingChoices />
        <GoogleAnalytics />

        <Providers>
          <Navbar />

          <main>{children}</main>
          <Footer locale={locale} />
          <CookieConsent />
        </Providers>
      </body>
    </html>
  );
}
