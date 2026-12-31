const fs = require('fs');
const path = require('path');
const https = require('https');
const { createClient } = require('@supabase/supabase-js');
const { submitToIndexNow, submitToBaidu, pingBaiduBlogPost } = require('./lib/indexnow');
const ArticleQuality = require('./lib/article-quality');
const FalsePrecision = require('./lib/false-precision');
const Grounding = require('./lib/source-grounding');
const Editorial = require('./lib/editorial-quality');

// Load env variables from .env.local
const envLocalPath = path.join(__dirname, '..', '.env.local');
if (fs.existsSync(envLocalPath)) {
  const envContent = fs.readFileSync(envLocalPath, 'utf8');
  envContent.split('\n').forEach(line => {
    const parts = line.split('=');
    if (parts.length >= 2) {
      const key = parts[0].trim();
      const val = parts.slice(1).join('=').trim();
      process.env[key] = val;
    }
  });
}

const supabaseUrl = process.env.NEXT_PUBLIC_SUPABASE_URL;
const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
const geminiApiKey = process.env.GEMINI_API_KEY;
// Separate key/provider for the per-language polish pass specifically — that
// step alone now makes ~54 calls/run (one per translated language), which
// would compete with the base-article/topic-bank generation for the same
// Gemini free-tier daily quota. Groq's free tier has a much higher daily
// request ceiling, so the polish pass runs there instead; base article
// generation and the topic bank stay on Gemini (2 calls/day tops, no
// pressure there).
const groqApiKey = process.env.GROQ_API_KEY;
// Cloudflare Workers AI credentials for the base-language translation step
// (see the comment by translateTextOnce for why this replaced Google
// Translate). Same Cloudflare account this site's Worker already runs on —
// API token needs "Workers AI: Read" permission, account ID is visible on
// any page of the Cloudflare dashboard. Deliberately NOT named CF_API_TOKEN/
// CF_ACCOUNT_ID — those are wrangler's own reserved (deprecated) auth env
// var names, and a local .env.local carrying them makes `wrangler deploy`
// silently authenticate with this narrowly-scoped AI token instead of the
// real login, failing with an opaque "Authentication error [code: 10000]".
const cfApiToken = process.env.CF_WORKERS_AI_TOKEN;
const cfAccountId = process.env.CF_WORKERS_AI_ACCOUNT_ID;
const defaultAuthorId = process.env.SCRAPER_SHIPPER_ID || '3c9d15c1-ce40-42c4-b5bc-f2de51a747d5';

// The prompts used to hardcode "2025" in title formulas, example keywords and
// the "relevant to 2025" rule, so once the calendar rolled over the model kept
// publishing "... in 2025" articles dated 2026. Everything year-related now
// derives from the run date, and the model is told the date explicitly (it has
// no clock of its own).
const NOW = new Date();
const CURRENT_YEAR = NOW.getUTCFullYear();
const TODAY_ISO = NOW.toISOString().slice(0, 10);
const STALE_YEAR_RE = /\b(20[12]\d)\b/g;

// Topic-bank rows (and older prompts' output) can still carry a previous year
// in the title/keyword. Bump 2023-(CURRENT_YEAR-1) to the current year for
// those pre-generated inputs only - never applied to finished article text,
// where an old year may be a legitimate historical reference.
function freshenYear(text) {
  if (!text) return text;
  return String(text).replace(STALE_YEAR_RE, (m, y) => {
    const n = Number(y);
    return n >= 2023 && n < CURRENT_YEAR ? String(CURRENT_YEAR) : m;
  });
}

// Shared block for every prompt that produces year-sensitive text.
const DATE_CONTEXT_BLOCK = `TODAY'S DATE: ${TODAY_ISO}. The current year is ${CURRENT_YEAR}.
- Write as of ${CURRENT_YEAR}. Never present ${CURRENT_YEAR - 1} or any earlier year as "now", "this year" or "current" - in titles, headings, slugs, meta text or body copy.
- Never put ANY year in a title, heading, slug or meta text (evergreen titles only). In the body, do not frame the article around the current year ("in ${CURRENT_YEAR}", "for ${CURRENT_YEAR}", "${CURRENT_YEAR} playbook"); write evergreen prose and use a year only for a real, dated fact.
- Your knowledge of the newest ${CURRENT_YEAR} figures may lag. Do not invent ${CURRENT_YEAR} statistics: describe the trend, use ranges, or cite a well-established earlier year plainly as past data ("in ${CURRENT_YEAR - 1}, ...").`;

if (!supabaseUrl || (!anonKey && !serviceKey)) {
  console.error('Supabase URL or Key is missing from .env.local!');
  process.exit(1);
}

const activeKey = serviceKey || anonKey;
const supabase = createClient(supabaseUrl, activeKey);

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function runWithConcurrency(tasks, concurrency) {
  const results = [];
  const executing = new Set();
  for (const task of tasks) {
    const p = Promise.resolve().then(() => task());
    results.push(p);
    executing.add(p);
    const clean = () => executing.delete(p);
    p.then(clean, clean);
    if (executing.size >= concurrency) {
      await Promise.race(executing);
    }
  }
  return Promise.all(results);
}

// 12 target audience profiles — each post targets one specific group
const audienceProfiles = [
  {
    name: 'Truck Drivers & Owner-Operators',
    searchIntent: 'practical income tips, route optimization, load finding, legal compliance, fuel savings',
    painPoints: 'empty return miles, rising fuel costs, finding quality loads, HOS regulations, unexpected maintenance costs',
    keywords: ['truck driver income', 'owner operator tips', 'find loads online', 'fuel efficiency trucking', 'load board tips', 'owner operator profit', 'trucking business tips']
  },
  {
    name: 'Freight Shippers & Logistics Managers',
    searchIntent: 'cost reduction, carrier vetting, shipment tracking, freight compliance, rate negotiation',
    painPoints: 'unpredictable shipping costs, unreliable carriers, freight damage claims, customs delays, supply chain visibility',
    keywords: ['reduce shipping costs', 'find reliable freight carriers', 'freight rate negotiation', 'logistics cost optimization', 'shipper best practices', 'freight carrier selection']
  },
  {
    name: 'E-commerce & Retail Businesses',
    searchIntent: 'fulfillment cost reduction, last-mile delivery optimization, returns management, carrier comparison',
    painPoints: 'high fulfillment costs squeezing margins, delivery delays causing refunds, holiday surge capacity, high return rates',
    keywords: ['ecommerce shipping solutions', 'last mile delivery optimization', 'reduce fulfillment costs', 'ecommerce logistics strategy', `shipping carrier comparison ${CURRENT_YEAR}`]
  },
  {
    name: 'Freight Brokers & Forwarders',
    searchIntent: 'market intelligence, carrier relationship building, margin optimization, fraud prevention, tech adoption',
    painPoints: 'rate volatility destroying margins, capacity shortages, double-brokering fraud, customer churn, carrier onboarding time',
    keywords: ['freight broker tips', `freight market rates ${CURRENT_YEAR}`, 'find carriers as broker', 'freight forwarding guide', 'broker carrier relationships', 'freight brokerage technology']
  },
  {
    name: 'Importers, Exporters & Manufacturers',
    searchIntent: 'customs navigation, international shipping optimization, trade compliance, supply chain resilience',
    painPoints: 'customs delays costing thousands, incorrect documentation fines, port congestion, supply chain disruptions, Incoterms confusion',
    keywords: ['international freight shipping guide', 'customs clearance tips', 'import export logistics', 'supply chain optimization manufacturing', 'Incoterms 2020 explained', 'cross-border freight']
  },
  {
    name: 'Small Business Owners & Startups',
    searchIntent: 'affordable shipping solutions, comparing freight options, scaling logistics without big budgets',
    painPoints: 'paying retail shipping rates with no volume discounts, no logistics expertise, unpredictable freight costs killing cash flow',
    keywords: ['small business shipping tips', 'affordable freight for small business', 'LTL shipping guide for beginners', 'shipping strategy for startups', 'freight marketplace benefits']
  },
  {
    name: 'Warehouse & Distribution Managers',
    searchIntent: 'operational efficiency, carrier performance management, dock scheduling, inventory accuracy, labor optimization',
    painPoints: 'warehouse bottlenecks, carrier no-shows disrupting operations, dock congestion, inventory discrepancies, rising labor costs',
    keywords: ['warehouse efficiency tips', 'distribution center optimization', 'carrier performance management', 'dock scheduling best practices', 'warehouse logistics KPIs']
  },
  {
    name: 'Fleet Managers & Transportation Directors',
    searchIntent: 'fleet cost reduction, driver management, compliance tracking, asset utilization, maintenance scheduling',
    painPoints: 'driver turnover, rising insurance premiums, compliance violations, fuel cost unpredictability, aging fleet maintenance costs',
    keywords: ['fleet management tips', 'reduce fleet operating costs', 'driver retention strategies', 'fleet compliance management', 'transportation KPIs', `fleet fuel management ${CURRENT_YEAR}`]
  },
  {
    name: 'Cold Chain & Refrigerated Cargo Specialists',
    searchIntent: 'temperature compliance, reefer carrier qualification, cold chain documentation, pharma logistics, food safety',
    painPoints: 'temperature excursions causing cargo loss, finding qualified reefer carriers, ATP certification requirements, fuel costs for refrigeration units',
    keywords: ['cold chain logistics guide', 'reefer transport best practices', 'temperature controlled shipping', 'cold chain compliance', 'refrigerated freight carriers', 'pharma cold chain requirements']
  },
  {
    name: 'Hazmat & Special Cargo Handlers',
    searchIntent: 'hazmat compliance, dangerous goods documentation, ADR regulations, special transport permits, certified carrier finding',
    painPoints: 'regulatory complexity across borders, finding ADR-certified carriers, documentation errors causing delays, liability exposure for violations',
    keywords: ['hazmat shipping regulations', 'dangerous goods transport guide', 'ADR compliance checklist', 'hazmat carrier qualification', 'special cargo transport permits', 'IATA dangerous goods']
  },
  {
    name: 'Agricultural & Bulk Commodity Shippers',
    searchIntent: 'harvest season logistics, grain transport, commodity freight rates, seasonal capacity planning, perishable cargo',
    painPoints: 'harvest season capacity shortage, weather-dependent scheduling, commodity price volatility, perishable cargo timing pressure',
    keywords: ['agricultural freight solutions', 'grain transport logistics', 'bulk commodity shipping rates', 'harvest logistics planning', 'agricultural supply chain', 'commodity freight broker']
  },
  {
    name: 'Construction & Infrastructure Project Logistics',
    searchIntent: 'heavy equipment transport, project site delivery, oversize load permits, just-in-time construction delivery',
    painPoints: 'permit complexity for oversized loads, project site access restrictions, tight delivery windows, equipment damage risk during transport',
    keywords: ['construction logistics management', 'heavy equipment transport guide', 'oversize load permits process', 'project freight solutions', 'construction material delivery', 'site logistics planning']
  }
];

// 60 highly specific topic clusters with detection keywords for smart rotation
const topicClusters = [
  { name: 'Diesel Fuel Cost & IFTA Tax Management', keywords: ['diesel', 'fuel cost', 'ifta', 'fuel surcharge', 'fuel card', 'mpg', 'fuel efficiency'] },
  { name: 'EV Trucks & Alternative Fuel Adoption', keywords: ['electric truck', 'ev truck', 'hydrogen', 'cng', 'alternative fuel', 'zero emission', 'charging'] },
  { name: 'Load Board Tactics & Spot Market Strategy', keywords: ['load board', 'spot market', 'spot rate', 'load finding', 'freight board', 'dat', 'truckstop'] },
  { name: 'Direct Shipper Relationships & Dedicated Lanes', keywords: ['direct shipper', 'dedicated lane', 'shipper relationship', 'contract freight', 'dedicated carrier'] },
  { name: 'Freight Rate Negotiation & Contract Pricing', keywords: ['rate negotiation', 'contract rate', 'rate per mile', 'pricing strategy', 'rate increase', 'carrier rate'] },
  { name: 'LTL Freight Optimization & Freight Class', keywords: ['ltl', 'less than truckload', 'freight class', 'nmfc', 'pallet', 'ltl rate', 'ltl carrier'] },
  { name: 'FTL Brokerage & Truckload Market', keywords: ['ftl', 'full truckload', 'truckload', 'dry van', 'flatbed broker', 'truckload rate', 'spot truckload'] },
  { name: 'Intermodal Freight & Rail-Truck Strategy', keywords: ['intermodal', 'rail freight', 'container', 'drayage', 'intermodal container', 'rail transport', 'double stack'] },
  { name: 'Drayage, Port & Terminal Operations', keywords: ['drayage', 'port logistics', 'port congestion', 'terminal', 'chassis', 'port fee', 'demurrage', 'detention'] },
  { name: 'Last-Mile Delivery & Urban Logistics', keywords: ['last mile', 'urban delivery', 'final mile', 'city logistics', 'delivery density', 'last-mile cost'] },
  { name: 'Reverse Logistics & Returns Management', keywords: ['reverse logistics', 'returns', 'return freight', 'product return', 'reverse supply chain', 'recall'] },
  { name: 'Cold Chain & Refrigerated Transport', keywords: ['cold chain', 'reefer', 'refrigerated', 'temperature controlled', 'frozen freight', 'atp certificate'] },
  { name: 'Hazmat & Dangerous Goods Compliance', keywords: ['hazmat', 'dangerous goods', 'adr', 'iata dgr', 'un number', 'hazardous material', 'placarding'] },
  { name: 'Oversized, Heavy Haul & Out-of-Gauge Cargo', keywords: ['oversized', 'heavy haul', 'oversize', 'wide load', 'out of gauge', 'superload', 'escort vehicle', 'overweight permit'] },
  { name: 'Automotive Logistics & Vehicle Transport', keywords: ['car hauler', 'auto transport', 'vehicle shipping', 'automotive logistics', 'car carrier', 'roll-on roll-off'] },
  { name: 'Pharmaceutical & Life Sciences Logistics', keywords: ['pharma logistics', 'gdp compliance', 'serialization', 'temperature-sensitive medicine', 'clinical trial', 'cold chain pharma'] },
  { name: 'Food & Beverage Supply Chain', keywords: ['food logistics', 'food safety', 'fsma', 'food grade trailer', 'perishable', 'fda food', 'grocery logistics'] },
  { name: 'Retail & FMCG Distribution', keywords: ['retail logistics', 'fmcg', 'consumer goods', 'retail distribution', 'store replenishment', 'cpg logistics'] },
  { name: 'E-commerce Fulfillment & Shipping Strategy', keywords: ['ecommerce shipping', 'fulfillment', 'dim weight', 'parcel', 'warehouse fulfillment', 'shopify shipping', 'amazon fba'] },
  { name: 'Agricultural, Grain & Bulk Commodity Transport', keywords: ['agricultural freight', 'grain transport', 'bulk commodity', 'harvest logistics', 'hopper', 'ag logistics'] },
  { name: 'Construction, Project Cargo & Site Logistics', keywords: ['construction logistics', 'project cargo', 'building materials', 'site delivery', 'crane', 'modular transport'] },
  { name: 'Oil, Gas & Energy Sector Logistics', keywords: ['oilfield logistics', 'energy freight', 'upstream logistics', 'pipeline', 'frac sand', 'crude oil transport'] },
  { name: 'Cross-Border US-Mexico Trucking', keywords: ['us mexico', 'cross border', 'laredo', 'el paso', 'mexican customs', 'nearshore mexico', 'maquiladora'] },
  { name: 'EU Road Freight, CMR & TIR Operations', keywords: ['cmr', 'tir', 'eu freight', 'european trucking', 'cabotage', 'euro 6', 'european road'] },
  { name: 'Turkey, Balkans & Central Asia Trade Routes', keywords: ['turkey logistics', 'silk road', 'central asia', 'trans caspian', 'middle corridor', 'baku', 'dozvola'] },
  { name: 'Import/Export Customs Brokerage & Documentation', keywords: ['customs broker', 'customs clearance', 'bill of lading', 'commercial invoice', 'bol', 'entry filing', 'importer of record'] },
  { name: 'Incoterms, Trade Finance & Letter of Credit', keywords: ['incoterms', 'letter of credit', 'trade finance', 'ex works', 'dap', 'fob', 'cif', 'incoterms 2020'] },
  { name: 'Port Congestion, Demurrage & Detention Costs', keywords: ['port congestion', 'demurrage', 'detention', 'free time', 'container dwell', 'chassis shortage'] },
  { name: 'HOS Rules, ELD Mandate & Driver Compliance', keywords: ['hos', 'eld', 'hours of service', 'log book', 'drive time', 'sleeper berth', '11 hour rule'] },
  { name: 'FMCSA Safety Ratings, CSA Scores & DOT Audits', keywords: ['fmcsa', 'csa score', 'dot audit', 'safety rating', 'sms score', 'satisfactory rating', 'carrier safety'] },
  { name: 'CDL Requirements, Endorsements & Driver Licensing', keywords: ['cdl', 'commercial driver license', 'hazmat endorsement', 'tanker endorsement', 'cdl test', 'cdl school'] },
  { name: 'Cargo Insurance, Claims & Freight Liability', keywords: ['cargo insurance', 'freight claim', 'cargo claim', 'released value', 'cargo coverage', 'insurance certificate'] },
  { name: 'Freight Contract Law, BOL Terms & Liability Limits', keywords: ['freight contract', 'liability limit', 'cargo loss', 'bill of lading terms', 'carrier liability', 'carmack amendment'] },
  { name: 'Truck Financing, Leasing & Purchase Strategy', keywords: ['truck financing', 'truck lease', 'equipment financing', 'semi truck loan', 'lease purchase', 'truck payment'] },
  { name: 'Truck Maintenance, Breakdowns & Preventive Schedules', keywords: ['truck maintenance', 'breakdown', 'pm schedule', 'oil change', 'dot inspection', 'repair cost', 'dot violation'] },
  { name: 'Tire Management, Tread Depth & Cost Optimization', keywords: ['tire', 'tread depth', 'retreads', 'tire blow out', 'tire cost', 'alignment', 'tire program'] },
  { name: 'Telematics, ELD & GPS Fleet Tracking Technology', keywords: ['telematics', 'gps tracking', 'fleet tracking', 'dash cam', 'eld device', 'asset tracking', 'geofencing'] },
  { name: 'TMS, Freight Software & Digital Operations', keywords: ['tms', 'transportation management system', 'freight software', 'dispatch software', 'carrier tms', 'shipper tms'] },
  { name: 'AI, Machine Learning & Predictive Freight Matching', keywords: ['ai freight', 'machine learning logistics', 'predictive analytics', 'dynamic pricing freight', 'ai dispatch', 'freight algorithm'] },
  { name: 'Blockchain, Visibility & Supply Chain Transparency', keywords: ['blockchain logistics', 'supply chain visibility', 'track and trace', 'freight visibility', 'digital twin', 'smart contract freight'] },
  { name: 'Warehouse Automation, Robotics & WMS', keywords: ['warehouse automation', 'robotics', 'wms', 'warehouse management', 'pick and pack', 'conveyor', 'automated warehouse'] },
  { name: 'Dock Scheduling, Appointment Systems & Yard Management', keywords: ['dock scheduling', 'appointment system', 'yard management', 'dock door', 'lumper', 'live unload', 'drop and hook'] },
  { name: 'Driver Recruitment, Retention & Compensation Structures', keywords: ['driver recruitment', 'driver retention', 'driver pay', 'driver shortage', 'sign on bonus', 'driver turnover'] },
  { name: 'Dispatch Operations, Load Planning & Efficiency', keywords: ['dispatcher', 'dispatch', 'load planning', 'freight dispatch', 'trip planning', 'relay trucking'] },
  { name: 'Freight Brokerage Startup, MC Authority & Licensing', keywords: ['freight broker license', 'mc number', 'broker authority', 'surety bond', 'broker startup', 'broker registration'] },
  { name: 'Carrier Sales, Business Development & Shipper Prospecting', keywords: ['carrier sales', 'shipper prospecting', 'freight sales', 'logistics sales', 'bid rfp', 'freight tender'] },
  { name: 'Freight Factoring, Cash Flow & Invoice Financing', keywords: ['freight factoring', 'factoring company', 'invoice factoring', 'cash flow trucking', 'quick pay', 'factoring rate'] },
  { name: 'Cargo Security, Seals & Anti-Theft Technology', keywords: ['cargo theft', 'cargo security', 'seal', 'trailer theft', 'gps anti-theft', 'secure parking', 'cargo theft hotspot'] },
  { name: 'Freight Fraud, Identity Theft & Double-Brokering', keywords: ['freight fraud', 'double brokering', 'carrier identity theft', 'fictitious pickup', 'fraud prevention freight', 'vetting fraud'] },
  { name: 'Peak Season Planning, Holiday Surge & Capacity Management', keywords: ['peak season', 'holiday freight', 'q4 logistics', 'capacity crunch', 'black friday logistics', 'surge capacity'] },
  { name: 'Nearshoring, Reshoring & Supply Chain Localization', keywords: ['nearshoring', 'reshoring', 'supply chain localization', 'friend shoring', 'china plus one', 'supply chain diversification'] },
  { name: 'Carbon Emissions, ESG Reporting & Green Freight', keywords: ['carbon emissions', 'esg logistics', 'green freight', 'scope 3 emissions', 'carbon neutral shipping', 'sustainability report'] },
  { name: 'Autonomous Trucks, Platooning & Future of Trucking', keywords: ['autonomous truck', 'self driving truck', 'platooning', 'level 4 trucking', 'waymo trucks', 'automated driving'] },
  { name: 'Drone Delivery, Micro-Fulfillment & Urban Innovation', keywords: ['drone delivery', 'micro fulfillment', 'urban consolidation', 'delivery robot', 'instant delivery', 'dark store'] },
  { name: 'Small Business Freight Strategy & Cost Reduction', keywords: ['small business shipping', 'small business freight', 'startup logistics', 'solo shipper', 'low volume freight'] },
  { name: 'Freight Market Intelligence, Rate Forecasting & Cycles', keywords: ['freight market', 'rate forecast', 'freight cycle', 'market intelligence', 'capacity forecast', 'rate index', 'freight recession'] },
  { name: 'Lumper Services, Driver Assist & Unloading Costs', keywords: ['lumper', 'driver assist', 'unloading fee', 'loading labor', 'lumper service', 'detention pay', 'unload time'] },
  { name: 'Permit Management, Overweight Loads & State Regulations', keywords: ['overweight permit', 'trip permit', 'state permit', 'superload permit', 'permit routing', 'axle weight', 'bridge law'] },
  { name: 'Owner-Operator vs Company Driver: Financial Comparison', keywords: ['owner operator vs company driver', 'independent contractor trucking', 'lease operator', 'w2 vs 1099 driver', 'company driver income'] },
];

