import { Suspense } from 'react';
import type { Metadata } from 'next';
import Link from 'next/link';
import { createPublicClient } from '@/lib/supabase/public';
import { BookOpen, ArrowRight } from 'lucide-react';
import { BlogListClient } from './BlogListClient';
import { BLOG_TRANSLATIONS } from '@/utils/blogTranslations';
import type { Locale } from '@/utils/translations';
import { BLOG_ARCHIVE_PAGE_SIZE } from '@/lib/blog-archive';

const SITE_URL = process.env.NEXT_PUBLIC_SITE_URL || 'https://loadlyapp.com';

// Same reasoning as [locale]/page.tsx: new posts land once a day (09:00 cron), so
// matched to that cadence instead of an arbitrary shorter window.
export const revalidate = 86400;

interface Props {
  params: Promise<{ locale: string }>;
}

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const { locale: rawLocale } = await params;
  const locale = (rawLocale in BLOG_TRANSLATIONS) ? (rawLocale as Locale) : 'en';
  const t = BLOG_TRANSLATIONS[locale];

  // English-only site (2026-09-19): other locales 301 to /en/blog (middleware.ts).
  const languagesAlternates: Record<string, string> = { en: `${SITE_URL}/en/blog` };
  languagesAlternates['x-default'] = `${SITE_URL}/en/blog`;

  return {
    title: { absolute: t.title },
    description: t.description,
    alternates: {
      canonical: `${SITE_URL}/${locale}/blog`,
      languages: languagesAlternates,
    },
    openGraph: { locale: 'en_US', siteName: 'Loadly', images: [{ url: '/og-image.png', width: 1200, height: 630, alt: 'Loadly' }],
      title: t.title,
      description: t.description,
      url: `${SITE_URL}/${locale}/blog`,
    },
    twitter: { card: 'summary_large_image', title: t.title, description: t.description, images: ['/og-image.png'] },
  };
}

const BLOG_LIST_COLUMNS = 'id, title, slug, excerpt, cover_image, author_id, published, language, topic_cluster, created_at, updated_at, author:profiles(full_name)';
const BLOG_LIST_LIMIT = BLOG_ARCHIVE_PAGE_SIZE;

async function fetchBlogPosts(locale: string) {
  const supabase = createPublicClient();
  const { data: posts, error } = await supabase
    .from('blog_posts')
    .select(BLOG_LIST_COLUMNS)
    .eq('published', true)
    .eq('language', locale)
    .order('created_at', { ascending: false })
    .limit(BLOG_LIST_LIMIT);

  // Throw instead of rendering an empty list: a thrown error during ISR revalidation keeps
  // serving the last good page, whereas "No articles found" would be cached for a day
  // (a DB outage on 2026-10-10 left the whole blog looking empty that way).
  if (error) throw new Error(`[blog] Supabase error (${locale}): ${error.message || error.code}`);
  return posts || [];
}

async function countBlogPosts(locale: string) {
  const { count, error } = await createPublicClient()
    .from('blog_posts')
    .select('id', { count: 'exact', head: true })
    .eq('published', true)
    .eq('language', locale);
  if (error) throw new Error(`[blog] Supabase count error (${locale}): ${error.message || error.code}`);
  return count ?? 0;
}

export default async function BlogListPage({ params }: Props) {
  const { locale: rawLocale } = await params;
  const locale = (rawLocale in BLOG_TRANSLATIONS) ? (rawLocale as Locale) : 'en';
  const t = BLOG_TRANSLATIONS[locale];

  const [allPosts, totalPosts] = await Promise.all([fetchBlogPosts(locale), countBlogPosts(locale)]);


  const faqJsonLd = {
    '@context': 'https://schema.org',
    '@type': 'FAQPage',
    mainEntity: t.faqs.map((f) => ({
      '@type': 'Question',
      name: f.q,
      acceptedAnswer: { '@type': 'Answer', text: f.a },
    })),
  };

  return (
    <>
      <script
        type="application/ld+json"
        dangerouslySetInnerHTML={{ __html: JSON.stringify(faqJsonLd) }}
      />

      <div className="min-h-screen bg-background-light dark:bg-background-dark">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-12">
          <div className="text-center mb-16">
            <div className="inline-flex items-center gap-2 px-4 py-2 rounded-full bg-accent/10 text-accent font-bold text-sm mb-6">
              <BookOpen size={18} />
              {t.tagline}
            </div>
            <h1 className="text-4xl md:text-6xl font-black text-fg mb-6 leading-tight">
              {t.header1} <span className="text-accent">{t.headerAccent}</span> {t.header2}
            </h1>
            <p className="text-lg text-muted max-w-3xl mx-auto leading-relaxed">
              {t.introText}
            </p>
          </div>

          {allPosts.length > 0 && (
            <div className="flex flex-wrap justify-center gap-4 mb-12">
              {allPosts.slice(0, 3).map((post: any) => (
                <Link
                  key={post.slug}
                  href={`/${locale}/blog/${post.slug}`}
                  className="px-6 py-3 rounded-xl bg-surface-light dark:bg-surface-dark border border-accent/20 text-sm font-bold flex items-center gap-2 hover:bg-accent hover:text-white transition-all"
                >
                  <span className="max-w-[200px] truncate">{post.title}</span>
                  <ArrowRight size={14} className="shrink-0" />
                </Link>
              ))}
            </div>
          )}

          {/* Search + grid client */}
          {/* The client grid reads the URL (useSearchParams), so it is not in the server HTML. This
              fallback is rendered on the server and gives crawlers and no-JS readers every article link. */}
          <Suspense
            fallback={
              <ul className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6 py-4">
                {allPosts.map((post: any) => (
                  <li key={post.slug} className="p-6 rounded-2xl border border-accent/20">
                    <Link href={`/${locale}/blog/${post.slug}`} className="text-lg font-bold text-fg hover:text-accent">
                      {post.title}
                    </Link>
                    {post.excerpt && <p className="mt-2 text-sm text-muted line-clamp-3">{post.excerpt}</p>}
                  </li>
                ))}
              </ul>
            }
          >
            <BlogListClient posts={allPosts as any} />
          </Suspense>


          <div className="mt-24 pt-16 border-t border-border-light dark:border-border-dark">
            <h2 className="text-3xl font-black text-fg mb-12 text-center">
              {t.faqTitle}
            </h2>
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-8">
              {t.faqs.map((faq, i) => (
                <div
                  key={i}
                  className="p-8 rounded-3xl bg-surface-light dark:bg-surface-dark border border-accent/20"
                >
                  <h3 className="text-xl font-bold text-accent mb-4">{faq.q}</h3>
                  <p className="text-muted">{faq.a}</p>
                </div>
              ))}
            </div>
          </div>
        </div>
      </div>
    </>
  );
}
