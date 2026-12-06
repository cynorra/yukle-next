'use client';

import React, { useState, useEffect, useMemo } from 'react';
import Link from 'next/link';
import { BlogPost } from '@/types/database';
import { useT } from '@/hooks/useT';
import { useTranslation } from '@/hooks/useTranslation';
import { BLOG_TRANSLATIONS } from '@/utils/blogTranslations';
import type { Locale } from '@/utils/translations';
import { 
  Calendar, 
  User as UserIcon, 
  ChevronLeft, 
  Clock,
  Facebook,
  Twitter,
  Linkedin,
  MessageCircle,
  ListOrdered,
  CheckCircle2,
  Bookmark,
  } from 'lucide-react';
import { motion } from 'framer-motion';
import Image from 'next/image';
import AdBanner from '@/components/AdBanner';
import AdsterraBanner from '@/components/AdsterraBanner';
import ExtraBanner from '@/components/ExtraBanner';
import { LtlDensityCalculator } from '@/components/tools/LtlDensityCalculator';
import { TiedownCalculator } from '@/components/tools/TiedownCalculator';
import { InsuranceRowSelector } from '@/components/tools/InsuranceRowSelector';
import { WeightRulesSelector } from '@/components/tools/WeightRulesSelector';
import { ClaimDatesCalculator } from '@/components/tools/ClaimDatesCalculator';
import { CdlGroupFinder } from '@/components/tools/CdlGroupFinder';
import { DqDatesCalculator } from '@/components/tools/DqDatesCalculator';
import { LoadRateCalculator } from '@/components/tools/LoadRateCalculator';
import { FactoringCalculator } from '@/components/tools/FactoringCalculator';
import { HosClockCalculator } from '@/components/tools/HosClockCalculator';
import { BridgeFormulaCalculator } from '@/components/tools/BridgeFormulaCalculator';
import { AUTHOR, AUTHOR_EDUCATION, REVIEWER } from '@/lib/editorial';

// Articles can place <div data-embed="ltl-density"></div> where an interactive tool should render.
const EMBED_SPLIT = /<div data-embed="([a-z-]+)"><\/div>/;
const EMBEDS: Record<string, React.ComponentType> = {
  'ltl-density': () => <LtlDensityCalculator showScaleClass />,
  'bridge-formula': () => <BridgeFormulaCalculator />,
  'hos-clock': () => <HosClockCalculator />,
  tiedown: () => <TiedownCalculator />,
  'insurance-row': () => <InsuranceRowSelector />,
  'weight-rules': () => <WeightRulesSelector />,
  'claim-dates': () => <ClaimDatesCalculator />,
  'cdl-group': () => <CdlGroupFinder />,
  'dq-dates': () => <DqDatesCalculator />,
  'rate-per-mile': () => <LoadRateCalculator />,
  factoring: () => <FactoringCalculator />,
};

interface RelatedPost {
  slug: string;
  title: string;
  excerpt: string | null;
  cover_image: string | null;
}

const RELATED_ARTICLES_LABEL: Record<string, string> = {
  en: 'Related Articles', tr: 'İlgili Makaleler', es: 'Artículos Relacionados',
  fr: 'Articles Similaires', de: 'Ähnliche Artikel', pt: 'Artigos Relacionados',
  it: 'Articoli Correlati', pl: 'Powiązane Artykuły', nl: 'Gerelateerde Artikelen',
  ru: 'Похожие Статьи', uk: 'Схожі Статті', zh: '相关文章', ja: '関連記事',
  hi: 'संबंधित लेख', ar: 'مقالات ذات صلة', fa: 'مقالات مرتبط', ko: '관련 기사',
  vi: 'Bài Viết Liên Quan', id: 'Artikel Terkait',
};

// Separate, visible "last updated" line (distinct from the publish date badge)
// — a real E-E-A-T/freshness signal per universal-adsense-site-standard.md
// 3.12.3. Only rendered when updated_at is a genuinely later day than
// created_at, so it never claims a review that didn't happen (section 0's
// anti-fabrication rule: no fake freshness).
const LAST_UPDATED_LABEL: Record<string, string> = {
  en: 'Last updated', tr: 'Son güncelleme', es: 'Última actualización',
  fr: 'Dernière mise à jour', de: 'Zuletzt aktualisiert', pt: 'Última atualização',
  it: 'Ultimo aggiornamento', pl: 'Ostatnia aktualizacja', nl: 'Laatst bijgewerkt',
  ru: 'Последнее обновление', uk: 'Останнє оновлення', zh: '最后更新', ja: '最終更新',
  hi: 'अंतिम अद्यतन', ar: 'آخر تحديث', fa: 'آخرین بروزرسانی', ko: '마지막 업데이트',
  vi: 'Cập nhật lần cuối', id: 'Terakhir diperbarui',
};

