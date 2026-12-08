// No bulk publishing: at most MAX_PER_DAY guides go live per day (UTC), counting every publisher.
const MAX_PER_DAY = 2;

async function remainingToday(supabase) {
  const start = new Date().toISOString().slice(0, 10) + 'T00:00:00Z';
  const { count, error } = await supabase
    .from('blog_posts')
    .select('id', { count: 'exact', head: true })
    .eq('language', 'en')
    .eq('published', true)
    .gte('created_at', start);
  if (error) throw new Error(`daily limit check failed, publishing nothing: ${error.message}`);
  return Math.max(0, MAX_PER_DAY - (count || 0));
}

module.exports = { MAX_PER_DAY, remainingToday };