// 7 content formats rotate to prevent structural repetition
const contentFormats = [
  { type: 'Ultimate Guide', minWords: 2500, description: 'Comprehensive A-to-Z reference covering all critical aspects of the topic with expert depth' },
  { type: 'Step-by-Step Tutorial', minWords: 1800, description: 'Numbered actionable steps the reader can immediately implement to solve a specific problem' },
  { type: 'Comparison & Decision Guide', minWords: 2000, description: 'Side-by-side comparison of options, tools, or strategies with clear, opinionated recommendations' },
  { type: 'Data-Driven Industry Analysis', minWords: 2000, description: 'Statistics-heavy trend analysis with sourced data, benchmarks, and expert interpretation' },
  { type: 'Actionable Checklist & Audit', minWords: 1600, description: 'Checklist format where each item has a clear explanation and consequence for not following it' },
  { type: 'Cost & ROI Breakdown', minWords: 1800, description: 'Financial analysis with real cost figures, ROI calculations, and a decision framework' },
  { type: 'Problem Diagnosis & Fix Playbook', minWords: 1800, description: 'Diagnoses root causes of a common costly problem then provides specific, step-by-step solutions' }
];

// High-quality fallback articles (only used when Gemini API is completely unavailable)
const fallbackArticles = [
  {
    title: '7 Proven Strategies Owner-Operators Use to Reduce Empty Miles and Improve Revenue',
    slug: 'owner-operators-eliminate-empty-miles-maximize-revenue',
    excerpt: 'Empty miles are silently destroying owner-operator profits — costing the average driver over $15,000 per year. Discover the exact strategies top-earning owner-operators use to keep their trucks loaded and their income growing.',
    content: `<h2>The Empty Mile Problem Is Bigger Than You Think</h2>
<p>The average owner-operator drives <strong>15-20% of their total miles empty</strong> — that's one in every five miles generating zero revenue while burning fuel, adding wear, and eating into your bottom line. For a driver running 120,000 miles per year at $0.65 per mile in operating costs, that's over <strong>$15,600 lost annually to deadhead miles</strong>. The good news? The top earners have cracked the code on minimizing this waste.</p>

<h2>1. Master the Art of Strategic Load Pairing</h2>
<p>Before you accept any load, ask yourself: "What load will I pick up for the return trip?" Top earners plan 2-3 loads ahead, not just the next one. Use digital freight platforms to search for available loads at your destination <em>before</em> committing to a current pickup.</p>
<ul>
  <li><strong>Check backhaul availability</strong> at your delivery destination before accepting the outbound load</li>
  <li><strong>Prioritize triangular routes</strong> — A to B to C back to A — over simple round trips</li>
  <li><strong>Build shipper relationships in key cities</strong> where you frequently deliver to help secure return freight</li>
</ul>

<h2>2. Use Real-Time Load Boards to Your Advantage</h2>
<p>Digital freight marketplaces have transformed how owner-operators find loads. Load boards show rates and lanes in real time, so you can sanity-check an offer instead of guessing whether you're being lowballed. Drivers using digital platforms commonly report noticeably fewer empty miles compared to those relying solely on dispatchers or phone calls.</p>
<blockquote>Carriers who actively use digital freight-matching platforms consistently report meaningfully fewer deadhead miles within their first few months, according to industry observation — though results vary by lane and equipment type.</blockquote>

<h2>3. Build a Portfolio of Direct Shipper Relationships</h2>
<p>The highest-earning owner-operators have 3-5 direct shipper accounts that provide consistent freight on their preferred lanes. Use load boards to find these shippers first, deliver exceptional service, then approach them directly about dedicated lane agreements. A single dedicated shipper relationship can fill 40-60% of your schedule reliably.</p>

<h2>4. Optimize Your Home Base Location</h2>
<p>Where you park your truck between loads matters more than most drivers realize. If your home base is in a freight-deficit area, you're starting every week with an empty outbound run. Analyze your load history and consider whether repositioning to a freight-dense area — even temporarily — could significantly improve your loaded mile percentage.</p>

<h2>5. Rate Yourself Strategically on Digital Platforms</h2>
<p>High driver ratings on freight platforms unlock access to premium loads that lower-rated carriers can't see. Shippers pay <strong>8-15% premiums</strong> for carriers with consistently high ratings. Treat every delivery as an audition for your best future loads — communicate proactively, deliver on time, and protect your cargo meticulously.</p>

<h2>6. Leverage Seasonal Freight Patterns</h2>
<p>Freight demand is highly seasonal and geographic. Agricultural harvests, retail holiday surges, and construction season all create predictable demand spikes in specific lanes. Map your historical empty miles against seasonal freight calendars and proactively position yourself in high-demand areas before the rush, when rates are highest and competition is lowest.</p>

<h2>7. Track Your Cost-Per-Mile Obsessively</h2>
<p>You can't optimize what you don't measure. Owner-operators who track their cost-per-mile weekly — not monthly — make faster decisions about which loads to accept and which to walk away from. A load that looks good at $2.20/mile might actually lose money if your operating cost in that lane is $2.35/mile.</p>

<h2>Key Takeaways</h2>
<ul>
  <li>Plan return loads before accepting outbound freight to reduce reactive deadheading</li>
  <li>Digital freight platforms help active users cut empty miles noticeably compared to phone/dispatcher-only booking</li>
  <li>3-5 direct shipper relationships can fill 40-60% of your schedule reliably</li>
  <li>High platform ratings unlock premium-rate loads unavailable to lower-rated carriers</li>
  <li>Seasonal freight positioning can dramatically increase your loaded mile percentage</li>
  <li>Track cost-per-mile weekly to make faster, more profitable load decisions</li>
</ul>

<h2>Frequently Asked Questions</h2>
<h3>How do I find backhaul loads when I'm far from my home base?</h3>
<p>Use a digital freight marketplace to search loads within 50-75 miles of your delivery location. The broader your search radius, the more options you'll find. Filter by weight, equipment type, and rate-per-mile to identify the best available backhaul quickly.</p>

<h3>What is a good empty mile percentage for an owner-operator?</h3>
<p>Top-performing owner-operators achieve 8-12% empty mile rates. The industry average is 15-20%. Anything above 20% should be a red flag that your load-finding strategy needs to change immediately.</p>

<h3>Is it worth repositioning my truck to a different market to find loads?</h3>
<p>If you can reposition for under 200 miles and the target market offers rates that are 15%+ higher on your preferred lanes, repositioning almost always pays off within 1-2 loads.</p>

<h3>How long does it take to get approved on a digital freight platform?</h3>
<p>Most reputable platforms complete carrier verification — including MC/DOT check, insurance verification, and background screening — within 24-72 hours. Have your insurance certificate and operating authority documents ready to accelerate the process.</p>

<h2>Start Eliminating Empty Miles Today</h2>
<p>Empty miles are one of the few costs an owner-operator can shrink through planning alone: line up the return load before you accept the outbound one, track your loaded-mile percentage every week, and treat every deadhead leg as money you are choosing to spend. Start with one lane, measure it for a month, and adjust from there.</p>`,
    meta_title: 'Reduce Empty Miles: 7 Owner-Operator Strategies',
    meta_description: 'Empty miles cost owner-operators $15,000+ per year. Discover 7 proven strategies to maximize loaded miles and boost revenue with digital freight platforms.'
  },
  {
    title: 'The Complete Freight Cost Reduction Playbook for E-commerce Businesses',
    // Published copies of this canned article carried "in 2025" in the title;
    // they still count toward its reuse cap (see pickFallbackArticle).
    legacyTitles: ['The Complete Freight Cost Reduction Playbook for E-commerce Businesses in 2025'],
    slug: 'freight-cost-reduction-playbook-ecommerce',
    excerpt: 'Shipping costs are now the #1 margin killer for e-commerce businesses, averaging 12-18% of revenue. This complete playbook reveals the exact strategies top online retailers use to cut freight spending by up to 35% without sacrificing delivery speed.',
    content: `<h2>Why Shipping Costs Are Destroying E-commerce Margins</h2>
<p>For many online sellers, shipping costs represent <strong>roughly 12-18% of total revenue</strong> for the average e-commerce business — and that number has climbed every year since 2020. Meanwhile, customer expectations for free or next-day delivery have never been higher. The e-commerce brands winning this battle aren't just negotiating better carrier rates — they're fundamentally rethinking how they approach freight from the ground up.</p>

<h2>Step 1: Audit Your Shipping Spend Before Optimizing Anything</h2>
<p>Most e-commerce businesses have no idea where their shipping money is actually going. Before making any changes, pull 90 days of shipping invoices and break down costs by: carrier, service level (ground vs. express), destination zone, package weight class, and surcharge category. You'll typically find <strong>2-3 areas where you're massively overpaying</strong>.</p>
<ul>
  <li><strong>Zone analysis:</strong> Are you shipping Zone 7-8 packages from a single warehouse? Distributed inventory could save 20-30%</li>
  <li><strong>Surcharge creep:</strong> Residential delivery, fuel, and peak surcharges can add 30-40% to base rates</li>
  <li><strong>DIM weight traps:</strong> Large, lightweight packages are often charged at dimensional weight — packaging optimization alone can save 15-20%</li>
  <li><strong>Service level mismatch:</strong> If customers aren't paying for express, are you defaulting to it? Audit your default service selections</li>
</ul>

<h2>Step 2: Negotiate Carrier Contracts Like a Fortune 500 Company</h2>
<p>Most small and mid-size e-commerce businesses accept the rates carriers offer without negotiating. This is a costly mistake. Even businesses shipping 50-100 packages per day have negotiating leverage — carriers want your volume. Key negotiation points include: base rate discounts, minimum charge reductions, residential surcharge caps, and fuel surcharge table adjustments.</p>
<blockquote>E-commerce brands that renegotiate carrier contracts annually rather than accepting auto-renewed rates typically unlock meaningful savings — parcel-spend consultants regularly find double-digit percentage gaps between renegotiated and stale contract rates.</blockquote>

<h2>Step 3: Build a Multi-Carrier Strategy</h2>
<p>Single-carrier dependency is one of the most expensive mistakes in e-commerce logistics. Using 3-5 carriers and dynamically routing based on zone performance, service type, and current rates can reduce your blended cost-per-shipment by <strong>15-25%</strong>. Regional carriers like OnTrac, LSO, and Spee-Dee often beat national carriers by 20-40% on specific zones.</p>

<h2>Step 4: Use LTL Freight for B2B and Larger Shipments</h2>
<p>If your business ships to retailers, distributors, or fulfillment centers, you should be using LTL (Less-than-Truckload) freight instead of parcel carriers for shipments over 150 lbs. LTL freight is typically <strong>40-65% cheaper per pound</strong> than parcel for heavier shipments. Use a freight marketplace to instantly compare LTL rates from multiple carriers rather than calling brokers.</p>

<h2>Step 5: Optimize Your Packaging for DIM Weight Savings</h2>
<p>Dimensional weight pricing means that large, lightweight boxes cost you based on their size, not their actual weight. Conduct a packaging audit: for every product category, find the smallest box that safely protects the item. Businesses that complete packaging optimization projects typically see <strong>12-18% reductions in their parcel shipping costs</strong> immediately — with no carrier negotiations required.</p>

<h2>Step 6: Distribute Your Inventory Closer to Customers</h2>
<p>Every shipping zone you can eliminate from a typical shipment saves money. If 60% of your customers are on the East Coast but you ship from a single West Coast warehouse, you're paying Zone 7-8 rates for the majority of your orders. Adding a second fulfillment location — even a 3PL — can reduce your average shipping cost by <strong>20-35%</strong> while also improving delivery speed.</p>

<h2>The Bottom Line</h2>
<ul>
  <li>Audit 90 days of shipping data before making any changes — find your biggest waste areas first</li>
  <li>Negotiate carrier contracts annually — even 50 packages/day gives you leverage</li>
  <li>Use 3-5 carriers and dynamically route to cut blended cost-per-shipment by 15-25%</li>
  <li>LTL freight saves 40-65% over parcel for shipments above 150 lbs</li>
  <li>Packaging optimization alone can deliver 12-18% savings with no carrier negotiations</li>
  <li>A second fulfillment location reduces average shipping cost by 20-35% for businesses with distributed customers</li>
</ul>

<h2>Frequently Asked Questions About E-commerce Freight Costs</h2>
<h3>What is DIM weight and how does it affect my shipping costs?</h3>
<p>Dimensional weight (DIM weight) is a pricing method where carriers charge based on package volume rather than actual weight when the package is large but light. The formula is: (length × width × height) ÷ DIM divisor. Using right-sized packaging eliminates this surcharge and can generate immediate savings.</p>

<h3>When should I use LTL freight instead of parcel carriers?</h3>
<p>Generally, shipments over 150 lbs or that require full pallet shipping are cheaper via LTL freight than parcel carriers. For B2B shipments to warehouses or retailers, LTL is almost always the right choice. Use a freight marketplace to compare LTL rates instantly before every large shipment.</p>

<h3>How do I qualify for volume discounts with parcel carriers?</h3>
<p>Volume discounts are primarily negotiated, not automatically applied. Contact your carrier's account management team when you're consistently shipping 50+ packages per day, or use a third-party shipping consultant who negotiates on your behalf and typically shares a portion of the savings.</p>

<h3>Is it worth switching to a freight marketplace for my e-commerce shipping?</h3>
<p>For businesses shipping palletized freight or large/heavy items, comparing quotes from several carriers or a freight marketplace usually beats a single fixed contract, because LTL and FTL rates move with lane and season. The effort typically pays off for any business shipping more than 5-10 freight shipments per month.</p>

<h2>Transform Your E-commerce Shipping Economics</h2>
<p>Start with the audit: 90 days of invoices, broken down by carrier, zone, weight class and surcharge. Fix the biggest leak first, re-quote your heaviest lanes, and re-run the numbers each quarter so savings don't quietly erode.</p>`,
    meta_title: 'E-commerce Freight Cost Reduction Playbook',
    meta_description: 'Cut e-commerce shipping costs by up to 35%. Complete playbook: carrier negotiation, LTL freight, DIM weight optimization, and multi-carrier strategy.'
  },
  {
    title: 'International Road Freight Documentation Masterclass: CMR, TIR Carnet, and Customs Compliance',
    slug: 'international-road-freight-documentation-cmr-tir-customs-masterclass',
    excerpt: 'A single documentation error in international road freight can cost $3,000+ in delays, fines, and demurrage. This masterclass covers every document you need to cross borders without disruption.',
    content: `<h2>Why Documentation Is the #1 Cause of Border Delays in International Freight</h2>
<p>Documentation errors are one of the most common causes of border delays in international freight, and a delay commonly costs carriers and shippers somewhere in the $1,200-$4,500 range per incident when you factor in demurrage, driver waiting time, expedite fees, and potential cargo spoilage. Getting documentation right is not bureaucratic box-ticking — it is direct profit protection for every party in the supply chain.</p>

<h2>The CMR Consignment Note: Your Most Important Document</h2>
<p>The CMR (Convention on the Contract for the International Carriage of Goods by Road) is the legal backbone of every international road freight shipment. It establishes the contract between shipper, carrier, and consignee, defines liability, and proves the condition of goods at pickup. Always complete it in triplicate: one original for the shipper, one for the consignee, and one that travels with the cargo.</p>
<h3>Critical CMR Fields That Get Missed</h3>
<ul>
  <li><strong>Box 1 (Sender):</strong> Must match exactly with customs export declarations</li>
  <li><strong>Box 13 (Loading instructions):</strong> Missing temperature requirements for reefer cargo cause compliance failures at borders</li>
  <li><strong>Box 21 (Date of takeover):</strong> Must match the actual pickup date — discrepancies trigger customs holds</li>
  <li><strong>Box 23 (Carrier signature):</strong> Often forgotten in rush pickups — without it the CMR is legally void</li>
</ul>
<blockquote>Incomplete or inconsistent CMR notes are one of the most common causes of documentation-related freight delays at EU external borders, according to customs brokers who process these shipments daily.</blockquote>

<h2>TIR Carnet: The Fast-Track System for Multi-Border Transit</h2>
<p>The TIR (Transports Internationaux Routiers) Carnet is a customs document that allows sealed vehicles to cross multiple international borders with minimal inspection. With <strong>77 member countries</strong> including all EU states, Turkey, Russia, and Central Asian nations, TIR is the most efficient system for transcontinental road freight.</p>
<h3>How TIR Carnet Works in Practice</h3>
<p>The TIR Carnet is a booklet of vouchers — at each border, customs tears out one voucher and retains it, providing a customs chain without requiring bond deposits at each country. This eliminates the need to pay customs duties at transit countries, dramatically reducing crossing times from hours to minutes at participating borders.</p>
<h3>Who Issues TIR Carnets?</h3>
<p>TIR Carnets are issued by national transport associations affiliated with the IRU (International Road Transport Union). In Turkey, this is UND; in Russia, ASMAP; in Germany, BGL. Application processing typically takes <strong>2-5 business days</strong>. Rush processing is available in most countries for an additional fee.</p>

<h2>Dozvola (Transit Permits): The Scarce Resource Every International Carrier Needs</h2>
<p>Transit permits (called "dozvola" in many Eastern European and Central Asian countries) authorize foreign-registered trucks to operate within or transit through a country. They are issued in <strong>strictly limited bilateral quantities</strong> annually — and running out means your trucks are legally grounded until next year's allocation. Permit management is a critical operational function, not an afterthought.</p>
<ul>
  <li>Track permit consumption monthly against projected annual utilization</li>
  <li>Apply for next year's permit allocation in Q3 — not Q4 when shortages become obvious</li>
  <li>Maintain a buffer of 15-20% above projected needs for unexpected demand spikes</li>
  <li>Monitor bilateral trade agreements — new allocations are sometimes released mid-year</li>
</ul>

<h2>e-CMR: The Digital Future of Freight Documentation</h2>
<p>The electronic CMR (e-CMR) is legally valid in <strong>over 30 countries</strong> under the additional protocol to the CMR Convention. e-CMR eliminates paper handling, reduces errors, enables real-time document sharing, and creates an immutable digital audit trail. Countries that currently accept e-CMR include all EU member states, Switzerland, Norway, and several Central Asian nations.</p>

<h2>What This Means for Your Operations</h2>
<ul>
  <li>Documentation errors are one of the most common causes of international shipment delays — commonly costing $1,200-$4,500 per incident</li>
  <li>CMR must be completed in triplicate — missing signatures or dates make it legally void</li>
  <li>TIR Carnet allows multi-border transit in 77 countries with minimal inspection</li>
  <li>Dozvola permits are allocated in limited quantities — apply for next year's allocation in Q3</li>
  <li>e-CMR is legally valid in 30+ countries and eliminates paper handling errors</li>
  <li>Cross-reference all documents before departure — discrepancies between CMR and customs declarations are the most common delay trigger</li>
</ul>

<h2>CMR & TIR Carnet FAQ</h2>
<h3>What happens if I lose the CMR during transport?</h3>
<p>Contact the shipper immediately to issue a replacement. Without a valid CMR, you cannot prove delivery conditions, and the consignee may legally refuse the load or dispute damage liability. Some carriers mitigate this risk by using e-CMR, which creates a permanent digital record.</p>

<h3>Can I use the same TIR Carnet for multiple journeys?</h3>
<p>No. Each TIR Carnet is valid for a single journey and expires once the final customs office discharges it. However, a carnet booklet contains multiple voucher sets, so it covers all border crossings within that single journey.</p>

<h3>What documents do I need for EU-Turkey road freight?</h3>
<p>You'll need: CMR consignment note, TIR Carnet (or T1 transit document for EU transit), commercial invoice, packing list, EUR.1 or ATR movement certificate (for preferential tariff treatment), and a Dozvola if performing cabotage. Phytosanitary certificates are required for agricultural products.</p>

<h3>How do I check if my destination country accepts e-CMR?</h3>
<p>The IRU (International Road Transport Union) maintains an updated list of e-CMR ratifying countries at their official website. Always verify before your first e-CMR shipment to a new country, as ratification status can change.</p>

<h2>Simplify Your International Freight Operations</h2>
<p>Border delays are mostly preventable paperwork problems. Build a per-corridor checklist (CMR, TIR carnet, permits, customs declarations), verify every document before the truck leaves, and keep digital copies with the driver so a single missing page never grounds a load.</p>`,
    meta_title: 'International Freight Docs: CMR, TIR & Customs Guide',
    meta_description: 'Avoid $3,000+ border delays with expert CMR, TIR Carnet, Dozvola, and customs compliance guidance for international road freight carriers.'
  }
];

