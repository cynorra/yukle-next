'use client';

import { useT } from '@/hooks/useT';
import { Info, Users, Leaf } from 'lucide-react';

import { CONTACT_EMAIL } from '@/lib/editorial';
import AdsterraBanner from '@/components/AdsterraBanner';
import ExtraBanner from '@/components/ExtraBanner';
interface AboutData {
  about: {
    title: string;
    description: string;
    fastEasyTitle: string;
    fastEasyDesc: string;
    reliableTitle: string;
    reliableDesc: string;
    wideTitle: string;
    wideDesc: string;
    visionTitle: string;
    visionP1: string;
    visionP2: string;
  };
}

interface Props {
  data: AboutData;
  locale: string;
}

const EXTRA: Record<string, {
  statsTitle: string;
  stats: { value: string; label: string }[];
  missionTitle: string;
  missionText: string;
  teamTitle: string;
  teamName: string;
  teamRole: string;
  teamBio: string;
  teamLinkedInLabel: string;
  whyTitle: string;
  whyItems: string[];
  commitTitle: string;
  commitText: string;
  howTitle: string;
  howSteps: { title: string; desc: string }[];
}> = {
  tr: {
    statsTitle: 'Loadly Neler Sunuyor',
    stats: [
      { value: '54', label: 'Desteklenen Dil' },
      { value: 'Günlük', label: 'Güncel İçerik' },
      { value: 'Ücretsiz', label: 'Sınırsız Okuma' },
      { value: 'Kurucu Liderliğinde', label: 'Şeffaf Ekip' },
    ],
    missionTitle: 'Misyonumuz',
    missionText:
      'Lojistik sektörüne dair güvenilir, güncel ve pratik bilgiyi 54 dilde herkese ulaştırmaktır. Nakliye maliyetleri, güzergah rehberleri ve mevzuat değişiklikleri üzerine düzenli yayınladığımız içeriklerle sektör profesyonellerine ve işletmelere karar alma süreçlerinde yardımcı oluyoruz.',
    teamTitle: 'Kimler Yapıyor',
    teamName: 'Eren Şimşir',
    teamRole: 'Kurucu ve Editör',
    teamBio: 'Bilgisayar Mühendisliği ve Endüstri Mühendisliği (Çift Anadal) mezunu. Loadly\'nin teknik geliştirmesinden ve içerik kalitesinden sorumlu.',
    teamLinkedInLabel: "LinkedIn'de görüntüle",
    whyTitle: "Neden Loadly'yi Takip Etmelisiniz?",
    whyItems: [
      '54 dilde, düzenli yayınlanan uzman içerikler',
      'Araştırılmış, doğruluğu kontrol edilmiş makaleler',
      'Nakliye maliyetleri, güzergah ve mevzuat rehberleri',
      'Güncel sektör trendleri ve analizleri',
      'Tamamen ücretsiz, kayıt gerektirmeyen erişim',
      'Mobil uyumlu arayüz, her cihazdan kolay okuma',
      'Düzenli güncellenen, güvenilir bilgi kaynağı',
    ],
    commitTitle: 'Editoryal Kalite Taahhüdümüz',
    commitText:
      'Her makalenin doğru, güncel ve pratik olmasını sağlamak için titizlikle çalışıyoruz. İçeriklerimiz yayınlanmadan önce araştırılır ve gözden geçirilir. Loadly, lojistik sektöründe güvenilir bir bilgi kaynağı olmaya inanıyor — okuyucularımızın doğru bilgiyle daha iyi kararlar almasına yardımcı oluyoruz.',
    howTitle: 'Nasıl Kullanılır?',
    howSteps: [
      { title: 'Bir Konu Arayın', desc: 'İşinizle ilgili nakliye maliyetleri, güzergahlar veya mevzuat konularını arayın.' },
      { title: 'Rehberi Okuyun', desc: 'Araştırılmış, editörden geçmiş makaleyi kendi dilinizde okuyun.' },
      { title: 'Bilinçli Kararlar Alın', desc: 'Öğrendiklerinizi işinizde daha iyi kararlar almak için kullanın.' },
    ],
  },
  en: {
    statsTitle: 'What Loadly Offers',
    stats: [
      { value: 'English', label: 'Publication Language' },
      { value: 'Sourced', label: 'Primary Sources Cited' },
      { value: 'Free', label: 'Unlimited Reading' },
      { value: 'Single Editor', label: 'Named and Accountable' },
    ],
    missionTitle: 'Our Mission',
    missionText:
      'Loadly explains how trucking and freight rules work, starting in the United States. Each guide starts from the regulation, statute or industry standard itself, is checked against the current eCFR and US Code text, says in plain language what it requires, and works the arithmetic through when numbers are involved. Free calculators sit alongside the guides. The aim is a reference you can check against its source, not a collection of opinions about freight.',
    teamTitle: 'About the Editor',
    teamName: 'Eren Şimşir',
    teamRole: 'Founder and Editor',
    teamBio: 'A software developer, a graduate of Düzce University in Computer Engineering (2025) and a Kocaeli University Computer Engineering M.Sc. student. He founded Loadly, edits every guide, and builds the site and its calculators.',
    teamLinkedInLabel: 'View on LinkedIn',
    whyTitle: 'Why Follow Loadly?',
    whyItems: [
      'Guides are revised when the underlying rule or source changes',
      'Articles based on primary sources, with the sources listed at the end',
      'Freight cost, route, and regulation guides',
            'Completely free, no registration required',
      'Mobile-friendly interface, read on any device',
          ],
    commitTitle: 'Our Editorial Commitment',
    commitText:
      'Every guide aims to be accurate, current and useful. It lists its sources, says what it leaves out, and is corrected when a reader points to a source that shows it is wrong (see our Editorial Policy).',
    howTitle: 'How to Use Loadly',
    howSteps: [
      { title: 'Search a Topic', desc: 'Look up freight costs, routes, or regulations relevant to your business.' },
      { title: 'Read the Guide', desc: 'Read the full article. It is free and needs no registration.' },
      { title: 'Make Informed Decisions', desc: 'Use what you learn to make better decisions in your business.' },
    ],
  },
};

