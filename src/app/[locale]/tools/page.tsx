import type { Metadata } from 'next';
import Link from 'next/link';
import { toolUrl } from '@/lib/tools/seo';
import AdsterraBanner from '@/components/AdsterraBanner';
import ExtraBanner from '@/components/ExtraBanner';

const DESCRIPTION =
  'Free freight calculators: LTL density, Federal Bridge Formula, rate per mile, dimensional weight, fuel cost and detention fees. No sign-up needed.';

export const metadata: Metadata = {
  title: 'Free Freight and Logistics Calculators',
  description: DESCRIPTION,
  alternates: { canonical: toolUrl() },
  openGraph: { locale: 'en_US', siteName: 'Loadly', images: [{ url: '/og-image.png', width: 1200, height: 630, alt: 'Loadly' }], title: 'Free Freight and Logistics Calculators | Loadly', description: DESCRIPTION, url: toolUrl() }, twitter: { card: 'summary_large_image', title: 'Free Freight and Logistics Calculators | Loadly', description: DESCRIPTION, images: ['/og-image.png'] },
};

const TOOLS = [
  {
    href: '/en/tools/ltl-density-calculator',
    name: 'LTL Density Calculator',
    text: 'Turn a pallet’s size and weight into cubic feet and pounds per cubic foot, using the method NMFTA publishes.',
  },
  {
    href: '/en/tools/bridge-formula-calculator',
    name: 'Federal Bridge Formula Calculator',
    text: 'Find the maximum legal weight for a group of axles from the number of axles and the distance between the outer ones.',
  },
  {
    href: '/en/tools/rate-per-mile-calculator',
    name: 'Rate Per Mile Calculator',
    text: 'Compare a load’s pay per loaded mile with its pay per total mile, and see what is left after your running costs.',
  },
  {
    href: '/en/tools/dimensional-weight-calculator',
    name: 'Dimensional Weight Calculator',
    text: 'See whether a parcel, air or sea shipment is billed on its size or its weight, and find its chargeable weight.',
  },
  {
    href: '/en/tools/fuel-cost-calculator',
    name: 'Fuel Cost Calculator',
    text: 'Estimate the fuel needed and the cost of a trip in miles and gallons or kilometres and litres.',
  },
  {
    href: '/en/tools/detention-fee-calculator',
    name: 'Detention Fee Calculator',
    text: 'Turn time on site, free time and an hourly rate into a billable time and a detention charge.',
  },
];

export default function Page() {
  return (
    <div className="min-h-screen bg-background-light dark:bg-background-dark">
      <div className="max-w-3xl mx-auto px-4 py-8">
        <h1 className="text-2xl font-bold font-display text-fg tracking-tight">Free freight and logistics calculators</h1>
        <p className="text-sm text-muted mt-2 leading-relaxed">
          Small tools for the sums that come up in shipping. Each one has a short guide underneath explaining the
          formula, a worked example and the details that are easy to get wrong. They run in your browser and do not
          send or store what you enter.
        </p>

        <ul className="grid sm:grid-cols-2 gap-4 mt-6">
          {TOOLS.map((tool) => (
            <li key={tool.href}>
              <Link
                href={tool.href}
                className="block h-full p-5 rounded-2xl bg-surface-light dark:bg-surface-dark border border-border-light dark:border-border-dark shadow-sm hover:border-accent/30 hover:shadow-md transition-all"
              >
                <h2 className="text-base font-bold font-display text-fg">{tool.name}</h2>
                <p className="text-sm text-muted mt-2 leading-relaxed">{tool.text}</p>
              </Link>
            </li>
          ))}
        </ul>

        <AdsterraBanner unit="banner300x250" className="mt-8" />
        <ExtraBanner className="mt-8" />
        <ExtraBanner zone="secondary" className="mt-8" />

        <p className="text-xs text-muted/60 mt-8 leading-relaxed">
          Results are estimates for planning. Your carrier, broker or contract decides the final charge.
        </p>
      </div>
    </div>
  );
}