const blogLanguagesMapping = {
  'English': 'en', 'Turkish': 'tr', 'German': 'de', 'French': 'fr',
  'Spanish': 'es', 'Portuguese': 'pt', 'Italian': 'it', 'Dutch': 'nl',
  'Polish': 'pl', 'Russian': 'ru', 'Ukrainian': 'uk', 'Chinese': 'zh',
  'Japanese': 'ja', 'Hindi': 'hi', 'Arabic': 'ar', 'Persian': 'fa',
  'Korean': 'ko', 'Vietnamese': 'vi', 'Indonesian': 'id', 'Bengali': 'bn',
  'Urdu': 'ur', 'Thai': 'th', 'Malay': 'ms', 'Tagalog': 'tl',
  'Romanian': 'ro', 'Swedish': 'sv', 'Czech': 'cs', 'Hungarian': 'hu',
  'Greek': 'el', 'Azerbaijani': 'az', 'Kazakh': 'kk', 'Hebrew': 'he',
  'Bulgarian': 'bg', 'Croatian': 'hr', 'Serbian': 'sr', 'Slovak': 'sk',
  'Danish': 'da', 'Finnish': 'fi', 'Norwegian': 'no', 'Uzbek': 'uz',
  'Tamil': 'ta', 'Marathi': 'mr', 'Georgian': 'ka', 'Lithuanian': 'lt',
  'Latvian': 'lv', 'Estonian': 'et', 'Slovenian': 'sl',
  'Kannada': 'kn', 'Punjabi': 'pa', 'Gujarati': 'gu',
  'Malayalam': 'ml', 'Swahili': 'sw', 'Nepali': 'ne', 'Sinhala': 'si'
};

const coverImages = [
  'https://images.unsplash.com/photo-1601584115197-04ecc0da31d7?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1586528116311-ad8dd3c8310d?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1516576885502-d4c30954e73b?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1578575437130-527eed3abbec?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1506015391300-4802dc74de2e?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1519003722824-192514ad9360?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1606185540834-d6e40b208b45?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1620052581237-5d36667be337?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1533900298318-6b8da08a523e?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1565793298595-6a879b1d9492?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1616401784845-180882ba9ba8?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1494412574643-ff11b0a5c1c3?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1508974239320-0a029497e820?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1580674684081-7617fbf3d745?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1594514336792-b2d28565a044?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1626224583764-f87db24ac4ea?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1549194388-f61be84a6e9e?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1551524559-8af4e6624178?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1585713181935-d5f622cc2415?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1618042164219-62c820f10723?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1569003339405-ea396a5a8a90?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1522071820081-009f0129c71c?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1454165804606-c3d57bc86b40?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1512758017271-d7b84c2113f1?auto=format&fit=crop&q=80&w=800',
  'https://images.unsplash.com/photo-1607082348824-0a96f2a4b9da?auto=format&fit=crop&q=80&w=800'
];

// Maps each topic cluster to relevant Flickr/loremflickr search keywords
const CLUSTER_IMAGE_KEYWORDS = {
  'Diesel Fuel Cost & IFTA Tax Management': ['diesel,fuel,pump', 'truck,gas,station', 'fuel,tanker'],
  'EV Trucks & Alternative Fuel Adoption': ['electric,truck', 'charging,station,vehicle', 'green,transport'],
  'Load Board Tactics & Spot Market Strategy': ['truck,dispatch', 'freight,logistics,office', 'trucking,business'],
  'Direct Shipper Relationships & Dedicated Lanes': ['handshake,business', 'shipping,contract', 'freight,partner'],
  'Freight Rate Negotiation & Contract Pricing': ['business,negotiation', 'contract,signing', 'freight,pricing'],
  'LTL Freight Optimization & Freight Class': ['pallet,warehouse', 'freight,forklift', 'loading,dock'],
  'FTL Brokerage & Truckload Market': ['semi,truck,highway', 'trucking,road', 'truck,driver,highway'],
  'Intermodal Freight & Rail-Truck Strategy': ['freight,train,container', 'intermodal,rail', 'container,rail,yard'],
  'Drayage, Port & Terminal Operations': ['container,port,ship', 'cargo,terminal', 'port,crane,container'],
  'Last-Mile Delivery & Urban Logistics': ['delivery,van,city', 'package,delivery,urban', 'courier,bicycle,city'],
  'Reverse Logistics & Returns Management': ['warehouse,returns', 'package,return', 'reverse,logistics'],
  'Cold Chain & Refrigerated Transport': ['refrigerated,truck', 'cold,storage,warehouse', 'temperature,control,food'],
  'Hazmat & Dangerous Goods Compliance': ['chemical,plant,industrial', 'hazmat,warning', 'industrial,safety'],
  'Oversized, Heavy Haul & Out-of-Gauge Cargo': ['heavy,machinery,transport', 'oversized,load,truck', 'crane,lifting,industry'],
  'Automotive Logistics & Vehicle Transport': ['car,carrier,truck', 'auto,transport,vehicles', 'vehicle,shipping'],
  'Pharmaceutical & Life Sciences Logistics': ['pharmaceutical,laboratory', 'medicine,cold,storage', 'pharma,supply,chain'],
  'Food & Beverage Supply Chain': ['food,production,factory', 'food,supply,chain', 'beverage,warehouse'],
  'Retail & FMCG Distribution': ['retail,warehouse,shelves', 'distribution,center', 'consumer,goods,logistics'],
  'E-commerce Fulfillment & Shipping Strategy': ['fulfillment,center,packages', 'ecommerce,warehouse', 'online,shopping,delivery'],
  'Agricultural, Grain & Bulk Commodity Transport': ['grain,harvest,truck', 'agricultural,transport', 'bulk,commodity,silo'],
  'Construction, Project Cargo & Site Logistics': ['construction,site,crane', 'building,materials,truck', 'project,cargo,lifting'],
  'Oil, Gas & Energy Sector Logistics': ['oil,refinery,pipeline', 'energy,industrial,plant', 'oilfield,truck'],
  'Cross-Border US-Mexico Trucking': ['border,crossing,truck', 'international,freight,border', 'highway,border'],
  'EU Road Freight, CMR & TIR Operations': ['european,highway,truck', 'europe,logistics,road', 'truck,motorway,europe'],
  'Turkey, Balkans & Central Asia Trade Routes': ['silk,road,transport', 'asia,freight,road', 'cross,country,truck'],
  'Import/Export Customs Brokerage & Documentation': ['customs,port,documentation', 'import,export,paperwork', 'shipping,documents'],
  'Incoterms, Trade Finance & Letter of Credit': ['trade,finance,business', 'international,trade,document', 'shipping,contract,finance'],
  'Port Congestion, Demurrage & Detention Costs': ['container,ship,port,congestion', 'cargo,ship,waiting', 'busy,container,terminal'],
  'HOS Rules, ELD Mandate & Driver Compliance': ['truck,driver,cab', 'driver,logbook,eld', 'trucker,rest,stop'],
  'FMCSA Safety Ratings, CSA Scores & DOT Audits': ['truck,safety,inspection', 'dot,compliance,truck', 'fleet,safety'],
  'CDL Requirements, Endorsements & Driver Licensing': ['truck,driver,license', 'cdl,training', 'commercial,driver,training'],
  'Cargo Insurance, Claims & Freight Liability': ['cargo,insurance,protection', 'freight,damage,claim', 'insurance,logistics'],
  'Freight Contract Law, BOL Terms & Liability Limits': ['freight,contract,legal', 'bill,lading,document', 'legal,shipping'],
  'Owner-Operator Business Finance & Tax Strategy': ['small,business,finance', 'truck,owner,operator', 'self,employed,finance'],
  'Truck Financing, Leasing & Purchase Strategy': ['truck,dealership', 'commercial,vehicle,financing', 'new,truck,semi'],
  'Truck Maintenance, Breakdowns & Preventive Schedules': ['truck,mechanic,repair', 'semi,truck,maintenance', 'diesel,engine,repair'],
  'Tire Management, Tread Depth & Cost Optimization': ['truck,tire,wheel', 'tire,inspection', 'commercial,vehicle,tire'],
  'Telematics, ELD & GPS Fleet Tracking Technology': ['gps,fleet,tracking', 'vehicle,telematics,dashboard', 'fleet,management,technology'],
  'TMS, Freight Software & Digital Operations': ['logistics,software,screen', 'freight,technology,office', 'supply,chain,software'],
  'AI, Machine Learning & Predictive Freight Matching': ['artificial,intelligence,data', 'machine,learning,technology', 'digital,logistics,ai'],
  'Blockchain, Visibility & Supply Chain Transparency': ['blockchain,technology,supply', 'digital,transparency,data', 'supply,chain,visibility'],
  'Warehouse Automation, Robotics & WMS': ['warehouse,robot,automation', 'automated,warehouse,conveyor', 'logistics,robot'],
  'Dock Scheduling, Appointment Systems & Yard Management': ['loading,dock,truck', 'warehouse,dock,forklift', 'yard,management,truck'],
  'Driver Health, Wellness & Mental Health on the Road': ['truck,driver,rest', 'healthy,driver,road', 'trucker,lifestyle'],
  'Driver Recruitment, Retention & Compensation Structures': ['truck,driver,hiring', 'fleet,drivers,team', 'driver,recruitment'],
  'Dispatch Operations, Load Planning & Efficiency': ['logistics,dispatch,office', 'freight,planning,map', 'dispatcher,computer'],
  'Freight Brokerage Startup, MC Authority & Licensing': ['freight,broker,office', 'business,startup,logistics', 'brokerage,license'],
  'Carrier Sales, Business Development & Shipper Prospecting': ['sales,meeting,logistics', 'business,development,freight', 'shipper,carrier,deal'],
  'Freight Factoring, Cash Flow & Invoice Financing': ['invoice,finance,business', 'cash,flow,trucking', 'factoring,payment'],
  'Cargo Security, Seals & Anti-Theft Technology': ['cargo,security,lock', 'trailer,security,seal', 'freight,protection'],
  'Freight Fraud, Identity Theft & Double-Brokering': ['fraud,prevention,security', 'cyber,security,logistics', 'identity,protection'],
  'Peak Season Planning, Holiday Surge & Capacity Management': ['busy,warehouse,holiday', 'peak,season,shipping', 'holiday,logistics'],
  'Nearshoring, Reshoring & Supply Chain Localization': ['manufacturing,factory,local', 'nearshore,supply,chain', 'reshoring,production'],
  'Carbon Emissions, ESG Reporting & Green Freight': ['green,logistics,sustainable', 'eco,freight,electric', 'carbon,neutral,transport'],
  'Autonomous Trucks, Platooning & Future of Trucking': ['autonomous,truck,highway', 'self,driving,vehicle,future', 'truck,platooning'],
  'Drone Delivery, Micro-Fulfillment & Urban Innovation': ['drone,delivery,technology', 'delivery,robot,urban', 'micro,fulfillment,warehouse'],
  'Small Business Freight Strategy & Cost Reduction': ['small,business,shipping', 'entrepreneur,logistics', 'startup,freight'],
  'Freight Market Intelligence, Rate Forecasting & Cycles': ['freight,market,analysis', 'logistics,data,chart', 'market,intelligence,business'],
  'Lumper Services, Driver Assist & Unloading Costs': ['warehouse,unloading,worker', 'freight,labor,loading', 'dock,worker,forklift'],
  'Permit Management, Overweight Loads & State Regulations': ['oversize,load,highway', 'wide,load,escort', 'heavy,haul,permit'],
  'Owner-Operator vs Company Driver: Financial Comparison': ['truck,driver,income,decision', 'owner,operator,truck', 'company,truck,driver'],
  'Freight Marketplace Technology & Platform Comparison': ['freight,platform,digital', 'logistics,marketplace,tech', 'digital,freight,app']
};

