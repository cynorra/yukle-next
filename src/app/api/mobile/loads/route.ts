import { NextRequest, NextResponse } from 'next/server';
import { createClient } from '@supabase/supabase-js';
import crypto from 'crypto';

// eslint-disable-next-line @typescript-eslint/no-var-requires
const { COUNTRY_TO_ISO2 } = require('../../../../../scripts/lib-country-to-iso2.js');

// Reverse map: ISO2 -> canonical English country name stored in `loads`
const ISO2_TO_COUNTRY: Record<string, string> = {
  TR: 'Turkey',
  US: 'United States',
  GB: 'United Kingdom',
  CZ: 'Czech Republic',
  AE: 'United Arab Emirates',
  NL: 'Netherlands',
  DE: 'Germany',
  FR: 'France',
  IT: 'Italy',
  ES: 'Spain',
  PL: 'Poland',
  RO: 'Romania',
  BG: 'Bulgaria',
  RU: 'Russia',
  UA: 'Ukraine',
  AT: 'Austria',
  BE: 'Belgium',
  CH: 'Switzerland',
  GR: 'Greece',
  HU: 'Hungary',
  KZ: 'Kazakhstan',
  AZ: 'Azerbaijan',
  GE: 'Georgia',
  IQ: 'Iraq',
  IR: 'Iran',
  CA: 'Canada',
  MX: 'Mexico',
  SA: 'Saudi Arabia',
  RS: 'Serbia',
};
for (const [name, code] of Object.entries(COUNTRY_TO_ISO2 as Record<string, string>)) {
  if (!ISO2_TO_COUNTRY[code]) ISO2_TO_COUNTRY[code] = name;
}

const DEFAULT_SHIPPER_ID = process.env.SCRAPER_SHIPPER_ID || '3c9d15c1-ce40-42c4-b5bc-f2de51a747d5';
const ALLOWED_TRUCK_TYPES = new Set([
  'tir', 'kamyon', 'kamyonet', 'dorser', 'flatbed', 'frigorifik', 'frigo',
  'tenteli', 'acik_kasa', 'container', 'lowbed', 'tanker', 'dry_van', 'panelvan',
]);

// Simple per-IP rate limiter (10 posts per hour per IP in this PM2 process)
const rateBuckets = new Map<string, { count: number; resetAt: number }>();
function checkRateLimit(ip: string): boolean {
  const now = Date.now();
  const bucket = rateBuckets.get(ip);
  if (!bucket || now > bucket.resetAt) {
    rateBuckets.set(ip, { count: 1, resetAt: now + 60 * 60 * 1000 });
    return true;
  }
  if (bucket.count >= 10) return false;
  bucket.count += 1;
  return true;
}

function getSupabaseAdmin() {
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const key = process.env.SUPABASE_SERVICE_ROLE_KEY;
  if (!url || !key) return null;
  return createClient(url, key, { auth: { persistSession: false } });
}

function hashDeviceToken(token: string): string {
  return crypto.createHash('sha256').update(token.trim()).digest('hex').slice(0, 16);
}

function normalizeCountry(input: string): string {
  const trimmed = (input || '').trim();
  if (!trimmed) return 'Turkey';
  const upper = trimmed.toUpperCase();
  if (upper.length === 2 && ISO2_TO_COUNTRY[upper]) {
    return ISO2_TO_COUNTRY[upper];
  }
  if (trimmed.toLowerCase() === 'türkiye' || trimmed.toLowerCase() === 'turkiye') return 'Turkey';
  if (trimmed.toLowerCase() === 'czechia') return 'Czech Republic';
  return trimmed;
}

/**
 * GET /api/mobile/loads?deviceToken=<token>
 * Returns active loads posted by this device so users can view and close their own listings.
 */
export async function GET(request: NextRequest) {
  const supabase = getSupabaseAdmin();
  if (!supabase) {
    return NextResponse.json({ error: 'Server misconfigured' }, { status: 500 });
  }
  const deviceToken = request.nextUrl.searchParams.get('deviceToken') || '';
  if (deviceToken.trim().length < 8) {
    return NextResponse.json({ loads: [] });
  }
  const tag = `dev:${hashDeviceToken(deviceToken)}`;
  const { data, error } = await supabase
    .from('loads')
    .select('id,title,description,origin_city,origin_country,destination_city,destination_country,weight_ton,price,required_truck_type,load_type,created_at,status')
    .contains('tags', [tag])
    .eq('status', 'active')
    .order('created_at', { ascending: false })
    .limit(50);

  if (error) {
    return NextResponse.json({ error: 'Failed to fetch listings' }, { status: 500 });
  }
  return NextResponse.json({ loads: data || [] });
}

/**
 * POST /api/mobile/loads
 * Publishes a commercial freight load or empty-truck availability listing from the Android app.
 */
