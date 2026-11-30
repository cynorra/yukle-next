import { createClient as createSupabase } from '@supabase/supabase-js';

/**
 * Cookie kullanmayan, auth bağlamı içermeyen Supabase client.
 * Public/anonim okuma için (sitemap, public ilan listeleri, blog, vb.) ideal.
 * Bu sayede sayfa SSG/ISR ile prerender edilebilir.
 *
 * NOT: Bu client RLS (Row Level Security) kurallarına anonim olarak tabi olur.
 * Yalnızca public okuma yapılabilir.
 */
export function createPublicClient() {
  return createSupabase(
    process.env.NEXT_PUBLIC_SUPABASE_URL!,
    process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!,
    { auth: { persistSession: false }, global: { fetch: fetchWithRetry } }
  );
}

// The database occasionally answers a read with a passing 5xx or drops the connection.
// Retry such a GET once; writes are never replayed.
async function fetchWithRetry(input: RequestInfo | URL, init?: RequestInit): Promise<Response> {
  const method = (init?.method || 'GET').toUpperCase();
  if (method !== 'GET' && method !== 'HEAD') return fetch(input, init);
  try {
    const res = await fetch(input, init);
    if (res.status < 500) return res;
  } catch (e) {
    if (init?.signal?.aborted) throw e;
  }
  await new Promise((resolve) => setTimeout(resolve, 500));
  return fetch(input, init);
}