const FALLBACK_IMAGE_KEYWORDS = ['truck,highway', 'freight,logistics', 'cargo,shipping', 'warehouse,forklift', 'supply,chain'];

const PEXELS_API_KEY = process.env.PEXELS_API_KEY;
const BLOG_COVERS_BUCKET = 'blog-covers';

function pexelsSearch(query, perPage = 15) {
  return new Promise((resolve) => {
    if (!PEXELS_API_KEY) { resolve([]); return; }
    const url = `https://api.pexels.com/v1/search?query=${encodeURIComponent(query)}&per_page=${perPage}&orientation=landscape`;
    const req = https.get(url, { headers: { Authorization: PEXELS_API_KEY } }, (res) => {
      let data = '';
      res.on('data', (chunk) => data += chunk);
      res.on('end', () => {
        try {
          const parsed = JSON.parse(data);
          resolve(Array.isArray(parsed.photos) ? parsed.photos : []);
        } catch {
          resolve([]);
        }
      });
    });
    req.on('error', () => resolve([]));
    req.setTimeout(10000, () => { req.destroy(); resolve([]); });
  });
}

function downloadImageBuffer(url, redirectsLeft = 3) {
  return new Promise((resolve, reject) => {
    https.get(url, (res) => {
      if (res.statusCode >= 300 && res.statusCode < 400 && res.headers.location && redirectsLeft > 0) {
        res.resume();
        downloadImageBuffer(new URL(res.headers.location, url).href, redirectsLeft - 1).then(resolve, reject);
        return;
      }
      if (res.statusCode !== 200) {
        res.resume();
        reject(new Error(`Download failed with status ${res.statusCode}`));
        return;
      }
      const chunks = [];
      res.on('data', (chunk) => chunks.push(chunk));
      res.on('end', () => resolve(Buffer.concat(chunks)));
      res.on('error', reject);
    }).on('error', reject);
  });
}

// Batched "already used" lookup against the dedicated tracking table (see
// supabase_migration.sql #8) instead of scanning blog_posts.cover_image,
// which silently capped at Supabase's 1000-row default once the table grew
// past that and made duplicate detection a no-op at scale.
async function getUsedPhotoIds(photoIds) {
  if (photoIds.length === 0) return new Set();
  try {
    const { data, error } = await supabase
      .from('used_blog_images')
      .select('photo_id')
      .in('photo_id', photoIds.map(String));
    if (error || !data) return new Set();
    return new Set(data.map((r) => r.photo_id));
  } catch (err) {
    console.warn('[Image] getUsedPhotoIds error:', err.message);
    return new Set();
  }
}

async function markPhotoIdUsed(photoId) {
  try {
    await supabase.from('used_blog_images').insert({ photo_id: String(photoId) });
  } catch (err) {
    console.warn('[Image] markPhotoIdUsed error:', err.message);
  }
}

async function uploadCoverImage(photoId, buffer) {
  const filePath = `pexels-${photoId}.jpg`;
  const { error } = await supabase.storage
    .from(BLOG_COVERS_BUCKET)
    .upload(filePath, buffer, { contentType: 'image/jpeg', upsert: true });
  if (error) throw error;
  const { data } = supabase.storage.from(BLOG_COVERS_BUCKET).getPublicUrl(filePath);
  return data.publicUrl;
}

// Picks a topic-relevant, previously-unused stock photo via the Pexels API,
// then downloads and re-hosts it in our own Supabase Storage bucket so it
// can never rot the way hotlinked loremflickr URLs did (their resize cache
// evicts within hours/days, silently breaking old posts).
async function getUniqueCoverImage(topicCluster = '') {
  const clusterKeywords = CLUSTER_IMAGE_KEYWORDS[topicCluster] || FALLBACK_IMAGE_KEYWORDS;
  const queries = [...clusterKeywords, ...FALLBACK_IMAGE_KEYWORDS].map((k) => k.replace(/,/g, ' '));

  for (const query of queries) {
    try {
      const photos = await pexelsSearch(query, 15);
      if (photos.length === 0) continue;
      const usedIds = await getUsedPhotoIds(photos.map((p) => p.id));

      for (const photo of photos) {
        if (usedIds.has(String(photo.id))) continue;
        try {
          const srcUrl = photo.src?.large2x || photo.src?.large || photo.src?.original;
          const buffer = await downloadImageBuffer(srcUrl);
          const publicUrl = await uploadCoverImage(photo.id, buffer);
          await markPhotoIdUsed(photo.id);
          console.log(`[Image] Cluster "${topicCluster || 'generic'}" → query "${query}" → pexels#${photo.id} → ${publicUrl}`);
          return publicUrl;
        } catch (err) {
          console.warn(`[Image] Failed to download/upload pexels#${photo.id}:`, err.message);
        }
      }
    } catch (err) {
      console.warn(`[Image] Pexels search failed for "${query}":`, err.message);
    }
  }

  console.warn('[Image] All Pexels queries exhausted or failed — falling back to static pool.');
  const shuffled = [...coverImages].sort(() => 0.5 - Math.random());
  return shuffled[0];
}

// Google Translate's unofficial endpoint (translate.googleapis.com) is
// undocumented and IP-reputation-gated — it can 429 without warning
// (confirmed 2026-08-29 from an unrelated dev environment) with no
// contractual guarantee it keeps working. Cloudflare Workers AI's
// @cf/meta/m2m100-1.2b is a real, documented, free-tier translation
// endpoint (10,000 neurons/day) covering the ~100 languages Loadly needs,
// and since the site already runs on Cloudflare Workers, it uses
// infrastructure this project already owns rather than a new dependency.
function translateTextOnce(text, targetLang, sourceLang = 'en') {
  return new Promise((resolve, reject) => {
    if (!text || text.trim() === '') { resolve(''); return; }
    if (!cfApiToken || !cfAccountId) { reject(new Error('CF_API_TOKEN/CF_ACCOUNT_ID not set')); return; }

    const payload = JSON.stringify({ text, source_lang: sourceLang, target_lang: targetLang });
    const options = {
      hostname: 'api.cloudflare.com',
      port: 443,
      path: `/client/v4/accounts/${cfAccountId}/ai/run/@cf/meta/m2m100-1.2b`,
      method: 'POST',
      headers: {
        'Authorization': `Bearer ${cfApiToken}`,
        'Content-Type': 'application/json',
        'Content-Length': Buffer.byteLength(payload),
      },
    };
    const req = https.request(options, (res) => {
      let data = '';
      res.on('data', (chunk) => data += chunk);
      res.on('end', () => {
        try {
          const parsed = JSON.parse(data);
          if (res.statusCode === 200 && parsed.success && parsed.result?.translated_text != null) {
            resolve(parsed.result.translated_text);
          } else {
            reject(new Error(`Cloudflare Workers AI translation failed (status ${res.statusCode}): ${JSON.stringify(parsed.errors || parsed).slice(0, 300)}`));
          }
        } catch (e) { reject(e); }
      });
    }).on('error', reject);
    req.setTimeout(15000, () => { req.destroy(); reject(new Error('Cloudflare Workers AI request timed out')); });
    req.write(payload);
    req.end();
  });
}

async function translateText(text, targetLang, retries = 2) {
  for (let attempt = 0; ; attempt++) {
    try {
      return await translateTextOnce(text, targetLang);
    } catch (e) {
      if (attempt >= retries) throw e;
      await sleep(1500 * (attempt + 1));
    }
  }
}

async function translateHtml(html, targetLang) {
  if (!html || html.trim() === '') return '';
  const tags = [];
  const placeholderText = html.replace(/<[^>]+>/g, (match) => {
    tags.push(match);
    return ` {${tags.length - 1}} `;
  });
  const translatedText = await translateText(placeholderText, targetLang);
  let restoredHtml = translatedText;
  for (let i = 0; i < tags.length; i++) {
    const regex = new RegExp(`\\{\\s*${i}\\s*\\}`, 'g');
    restoredHtml = restoredHtml.replace(regex, tags[i]);
  }
  return restoredHtml;
}

async function translatePost(basePost, targetLangCode) {
  const title = await translateText(basePost.title, targetLangCode);
  const excerpt = await translateText(basePost.excerpt, targetLangCode);
  const content = await translateHtml(basePost.content, targetLangCode);
  const meta_title = await translateText(basePost.meta_title, targetLangCode);
  const meta_description = await translateText(basePost.meta_description, targetLangCode);
  return {
    title: title.trim(),
    excerpt: excerpt.trim(),
    content: content.trim(),
    meta_title: meta_title.trim(),
    meta_description: meta_description.trim()
  };
}

// Raw machine translation output, published with zero per-language review, is
// exactly the "automated translation without human review or curation"
// pattern Google's spam policy names as scaled content abuse — and with 53
// target languages at volume, a real (if secondary) contributor to the
// AdSense "low value content" rejection alongside the bot-listing hub pages.
// So every translated language, not just Turkish, now gets one lightweight
// editing pass (via Groq, not Gemini — see the comment by groqApiKey above
// for why) for natural, native-quality phrasing — not a rewrite,
// facts/numbers/structure untouched, and skipped entirely (falls back to the
// plain machine translation) if the call fails or visibly truncates the
// content. Turkish additionally requires a fixed set of client-flagged
// keywords that machine translation reliably fails to produce on its own
// (see TR_REQUIRED_KEYWORDS below) — every other language gets the fluency
// pass only, since we don't have a curated must-appear keyword list per
// locale.
const TR_REQUIRED_KEYWORDS = ['nakliye', 'taşımacılık', 'tır', 'tır yükü', 'kamyon yükü', 'sevkiyat', 'lojistik'];

function wordCount(html) {
  return (html || '').replace(/<[^>]+>/g, ' ').trim().split(/\s+/).filter(Boolean).length;
}

async function polishTranslatedPost(post, langName, langCode) {
  if (!groqApiKey) return post;

  const keywordInstruction = langCode === 'tr'
    ? ` so that each of these Turkish keywords appears naturally at least once somewhere across the title/excerpt/content, wherever it topically fits: ${TR_REQUIRED_KEYWORDS.join(', ')}. Skip any keyword that genuinely has no natural place in this specific article rather than forcing it in. Never keyword-stuff — one natural mention each is enough.`
    : '';

  const prompt = `You are a native ${langName} editor for Loadly, a logistics and freight content platform. The JSON below is a ${langName} blog post that was machine-translated from English. Lightly edit it for natural, fluent, native-quality phrasing — fix awkward literal machine-translation wording, unnatural word order, and mistranslated idioms.${keywordInstruction} Do NOT rewrite it, do NOT change any facts, numbers, claims, or the overall structure — this is a polish pass, not a rewrite.

Rules:
- Preserve every HTML tag in "content" exactly as structured (h2/h3/p/ul/li/table/a href/strong/blockquote etc.) — only edit the text inside them. Do not add, remove, or reorder tags or sections.
- Preserve every <a href> already present (e.g. the <a href="/en/blog"> link) exactly as it is, including its anchor text unless a keyword fits naturally into that anchor text.
- meta_title must stay under 60 characters, meta_description under 155 characters.
- Keep edits minimal and surgical.

Input JSON:
${JSON.stringify({ title: post.title, excerpt: post.excerpt, content: post.content, meta_title: post.meta_title, meta_description: post.meta_description })}

Return ONLY valid JSON with this exact shape, no markdown code fences, no extra text: {"title": "...", "excerpt": "...", "content": "...", "meta_title": "...", "meta_description": "..."}`;

  try {
    const polished = await callGroqWithRetry(prompt, 2);
    const originalWords = wordCount(post.content);
    const polishedWords = wordCount(polished.content);
    if (polishedWords < originalWords * 0.8) {
      console.warn(`[${langName} Polish] Polished content dropped from ${originalWords} to ${polishedWords} words (looks truncated) — keeping plain machine translation instead.`);
      return post;
    }
    return { ...post, ...polished };
  } catch (e) {
    console.warn(`[${langName} Polish] Failed, keeping plain machine translation: ${e.message}`);
    return post;
  }
}

const GROQ_MODEL = 'llama-3.3-70b-versatile';

function makeGroqRequest(prompt) {
  const payload = JSON.stringify({
    model: GROQ_MODEL,
    messages: [{ role: 'user', content: prompt }],
    response_format: { type: 'json_object' },
    temperature: 0.3,
    max_tokens: 8192
  });

  return new Promise((resolve, reject) => {
    const options = {
      hostname: 'api.groq.com',
      port: 443,
      path: '/openai/v1/chat/completions',
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Authorization': `Bearer ${groqApiKey}`,
        'Content-Length': Buffer.byteLength(payload)
      }
    };
    const req = https.request(options, (res) => {
      let data = '';
      res.on('data', (chunk) => { data += chunk; });
      res.on('end', () => {
        try {
          const parsed = JSON.parse(data);
          if (res.statusCode !== 200) {
            reject({ statusCode: res.statusCode, message: parsed.error?.message || data, raw: data });
            return;
          }
          const finishReason = parsed.choices?.[0]?.finish_reason;
          if (finishReason === 'length') {
            reject(new Error('Groq hit max_tokens — response was truncated mid-generation'));
            return;
          }
          const textResponse = parsed.choices?.[0]?.message?.content;
          if (!textResponse) {
            reject(new Error(`Empty response from Groq API (finish_reason: ${finishReason || 'unknown'})`));
            return;
          }
          resolve(JSON.parse(textResponse));
        } catch (e) {
          reject(new Error(`Failed to parse Groq output: ${e.message}. Raw: ${data.slice(0, 500)}`));
        }
      });
    });
    req.on('error', reject);
    req.write(payload);
    req.end();
  });
}

async function callGroqWithRetry(prompt, maxRetries = 3) {
  let attempt = 0;
  while (attempt < maxRetries) {
    try {
      return await makeGroqRequest(prompt);
    } catch (err) {
      attempt++;
      const isRateLimit = err.statusCode === 429 || (err.message && (err.message.includes('429') || err.message.includes('rate limit')));
      if (isRateLimit && attempt < maxRetries) {
        console.warn(`[Groq 429 Rate Limit] Waiting 20s before retry ${attempt}/${maxRetries}...`);
        await sleep(20000);
      } else if (attempt < maxRetries) {
        console.warn(`[Groq API Error] Status: ${err.statusCode || 'unknown'}, Msg: ${err.message}. Waiting 5s before retry ${attempt}/${maxRetries}...`);
        await sleep(5000);
      } else {
        throw new Error(err.message || JSON.stringify(err));
      }
    }
  }
}

function makeGeminiRequest(payload) {
  return new Promise((resolve, reject) => {
    const options = {
      hostname: 'generativelanguage.googleapis.com',
      port: 443,
      path: `/v1beta/models/gemini-2.5-flash:generateContent?key=${geminiApiKey}`,
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Content-Length': Buffer.byteLength(payload)
      }
    };
    const req = https.request(options, (res) => {
      let data = '';
      res.on('data', (chunk) => { data += chunk; });
      res.on('end', () => {
        try {
          const parsed = JSON.parse(data);
          if (res.statusCode !== 200) {
            reject({ statusCode: res.statusCode, message: parsed.error?.message || data, raw: data });
            return;
          }
          const finishReason = parsed.candidates?.[0]?.finishReason;
          if (finishReason === 'MAX_TOKENS') {
            reject(new Error('Gemini hit MAX_TOKENS — response was truncated mid-generation'));
            return;
          }
          const textResponse = parsed.candidates?.[0]?.content?.parts?.[0]?.text;
          if (!textResponse) {
            reject(new Error(`Empty response from Gemini API (finishReason: ${finishReason || 'unknown'})`));
            return;
          }
          resolve(JSON.parse(textResponse));
        } catch (e) {
          reject(new Error(`Failed to parse Gemini output: ${e.message}. Raw: ${data.slice(0, 500)}`));
        }
      });
    });
    req.on('error', reject);
    req.write(payload);
    req.end();
  });
}