export function AboutPageClient({ data, locale }: Props) {
  const t = useT();
  const content = data.about;
  const extra = EXTRA[locale] ?? EXTRA.en;

  return (
    <div className={t.pageFull}>
      <div className="max-w-4xl mx-auto px-4 py-12">

        {/* Header */}
        <div className="mb-12 text-center">
          <h1 className={`text-4xl font-bold ${t.heading} flex items-center justify-center gap-4 mb-4`}>
            <Info size={40} className="text-[#A66700]" />
            {content.title}
          </h1>
          <p className={`text-lg ${t.muted} max-w-2xl mx-auto leading-relaxed`}>
            {content.description}
          </p>
        </div>

        {/* Mission */}
        <div className="p-8 rounded-3xl bg-surface-light/50 dark:bg-surface-dark/50 border border-border-light dark:border-border-dark mb-12">
          <h2 className={`text-2xl font-bold ${t.heading} mb-4`}>{extra.missionTitle}</h2>
          <p className={`text-base ${t.muted} leading-relaxed`}>{extra.missionText}</p>
        </div>

        {/* Team */}
        <div className="mb-12">
          <h2 className={`text-2xl font-bold ${t.heading} mb-6`}>{extra.teamTitle}</h2>
          <a
            href="https://www.linkedin.com/in/ernsmsr/"
            target="_blank"
            rel="noopener noreferrer"
            className="flex items-start gap-4 p-6 rounded-2xl bg-surface-light dark:bg-surface-dark border border-border-light dark:border-border-dark hover:border-accent/40 transition-colors group"
          >
            <div className="w-16 h-16 shrink-0 rounded-full bg-accent/10 flex items-center justify-center text-accent border border-accent/20">
              <Users size={28} />
            </div>
            <div>
              <div className={`text-lg font-bold ${t.heading} group-hover:text-accent transition-colors`}>{extra.teamName}</div>
              <div className="text-sm text-accent font-semibold mb-2">{extra.teamRole}</div>
              <p className={`text-sm ${t.muted} leading-relaxed`}>{extra.teamBio}</p>
              <span className="inline-block mt-2 text-xs font-bold text-accent">{extra.teamLinkedInLabel} →</span>
            </div>
          </a>
        </div>

        {/* How content is made */}
        {locale !== 'tr' && (
          <div className="mb-12">
            <h2 className={`text-2xl font-bold ${t.heading} mb-4`}>What You Will Find Here</h2>
            <p className={`text-base ${t.muted} leading-relaxed mb-3`}>
              The guides cover the rules that govern drivers and vehicles (hours of service, CDL classes, roadside inspections, weight limits, cargo securement, insurance, hazmat placarding) and how freight is bought and sold (brokers and their bonds, carriers, load boards, LTL shipping, claims, factoring). Alongside them is a set of <a className="text-accent font-semibold" href={`/${locale}/tools`}>free calculators</a> for density, axle weight, rate per mile, dimensional weight, fuel and detention. Everything is free to read and needs no sign-up.
            </p>
            <h2 className={`text-2xl font-bold ${t.heading} mt-8 mb-4`}>What These Guides Are, and Are Not</h2>
            <p className={`text-base ${t.muted} leading-relaxed mb-3`}>
              Loadly is an independent publication run by one editor. The guides rely on primary sources, such as the text of a regulation, a statute or a published industry standard, and list them at the end. A figure is stated only when a source gives it, and a number invented to show how a calculation works is labelled as an example. Loadly does not test products and does not present general context as original research. No guide has been reviewed by an outside compliance professional unless it says so on the page; the site does not display a reviewer name that does not exist.
            </p>
            <p className={`text-base ${t.muted} leading-relaxed mb-3`}>
              The content is general educational information, not legal, financial or compliance advice. Rules change and differ by State and country, so check the official source before acting on anything here.
            </p>
            <p className={`text-base ${t.muted} leading-relaxed`}>
              Found a mistake or an outdated figure? Email <a className="text-accent font-semibold" href={`mailto:${CONTACT_EMAIL}`}>{CONTACT_EMAIL}</a> with the guide and the passage. Read the full <a className="text-accent font-semibold" href={`/${locale}/editorial-policy`}>Editorial Policy</a>.
            </p>
          </div>
        )}

        {/* Sustainability */}
        <div className="p-8 rounded-3xl bg-green-500/5 border border-green-500/20">
          <h2 className={`text-2xl font-bold ${t.heading} mb-4 flex items-center gap-3`}>
            <Leaf size={28} className="text-green-500" />
            {extra.commitTitle}
          </h2>
          <p className={`text-base ${t.muted} leading-relaxed`}>{extra.commitText}</p>
        </div>

        <AdsterraBanner unit="banner300x250" className="mt-10" />
        <AdsterraBanner unit="native" className="mt-8" />
        <ExtraBanner className="mt-8" />
      </div>
    </div>
  );
}