export async function POST(request: NextRequest) {
  const supabase = getSupabaseAdmin();
  if (!supabase) {
    return NextResponse.json({ error: 'Server misconfigured' }, { status: 500 });
  }

  const ip = request.headers.get('x-forwarded-for')?.split(',')[0]?.trim() || 'unknown';
  if (!checkRateLimit(ip)) {
    return NextResponse.json({ error: 'Too many listings posted. Please try again later.' }, { status: 429 });
  }

  let body: Record<string, unknown>;
  try {
    body = await request.json();
  } catch {
    return NextResponse.json({ error: 'Invalid JSON body' }, { status: 400 });
  }

  const originCity = String(body.originCity || '').trim().slice(0, 80);
  const destinationCity = String(body.destinationCity || '').trim().slice(0, 80);
  const originCountry = normalizeCountry(String(body.originCountry || ''));
  const destinationCountry = normalizeCountry(String(body.destinationCountry || originCountry));
  const contact = String(body.contact || '').trim().slice(0, 120);
  const note = String(body.description || '').trim().slice(0, 800);
  const companyName = String(body.companyName || '').trim().slice(0, 80);
  const listingKind = body.listingKind === 'empty_truck' ? 'empty_truck' : 'freight_load';
  const deviceToken = String(body.deviceToken || '').trim();

  let truckType = String(body.truckType || 'tir').trim().toLowerCase();
  if (!ALLOWED_TRUCK_TYPES.has(truckType)) truckType = 'tir';

  let weightTon = Number(body.weightTon);
  if (!Number.isFinite(weightTon) || weightTon <= 0 || weightTon > 200) weightTon = 20;

  let price: number | null = null;
  if (body.price !== null && body.price !== undefined && String(body.price).trim() !== '') {
    const parsedPrice = Number(body.price);
    if (Number.isFinite(parsedPrice) && parsedPrice > 0 && parsedPrice <= 10_000_000) {
      price = Math.round(parsedPrice);
    }
  }

  if (originCity.length < 2 || destinationCity.length < 2 || contact.length < 5) {
    return NextResponse.json({ error: 'Origin, destination, and valid contact are required.' }, { status: 400 });
  }

  const digits = contact.replace(/\D/g, '');
  if (digits.length < 7 && !contact.includes('@')) {
    return NextResponse.json({ error: 'Please provide a valid phone number or email.' }, { status: 400 });
  }

  const prefix = listingKind === 'empty_truck' ? '[Boş Araç] ' : '';
  const title = `${prefix}${originCity} ➜ ${destinationCity}`;

  const descParts: string[] = [];
  if (companyName) descParts.push(`Firma Adı: ${companyName}`);
  descParts.push(`Telefon / İletişim: ${contact}`);
  if (note) descParts.push(note);
  const description = descParts.join('\n');

  const tags = [
    'mobile_user',
    listingKind,
    originCountry.toLowerCase().replace(/\s+/g, '-'),
    destinationCountry.toLowerCase().replace(/\s+/g, '-'),
  ];
  if (deviceToken.length >= 8) {
    tags.push(`dev:${hashDeviceToken(deviceToken)}`);
  }

  const { data, error } = await supabase
    .from('loads')
    .insert({
      title,
      shipper_id: DEFAULT_SHIPPER_ID,
      origin_city: originCity,
      origin_country: originCountry,
      destination_city: destinationCity,
      destination_country: destinationCountry,
      price,
      load_type: listingKind === 'empty_truck' ? 'empty_truck' : 'general',
      required_truck_type: truckType,
      weight_ton: weightTon,
      description,
      status: 'active',
      tags,
    })
    .select('id,status')
    .single();

  if (error || !data) {
    console.error('[api/mobile/loads] insert error:', error?.message);
    return NextResponse.json({ error: 'Could not save listing.' }, { status: 500 });
  }

  return NextResponse.json({ id: data.id, status: data.status }, { status: 201 });
}

/**
 * DELETE /api/mobile/loads?id=<uuid>&deviceToken=<token>
 * Marks a user's own listing as completed so it disappears from the active feed.
 */
export async function DELETE(request: NextRequest) {
  const supabase = getSupabaseAdmin();
  if (!supabase) {
    return NextResponse.json({ error: 'Server misconfigured' }, { status: 500 });
  }

  const id = request.nextUrl.searchParams.get('id') || '';
  const deviceToken = request.nextUrl.searchParams.get('deviceToken') || '';
  if (!id || deviceToken.trim().length < 8) {
    return NextResponse.json({ error: 'Missing id or deviceToken' }, { status: 400 });
  }

  const tag = `dev:${hashDeviceToken(deviceToken)}`;
  const { data: existing, error: fetchErr } = await supabase
    .from('loads')
    .select('id,tags')
    .eq('id', id)
    .maybeSingle();

  if (fetchErr || !existing || !Array.isArray(existing.tags) || !existing.tags.includes(tag)) {
    return NextResponse.json({ error: 'Listing not found or unauthorized' }, { status: 404 });
  }

  const { error: updateErr } = await supabase
    .from('loads')
    .update({ status: 'completed' })
    .eq('id', id);

  if (updateErr) {
    return NextResponse.json({ error: 'Failed to close listing' }, { status: 500 });
  }

  return NextResponse.json({ ok: true, id });
}