async function callGeminiWithRetry(payload, maxRetries = 3) {
  let attempt = 0;
  while (attempt < maxRetries) {
    try {
      return await makeGeminiRequest(payload);
    } catch (err) {
      attempt++;
      const isRateLimit = err.statusCode === 429 || (err.message && (err.message.includes('429') || err.message.includes('quota')));
      if (isRateLimit && attempt < maxRetries) {
        console.warn(`[429 Rate Limit] Waiting 45s before retry ${attempt}/${maxRetries}...`);
        await sleep(45000);
      } else if (attempt < maxRetries) {
        console.warn(`[API Error] Status: ${err.statusCode || 'unknown'}, Msg: ${err.message}. Waiting 5s before retry ${attempt}/${maxRetries}...`);
        await sleep(5000);
      } else {
        throw new Error(err.message || JSON.stringify(err));
      }
    }
  }
}

// ─── TOPIC BANK SYSTEM (Supabase) ────────────────────────────────────────────
// Stores pre-generated topics in Supabase so they survive deploys.
// Gemini is called once to generate 30 topics in batch.
// Each run pops one unused topic — guarantees uniqueness forever.
// Auto-refills when fewer than BANK_REFILL_THRESHOLD topics remain.

const BANK_BATCH_SIZE = 30;
const BANK_REFILL_THRESHOLD = 8;

// ─── FALLBACK LIBRARY USAGE CAP ──────────────────────────────────────────────
// The 3 hand-written canned articles exist only as a last resort when Gemini
// fails. Publishing the same canned article (x53 locales) too many times is
// exactly the kind of duplicate/low-value content AdSense flags, so cap how
// many times each one can ever be republished; once all 3 are capped, that
// generation pass is skipped entirely instead of adding more duplicates.
// Lowered 5 -> 2 (2026-09-11): a live DB audit found 1790 rows (30% of the
// entire blog) were these 3 articles republished over and over - 17 uses of
// one of them alone, most from BEFORE this cap existed, but the incident
// showed even a cap of 5 leaves real templated-content risk if it's ever
// hit repeatedly in a short window. All 1790 were deleted the same day.
// 0 = never publish a canned article: when generation fails, publishing nothing is better than a low-value post.
const MAX_FALLBACK_USES_PER_ARTICLE = 0;

async function pickFallbackArticle() {
  const counts = await Promise.all(fallbackArticles.map(async (article) => {
    const titles = [article.title, ...(article.legacyTitles || [])];
    const perTitle = await Promise.all(titles.map(async (title) => {
      const { count } = await supabase
        .from('blog_posts')
        .select('*', { count: 'exact', head: true })
        .eq('language', 'en')
        .ilike('title', title);
      return count || 0;
    }));
    return perTitle.reduce((a, b) => a + b, 0);
  }));

  let bestIndex = 0;
  for (let i = 1; i < counts.length; i++) {
    if (counts[i] < counts[bestIndex]) bestIndex = i;
  }

  if (counts[bestIndex] >= MAX_FALLBACK_USES_PER_ARTICLE) {
    console.warn(`[Fallback] All ${fallbackArticles.length} canned articles have reached the ${MAX_FALLBACK_USES_PER_ARTICLE}-use cap. Skipping this pass instead of publishing a duplicate.`);
    return null;
  }

  console.log(`[Fallback] Using canned article "${fallbackArticles[bestIndex].title.slice(0, 50)}..." (used ${counts[bestIndex]}/${MAX_FALLBACK_USES_PER_ARTICLE} times so far)`);
  return fallbackArticles[bestIndex];
}

async function getBankCount() {
  const { count } = await supabase
    .from('topic_bank')
    .select('*', { count: 'exact', head: true })
    .eq('is_used', false);
  return count || 0;
}

async function popTopicFromBank() {
  const { data, error } = await supabase
    .from('topic_bank')
    .select('*')
    .eq('is_used', false)
    .order('generated_at', { ascending: true })
    .limit(1)
    .maybeSingle();
  if (error || !data) return null;
  await supabase.from('topic_bank').update({ is_used: true }).eq('id', data.id);
  // Topics outside the source-backed clusters are burned and skipped: no primary source, no article.
  if (!Grounding.isSourceBacked(data.cluster)) {
    console.log(`[Bank] Skipping topic without primary sources (cluster "${data.cluster}"): "${data.topic}"`);
    return popTopicFromBank();
  }
  // YMYL / sensitive topics (health, personal tax, explosives...) are never written: burn the row and take the next one.
  if (ArticleQuality.findYmylTopic(data.topic, data.primary_keyword, data.cluster, data.viral_angle)) {
    console.log(`[Bank] Skipping YMYL/sensitive topic: "${data.topic}"`);
    return popTopicFromBank();
  }
  // Rows queued before the year fix can still say "2025".
  data.topic = freshenYear(data.topic);
  data.primary_keyword = freshenYear(data.primary_keyword);
  data.viral_angle = freshenYear(data.viral_angle);
  return data;
}

async function refillTopicBank(recentTitles) {
  console.log(`[Bank] Refilling — generating ${BANK_BATCH_SIZE} unique topics in one batch...`);

  const { data: bankTopics } = await supabase
    .from('topic_bank')
    .select('topic')
    .eq('is_used', false);

  const pendingTopics = (bankTopics || []).map(t => t.topic);
  const allExisting = [...recentTitles, ...pendingTopics];
  const existingList = allExisting.slice(0, 130).map(t => `- ${t}`).join('\n') || '- (none yet)';

  // Only clusters with real primary sources (see lib/source-grounding.js) are written by the generator.
  const clusterNames = topicClusters.filter(c => Grounding.isSourceBacked(c.name)).map(c => c.name).join('\n');
  const audienceNames = audienceProfiles.map(a => a.name).join(', ');
  const formatNames = contentFormats.map(f => f.type).join(', ');

  const payload = JSON.stringify({
    contents: [{
      parts: [{
        text: `You are the chief content strategist at Loadly, a logistics and freight content platform publishing practical guides for shippers, carriers, and logistics professionals.

${DATE_CONTEXT_BLOCK}

Generate exactly ${BANK_BATCH_SIZE} completely unique, diverse, high-traffic blog topic ideas for our content calendar.

CRITICAL UNIQUENESS RULES:
- Every topic must be 100% different from each other (no two topics in the same narrow sub-niche)
- Zero overlap, rephrasing, or adjacent coverage of ANY topic in the existing list below
- Spread across as many DIFFERENT clusters as possible — aim for ${BANK_BATCH_SIZE} different clusters
- Each must target a DIFFERENT primary keyword

EXISTING TOPICS TO AVOID (do not duplicate or rephrase ANY of these):
${existingList}

AVAILABLE TOPIC CLUSTERS (distribute across as many as possible):
${clusterNames}

TARGET AUDIENCES (vary across topics):
${audienceNames}

CONTENT FORMATS (vary across topics):
${formatNames}

TRAFFIC QUALITY REQUIREMENTS for each topic:
1. Must address a real, painful problem the audience actively searches for
2. Primary keyword must be something people type verbatim into Google or AI assistants
3. Specific compelling angle — NOT "shipping tips", YES "Why LTL Freight Claims Get Denied and How to Document Them"
4. Relevant to today's freight industry realities. NEVER put a year in a topic title, and never write a topic that promises a number ("cut costs 20%").
   FORBIDDEN TOPICS (do not propose, we do not publish them): driver health/medical/mental-health/nutrition/sleep/fatigue advice, CDL medical card, personal tax deductions or tax strategy, explosives / radioactive / firearms / weapons transport, controlled substances or cannabis, legal-settlement or investment advice, and comparisons of freight marketplaces/load-board platforms.
5. Usefulness: a clear practical question, a common mistake, or a rule people misunderstand — no clickbait, no promised results

For each topic return:
- topic: Compelling title (keyword-rich, max 80 chars)
- primaryKeyword: Main 2-5 word SEO keyword
- cluster: Exact cluster name from the list above
- audience: Exact audience name from the list above
- audiencePainPoints: 1-2 specific pain points this addresses
- searchIntent: informational | commercial | transactional
- viralAngle: What makes this genuinely share-worthy (be specific)
- contentFormat: Exact format name from the list above

Return ONLY a valid JSON array of exactly ${BANK_BATCH_SIZE} objects. No markdown, no extra text.`
      }]
    }],
    generationConfig: {
      responseMimeType: 'application/json',
      responseSchema: {
        type: 'ARRAY',
        items: {
          type: 'OBJECT',
          properties: {
            topic: { type: 'STRING' },
            primaryKeyword: { type: 'STRING' },
            cluster: { type: 'STRING' },
            audience: { type: 'STRING' },
            audiencePainPoints: { type: 'STRING' },
            searchIntent: { type: 'STRING' },
            viralAngle: { type: 'STRING' },
            contentFormat: { type: 'STRING' }
          },
          required: ['topic', 'primaryKeyword', 'cluster', 'audience', 'searchIntent', 'viralAngle', 'contentFormat']
        }
      }
    }
  });

  const topics = await callGeminiWithRetry(payload);

  const rows = topics.map(t => ({
    topic: t.topic,
    primary_keyword: t.primaryKeyword,
    cluster: t.cluster,
    audience: t.audience,
    audience_pain_points: t.audiencePainPoints || '',
    search_intent: t.searchIntent,
    viral_angle: t.viralAngle,
    content_format: t.contentFormat,
    is_used: false
  }));

  const { error } = await supabase.from('topic_bank').insert(rows);
  if (error) throw new Error(`[Bank] Supabase insert failed: ${error.message}`);

  console.log(`[Bank] Added ${rows.length} topics to Supabase. Waiting 65s for rate limit reset...`);
  await sleep(65000);
}

// Fetch a small pool of published (English) posts so a new article can link
// to one of them — without this, every article only links to the blog index, and
// older posts become orphan pages with zero inbound links as the archive
// grows (see universal-adsense-site-standard.md §3.8). Prefers posts tagged
// with the SAME topic_cluster as the article being written — a genuinely
// relevant older post (e.g. two "Load Board Tactics" articles) should surface
// regardless of how long ago it was published, not just whatever happens to
// be in the last N. Falls back to / tops up with recent posts when the
// cluster has too few (or zero) other entries. Returns {title, baseSlug,
// excerpt, sameCluster} pairs; baseSlug has the "-en" suffix stripped so the
// caller can rebuild a same-language href per translation.
async function getRecentPostsForLinking(poolSize = 12, clusterName = '') {
  try {
    const seen = new Set();
    const results = [];

    if (clusterName) {
      const { data: clusterData, error: clusterErr } = await supabase
        .from('blog_posts')
        .select('title, slug, excerpt')
        .eq('language', 'en')
        .eq('topic_cluster', clusterName)
        .order('created_at', { ascending: false })
        .limit(poolSize);
      if (!clusterErr && clusterData) {
        for (const p of clusterData) {
          if (!p.slug || !p.slug.endsWith('-en') || seen.has(p.slug)) continue;
          seen.add(p.slug);
          results.push({ title: p.title, baseSlug: p.slug.slice(0, -3), excerpt: p.excerpt, sameCluster: true });
        }
      }
    }

    if (results.length < poolSize) {
      const { data, error } = await supabase
        .from('blog_posts')
        .select('title, slug, excerpt')
        .eq('language', 'en')
        .order('created_at', { ascending: false })
        .limit(poolSize + seen.size);
      if (!error && data) {
        for (const p of data) {
          if (results.length >= poolSize) break;
          if (!p.slug || !p.slug.endsWith('-en') || seen.has(p.slug)) continue;
          seen.add(p.slug);
          results.push({ title: p.title, baseSlug: p.slug.slice(0, -3), excerpt: p.excerpt, sameCluster: false });
        }
      }
    }

    return results;
  } catch (err) {
    console.warn('getRecentPostsForLinking error:', err.message);
    return [];
  }
}

// Reduce HTML content to a comparable bag of lowercase words (strip tags,
// collapse whitespace) — used by isTooSimilarToRecent below.
function textOnly(html) {
  return (html || '')
    .replace(/<[^>]+>/g, ' ')
    .toLowerCase()
    .replace(/[^a-z0-9\s]/g, ' ')
    .split(/\s+/)
    .filter(Boolean);
}

// 5-word shingles, compared as sets via Jaccard similarity — cheap (no
// embeddings API call), good enough to catch near-duplicate articles that
// slightly reword the same topic/structure.
function shingleSet(words, n = 5) {
  const set = new Set();
  for (let i = 0; i + n <= words.length; i++) {
    set.add(words.slice(i, i + n).join(' '));
  }
  return set;
}

function jaccardSimilarity(setA, setB) {
  if (setA.size === 0 || setB.size === 0) return 0;
  let intersection = 0;
  const [smaller, larger] = setA.size <= setB.size ? [setA, setB] : [setB, setA];
  for (const shingle of smaller) {
    if (larger.has(shingle)) intersection++;
  }
  const union = setA.size + setB.size - intersection;
  return union === 0 ? 0 : intersection / union;
}

// Guard against near-duplicate articles slipping through (universal-adsense-
// site-standard.md §1.4: "cümle-seviyesi benzerlik kontrolü, %70 üzeri
// benzerlik tespit edilirse otomatik durdurulsun"). Compares against a pool
// of recent English posts' body text — cheap local check, no external API.
const SIMILARITY_THRESHOLD = 0.70;
const SIMILARITY_COMPARISON_POOL = 20;

async function isTooSimilarToRecent(newContent) {
  try {
    const { data, error } = await supabase
      .from('blog_posts')
      .select('title, content')
      .eq('language', 'en')
      .order('created_at', { ascending: false })
      .limit(SIMILARITY_COMPARISON_POOL);
    if (error || !data || data.length === 0) return { tooSimilar: false };

    const newShingles = shingleSet(textOnly(newContent));
    let best = { score: 0, title: null };
    for (const post of data) {
      const score = jaccardSimilarity(newShingles, shingleSet(textOnly(post.content)));
      if (score > best.score) best = { score, title: post.title };
    }
    return { tooSimilar: best.score >= SIMILARITY_THRESHOLD, score: best.score, matchedTitle: best.title };
  } catch (err) {
    console.warn('isTooSimilarToRecent error (non-fatal, allowing publish):', err.message);
    return { tooSimilar: false };
  }
}

