import { NextResponse } from 'next/server';
import { createClient } from '@supabase/supabase-js';

// eslint-disable-next-line @typescript-eslint/no-var-requires
const { COUNTRY_TO_ISO2 } = require('../../../../../scripts/lib-country-to-iso2.js');

type CountryCount = { code: string; count: number };

const EXTRA_ALIASES: Record<string, string> = {
  'türkiye': 'TR',
  'turkiye': 'TR',
  'turkey': 'TR',
  'tr': 'TR',
  'united states': 'US',
  'usa': 'US',
  'us': 'US',
  'czechia': 'CZ',
  'czech republic': 'CZ',
  'united kingdom': 'GB',
  'uk': 'GB',
  'uae': 'AE',
  'united arab emirates': 'AE',
};

function toIso2(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!trimmed) return null;
  if (trimmed.length === 2 && /^[A-Za-z]{2}$/.test(trimmed)) return trimmed.toUpperCase();
  if (COUNTRY_TO_ISO2[trimmed]) return COUNTRY_TO_ISO2[trimmed];
  const lower = trimmed.toLowerCase();
  if (EXTRA_ALIASES[lower]) return EXTRA_ALIASES[lower];
  return null;
}

let cachedPayload: { total: number; countries: CountryCount[]; updatedAt: string } | null = null;
let cachedAt = 0;
const CACHE_TTL_MS = 5 * 60 * 1000;

export async function GET() {
  const now = Date.now();
  if (cachedPayload && now - cachedAt < CACHE_TTL_MS) {
    return NextResponse.json(cachedPayload, {
      headers: { 'Cache-Control': 'public, max-age=300' },
    });
  }

  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const key = process.env.SUPABASE_SERVICE_ROLE_KEY || process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
  if (!url || !key) {
    return NextResponse.json({ total: 0, countries: [] }, { status: 500 });
  }

  const supabase = createClient(url, key, { auth: { persistSession: false } });
  const counts = new Map<string, number>();
  let total = 0;

  // Page through active loads in chunks of 1000 (Supabase default row limit)
  for (let from = 0; from < 5000; from += 1000) {
    const { data, error } = await supabase
      .from('loads')
      .select('origin_country,destination_country')
      .eq('status', 'active')
      .range(from, from + 999);

    if (error || !data || data.length === 0) break;
    total += data.length;

    for (const row of data) {
      const o = toIso2(row.origin_country);
      const d = toIso2(row.destination_country);
      if (o) counts.set(o, (counts.get(o) || 0) + 1);
      if (d && d !== o) counts.set(d, (counts.get(d) || 0) + 1);
    }
    if (data.length < 1000) break;
  }

  const countries: CountryCount[] = [...counts.entries()]
    .map(([code, count]) => ({ code, count }))
    .sort((a, b) => b.count - a.count);

  cachedPayload = { total, countries, updatedAt: new Date().toISOString() };
  cachedAt = now;

  return NextResponse.json(cachedPayload, {
    headers: { 'Cache-Control': 'public, max-age=300' },
  });
}