export function BlogDetailClient({ post, locale, slug, relatedPosts = [] }: { post: BlogPost; locale: string; slug: string; relatedPosts?: RelatedPost[] }) {
  const t = useT();
  const activeLocale = (locale in BLOG_TRANSLATIONS) ? (locale as Locale) : 'en';
  const tr = BLOG_TRANSLATIONS[activeLocale];
  const [scrollProgress, setScrollProgress] = useState(0);

  // Scroll Progress Logic
  useEffect(() => {
    const handleScroll = () => {
      const totalHeight = document.documentElement.scrollHeight - window.innerHeight;
      const progress = (window.scrollY / totalHeight) * 100;
      setScrollProgress(progress);
    };

    window.addEventListener('scroll', handleScroll);
    return () => window.removeEventListener('scroll', handleScroll);
  }, []);

  const faqJsonLd = useMemo(() => {
    if (slug === 'kamyon-tir-soforleri-yuk-bulma-rehberi') {
      return {
        "@context": "https://schema.org",
        "@type": "FAQPage",
        "mainEntity": [
          {
            "@type": "Question",
            "name": "Kamyon ve tır şoförleri en hızlı nasıl yük bulur?",
            "acceptedAnswer": {
              "@type": "Answer",
              "text": "En hızlı yöntem; güzergah bazlı ilanları düzenli kontrol etmek, dönüş yükü fırsatlarını takip etmek, parça yük ilanlarını değerlendirmek ve ilan detaylarını (araç tipi/tonaj/tarih) filtreleyerek iletişime hızlı geçmektir."
            }
          },
          {
            "@type": "Question",
            "name": "Dönüş yükü nedir, nasıl bulunur?",
            "acceptedAnswer": {
              "@type": "Answer",
              "text": "Dönüş yükü, aracın teslimat sonrası boş dönmemesi için dönüş güzergahında alınan yüktür. Dönüş yükü bulmak için dönüş rotanıza uygun ilanları arayın, tarih aralığını netleştirin ve varış noktasına yakın çıkışlı ilanlara öncelik verin."
            }
          },
          {
            "@type": "Question",
            "name": "Parça yük taşımacılığı kimler için uygundur?",
            "acceptedAnswer": {
              "@type": "Answer",
              "text": "Parça yük, tam araç doldurmayan yüklerdir. Özellikle kamyonet ve minivan gibi araçlarla çalışan taşıyıcılar için uygundur; aynı güzergâhta birden fazla küçük yük birleştirilerek verim artırılabilir."
            }
          },
          {
            "@type": "Question",
            "name": "Yük ilanında hangi bilgiler olmalı?",
            "acceptedAnswer": {
              "@type": "Answer",
              "text": "İlanda çıkış/varış şehir-ilçe, yükleme tarihi, yük cinsi, ağırlık/tonaj veya hacim, istenen araç tipi (kamyon/tır/kamyonet), palet/adet bilgisi, özel şartlar ve net iletişim bilgileri yer almalıdır."
            }
          },
          {
            "@type": "Question",
            "name": "Nakliyeci seçerken nelere dikkat edilmeli?",
            "acceptedAnswer": {
              "@type": "Answer",
              "text": "Yetki ve evraklar, sigorta/taşıma şartları, daha önceki iş geçmişi/yorumlar, fiyatın neleri kapsadığı ve teslim süresi gibi kriterler mutlaka netleştirilmelidir."
            }
          }
        ]
      };
    }
    return undefined;
  }, [slug]);

  // Calculate Reading Time
  const readingTime = useMemo(() => {
    if (!post?.content) return 0;
    const wordsPerMinute = 200;
    const words = post.content.trim().split(/\s+/).length;
    return Math.ceil(words / wordsPerMinute);
  }, [post?.content]);

  // Formatted Date
  const formattedDate = useMemo(() => {
    if (!post?.created_at) return '';
    const formatLocale = locale === 'tr' ? 'tr-TR' : (locale === 'en' ? 'en-US' : locale);
    return new Date(post.created_at).toLocaleDateString(formatLocale, {
      day: 'numeric',
      month: 'long',
      year: 'numeric'
    });
  }, [post?.created_at, locale]);

  // Only show a "last updated" line when the content was genuinely revised
  // on a later day than it was published — showing it unconditionally would
  // just restate the publish date as fake freshness.
  const formattedUpdatedDate = useMemo(() => {
    if (!post?.updated_at || !post?.created_at) return '';
    const updated = new Date(post.updated_at);
    const created = new Date(post.created_at);
    if (updated.toDateString() === created.toDateString()) return '';
    const formatLocale = locale === 'tr' ? 'tr-TR' : (locale === 'en' ? 'en-US' : locale);
    return updated.toLocaleDateString(formatLocale, {
      day: 'numeric',
      month: 'long',
      year: 'numeric'
    });
  }, [post?.updated_at, post?.created_at, locale]);

  // Extract Table of Contents from HTML / Markdown content
  const tableOfContents = useMemo(() => {
    if (!post?.content) return [];
    const items: Array<{ id: string; text: string; level: number }> = [];

    // Check HTML headings
    const hRegex = /<h([23])[^>]*>([\s\S]*?)<\/h\1>/gi;
    let match;
    while ((match = hRegex.exec(post.content)) !== null) {
      const level = parseInt(match[1], 10);
      const text = match[2].replace(/<[^>]+>/g, '').trim();
      if (text && text.length < 90) {
        const id = text.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/(^-|-$)/g, '');
        items.push({ id, text, level });
      }
    }

    // Fallback to markdown headings if no HTML headings matched
    if (items.length === 0) {
      const lines = post.content.split('\n');
      for (const line of lines) {
        const h2 = line.match(/^##\s+(.*)/);
        if (h2) {
          const text = h2[1].replace(/[*_`]/g, '').trim();
          const id = text.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/(^-|-$)/g, '');
          items.push({ id, text, level: 2 });
          continue;
        }
        const h3 = line.match(/^###\s+(.*)/);
        if (h3) {
          const text = h3[1].replace(/[*_`]/g, '').trim();
          const id = text.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/(^-|-$)/g, '');
          items.push({ id, text, level: 3 });
        }
      }
    }

    return items;
  }, [post?.content]);

  // Process HTML content to inject anchor IDs into <h2> and <h3> tags
  const processedHtmlContent = useMemo(() => {
    if (!post?.content) return '';
    if (!post.content.trim().startsWith('<') && !/<[a-z][\s\S]*>/i.test(post.content)) {
      return '';
    }

    return post.content.replace(/<aside[^>]*data-takeaways[^>]*>[\s\S]*?<\/aside>/gi, '').replace(/<h([23])([^>]*)>([\s\S]*?)<\/h\1>/gi, (all, level, attrs, inner) => {
      const plainText = inner.replace(/<[^>]+>/g, '').trim();
      const id = plainText.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/(^-|-$)/g, '');
      return `<h${level}${attrs} id="${id}">${inner}</h${level}>`;
    });
  }, [post?.content]);

  // Key takeaways: authored <aside data-takeaways> block inside the article HTML
  // (3 full sentences written per article). Falls back to whole sentences pulled from
  // the body only when no authored block exists; never reuses the excerpt.
  const authoredTakeaways = useMemo(() => {
    const m = post?.content?.match(/<aside[^>]*data-takeaways[^>]*>([\s\S]*?)<\/aside>/i);
    if (!m) return [];
    return [...m[1].matchAll(/<li[^>]*>([\s\S]*?)<\/li>/gi)]
      .map((x) => x[1].replace(/<[^>]+>/g, '').trim())
      .filter(Boolean);
  }, [post?.content]);

  const keyTakeaways = useMemo(() => {
    if (authoredTakeaways.length > 0) return authoredTakeaways.slice(0, 3);
    if (!post?.content) return [];
    // Fallback for articles without an authored block: whole sentences from body paragraphs only
    // (never headings, tables or captions), skipping the opening paragraph and filler openers.
    const paragraphs = [...post.content.matchAll(/<p[^>]*>([\s\S]*?)<\/p>/gi)]
      .map((m) => m[1].replace(/<[^>]+>/g, ' ').replace(/&[a-z#0-9]+;/gi, ' ').replace(/\s+/g, ' ').trim())
      .slice(1);
    const filler = /^(this guide|in this guide|furthermore|moreover|crucially|additionally|it is worth noting|whether you)/i;
    const ABBREVIATIONS = ['U.S.C.', 'C.F.R.', ' No.', ' Sec.', ' Fig.', ' vs.', 'e.g.', 'i.e.'];
    const endsWithAbbreviation = (x: string) => ABBREVIATIONS.some((a) => x.endsWith(a));
    const pick = (needsKeyword: boolean) => {
      const out: string[] = [];
      for (const p of paragraphs) {
        for (const sentence of p.split(/(?<=[.!?])\s+/)) {
          const clean = sentence.trim();
          if (clean.length >= 60 && clean.length <= 220 && /^[A-Z]/.test(clean) && /[.!?]$/.test(clean) && !filler.test(clean)
            && !endsWithAbbreviation(clean) && (!needsKeyword || /\d|must|may not|required|limit|deadline|within/i.test(clean))) {
            out.push(clean);
            break; // one sentence per paragraph so the three points cover different ground
          }
        }
        if (out.length >= 3) break;
      }
      return out;
    };
    const points = pick(true);
    if (points.length < 3) return pick(false);
    return points;
  }, [authoredTakeaways, post?.content]);

  // Enhanced Markdown Parser with Link Support
  const renderedContent = useMemo(() => {
    if (!post?.content) return null;

    // Most stored posts are already raw HTML (rendered directly below via
    // dangerouslySetInnerHTML) — skip the line-by-line parse entirely for
    // those instead of computing it and throwing it away, since this useMemo
    // runs unconditionally regardless of which branch the JSX picks.
    if (post.content.trim().startsWith('<') || /<[a-z][\s\S]*>/i.test(post.content)) {
      return null;
    }

    const renderInline = (text: string) => {
      // Handle Links: [text](url)
      const parts = text.split(/(\[.+?\]\(.+?\))/g);
      
      return parts.map((part, i) => {
        // Link match
        const linkMatch = part.match(/\[(.+?)\]\((.+?)\)/);
        if (linkMatch) {
          return (
            <a 
              key={i} 
              href={linkMatch[2]} 
              target="_blank" 
              rel="noopener noreferrer"
              className="text-accent hover:underline font-bold"
            >
              {linkMatch[1]}
            </a>
          );
        }

        // Bold match
        const boldParts = part.split(/(\*\*[^*]+\*\*)/g);
        return boldParts.map((bPart, bi) => {
          if (bPart.startsWith('**') && bPart.endsWith('**')) {
            return <strong key={`${i}-${bi}`} className="font-black text-accent">{bPart.slice(2, -2)}</strong>;
          }
          return bPart;
        });
      });
    };

    const lines = post.content
      .replace(/\r\n/g, '\n')
      .replace(/\r/g, '\n')
      .split('\n');

    let paragraphCount = 0;
    const elements: JSX.Element[] = [];

    lines.forEach((rawLine, index) => {
      const line = rawLine.trimEnd();

      // H4 (####)
      const h4 = line.match(/^#{4}\s+(.*)/);
      if (h4) {
        elements.push(<h4 key={index} className="text-lg font-bold mt-6 mb-3 text-fg">{renderInline(h4[1])}</h4>);
        return;
      }

      // H3 (###)
      const h3 = line.match(/^#{3}\s+(.*)/);
      if (h3) {
        elements.push(<h3 key={index} className="text-xl font-bold mt-8 mb-4 text-fg">{renderInline(h3[1])}</h3>);
        return;
      }

      // H2 (##)
      const h2 = line.match(/^#{2}\s+(.*)/);
      if (h2) {
        elements.push(<h2 key={index} className="text-2xl font-black mt-12 mb-6 text-fg border-l-4 border-accent pl-4">{renderInline(h2[1])}</h2>);
        return;
      }

      // A stray single '#' in imported body content is rendered as h2,
      // not h1 - the page already has exactly one real h1 (the post title
      // below), and a second h1 here would break heading hierarchy for
      // both screen readers and SEO.
      const h1 = line.match(/^#\s+(.*)/);
      if (h1) {
        elements.push(<h2 key={index} className="text-2xl font-black mt-12 mb-6 text-fg border-l-4 border-accent pl-4">{renderInline(h1[1])}</h2>);
        return;
      }

      // Resim: ![alt](url)
      const imageMatch = line.match(/^!\[([^\]]*)\]\(([^)]+)\)/);
      if (imageMatch) {
        elements.push(
          <div key={index} className="my-8 rounded-2xl overflow-hidden shadow-lg border border-border-light dark:border-border-dark relative w-full aspect-[16/9]">
            <Image
              src={imageMatch[2]}
              alt={imageMatch[1] || 'Article Image'}
              fill
              sizes="(max-width: 768px) 100vw, (max-width: 1200px) 50vw, 33vw"
              className="object-cover"
              unoptimized={true}
              onError={(e) => { (e.target as HTMLImageElement).style.display = 'none'; }}
            />
            {imageMatch[1] && (
              <p className={`absolute bottom-0 w-full bg-black/60 backdrop-blur-sm text-white text-sm text-center py-2 px-4 italic z-10`}>{imageMatch[1]}</p>
            )}
          </div>
        );
        return;
      }

      // Numaralı liste (1. ...)
      const numbered = line.match(/^(\d+)\.\s+(.*)/);
      if (numbered) {
        elements.push(
          <div key={index} className="flex gap-3 ml-2 md:ml-6 group mb-4">
            <span className="flex-shrink-0 w-6 h-6 rounded-full bg-accent/10 text-accent text-xs font-bold flex items-center justify-center mt-1 group-hover:bg-accent group-hover:text-white transition-colors">
              {numbered[1]}
            </span>
            <p className={`text-lg ${t.body}`}>{renderInline(numbered[2])}</p>
          </div>
        );
        return;
      }

      // Madde işaretli liste (* veya -)
      const bullet = line.match(/^[* -]\s+(.*)/);
      if (bullet) {
        elements.push(
          <div key={index} className="flex gap-3 ml-2 md:ml-6 group mb-4">
            <span className="flex-shrink-0 w-6 h-6 rounded-full bg-accent/10 text-accent text-xs font-bold flex items-center justify-center mt-1 group-hover:bg-accent group-hover:text-white transition-colors">
              •
            </span>
            <p className={`text-lg ${t.body}`}>{renderInline(bullet[1])}</p>
          </div>
        );
        return;
      }

      // Boş satır
      if (line.trim() === '') {
        elements.push(<div key={index} className="h-4" />);
        return;
      }

      // Normal paragraf
      elements.push(<p key={index} className={`text-lg leading-relaxed mb-6 ${t.body}`}>{renderInline(line)}</p>);
      paragraphCount++;

      // Inject keyword-led subsections for specific articles
      if (slug === 'kamyon-tir-soforleri-yuk-bulma-rehberi' && paragraphCount === 6) {
        elements.push(
          <div key="extra-sections-yuk-bulma">
            <h2 className="text-2xl font-black mt-12 mb-6 text-fg border-l-4 border-accent pl-4">Güzergah Bazlı Yük Bulma Stratejileri</h2>
            <p className={`text-lg leading-relaxed mb-6 ${t.body}`}>
              Sadece mevcut konumunuzda yük aramak yerine, varış noktanızdan geri dönüş rotası üzerindeki şehirleri de kapsayan bir arama yapmalısınız. 
              Loadly'nin akıllı eşleştirme algoritması, boş araçlarınız için en verimli güzergahı hesaplayarak ara duraklardaki yükleri de karşınıza çıkarır.
            </p>
            <h2 className="text-2xl font-black mt-12 mb-6 text-fg border-l-4 border-accent pl-4">Araç Tipine Göre En Uygun Yükü Seçmek</h2>
            <p className={`text-lg leading-relaxed mb-6 ${t.body}`}>
              TIR, kamyon veya kamyonet fark etmeksizin; aracınızın tonaj ve hacim kapasitesini tam dolduracak yükleri seçmek birim maliyetinizi düşürür. 
              Özellikle kamyonetler için <strong>parça yük</strong> (LTL) taşımacılığı, boş kapasiteyi değerlendirmek için en ideal yöntemdir.
            </p>
          </div>
        );
      }

      if (slug === 'sehirler-arasi-nakliye-maliyet-dusurme' && paragraphCount === 6) {
        elements.push(
          <div key="extra-sections-maliyet">
            <h2 className="text-2xl font-black mt-12 mb-6 text-fg border-l-4 border-accent pl-4">Parça Yük ile Nakliye Maliyetini %50 Azaltın</h2>
            <p className={`text-lg leading-relaxed mb-6 ${t.body}`}>
              Komple araç kiralamak yerine <strong>parça yük</strong> seçeneğini değerlendirmek, küçük hacimli gönderiler için en büyük tasarruf kalemidir. 
              Aynı güzergaha giden diğer yüklerle araç paylaşımı yaparak nakliye masraflarınızı minimize edebilirsiniz.
            </p>
            <h2 className="text-2xl font-black mt-12 mb-6 text-fg border-l-4 border-accent pl-4">Dönüş Yükü (Backhaul) Fırsatlarını Yakalayın</h2>
            <p className={`text-lg leading-relaxed mb-6 ${t.body}`}>
              Nakliyecilerin boş dönmemek için sunduğu <strong>dönüş yükü</strong> fiyatları, standart tarifelere göre çok daha uygundur. 
              Örneğin, İstanbul'dan İzmir'e giden bir aracın dönüş seferini yakalamak, şehirler arası nakliyede ciddi bir bütçe avantajı sağlar.
            </p>
            <div className="bg-accent/5 p-6 rounded-2xl border border-accent/10 mb-8">
              <h4 className="font-bold mb-2">Pratik Örnek:</h4>
              <p className="text-sm italic">"Geçen ay Ankara-Antalya hattında komple araç yerine parça yük tercih eden bir üyemiz, nakliye maliyetini 12.000 TL'den 5.500 TL'ye düşürmeyi başardı."</p>
            </div>
          </div>
        );
      }

    });

    // Inject FAQ section at the end
    if (slug === 'kamyon-tir-soforleri-yuk-bulma-rehberi') {
      elements.push(
        <div key="faq-section" className="mt-16 pt-12 border-t border-border-light dark:border-border-dark">
          <h2 className="text-3xl font-black mb-8 text-fg">Sık Sorulan Sorular</h2>
          
          <div className="space-y-8">
            <div>
              <h3 className="text-xl font-bold mb-3 text-fg">Kamyon ve tır şoförleri en hızlı nasıl yük bulur?</h3>
              <p className={`text-lg ${t.body}`}>En hızlı yöntem; güzergah bazlı ilanları düzenli kontrol etmek, dönüş yükü fırsatlarını takip etmek, parça yük ilanları değerlendirmek ve ilan detaylarını (araç tipi/tonaj/tarih) filtreleyerek iletişime hızlı geçmektir.</p>
            </div>
            <div>
              <h3 className="text-xl font-bold mb-3 text-fg">Dönüş yükü nedir, nasıl bulunur?</h3>
              <p className={`text-lg ${t.body}`}>Dönüş yükü, aracın teslimat sonrası boş dönmemesi için dönüş güzergahında alınan yüktür. Dönüş yükü bulmak için dönüş rotanıza uygun ilanları arayın, tarih aralığını netleştirin ve varış noktasına yakın çıkışlı ilanlara öncelik verin.</p>
            </div>
            <div>
              <h3 className="text-xl font-bold mb-3 text-fg">Parça yük taşımacılığı kimler için uygundur?</h3>
              <p className={`text-lg ${t.body}`}>Parça yük, tam araç doldurmayan yüklerdir. Özellikle kamyonet ve minivan gibi araçlarla çalışan taşıyıcılar için uygundur; aynı güzergâhta birden fazla küçük yük birleştirilerek verim artırılabilir.</p>
            </div>
            <div>
              <h3 className="text-xl font-bold mb-3 text-fg">Yük ilanında hangi bilgiler olmalı?</h3>
              <p className={`text-lg ${t.body}`}>İlanda çıkış/varış şehir-ilçe, yükleme tarihi, yük cinsi, ağırlık/tonaj veya hacim, istenen araç tipi (kamyon/tır/kamyonet), palet/adet bilgisi, özel şartlar ve net iletişim bilgileri yer almalıdır.</p>
            </div>
            <div>
              <h3 className="text-xl font-bold mb-3 text-fg">Nakliyeci seçerken nelere dikkat edilmeli?</h3>
              <p className={`text-lg ${t.body}`}>Yetki ve evraklar, sigorta/taşıma şartları, daha önceki iş geçmişi/yorumlar, fiyatın neleri kapsadığı ve teslim süresi gibi kriterler mutlaka netleştirilmelidir.</p>
            </div>
          </div>
        </div>
      );
    }

    // Inject Cross-links section
    if (slug === 'kamyon-tir-soforleri-yuk-bulma-rehberi' || slug === 'sehirler-arasi-nakliye-maliyet-dusurme') {
      elements.push(
        <div key="cross-links" className="mt-16 pt-12 border-t border-border-light dark:border-border-dark">
          <h2 className="text-2xl font-black mb-6 text-fg">İlgili içerikler</h2>
          <ul className="space-y-4">
            {slug === 'kamyon-tir-soforleri-yuk-bulma-rehberi' && (
              <li>
                <Link href="/blog/sehirler-arasi-nakliye-maliyet-dusurme" className="text-lg font-bold text-accent hover:underline">
                  şehirler arası nakliyede maliyet düşürme yöntemleri
                </Link>
              </li>
            )}
            {slug === 'sehirler-arasi-nakliye-maliyet-dusurme' && (
              <li>
                <Link href="/blog/kamyon-tir-soforleri-yuk-bulma-rehberi" className="text-lg font-bold text-accent hover:underline">
                  kamyon ve tır şoförleri için yük bulma rehberi
                </Link>
              </li>
            )}
          </ul>
        </div>
      );
    }

    return elements;
  }, [post?.content, slug, t.muted, t.body]);

  if (!post) return null;

  return (
    <div className={t.pageFull}>
      {/* Progress Bar */}
      <div className="fixed top-20 left-0 z-50 w-full h-1 bg-accent/5">
        <motion.div 
          className="h-full bg-accent shadow-[0_0_10px_rgba(var(--accent-rgb),0.5)]" 
          style={{ width: `${scrollProgress}%` }}
        />
      </div>

      <div className="max-w-4xl mx-auto px-4 py-12">
        {/* Back Button */}
        <Link
          href={`/${locale}/blog`}
          className="inline-flex items-center gap-2 text-muted hover:text-accent mb-8 transition-colors group"
        >
          <ChevronLeft size={20} className="group-hover:-translate-x-1 transition-transform" />
          {tr.backToBlog}
        </Link>

        {/* Hero Section */}
        <header className="mb-12 text-center">
          <div className="flex items-center justify-center gap-4 mb-6 text-sm">
            <div className={`flex items-center gap-1.5 px-4 py-1.5 rounded-full ${t.card} border-accent/20 text-accent font-bold`} suppressHydrationWarning>
              <Calendar size={14} />
              {formattedDate}
            </div>
            <div className={`flex items-center gap-1.5 px-4 py-1.5 rounded-full ${t.card} border-accent/20 text-accent font-bold`}>
              <Clock size={14} />
              {tr.readingTime ? tr.readingTime + ' ' : ''}{readingTime} {tr.readingTimeSuffix}
            </div>
          </div>

          <h1 className={`text-4xl md:text-6xl font-black ${t.heading} mb-8 leading-tight tracking-tight`}>
            {post.title}
          </h1>

          <div className="flex items-center justify-center gap-6 py-8 border-y border-border-light dark:border-border-dark mb-12">
            <Link
              href={`/${locale}/author/eren-simsir`}
              className="flex items-center gap-3 group"
            >
              <div className="w-12 h-12 rounded-full bg-accent/10 flex items-center justify-center text-accent border border-accent/20">
                <UserIcon size={24} />
              </div>
              <div className="text-left">
                <div className={`text-sm font-bold ${t.heading} group-hover:text-accent transition-colors`}>{post.author?.full_name || 'Eren Şimşir'}</div>
                <div className={`text-xs ${t.muted}`}>{AUTHOR.title}</div>
                {formattedUpdatedDate && (
                  <div className={`text-xs ${t.muted}`} suppressHydrationWarning>
                    {LAST_UPDATED_LABEL[locale] || LAST_UPDATED_LABEL.en}: {formattedUpdatedDate}
                  </div>
                )}
              </div>
            </Link>

            <div className="h-10 w-[1px] bg-border-light dark:bg-border-dark hidden md:block" />

            <div className="flex items-center gap-2">
              <button
                onClick={() => window.open(`https://www.linkedin.com/sharing/share-offsite/?url=${encodeURIComponent(window.location.href)}`, '_blank')}
                className={`p-2.5 rounded-xl ${t.btnSecondary} hover:text-accent transition-all`}
                aria-label="Share on LinkedIn"
              >
                <Linkedin size={20} />
              </button>
              <button
                onClick={() => window.open(`https://twitter.com/intent/tweet?url=${encodeURIComponent(window.location.href)}&text=${encodeURIComponent(post.title)}`, '_blank')}
                className={`p-2.5 rounded-xl ${t.btnSecondary} hover:text-accent transition-all`}
                aria-label="Share on X"
              >
                <Twitter size={20} />
              </button>
              <button
                onClick={() => window.open(`https://wa.me/?text=${encodeURIComponent(post.title + ' ' + window.location.href)}`, '_blank')}
                className={`p-2.5 rounded-xl ${t.btnSecondary} hover:text-accent transition-all`}
                aria-label="Share on WhatsApp"
              >
                <MessageCircle size={20} />
              </button>
              <button
                onClick={() => window.open(`https://www.facebook.com/sharer/sharer.php?u=${encodeURIComponent(window.location.href)}`, '_blank')}
                className={`p-2.5 rounded-xl ${t.btnSecondary} hover:text-accent transition-all`}
                aria-label="Share on Facebook"
              >
                <Facebook size={20} />
              </button>
            </div>
          </div>
        </header>

        {/* Cover Image */}
        <motion.div 
          initial={{ opacity: 0, scale: 0.95 }}
          animate={{ opacity: 1, scale: 1 }}
          transition={{ duration: 0.6, delay: 0.2 }}
          className="relative group mb-12"
        >
          <div className="absolute -inset-4 bg-accent/5 rounded-[40px] blur-2xl opacity-50 group-hover:opacity-100 transition-opacity duration-500" />
          <div className="relative rounded-[32px] overflow-hidden shadow-2xl border border-border-light dark:border-border-dark aspect-[1200/630]">
            <Image 
              src={post.cover_image || 'https://images.unsplash.com/photo-1586528116311-ad8dd3c8310d?q=80&w=2070&auto=format&fit=crop'} 
              alt={post.title}
              fill
              sizes="(max-width: 900px) 100vw, 896px"
              priority
              className="object-cover transform hover:scale-105 transition-transform duration-700"
            />
            <div className="absolute inset-0 bg-gradient-to-t from-black/80 via-black/20 to-transparent" />
            {post.topic_cluster && (
              <div className="absolute bottom-6 left-6 z-10">
                <Link
                  href={`/${locale}/blog?topic=${encodeURIComponent(post.topic_cluster)}`}
                  className="inline-flex items-center px-3.5 py-1.5 text-xs font-bold uppercase tracking-wider text-white bg-black/75 hover:bg-accent backdrop-blur-sm rounded-lg border border-white/10 shadow-sm transition-colors"
                >
                  {post.topic_cluster}
                </Link>
              </div>
            )}
          </div>
        </motion.div>

        {/* No ad above the article: the guide starts right under the cover. One ad follows the content. */}

        {/* Key Takeaways Box (AdSense E-E-A-T & Dwell Time Booster) */}
        {keyTakeaways.length > 0 && (
          <div className="mb-12 p-6 md:p-8 rounded-3xl bg-accent/5 border border-accent/20 relative overflow-hidden">
            <div className="flex items-center gap-3 mb-4 text-accent font-black tracking-wide uppercase text-sm">
              <CheckCircle2 size={20} />
              Key Regulatory & Industry Takeaways
            </div>
            <ul className="space-y-3">
              {keyTakeaways.map((point, idx) => (
                <li key={idx} className="flex items-start gap-3 text-base text-fg leading-relaxed">
                  <span className="w-2 h-2 rounded-full bg-accent mt-2 shrink-0" />
                  <span>{point}</span>
                </li>
              ))}
            </ul>
          </div>
        )}

        {/* Table of Contents (TOC) */}
        {tableOfContents.length > 2 && (
          <div className="mb-14 p-6 rounded-3xl bg-surface-light dark:bg-surface-dark border border-border-light dark:border-border-dark">
            <div className="flex items-center gap-2 mb-4 font-black text-sm uppercase tracking-wider text-fg">
              <ListOrdered size={18} className="text-accent" />
              Table of Contents
            </div>
            <nav className="space-y-2">
              {tableOfContents.map((item, idx) => (
                <a
                  key={idx}
                  href={`#${item.id}`}
                  className={`block text-muted hover:text-accent transition-colors font-medium ${
                    item.level === 3 ? 'pl-4 text-xs' : 'text-sm'
                  }`}
                >
                  • {item.text}
                </a>
              ))}
            </nav>
          </div>
        )}

        {/* Content */}
        <AdsterraBanner unit="banner320x50" mobileOnly className="mb-8" />

        <article className={`max-w-none mb-16 ${t.heading}`}>
          <div className="leading-relaxed text-lg">
            {post.content && (post.content.trim().startsWith('<') || /<[a-z][\s\S]*>/i.test(post.content)) ? (
              <>
                {(processedHtmlContent || post.content).split(EMBED_SPLIT).map((chunk, i) => {
                  if (i % 2 === 1) {
                    const Embed = EMBEDS[chunk];
                    return Embed ? <div key={i} className="not-prose my-10 p-6 rounded-3xl border border-border-light dark:border-border-dark bg-surface-light dark:bg-surface-dark"><Embed /></div> : null;
                  }
                  return (
                    <div
                      key={i}
                      className="space-y-4 [&>h2]:text-2xl [&>h2]:font-black [&>h2]:mt-12 [&>h2]:mb-6 [&>h2]:border-l-4 [&>h2]:border-accent [&>h2]:pl-4 [&>h3]:text-xl [&>h3]:font-bold [&>h3]:mt-8 [&>h3]:mb-4 [&>p]:text-lg [&>p]:leading-relaxed [&>p]:mb-6 [&>ul]:list-disc [&>ul]:pl-6 [&>ul]:mb-6 [&>ul>li]:text-lg [&>ul>li]:mb-2 [&>ol]:list-decimal [&>ol]:pl-6 [&>ol]:mb-6 [&>ol>li]:text-lg [&>ol>li]:mb-2 [&_table]:w-full [&_table]:text-base [&_table]:border-collapse [&_th]:text-left [&_th]:p-3 [&_th]:border-b-2 [&_th]:border-border-light dark:[&_th]:border-border-dark [&_td]:p-3 [&_td]:align-top [&_td]:border-b [&_td]:border-border-light dark:[&_td]:border-border-dark [&>div.table-wrap]:overflow-x-auto [&>div.table-wrap]:mb-6 [&_figure]:my-8 [&_figure_svg]:w-full [&_figure_svg]:max-w-md [&_figure_svg]:mx-auto [&_figcaption]:text-sm [&_figcaption]:mt-3 [&_figcaption]:text-center [&>strong]:text-accent [&>strong]:font-black [&_a]:text-accent [&_a]:font-bold [&_a]:underline [&_a]:underline-offset-2 [&_a:hover]:opacity-80"
                      dangerouslySetInnerHTML={{ __html: chunk }}
                    />
                  );
                })}
              </>
            ) : (
              renderedContent
            )}
          </div>
        </article>

        {/* AdSense - end of article */}
        <AdBanner
          slot={process.env.NEXT_PUBLIC_ADSENSE_SLOT_BLOG_BOTTOM}
          format="rectangle"
          className="w-full mb-16"
        />

        {/* Adsterra - end of article */}
        <AdsterraBanner unit="banner300x250" className="mb-8" />
        <AdsterraBanner unit="native" className="mb-8" />
        <ExtraBanner className="mb-8" />
        <ExtraBanner zone="secondary" className="mb-16" />

        {/* Related Articles (internal linking / orphan-page prevention) */}
        {relatedPosts.length > 0 && (
          <div className="mb-12">
            <h2 className={`text-2xl font-black ${t.heading} mb-6`}>
              {RELATED_ARTICLES_LABEL[locale] || RELATED_ARTICLES_LABEL.en}
            </h2>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              {relatedPosts.map((rp) => (
                <Link
                  key={rp.slug}
                  href={`/${locale}/blog/${rp.slug}`}
                  className={`flex gap-4 p-4 rounded-2xl ${t.card} hover:border-accent/40 transition-colors group`}
                >
                  <div className="relative w-20 h-20 shrink-0 rounded-xl overflow-hidden">
                    <Image
                      src={rp.cover_image || 'https://images.unsplash.com/photo-1586528116311-ad8dd3c8310d?q=80&w=200&auto=format&fit=crop'}
                      alt={rp.title}
                      fill
                      sizes="80px"
                      className="object-cover"
                      unoptimized={true}
                    />
                  </div>
                  <div className="min-w-0">
                    <div className={`font-bold text-sm ${t.heading} group-hover:text-accent transition-colors line-clamp-2`}>
                      {rp.title}
                    </div>
                    {rp.excerpt && (
                      <div className={`text-xs ${t.muted} mt-1 line-clamp-2`}>{rp.excerpt}</div>
                    )}
                  </div>
                </Link>
              ))}
            </div>
          </div>
        )}

        {/* Author Bio Card (EEAT Boost) */}
        <div className="p-8 rounded-3xl bg-surface-light dark:bg-surface-dark border border-border-light dark:border-border-dark mb-12 flex flex-col sm:flex-row items-center sm:items-start gap-6 text-center sm:text-left">
          <div className="w-20 h-20 rounded-2xl bg-accent/10 border border-accent/20 flex items-center justify-center text-accent shrink-0 text-2xl font-black">
            ES
          </div>
          <div>
            <div className="flex items-center justify-center sm:justify-start gap-3 mb-2">
              <h3 className={`text-xl font-bold ${t.heading}`}>{post.author?.full_name || 'Eren Şimşir'}</h3>
              <span className="text-xs px-2.5 py-0.5 rounded-full bg-accent/10 text-accent font-bold border border-accent/20">
                {AUTHOR.title}
              </span>
            </div>
            <p className={`text-sm ${t.sub} leading-relaxed mb-4`}>
              Writes Loadly's guides from primary sources and builds its calculators. {AUTHOR_EDUCATION} Does not claim first-hand freight industry experience.
            </p>
            {REVIEWER && (
              <div className="text-xs text-muted">
                Reviewed by{' '}
                {REVIEWER.url ? <a href={REVIEWER.url} rel="noopener noreferrer" className="underline">{REVIEWER.name}</a> : REVIEWER.name}
                , {REVIEWER.title} · {REVIEWER.reviewedOn} · {REVIEWER.scope}
              </div>
            )}
          </div>
        </div>

        {/* RSS: the only subscription Loadly offers */}
        <p className={`mb-12 text-sm ${t.sub}`}>
          New guides are listed in the <a href={`/${locale}/feed-1.xml`} className="text-accent font-bold underline underline-offset-2">RSS feed</a>.
        </p>

        {/* Footer Info */}
        <div className="p-8 rounded-3xl bg-surface-light dark:bg-surface-dark border border-border-light dark:border-border-dark mb-12">
          <h3 className={`text-xl font-bold ${t.heading} mb-4`}>Share this guide</h3>
          <p className={`text-sm ${t.sub} mb-6`}>
            {tr.shareDesc}
          </p>
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            <button 
              onClick={() => window.open(`https://www.linkedin.com/sharing/share-offsite/?url=${encodeURIComponent(window.location.href)}`, '_blank')}
              className="py-3 px-4 rounded-xl bg-[#0077B5] text-white font-bold flex items-center justify-center gap-2 hover:opacity-90 transition-opacity text-sm"
            >
              <Linkedin size={18} /> LinkedIn
            </button>
            <button 
              onClick={() => window.open(`https://twitter.com/intent/tweet?url=${encodeURIComponent(window.location.href)}&text=${encodeURIComponent(post.title)}`, '_blank')}
              className="py-3 px-4 rounded-xl bg-black text-white font-bold flex items-center justify-center gap-2 hover:opacity-90 transition-opacity text-sm border border-white/10"
            >
              <Twitter size={18} /> X
            </button>
            <button 
              onClick={() => window.open(`https://wa.me/?text=${encodeURIComponent(post.title + ' ' + window.location.href)}`, '_blank')}
              className="py-3 px-4 rounded-xl bg-[#25D366] text-white font-bold flex items-center justify-center gap-2 hover:opacity-90 transition-opacity text-sm"
            >
              <MessageCircle size={18} /> WhatsApp
            </button>
            <button 
              onClick={() => window.open(`https://www.facebook.com/sharer/sharer.php?u=${encodeURIComponent(window.location.href)}`, '_blank')}
              className="py-3 px-4 rounded-xl bg-[#1877F2] text-white font-bold flex items-center justify-center gap-2 hover:opacity-90 transition-opacity text-sm"
            >
              <Facebook size={18} /> Facebook
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