// Loadly's blog pipeline never does real hands-on product testing (it's a
// logistics/freight editorial blog, not a review site) — so hasHandsOnTest
// is implicitly always false, and per universal-adsense-site-standard.md
// §1.3 the language that implies otherwise must be blocked at the code
// level (regex), not left for a human to notice after publish:
// "İçerik üretim sisteminde hasHandsOnTest: boolean alanı olsun, varsayılan
// false. Bu alan false iken 'we tested', 'hands-on', 'in our benchmark',
// 'our testing showed' gibi ifadelerin geçmesi kod seviyesinde (lint/regex)
// engellensin, insan gözünün fark etmesine bırakılmasın."
const FABRICATED_TESTING_PATTERNS = [
  /\bwe(?:'ve| have)? tested\b/i,
  /\bwe(?:'ve| have)? benchmarked\b/i,
  /\bour (?:own )?(?:hands-on )?test(?:ing|s)? (?:showed|found|revealed|confirmed)\b/i,
  /\bin our (?:hands-on )?(?:test(?:ing|s)?|benchmark(?:s|ing)?|lab)\b/i,
  /\bhands-on (?:test(?:ing|s)?|review|experience) (?:showed|found|revealed|confirmed|with)\b/i,
  /\bafter (?:extensive |thorough )?hands-on testing\b/i,
  /\bour (?:internal |own )?benchmark(?:s|ing)?\b/i,
  /\bwhen we tested\b/i,
  /\bduring our testing\b/i,
  /\bour team tested\b/i,
  // First-person fabricated-experience claims — a live run (2026-09-11)
  // produced "As a logistics manager for years, I've seen firsthand...".
  // Loadly's content isn't written by a named professional with that
  // specific personal work history, so this is the same class of dishonest
  // declaration as "we tested" — just prose instead of a methodology claim.
  // Third-person framing ("veteran dispatchers know...") stays allowed.
  /\bas an? (?:[a-z-]+ )?(?:driver|dispatcher|broker|carrier|owner-operator|logistics manager|freight manager|shipper|fleet manager|trucking company owner)(?: (?:for|with) [a-z0-9 ]+ years)?,? I(?:'ve| have)\b/i,
  /\bin my (?:\d+\+? |[a-z]+ )?years? (?:as|working|in)\b/i,
  /\bI(?:'ve| have) (?:seen|witnessed|learned|found) firsthand\b/i,
  /\bI(?:'ve| have) been (?:a|an) [a-z-]+ for (?:\d+\+? |[a-z]+ )?years\b/i,
];

function findFabricatedTestingClaim(...texts) {
  const combined = texts.filter(Boolean).join('\n');
  for (const pattern of FABRICATED_TESTING_PATTERNS) {
    const match = combined.match(pattern);
    if (match) return match[0];
  }
  return null;
}

// The generation prompt (see the sourcing rule near "When citing a source in
// <blockquote> format") already tells the model to attribute statistics only
// to real, well-known, publicly verifiable bodies — but a live test run
// (2026-09-11) published a blockquote attributed to "International Cargo
// Insurance Underwriters Association (ICIUA)", an organization that doesn't
// exist. Same pattern as findFabricatedTestingClaim: the prompt is an
// instruction, not an enforcement, so this is the code-level backstop. A
// blockquote with NO attribution (an unattributed general statement) always
// passes — only an attributed one citing an org/body not on this allowlist
// is flagged. Expand the list as legitimate sources come up in real runs.
const KNOWN_REAL_CITATION_SOURCES = [
  'FMCSA', 'IRU', 'ATA', 'American Trucking Association', 'Eurostat',
  'Carmack Amendment', 'DOT', 'U.S. DOT', 'USDOT', 'BTS',
  'Bureau of Transportation Statistics', 'Census Bureau', 'IATA', 'IMO',
  'International Maritime Organization', 'ICC', 'International Chamber of Commerce',
  'WTO', 'World Trade Organization', 'OECD', 'World Bank', 'FMC',
  'Federal Maritime Commission', 'EIA', 'Energy Information Administration',
  'BLS', 'Bureau of Labor Statistics', 'CBP', 'Customs and Border Protection',
  'UNCTAD', 'International Road Transport Union', 'Incoterms', 'ICS',
  'International Chamber of Shipping', 'FTR', 'ACT Research', 'DAT Freight',
  'DAT Solutions', 'Freightos', 'Freightos Baltic Index', 'SONAR', 'Logistics Managers’ Index',
  // Real maritime/freight data & research providers, seen in a live run
  // citing Sea-Intelligence's Global Liner Performance report (2026-09-11):
  'Sea-Intelligence', 'Drewry', 'Xeneta', 'Linerlytica', 'Alphaliner',
  'Container Trades Statistics', 'CTS', 'World Shipping Council', 'BIMCO',
];

function findFabricatedCitation(content) {
  if (!content) return null;
  const blockquotes = [...content.matchAll(/<blockquote>(.*?)<\/blockquote>/gis)].map(m => m[1]);
  for (const bq of blockquotes) {
    // Strip inner tags (the model sometimes wraps blockquote text in <p>),
    // collapse whitespace, and trim trailing punctuation/quote marks so the
    // attribution — if present — sits at the literal end of the string.
    const text = bq.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').replace(/["'"'.\s]+$/, '').trim();
    // Accept em dash (—), en dash (–), and a space-padded hyphen (-) — the
    // model isn't consistent about which one it uses for attribution.
    const attributionMatch = text.match(/[—–]\s*([A-Z][A-Za-z0-9.,'&() ]{2,90})$|(?:^|\s)-\s+([A-Z][A-Za-z0-9.,'&() ]{2,90})$/);
    if (!attributionMatch) continue;
    const rawOrg = attributionMatch[1] || attributionMatch[2];
    const org = rawOrg.replace(/,?\s*\d{4}$/, '').trim();
    const orgLower = org.toLowerCase();
    // Short acronyms (ATA, ICS, DOT...) need a word-boundary match — a plain
    // substring check false-positived on "analytics" containing "ics".
    // Full org names are still matched by substring either direction, since
    // the model may add/drop a "the"/"the ... of" prefix.
    const isKnown = KNOWN_REAL_CITATION_SOURCES.some(known => {
      const knownLower = known.toLowerCase();
      if (known.length <= 5) {
        return new RegExp(`\\b${known.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}\\b`, 'i').test(org);
      }
      return orgLower.includes(knownLower) || knownLower.includes(orgLower);
    });
    if (!isKnown) return org;
  }
  return null;
}

// Fetch recent post titles from DB to provide uniqueness context to Gemini
async function getRecentTopics(limit = 150) {
  try {
    const { data, error } = await supabase
      .from('blog_posts')
      .select('title')
      .eq('language', 'en')
      .order('created_at', { ascending: false })
      .limit(limit);
    if (error || !data) return [];
    return data.map(p => p.title);
  } catch (err) {
    console.warn('getRecentTopics error:', err.message);
    return [];
  }
}

// Pop the next unique topic from the bank (refills automatically when low)
async function generateFreshTopic(recentTopics) {
  if (!geminiApiKey) throw new Error('GEMINI_API_KEY not set');

  const remaining = await getBankCount();
  console.log(`[Bank] ${remaining} unused topics in Supabase bank`);

  if (remaining < BANK_REFILL_THRESHOLD) {
    console.log(`[Bank] Below threshold (${BANK_REFILL_THRESHOLD}) — triggering refill`);
    await refillTopicBank(recentTopics);
  }

  const topicData = await popTopicFromBank();
  if (!topicData) throw new Error('[Bank] No topics available even after refill');

  console.log(`[Bank] Using topic: "${topicData.topic}"`);
  console.log(`[Bank] Cluster: "${topicData.cluster}" | Format: "${topicData.content_format}"`);
  console.log(`[Bank] Audience: "${topicData.audience}" | Keyword: "${topicData.primary_keyword}"`);
  console.log(`[Bank] Viral angle: ${topicData.viral_angle}`);

  const audienceProfile = audienceProfiles.find(a => a.name === topicData.audience) || audienceProfiles[0];
  const formatSpec = contentFormats.find(f => f.type === topicData.content_format) || contentFormats[0];

  return {
    topic: topicData.topic,
    audience: topicData.audience,
    primaryKeyword: topicData.primary_keyword,
    searchIntent: topicData.search_intent,
    viralAngle: topicData.viral_angle,
    contentFormat: topicData.content_format,
    topicCluster: topicData.cluster,
    audienceProfile,
    formatSpec
  };
}

// Generate the full viral SEO/AEO/GEO blog post using the topic data
async function generateBasePost(topicData) {
  if (!geminiApiKey) return Promise.reject(new Error('GEMINI_API_KEY is not defined'));

  const { topic, audience, primaryKeyword, searchIntent, viralAngle, audienceProfile, formatSpec, topicCluster, contentFormat } = topicData;
  const minWords = formatSpec?.minWords || 2000;
  const formatDesc = formatSpec?.description || 'comprehensive expert guide';

  // Offer a few real, published posts as a 2nd internal link (strongly
  // preferred when one shares this article's topic_cluster, optional
  // otherwise) so articles stop being islands that only point at the blog index —
  // without this every older post becomes an orphan page with
  // zero inbound links as the archive grows (universal-adsense-site-standard.md §3.8).
  // Real source text first: the article is built on it (see lib/source-grounding.js).
  const grounding = await Grounding.gatherSources(topicCluster);
  if (grounding.sources.length < 2) {
    throw new Error(`Only ${grounding.sources.length} primary source(s) could be retrieved for cluster "${topicCluster}" - not writing an ungrounded article.`);
  }
  console.log(`[Grounding] ${grounding.sources.length} primary sources loaded for "${topicCluster}": ${grounding.sources.map(x => x.cite).join('; ')}`);
  const linkPool = await getRecentPostsForLinking(12, topicCluster);
  const sameClusterPool = linkPool.filter(p => p.sameCluster);
  const otherPool = linkPool.filter(p => !p.sameCluster);
  const relatedLinksBlock = linkPool.length === 0
    ? ''
    : `\n- 2nd internal link — same-topic posts get priority: ${sameClusterPool.length > 0
        ? `the posts marked [SAME TOPIC CLUSTER] below cover the same subject area as this article ("${topicCluster}"). Add ONE more <a> link to whichever of them best fits a point you're making — this is expected whenever one is a reasonable fit, not just when it's a perfect match, because this is exactly the kind of cross-linking within a topic that builds a real internal link network. Only skip it if genuinely none of them relate.`
        : `none of the recently published posts share this article's topic cluster ("${topicCluster}"), so this is OPTIONAL: if one of the posts below is still genuinely relevant to a point you're making, add ONE more <a> link to it. Skip entirely if none of them genuinely fit — never force it.`
      } Use EXACTLY the href shown (do not alter the slug), with natural anchor text.\n${sameClusterPool.map(p => `  · [SAME TOPIC CLUSTER] "${p.title}" → <a href="/en/blog/${p.baseSlug}-en">`).join('\n')}${sameClusterPool.length > 0 && otherPool.length > 0 ? '\n' : ''}${otherPool.map(p => `  · "${p.title}" → <a href="/en/blog/${p.baseSlug}-en">`).join('\n')}`;

  // The similarity guard (isTooSimilarToRecent, 70% Jaccard on 5-word
  // shingles) was rejecting ~half of runs even across genuinely different
  // topics — the real cause wasn't topic overlap but every article sharing
  // the same rigid boilerplate: identical "Quick Answer:" lead-in, identical
  // "Key Takeaways"/"FAQ" headings, identical CTA sentence shape. Showing the
  // model its own most recent openings/angles and telling it to structurally
  // diverge attacks the actual source of the overlap instead of loosening
  // the threshold (which would let real near-duplicates back through).
  const recentAnglesBlock = linkPool.length === 0
    ? ''
    : `\n\n━━━━━━━━━━━━━━━━━━━━━━━━━━━━\nSTRUCTURAL DIVERSITY — MANDATORY\n━━━━━━━━━━━━━━━━━━━━━━━━━━━━\nHere are the ${linkPool.length} most recently published articles (title + opening angle):\n${linkPool.map(p => `  · "${p.title}" — ${p.excerpt || '(no excerpt on file)'}`).join('\n')}\n\nYour article must feel unmistakably different from every one of these in more than just topic:\n- Pick a HOOK PARAGRAPH scenario, statistic, or framing device none of them used (don't default to the same "picture a driver at a truck stop" or "X% of companies" opener style twice in a row).\n- Vary sentence rhythm and paragraph opening patterns — do not start consecutive articles' Quick Answer or Hook the same grammatical way.\n- If your instinct is to open with something close to one of the excerpts above, choose a different angle entirely before writing a single word.`;

  // Built per attempt so a rejected draft's specific problems can be fed back (see the retry loop).
  const buildPayload = (feedback = '') => JSON.stringify({
    contents: [{
      parts: [{
        text: `You are a careful freight-industry research editor writing practical guides for shippers, carriers, and logistics professionals. You write in the third person and stay strictly factual: you explain how the industry works, cite real public bodies, and label every example as hypothetical. You have no personal work history to draw on and never imply one. Your readers are working professionals who can instantly detect generic AI content and click away. They stay only when they learn something specific, surprising, or immediately actionable that they couldn't find anywhere else.

IMPORTANT: this background is YOUR writing voice/depth of knowledge only — it shapes how well-informed and specific your writing sounds. It is NOT something the published article is allowed to claim about itself. Loadly's articles are not bylined by a specific veteran driver/broker/dispatcher with this personal history, so the article text must NEVER say "As a dispatcher for 15 years, I've seen...", "In my years as a logistics manager...", "I've seen firsthand...", or any other first-person claim that the writer personally lived this experience — that is a fabricated credential. Write with the depth that expertise gives you, but stay in third person about the industry ("veteran dispatchers know...", "carriers who run this lane often find...") rather than first person about yourself.

THE READER COMES FIRST. Before writing any sentence, ask: "Does this help the reader solve a real problem right now?" If the answer is no, don't write it.

Write the article below with these specifications:

${DATE_CONTEXT_BLOCK}

TOPIC: "${topic}"
PRIMARY KEYWORD: "${primaryKeyword}"
TARGET AUDIENCE: ${audience}
THEIR REAL PAIN POINTS: ${audienceProfile?.painPoints || 'logistics cost, efficiency, compliance, reliability'}
SEARCH INTENT: ${searchIntent}
VIRAL ANGLE: ${viralAngle}
CONTENT FORMAT: ${contentFormat || formatSpec?.type} — ${formatDesc}
TOPIC CLUSTER: ${topicCluster}
PLATFORM: Loadly (an independent logistics and freight publication — practical guides and industry analysis for shippers, carriers, and logistics professionals)

━━━━━━━━━━━━━━━━━━━━━━━━━━━━
SOURCE MATERIAL — THE ARTICLE IS BUILT ON THIS (non-negotiable)
━━━━━━━━━━━━━━━━━━━━━━━━━━━━
Below is the CURRENT text of the primary sources for this topic, retrieved today. Write the article from it, like a trade-press editor working from the rulebook:
- Every rule, threshold, deadline, definition or penalty you state must come from this text. Quote or closely paraphrase it and NAME the source inline using its cite-as label (e.g. "49 CFR § 395.3"). Name at least ${Math.min(3, grounding.sources.length)} different sources in the body.
- Explain what the text means in practice: who it applies to, the exact numbers, the exceptions, the common misreadings, what a roadside inspection or audit would actually check. This is where the article's depth comes from.
- Any percentage in the article must be stated in this text. If it is not here, describe the effect in words. Never state a statistic from memory.
- Where the text does not answer a point, say what it does not cover and who to ask (the agency named in the sources) instead of guessing.
- Do NOT invent URLs and do NOT add links other than the ones required below; the list of primary sources is appended automatically.

${grounding.promptBlock}
${recentAnglesBlock}
━━━━━━━━━━━━━━━━━━━━━━━━━━━━
AUDIENCE-FIRST WRITING RULES (non-negotiable)
━━━━━━━━━━━━━━━━━━━━━━━━━━━━
1. WRITE FOR ONE PERSON: Picture a specific reader — e.g., a 42-year-old owner-operator sitting in a truck stop at 10pm, worried about cash flow after a slow week. Write to solve HIS exact problem.
2. NO GENERIC ADVICE: "Plan ahead," "communicate clearly," "track your metrics" are filler. Replace every vague tip with a specific, implementable action: what exactly to do, what tool to use, what number to aim for.
3. INCLUDE PRACTICAL DEPTH: Every section must contain at least one concrete, verifiable, actionable detail (a rule, a threshold from a named public body, a step-by-step check, a common pitfall) — never a claim of personal experience, never "insider" framing.
4. NUMBERS COME FROM THE SOURCE MATERIAL: use the exact thresholds, limits, dates and amounts stated in it (with the cite-as label). Do not add cost estimates, savings ranges or percentages from memory; where the sources give no figure, explain the mechanism in words or use one clearly labelled worked example with round assumptions.
5. CONTROVERSIAL WHEN WARRANTED: If the conventional wisdom is wrong or incomplete, say so directly. Readers share content that challenges what they thought they knew.
6. NARRATIVE PULL: Open with a scenario or problem so specific that the reader immediately thinks "this is about me." End each section making them want to read the next one.

━━━━━━━━━━━━━━━━━━━━━━━━━━━━
WHAT LOADLY IS — AND WHAT YOU MAY NEVER CLAIM (articles are auto-REJECTED for this)
━━━━━━━━━━━━━━━━━━━━━━━━━━━━
Loadly is an independent editorial publication. It has NO clients, customers, members, users, carriers, shipment or claims data, analysts, research team, platform or marketplace. Therefore:
✗ NEVER WRITE THE WORD "Loadly" AT ALL — not in the title, excerpt, meta fields, headings, body, links or the closing paragraph. The website is a blog only; every sentence that names Loadly turns into a pitch or an invented feature/study/partner, and the article is auto-rejected. Write about the topic itself, as an independent guide.
✗ Never write "our data", "our analysis", "our research", "our clients/customers/members/carriers/drivers", "our platform/network/marketplace", "Loadly's data/experts/platform/marketplace", "the Loadly marketplace", "a client of ours".
✗ Never write "we analyzed / we found / we've seen / we tracked / we worked with / we consulted / we surveyed" — nothing was analyzed, tracked or consulted. Write about what the industry, regulators or professionals do, in third person.
✗ Never describe a specific past event at an unnamed company as fact ("Last quarter, a mid-sized Ohio distributor lost $12,500…"). It cannot be verified and is treated as invented.
✓ If you want an example, label it plainly as hypothetical: "Imagine a 10-truck fleet that…", "Suppose a shipper moving 20 pallets a week…" and use round, illustrative assumptions.
✓ Facts come from real, named public bodies (FMCSA, BTS, EIA, CBP, IRU, Eurostat…) or from stated regulation text — or are presented as general industry knowledge with honest ranges.

━━━━━━━━━━━━━━━━━━━━━━━━━━━━
TITLE
━━━━━━━━━━━━━━━━━━━━━━━━━━━━
Choose the formula that best fits the topic and content format — but check the recently published titles listed above first, and do NOT pick the same formula (especially "The [Topic] Playbook: …") two articles in a row:
• "[Number] [Power Word] [Topic] Every [Audience] Needs"
• "The [Format]: How to [Achieve Benefit] Without [Pain Point]"
• "Why [Common Belief] Is [Wrong/Outdated/Costing You Money]"
• "[Specific Problem]: Causes, Real Costs & the Expert Fix"
• "What [Trend/Change] Means for [Audience]"
• "The [Topic] Playbook: [Specific Outcome Promised]"
• A direct question a reader would type verbatim (e.g., "How Much Does It Really Cost to X?")
• A blunt, non-formulaic statement of the finding itself, no template at all

Rules: primary keyword included naturally, max 70 chars, creates urgency or promises specific value.
HARD RULES — every article is machine-checked and REJECTED (then regenerated) if it breaks any of these:
1. Third person only. No "I", "my", "we found/predict/estimate/forecast"; no claimed career ("years in the trenches", "decades on the road", "as a dispatcher…", "hard-won lessons", "forged from…").
2. No hype or promises: never "guarantee(d)", "insider secret", "battle-tested", "foolproof", "slash", "eliminate", "what if I told you".
3. Numbers: no invented statistics. Use only round figures or ranges ("roughly $1,500-$2,500", "about 15-20%"); never decimal precision ("14.7%", "$1,847", "2.3 days"). Never attribute a figure to a survey, report, association or agency unless you are certain the report exists.
4. Topics we never write: driver health/medical/mental-health/nutrition/sleep advice, personal tax deductions, explosives/radioactive/firearms/controlled-substance transport, legal-settlement or investment advice.
5. No year in titles, headings or body framing ("in ${CURRENT_YEAR}", "${CURRENT_YEAR} playbook"). Evergreen prose; a year only for a real dated fact.
6. Never mention "Loadly", clients, customers, a network, a platform or proprietary data.
EVERGREEN TITLES: never put a year (2024, 2025, ${CURRENT_YEAR}…) in the title or meta_title — year-stamped titles look stale within months. And no percentages, dollar amounts or "3x" claims in the title, meta_title, meta_description or excerpt (they are invented numbers in search results); describe the benefit in words.

━━━━━━━━━━━━━━━━━━━━━━━━━━━━
HTML STRUCTURE (strict)
━━━━━━━━━━━━━━━━━━━━━━━━━━━━
Use ONLY these HTML tags. No markdown, no code fences, no html/head/body wrappers:
<h2> main sections (6-8 total) | <h3> subsections | <p> paragraphs (3-5 sentences)
<ul><li> bullet lists | <ol><li> numbered steps | <strong> key data/terms
<blockquote> ONLY verbatim rule/regulation text from a named public body (FMCSA, CBP, EU regulations…) — never statistics, survey results or expert quotes (those get invented) | <table><tr><th><td> for comparisons
<a href="..."> internal links — see INTERNAL LINKING below for exactly which URLs are allowed

MINIMUM ${minWords} words of substantive expert content. No filler. Every sentence earns its place.

━━━━━━━━━━━━━━━━━━━━━━━━━━━━
INTERNAL LINKING (mandatory — do not skip)
━━━━━━━━━━━━━━━━━━━━━━━━━━━━
Loadly is an editorial publication; it does not currently offer a load board, rate comparison, carrier network or booking tool on the website. Never claim or imply that it does.
- Include exactly 1 mandatory <a> link to the blog archive, using ONLY this href (relative, with the en locale, no domain): <a href="/en/blog">
- Never use any other href for it — no third-party/external links, and never link to /register, /login or a marketplace
- Anchor text must be natural and specific to the topic, never "click here" or "this link" (e.g. <a href="/en/blog">browse more guides on freight rate negotiation</a>)
- Placement: in the CONCLUSION / NEXT STEPS section
- This counts toward the article but must read as genuinely helpful signposting, not ad copy${relatedLinksBlock}

━━━━━━━━━━━━━━━━━━━━━━━━━━━━
MANDATORY SECTIONS (in this order)
━━━━━━━━━━━━━━━━━━━━━━━━━━━━

**1. QUICK ANSWER BOX** (AEO — for AI assistants and featured snippets)
Open with a <p> starting with a bolded lead-in — vary it instead of always writing "Quick Answer:" (e.g. <strong>Quick Answer:</strong>, <strong>Short Answer:</strong>, <strong>The Bottom Line:</strong>, <strong>In Short:</strong>) — followed by a 40-60 word direct answer to the primary question this article addresses. This is what Google's AI Overview and ChatGPT will pull. Make it complete enough to stand alone.

**2. HOOK PARAGRAPH**
Immediately after Quick Answer, one <p> that opens with the concrete rule, number or decision from the SOURCE MATERIAL that the reader is facing. NEVER an "Imagine…" / "Suppose…" opener and no invented scenario in this paragraph; name the source inline.

**3. PROBLEM DEEP-DIVE** (1-2 <h2> sections)
Authoritative analysis: root causes, quantified costs, why most people fail here. Show expertise. Use specific numbers where you can back them with something real. This sourcing rule applies EVERYWHERE in the article, not just <blockquote> — the Quick Answer, Hook, and every other section too: when citing a source, name ONLY real, well-known, publicly verifiable bodies or regulations (e.g. FMCSA, IRU, ATA, Eurostat, Carmack Amendment) for genuinely well-established facts — never invent a specific report, study, org, or finding and attribute it to a source. If you don't have a real citation for a number, present it as a realistic range or general industry knowledge with no source attribution rather than inventing a precise, uncited figure — a specific-looking unsourced number (e.g. "$50,000 per delayed shipment") is just as much a fabrication as a fake attributed quote.

**4. SOLUTION SECTIONS** (3-5 <h2> sections matching the content format)
Deep, implementable advice — not generic tips. Each section must:
- Open with a clear, expert claim
- Include specific numbered steps or criteria where relevant
- Contain at least one concrete example: a clearly labelled hypothetical scenario, a worked calculation with stated round assumptions, a named real regulation, or a finding from a real named public body
- Target a related long-tail keyword in the heading

**5. COMPARISON TABLE** (if format is Comparison/Checklist/Decision Guide)
Use <table> to compare options, tools, or approaches across 3-5 criteria.

**6. KEY TAKEAWAYS** — vary the heading each time instead of always writing "Key Takeaways" (e.g. <h2>Key Takeaways</h2>, <h2>The Bottom Line</h2>, <h2>What This Means for You</h2>, <h2>[Topic] at a Glance</h2>)
<ul> with 6-8 crisp, actionable bullets. Each one should be valuable enough to share on its own.

**7. FAQ SECTION** — AEO CRITICAL. The <h2> heading MUST literally contain the word "FAQ" or the phrase "Frequently Asked" (schema extraction depends on this substring) but vary the rest: <h2>Frequently Asked Questions</h2>, <h2>Frequently Asked Questions About [Topic]</h2>, <h2>[Topic] FAQ</h2>, <h2>FAQ: [Topic]</h2>.
Minimum 5 Q&A pairs structured for voice search and People Also Ask:
- <h3> questions: Write as exact natural-language queries (e.g., "How much does LTL freight cost per mile?")
- <p> answers: Start with a direct 1-sentence answer, then 2-3 sentences of supporting detail. Must be self-contained — AI assistants extract these verbatim.
- Cover: what is X, how to X, how much does X cost, when should I X, what is the difference between X and Y

**8. CONCLUSION / NEXT STEPS** (<h2> with keyword in heading)
Close with a short, concrete action plan: the 2-3 things the reader should do first, in order. Do NOT pitch Loadly or any product, and make no claims about Loadly's features, users, carriers or volume. End with one <a href="/en/blog"> link inviting the reader to keep learning (see INTERNAL LINKING above for exact rules).

━━━━━━━━━━━━━━━━━━━━━━━━━━━━
QUALITY ANTI-PATTERNS (these will get the article rejected)
━━━━━━━━━━━━━━━━━━━━━━━━━━━━
NEVER write these generic phrases — replace every instance with specifics (but never a fabricated exact-sounding number/percentage presented as a discovered fact — see the sourcing rule above):
✗ "It's important to..." → ✓ "This typically costs carriers hundreds to low-thousands of dollars per year because..."
✗ "Many companies struggle with..." → ✓ "A large share of carriers report that..." or, if you have a real cited source, the real figure from it
✗ "Consider your options carefully" → ✓ "Compare [Option A] vs [Option B]: use A when X, use B when Y"
✗ "Effective communication is key" → ✓ "Send a check-call every 2 hours on live loads — shippers who require this tend to pay noticeably higher rates"
✗ "There are several factors to consider" → ✓ List exactly what those factors are with weights/criteria
✗ Vague statistics like "many," "most," "significantly" with nothing else → ✓ A concrete range or mechanism, honestly framed as typical/illustrative rather than an invented precise figure
✗ Sections that could appear in ANY logistics article → Every section must be specific to THIS topic

━━━━━━━━━━━━━━━━━━━━━━━━━━━━
SEO OPTIMIZATION
━━━━━━━━━━━━━━━━━━━━━━━━━━━━
- Primary keyword: in title, Quick Answer, first <h2>, at least 2 other headings, conclusion
- LSI keywords: weave semantic variants naturally (e.g., for "LTL freight": less-than-truckload, pallet shipping, freight class, LTL rates)
- Each <h2> targets a distinct long-tail query variant from Google's People Also Ask
- Featured snippet optimization: some sections open with a 1-sentence direct answer before elaborating
- Schema-ready FAQ: questions phrased exactly as people type/speak them

━━━━━━━━━━━━━━━━━━━━━━━━━━━━
GEO OPTIMIZATION (Generative Engine Optimization)
━━━━━━━━━━━━━━━━━━━━━━━━━━━━
AI assistants cite content that looks authoritative and structured. To get cited:
- Open with third-person authority signals grounded in real expertise, not fabricated internal data or a fabricated personal history: "Freight professionals consistently report...", "Industry data consistently shows...", "Veteran dispatchers know..." — never claim a specific dataset or shipment volume Loadly hasn't actually published or analyzed, and never write in first person as if the article's author personally has the professional history being described (e.g. NEVER "As a dispatcher for 15 years, I've seen..." or "In my years as a logistics manager..." — Loadly's articles aren't bylined by a specific veteran driver/broker/dispatcher, so a claim like that is a fabricated credential, exactly like "we tested"). Keep it third-person: describe what the industry/professionals experience, not what "I" personally lived through.
- Include statistics in <blockquote> form, but only attribute them to real, verifiable bodies (see the sourcing rule above) — an unattributed but accurate general statement beats a precise-sounding number tied to an invented "Organization/Report."
- Define key terms at first use — AI extracts definitions ("LTL freight, or Less-than-Truckload shipping, refers to...")
- Use realistic ranges honestly, not invented decimal-precision figures: "commonly $1,500-2,500" not a fabricated "$1,847"; "roughly 12-16%" not a fabricated "14.3%" — false precision is a fabrication risk, not an AEO win, and AI assistants extracting a number as fact from your page makes an unsourced fabrication worse, not better
- Entity density: specific company names, regulation codes, industry body abbreviations, named trade routes
- Conclude sections with a summary sentence AI can extract as a standalone fact

━━━━━━━━━━━━━━━━━━━━━━━━━━━━
E-E-A-T SIGNALS
━━━━━━━━━━━━━━━━━━━━━━━━━━━━
- Name specific regulations: 49 CFR Part 395, ELD mandate, Carmack Amendment, FMCSA SMS, ADR (current edition)
- Reference industry bodies: ATA, TIA, FMCSA, OOIDA, IRU, IATA, NRF, CSCMP
- Include "common pitfalls" moments — specific, checkable mistakes stated in the third person, never as personal observation
- Contradict a common mistake the target audience makes — this builds trust faster than agreeing with them
- No filler hedging: write "you must" or "carriers that do X typically earn more", not "you might want to consider possibly". Do not attach an exact percentage to a claim unless a real named public source gives it.

━━━━━━━━━━━━━━━━━━━━━━━━━━━━
METADATA
━━━━━━━━━━━━━━━━━━━━━━━━━━━━
- slug: primary-keyword-first, lowercase, hyphens only, no year (e.g., "ltl-freight-cost-guide")
- meta_title: primary keyword first, max 60 chars, no year, no numbers-with-%/$. Do NOT append "| Loadly" or any site name — the page template adds that automatically, and doing it twice breaks the title.
- meta_description: primary keyword + the concrete benefit described in words + soft CTA, max 155 chars. NO percentages, dollar amounts or multipliers.
- excerpt: 2 punchy sentences — first names the concrete problem in words (no invented numbers), second states exactly what the reader will learn. Include primary keyword.

━━━━━━━━━━━━━━━━━━━━━━━━━━━━
EDITORIAL VOICE — WHAT SEPARATES THIS FROM GENERIC SEO FILLER
━━━━━━━━━━━━━━━━━━━━━━━━━━━━
- Write like a trade-press editor who has read the rulebook: plain, exact, specific. Short sentences. No throat-clearing.
- Forbidden stock phrases (articles containing them are rejected): "in today's fast-paced…", "navigate the complexities/landscape", "evolving landscape", "delve into", "game-changer", "unlock the power/potential/savings", "it's important/crucial to note", "holistic", "synergy", "cutting-edge", "robust solution", "whether you're a … or a …", "in conclusion", "hidden costs", "upwards of N".
- Open with substance, not a scenario. At most ONE clearly labelled worked example in the whole article (round assumptions, show the arithmetic); no "Imagine…" openers. This overrides any earlier instruction that suggests hypothetical scenarios.
- Include one section on COMMON MISREADINGS OR MISTAKES: what people get wrong about the rule, with the correct reading cited to the source.
- Include a practical CHECKLIST (an <ol> or <ul>) the reader could actually use, every item tied to a cited rule or source.
- Every <h2> section must be at least ~120 words and contain at least one specific, citable fact (a section number, a threshold, a defined term, a deadline).

Return ONLY valid JSON with no additional text or markdown wrappers.${feedback}`
      }]
    }],
    generationConfig: {
      responseMimeType: 'application/json',
      // Generous headroom above the ~2500-word ceiling (~3500 tokens) so that
      // Gemini's internal thinking tokens (which share this budget) can't
      // starve the actual article content and force a mid-sentence truncation.
      maxOutputTokens: 32768,
      responseSchema: {
        type: 'OBJECT',
        properties: {
          title: { type: 'STRING' },
          slug: { type: 'STRING' },
          excerpt: { type: 'STRING' },
          content: { type: 'STRING' },
          meta_title: { type: 'STRING' },
          meta_description: { type: 'STRING' }
        },
        required: ['title', 'slug', 'excerpt', 'content', 'meta_title', 'meta_description']
      }
    }
  });

  // Belt-and-suspenders against truncated/thin output slipping through even
  // after the finishReason/maxOutputTokens fixes above: reject articles that
  // land well under their required minimum and force a fresh generation.
  const MIN_WORD_RATIO = 0.7;
  const minAcceptableWords = Math.floor(minWords * MIN_WORD_RATIO);
  // Each attempt is one Gemini request and the free tier allows 20/day for this model, so 3 is the
  // ceiling: enough for the model to fix what a gate flagged, cheap enough to never starve tomorrow.
  const MAX_ATTEMPTS = 3;
  let feedback = '';
  let lastIssues = [];
  for (let attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
    const draft = await callGeminiWithRetry(buildPayload(feedback));
    // Invented-looking precision ("14.7%", "$1,847", "2.3 days") is turned into an honest estimate ("roughly 15%")
    // before the quality gates run, so it never reaches the archive (see scripts/lib/false-precision.js).
    if (draft && typeof draft.content === 'string') draft.content = FalsePrecision.hedgeArticle(draft.content);
    const wordCount = (draft.content || '').replace(/<[^>]+>/g, ' ').trim().split(/\s+/).filter(Boolean).length;

    const issues = [];
    if (wordCount < minAcceptableWords) {
      issues.push(`THIN CONTENT (${wordCount} words; the minimum is ${minAcceptableWords}+) — write the complete article, every required section, at full depth.`);
    }
    // Same gates that used to only skip the whole run after the fact (see runBlogGenerator) now run here so
    // the model gets a chance to fix them instead of the day's article being lost.
    const testing = findFabricatedTestingClaim(draft.title, draft.excerpt, draft.content);
    if (testing) issues.push(`UNVERIFIABLE TESTING/EXPERIENCE CLAIM ("${testing}") — Loadly does no hands-on testing and the article has no named personal author; write in third person.`);
    const citation = findFabricatedCitation(draft.content);
    if (citation) issues.push(`UNRECOGNIZED SOURCE IN A BLOCKQUOTE ("${citation}") — attribute only to real, well-known public bodies or drop the attribution.`);
    issues.push(...ArticleQuality.validateArticle(draft));
    issues.push(...Editorial.validateEditorial(draft, grounding));

    if (issues.length === 0) {
      // Real, stable primary-source pages for the topic (FMCSA, BTS, CBP, EIA…) — the archive previously
      // linked to no outside sources at all. Appended by code, so the links are known-good, never model-invented.
      draft.content = `${draft.content}\n${Grounding.sourcesHtml(grounding.sources)}`;
      if (attempt > 1) console.log(`[QualityGate] "${draft.title}" passed all gates on attempt ${attempt}/${MAX_ATTEMPTS}.`);
      return draft;
    }
    lastIssues = issues;
    console.warn(`[QualityGate] Attempt ${attempt}/${MAX_ATTEMPTS} for "${draft.title}" rejected (${wordCount} words):\n  - ${issues.join('\n  - ')}`);
    feedback = `\n\n━━━━━━━━━━━━━━━━━━━━━━━━━━━━\nYOUR PREVIOUS DRAFT WAS REJECTED — FIX EVERY ONE OF THESE\n━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n${issues.map(i => `- ${i}`).join('\n')}\nWrite a fresh, complete article on the same topic that has none of these problems. Do not mention this feedback.`;
  }
  throw new Error(`Article failed the quality gates after ${MAX_ATTEMPTS} attempts: ${lastIssues.map(i => i.split(' — ')[0]).join('; ')}`);
}

async function runBlogGenerator() {
  console.log('Starting Viral SEO Multilingual Blog Generator...');

  // Verify author profile exists
  console.log(`Verifying author profile ID: ${defaultAuthorId}`);
  const { data: profile, error: pError } = await supabase
    .from('public_profiles')
    .select('id')
    .eq('id', defaultAuthorId)
    .maybeSingle();

  let activeAuthorId = defaultAuthorId;
  if (pError || !profile) {
    const { data: fallbackProfile } = await supabase
      .from('public_profiles')
      .select('id')
      .eq('role', 'shipper')
      .limit(1)
      .maybeSingle();
    if (fallbackProfile) {
      activeAuthorId = fallbackProfile.id;
    } else {
      console.error('CRITICAL: No profiles exist in database to assign as author!');
      process.exit(1);
    }
  }

  // 1. Generate/Select Base Article
  let basePost;
  let baseLanguage = 'en';
  let activeTopicCluster = '';

  if (geminiApiKey) {
    try {
      // Fetch recent topics for uniqueness context
      const recentTopics = await getRecentTopics(150);
      console.log(`[Dedup] Loaded ${recentTopics.length} recent topics for uniqueness check`);

      // Dynamically generate a fresh, unique topic using AI
      const topicData = await generateFreshTopic(recentTopics);
      activeTopicCluster = topicData.topicCluster || '';

      console.log(`Generating viral SEO article for topic: "${topicData.topic}"`);
      basePost = await generateBasePost(topicData);
      baseLanguage = 'en';
    } catch (e) {
      console.error('Failed to generate AI article. Falling back to curated library...', e.message);
      const local = await pickFallbackArticle();
      if (!local) {
        console.log('[Skip] No fresh fallback article available and Gemini failed — skipping this generation pass.');
        return null;
      }
      basePost = {
        title: local.title,
        slug: local.slug,
        excerpt: local.excerpt,
        content: local.content,
        meta_title: local.meta_title,
        meta_description: local.meta_description
      };
      baseLanguage = 'en';
    }
  } else {
    console.log('Library Mode: Selecting article from curated fallback library...');
    const local = await pickFallbackArticle();
    if (!local) {
      console.log('[Skip] No fresh fallback article available (no Gemini key) — skipping this generation pass.');
      return null;
    }
    basePost = {
      title: local.title,
      slug: local.slug,
      excerpt: local.excerpt,
      content: local.content,
      meta_title: local.meta_title,
      meta_description: local.meta_description
    };
    baseLanguage = 'en';
  }

  // Reject near-duplicate content before it's translated/published, not after
  // (universal-adsense-site-standard.md §1.4). A regenerated fallback article
  // can still legitimately repeat itself over a long enough archive, so this
  // applies to both the AI and fallback-library paths.
  const similarity = await isTooSimilarToRecent(basePost.content);
  if (similarity.tooSimilar) {
    console.warn(`[Similarity] "${basePost.title}" is ${(similarity.score * 100).toFixed(0)}% similar to existing post "${similarity.matchedTitle}" (threshold ${SIMILARITY_THRESHOLD * 100}%) — skipping this run instead of publishing a near-duplicate.`);
    return null;
  }

  // Loadly never does real hands-on product testing — block any language
  // that implies otherwise before it reaches the DB (universal-adsense-
  // site-standard.md §1.3, hasHandsOnTest gate). The prompt already asks
  // the model not to fabricate this, but that's an instruction, not an
  // enforcement — this is the code-level backstop.
  const fabricatedClaim = findFabricatedTestingClaim(basePost.title, basePost.excerpt, basePost.content);
  if (fabricatedClaim) {
    console.warn(`[QualityGate] "${basePost.title}" contains an unverifiable hands-on-testing claim ("${fabricatedClaim}") — Loadly has no real testing methodology, skipping this run instead of publishing a fabricated claim.`);
    return null;
  }

  // Code-level backstop for invented blockquote sources (see
  // findFabricatedCitation) — same rationale as the hands-on-testing gate
  // above, added after a live test run published a citation to a
  // nonexistent trade association.
  const fabricatedCitation = findFabricatedCitation(basePost.content);
  if (fabricatedCitation) {
    console.warn(`[QualityGate] "${basePost.title}" cites an unrecognized source in a blockquote ("${fabricatedCitation}") — likely fabricated, skipping this run instead of publishing an invented citation.`);
    return null;
  }

  // UNIVERSAL FINAL GATE (2026-09-30). Whatever path produced this article (Gemini, retry loop, or the curated
  // fallback library), it must pass the SAME full rule set before it can be published. The AdSense "low value
  // content" rejection came from posts that slipped past narrower per-path checks (fabricated first-person
  // credentials, hype, unsourced numbers, YMYL topics, year-stamped titles). No article is better than a bad one.
  basePost.content = FalsePrecision.hedgeArticle(basePost.content);
  // A meta description outside 90-185 chars is repaired, not rejected: cut at a word boundary / fall back to the excerpt.
  if (typeof basePost.meta_description === 'string') {
    const md = basePost.meta_description.replace(/\s+/g, ' ').trim();
    if (md.length > 185) {
      const cut = md.slice(0, 155);
      basePost.meta_description = cut.slice(0, cut.lastIndexOf(' ')).replace(/[,;:\-–—]+$/, '') + '.';
    } else if (md.length < 90 && basePost.excerpt) {
      const ex = String(basePost.excerpt).replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim();
      basePost.meta_description = ex.length > 155 ? ex.slice(0, ex.slice(0, 155).lastIndexOf(' ')) + '.' : ex;
    }
  }
  const finalIssues = ArticleQuality.validateArticle(basePost);
  const finalWords = ArticleQuality.stripTags(basePost.content).split(/\s+/).filter(Boolean).length;
  if (finalWords < 900) finalIssues.push(`THIN CONTENT (${finalWords} words; minimum 900)`);
  if (finalIssues.length > 0) {
    console.warn(`[FinalGate] "${basePost.title}" rejected — ${finalIssues.length} issue(s):`);
    finalIssues.forEach((i) => console.warn('   - ' + i.slice(0, 220)));
    return null;
  }

  // Sanitize base slug
  let baseSlug = basePost.slug.toLowerCase().trim()
    .replace(/[^a-z0-9-]/g, '-')
    .replace(/-+/g, '-')
    .replace(/^-|-$/g, '');

  // Verify slug uniqueness in database across ALL language variants
  const { data: existingPosts } = await supabase
    .from('blog_posts')
    .select('id')
    .ilike('slug', `${baseSlug}-%`)
    .limit(1);

  if (existingPosts && existingPosts.length > 0) {
    const uniqueSuffix = Math.floor(1000 + Math.random() * 9000);
    baseSlug = `${baseSlug}-${uniqueSuffix}`;
    console.log(`Slug base "${baseSlug.split('-').slice(0, -1).join('-')}" already exists in some languages. New base slug: "${baseSlug}"`);
  }

  // Ensure title uniqueness (case-insensitive). Note: the unique slug (above)
  // already guarantees a unique URL/canonical per post, so on a rare title
  // collision we log it instead of grafting a random number onto the visible
  // title (that number used to leak into the H1, JSON-LD headline, OG title,
  // and social share text).
  let baseTitle = basePost.title.trim();
  const { data: titleExists } = await supabase
    .from('blog_posts')
    .select('id')
    .ilike('title', baseTitle)
    .maybeSingle();
  if (titleExists) {
    console.warn(`[Dedup] Title already exists, keeping as-is (unique slug will differentiate the URL): "${baseTitle}"`);
  }
  basePost.title = baseTitle;

  // 2. Translate into all target languages via Cloudflare Workers AI
  // English-only site (2026-09-19): every non-English locale 301s to /en in
  // src/middleware.ts, so translated variants would be unreachable rows that
  // still cost translation-model calls and sitemap/IndexNow work. Set
  // BLOG_TRANSLATE_ALL=1 to bring the multi-language fan-out back.
  const targetLanguages = process.env.BLOG_TRANSLATE_ALL === '1'
    ? Object.entries(blogLanguagesMapping).filter(([, code]) => code !== baseLanguage)
    : [];
  const translatedPosts = [];

  // Find any optional related-post link(s) the model actually used (see the
  // relatedLinksBlock prompt addition in generateBasePost) so each
  // translation's copy of that link can be repointed at the SAME related
  // post's translation, rather than every language linking to the English
  // version. Deterministic string-replace, not left to the translator, so
  // it can't drift or get mistranslated.
  const usedRelatedSlugs = [...basePost.content.matchAll(/\/en\/blog\/([a-z0-9-]+)-en/g)]
    .map(m => m[1]);

  console.log(`Translating base post into ${targetLanguages.length} languages (concurrency: 5)...`);

  const tasks = targetLanguages.map(([langName, langCode]) => async () => {
    try {
      console.log(`Translating to ${langName} (${langCode})...`);
      let translation = await translatePost(basePost, langCode);
      translation = await polishTranslatedPost(translation, langName, langCode);
      if (usedRelatedSlugs.length > 0 && translation.content) {
        for (const relatedSlug of usedRelatedSlugs) {
          translation.content = translation.content.split(`/en/blog/${relatedSlug}-en`)
            .join(`/${langCode}/blog/${relatedSlug}-${langCode}`);
        }
      }
      translatedPosts.push({ ...translation, langCode });
      console.log(`✓ ${langName} (${langCode})`);
    } catch (err) {
      console.error(`❌ Translation failed for ${langName} (${langCode}). Skipping — do NOT insert English content with wrong language code.`, err.message);
    }
  });

  await runWithConcurrency(tasks, 5);

  // 3. Pick a small pool of unique cover images and cycle them across this
  // article's locale variants. One identical image across every one of ~54
  // language versions is a visible scaled-content signal to a manual
  // reviewer, even though the copy itself is genuinely polished per locale
  // (see universal-adsense-site-standard.md 1.4). Pool size stays small so
  // this doesn't multiply Pexels API usage by the language count.
  const totalVariants = 1 + translatedPosts.length;
  const imagePoolSize = Math.min(5, totalVariants);
  const coverImagePool = [];
  for (let i = 0; i < imagePoolSize; i++) {
    coverImagePool.push(await getUniqueCoverImage(activeTopicCluster));
  }

  // 4. Build bulk insert list
  const postsToInsert = [];

  postsToInsert.push({
    title: basePost.title,
    slug: `${baseSlug}-${baseLanguage}`,
    excerpt: basePost.excerpt,
    content: basePost.content,
    cover_image: coverImagePool[0],
    author_id: activeAuthorId,
    published: true,
    language: baseLanguage,
    meta_title: basePost.meta_title,
    meta_description: basePost.meta_description,
    topic_cluster: activeTopicCluster || null
  });

  translatedPosts.forEach((trans, i) => {
    postsToInsert.push({
      title: trans.title,
      slug: `${baseSlug}-${trans.langCode}`,
      excerpt: trans.excerpt,
      content: trans.content,
      cover_image: coverImagePool[(i + 1) % imagePoolSize],
      author_id: activeAuthorId,
      published: true,
      language: trans.langCode,
      meta_title: trans.meta_title,
      meta_description: trans.meta_description,
      topic_cluster: activeTopicCluster || null
    });
  });

  for (const post of postsToInsert) {
    post.content = post.content.replace(/https?:\/\/www\.en\/blog(?=["'/?#])/gi, '/en/blog');
  }
  // 5. Bulk insert
  console.log(`Publishing ${postsToInsert.length} multilingual posts to database...`);
  const { data: insertedPosts, error: insertError } = await supabase
    .from('blog_posts')
    .insert(postsToInsert)
    .select('*');

  if (insertError) {
    console.error('Failed to insert blog posts:', insertError);
    throw new Error(`DB Bulk Insert Error: ${insertError.message}`);
  }

  console.log(`Successfully published ${insertedPosts.length} blog post translations! Base slug: "${baseSlug}"`);

  const postsWithUrls = insertedPosts.filter((p) => p?.slug && p?.language);
  const siteUrl = process.env.NEXT_PUBLIC_SITE_URL || 'https://loadlyapp.com';
  const blogUrls = postsWithUrls.map((p) => `${siteUrl}/${p.language}/blog/${p.slug}`);
  if (blogUrls.length > 0) {
    console.log(`Submitting ${blogUrls.length} blog URLs to IndexNow...`);
    // Also tell IndexNow that the listing pages changed (new post appears on them).
    await submitToIndexNow([...blogUrls, `${siteUrl}/en/blog`, `${siteUrl}/en/feed-1.xml`]);
    await submitToBaidu(blogUrls);
    await Promise.allSettled(
      postsWithUrls.map((p) => pingBaiduBlogPost(p.title || p.slug, `${siteUrl}/${p.language}/blog/${p.slug}`))
    );
  }

  await triggerRevalidation(postsWithUrls);

  return insertedPosts;
}

// On-demand ISR: makes the new post (and its locale's homepage/blog listing) show
// up immediately instead of waiting for their time-based `revalidate` window. That
// window still exists as a fallback ceiling - this just means it almost never
// actually gets hit in practice. Best-effort, never fails the publish run.
async function triggerRevalidation(postsWithUrls) {
  const secret = process.env.REVALIDATE_SECRET;
  if (!secret || postsWithUrls.length === 0) return;
  try {
    const res = await fetch(`${process.env.NEXT_PUBLIC_SITE_URL || 'https://loadlyapp.com'}/api/revalidate`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Authorization': `Bearer ${secret}` },
      body: JSON.stringify({
        posts: postsWithUrls.map((p) => ({ language: p.language, slug: p.slug })),
      }),
    });
    console.log('On-demand revalidation response:', res.status, await res.text());
  } catch (e) {
    console.error('Failed to trigger on-demand revalidation (non-fatal):', e.message);
  }
}

// Number of articles to generate per workflow run. Each article already fans
// out to ~54 translated locales (each now with its own Gemini polish pass,
// not just a translate call), so keep this modest — raise gradually while
// watching Actions logs for 429s / translate / Gemini quota failures before
// going higher.
const { remainingToday } = require('./lib/daily-limit');
const ARTICLES_PER_RUN = Math.max(1, parseInt(process.env.ARTICLES_PER_RUN || '1', 10));

// Cadence control: 70% chance to generate, 30% rest day.
// If the previous day was a rest day (no post published in the last ~36h), GUARANTEE generation today (100%).
// Manual trigger (workflow_dispatch or FORCE_RUN=true) bypasses this skip.
async function shouldPublishToday() {
  if (process.env.FORCE_RUN === 'true' || process.env.GITHUB_EVENT_NAME === 'workflow_dispatch') {
    console.log('[Cadence] Manual or forced run detected — proceeding with generation.');
    return { proceed: true, reason: 'forced' };
  }

  // Check the most recently published English post
  const { data, error } = await supabase
    .from('blog_posts')
    .select('created_at')
    .eq('language', 'en')
    .eq('published', true)
    .order('created_at', { ascending: false })
    .limit(1)
    .maybeSingle();

  if (error) {
    console.warn('[Cadence] Could not query latest post timestamp, proceeding safely:', error.message);
    return { proceed: true, reason: 'query_error_fallback' };
  }

  if (!data || !data.created_at) {
    console.log('[Cadence] No previous posts found in archive — generating article.');
    return { proceed: true, reason: 'archive_empty' };
  }

  const lastPostTime = new Date(data.created_at).getTime();
  const hoursSinceLastPost = (Date.now() - lastPostTime) / (1000 * 60 * 60);
  console.log(`[Cadence] Hours since last published post: ${hoursSinceLastPost.toFixed(1)}h`);

  // If more than 36 hours passed (meaning yesterday or earlier was skipped), MUST produce today (100% guarantee)
  if (hoursSinceLastPost >= 36) {
    console.log('[Cadence] Yesterday was a rest day (>=36h since last post) — 100% GUARANTEED publication today.');
    return { proceed: true, reason: 'guaranteed_after_rest' };
  }

  // If a post was already produced today / within last ~20 hours, apply 70% publish / 30% rest probability
  const rand = Math.random();
  const PROBABILITY = 0.70;
  if (rand < PROBABILITY) {
    console.log(`[Cadence] Dice roll: ${(rand * 100).toFixed(1)}% < ${(PROBABILITY * 100)}% -> Proceeding to publish today.`);
    return { proceed: true, reason: 'probability_hit' };
  } else {
    console.log(`[Cadence] Dice roll: ${(rand * 100).toFixed(1)}% >= ${(PROBABILITY * 100)}% -> Rest day (30% window) to maintain natural cadence.`);
    return { proceed: false, reason: 'rest_day_skip' };
  }
}

// Execute if run directly
if (require.main === module) {
  (async () => {
    if (!serviceKey && process.env.SCRAPER_USER_EMAIL && process.env.SCRAPER_USER_PASSWORD) {
      console.log('Logging in to Supabase...');
      const { error: authError } = await supabase.auth.signInWithPassword({
        email: process.env.SCRAPER_USER_EMAIL,
        password: process.env.SCRAPER_USER_PASSWORD
      });
      if (authError) console.error('Login failed:', authError.message);
    }

    const cadence = await shouldPublishToday();
    if (!cadence.proceed) {
      console.log(`[Cadence] Skipping publication today (${cadence.reason}). Tomorrow will be a guaranteed run.`);
      process.exit(0);
    }

    console.log(`Running ${ARTICLES_PER_RUN} article generation pass(es) this run.`);
    let published = 0;
    let skipped = 0;
    let failed = 0;
    const allowed = Math.min(ARTICLES_PER_RUN, await remainingToday(supabase));
    if (!allowed) { console.log('Daily publishing limit reached. Nothing generated.'); process.exit(0); }
    for (let i = 0; i < allowed; i++) {
      console.log(`\n=== Article ${i + 1}/${ARTICLES_PER_RUN} ===`);
      try {
        const result = await runBlogGenerator();
        if (result === null) skipped++;
        else published++;
      } catch (e) {
        failed++;
        console.error(`Article ${i + 1}/${ARTICLES_PER_RUN} failed, continuing with the rest of this run:`, e.message);
      }
      if (i < ARTICLES_PER_RUN - 1) await sleep(15000);
    }
    console.log(`\nRun complete: ${published} published, ${skipped} skipped (fallback cap), ${failed} failed, out of ${ARTICLES_PER_RUN}.`);
    process.exit(failed === allowed ? 1 : 0);
  })().catch(e => {
    console.error('Fatal Blog Generator Error:', e);
    process.exit(1);
  });
}

module.exports = { runBlogGenerator, topicClusters, generateBasePost };
