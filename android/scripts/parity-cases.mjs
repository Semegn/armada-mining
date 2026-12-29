// Runs the website's own calculations (taken from src/App.jsx) on generated figures and writes the
// questions and answers to a file. ParityTest in android/core gives the same figures to the Android
// versions and compares the answers. The time zone is the TZ setting this script is started with.
//   TZ=Africa/Addis_Ababa node android/scripts/parity-cases.mjs <output file> [seed]
import { writeFileSync } from 'node:fs';
import { app, balanceMemo, dashboardCalc, sandbox } from './website.mjs';

const [, , outFile, seedArg = '1'] = process.argv;
const HOUR = 3600000;
// Evening in Addis Ababa, already the next day further east: "today" differs by time zone.
const now = Date.UTC(2026, 2, 28, 22, 40, 12, 345) + (Number(seedArg) % 7) * 31 * HOUR;

const cut = (pattern, what) => {
  const m = app.match(pattern);
  if (!m) throw new Error(`${what} was not found in src/App.jsx`);
  return m[1];
};
const calWeeks = cut(/const calWeeks = useMemo\(\(\) => \{([\s\S]*?)\n  \}, \[viewYear, viewMonth\]\);/, 'The calendar');
const historyEntry = cut(/^function HistoryEntry\([^\n]*\n([\s\S]*?)\n  return \(\n    <div/m, 'The history entry');

const web = sandbox([
  'todayISO', 'weekStart', 'addDays', 'daysBetween', 'fmtETB', 'fmtNum', 'fmtBarrels', 'weeklySnap',
  'canAddPrimary', 'canEditPrimary', 'phaseHistory', 'resultPhase', 'VEIN_STATES', 'pitProgress', 'sumOf', 'byNewest', 'openFirst',
  'shaftStats', 'primarySnap', 'withResets', 'isPrimarySite', 'mapUrl', 'CATEGORIES', 'CREDIT_CATEGORIES', 'PRIMARY_CATEGORIES',
  'primaryCategories', 'EXCAVATOR_FIELDS', 'MONTH_NAMES', 'DAY_NAMES', 'HISTORY_FIELDS', 'HISTORY_TITLE_FIELDS', 'HISTORY_IGNORED_FIELDS',
  'HISTORY_PAGE_SIZE', 'asRecord', 'fmtHistoryValue', 'EN_STRINGS', 'SUPPORTED_LOCALES', 'thumbPath', 'withThumbs', 'TELEGRAM_BOT_VERSION', 'MockQueryBuilder',
], {
  now,
  extra: `${dashboardCalc()}\n${balanceMemo()}
function calendarWeeks(viewYear, viewMonth) {${calWeeks}\n}
const useT = () => ({ t: (k) => EN_STRINGS[k] || k });
function historyText(entry, shaftNames = {}) {${historyEntry}\nreturn { title, lines: lines.map(([, text]) => text), who, action: action.key };\n}
function mock(table) { return new MockQueryBuilder(table); }
function stored(table) { return JSON.parse(localStorage.getItem('armada_demo_' + table)); }`,
});

// ---- Generated figures ----------------------------------------------------------------------
let state = (Number(seedArg) * 2654435761) >>> 0;
const rnd = () => { state = (state + 0x6D2B79F5) >>> 0; let x = state; x = Math.imul(x ^ (x >>> 15), x | 1); x ^= x + Math.imul(x ^ (x >>> 7), x | 61); return ((x ^ (x >>> 14)) >>> 0) / 4294967296; };
const int = (a, b) => a + Math.floor(rnd() * (b - a + 1));
const pick = (list) => list[int(0, list.length - 1)];
const maybe = (p, v, other) => (rnd() < p ? v() : other);
const day = (span = 40) => new Date(now - int(-3, span) * 86400000).toISOString().slice(0, 10);
const amount = () => pick([() => int(0, 900000), () => int(0, 9000000) / 100, () => rnd() * 1e6, () => 0, () => int(1, 9) * 0.1]);
// Figures arrive as numbers, but also as text, null or not at all.
const odd = (n) => { const r = rnd(); return r < 0.82 ? n : r < 0.9 ? String(n) : r < 0.94 ? null : r < 0.97 ? '' : undefined; };
const hours = () => odd(pick([int(0, 12), int(0, 24) / 2, Math.round(rnd() * 120) / 10]));
const list = (max, make) => Array.from({ length: int(0, max) }, (_, i) => make(i));
const newestFirst = (rows) => rows.sort((a, b) => (a.date < b.date ? 1 : a.date > b.date ? -1 : 0));

const inputs = (primary) => ({
  id: 'inputs', gold_price: pick([8200, 7300.5]), landowner_share: pick([0.3, 0.25, 0, 0.333, '0.3']), target_cash_reserve: pick([500000, 200000, 0, null]),
  efficiency_threshold: pick([2, 0, 1.5]), opening_cash: pick([1200000, 600000, 0, 12345.67, '50000']), machine_hrs_opening: pick([450, 40, 0, 99.5, 120]),
  fuel_barrels_opening: pick([60, 12, 2, 1, 0.5, 0]),
  ...(primary ? { sack_kg: pick([25, 30, 0, null]), cutoff_g_per_sack: pick([0.4, 0.35, null, 0]), excavator_on: pick([true, true, false, null, undefined]) } : {}),
});
const log = (i) => ({ id: `log-${i}`, date: day(), cleaning_hrs: hours(), prep_hrs: hours(), idle_hrs: hours(), gold_g: odd(int(0, 600) / 10), fuel_received_barrels: odd(pick([0, 1, 2, 0.5])) });
const tx = (cats) => (i) => {
  const type = pick(['expense', 'expense', 'credit']);
  const category = type === 'credit' ? pick(web.CREDIT_CATEGORIES) : pick([...cats, 'Fuel', 'Machine Rental', 'Loan Return', 'Profit Share']);
  return {
    id: `tx-${i}`, date: day(), type, category, amount: maybe(0.95, () => amount()(), pick([null, '1500.25'])),
    ...(category === 'Fuel' ? { fuel_barrels_topped_up: odd(int(0, 20)) } : {}), ...(category === 'Machine Rental' ? { machine_hrs_topped_up: odd(int(0, 120)) } : {}),
    ...(category === 'Gold Sale' ? { gold_grams_sold: odd(int(0, 900) / 10) } : {}),
  };
};
const shaft = (i) => {
  const kind = pick(['pit', 'shaft']);
  const history = pick([undefined, null, [], list(3, () => ({ phase: pick(['production', 'exploration']), from: day() }))]);
  return {
    id: `s${i}`, name: pick([`Pit ${i}`, `Shaft ${i}`, `pit ${i}`, `Éast ${i}`, `A-${i}`, `${i} North`]), kind, opened_on: day(60), production_from: pick([null, null, day(), undefined]),
    phase_history: history, closed_on: maybe(0.2, day, pick([null, undefined])), latitude: pick([10.0712, null, '', undefined, 9]), longitude: pick([34.5423, null, 34.1, 38]),
    map_link: pick([null, '', 'https://maps.app.goo.gl/x']),
  };
};
const reset = (i) => ({
  id: `r${i}`, site_id: 'site', date: day(), created_at: pick([`2026-03-0${int(1, 9)}T10:00:00.${int(1, 999)}+00:00`, `2026-03-0${int(1, 9)}T10:00:00+00:00`, null]),
  fuel_barrels: pick([null, 5, 0, '', '12', undefined]), machine_hrs: pick([null, 100, 45.5, undefined]), cash_etb: pick([null, 250000, 0, 1234.56]), reason: 'Counted',
});

// ---- Questions and answers -------------------------------------------------------------------
const cases = [];
const encode = (v) => {
  if (v === undefined) return { $: 'undefined' };
  if (typeof v === 'number' && (!Number.isFinite(v) || Object.is(v, -0))) return { $: Object.is(v, -0) ? '-0' : String(v) };
  if (Array.isArray(v)) return v.map(encode);
  if (v && typeof v === 'object') return Object.fromEntries(Object.entries(v).filter(([, x]) => x !== undefined).map(([k, x]) => [k, encode(x)]));
  return v;
};
const ask = (fn, args, run) => {
  let answer;
  try { answer = { value: encode(run()) }; } catch (e) { answer = { error: String(e.message) }; }
  cases.push({ fn, args: encode(args), ...answer });
};

ask('today', [], () => web.todayISO());
for (let i = 0; i < 400; i++) {
  const d = pick([day(900), `20${int(20, 40)}-${String(int(1, 12)).padStart(2, '0')}-${String(int(1, 28)).padStart(2, '0')}`]);
  ask('weekStart', [d], () => web.weekStart(d));
  const n = int(-400, 400);
  ask('addDays', [d, n], () => web.addDays(d, n));
  const e = day(900);
  ask('daysBetween', [d, e], () => web.daysBetween(d, e));
}
ask('weekStart', [''], () => web.weekStart(''));
for (let y = 2024; y <= 2028; y++) for (let m = 0; m < 12; m++) ask('calendarWeeks', [y, m], () => web.calendarWeeks(y, m));

const numbers = [0, -0, 1, -1, 0.5, 1.5, 2.5, -0.5, -1.5, 0.05, 0.15, 0.25, 0.35, 1.005, 1.045, 2.675, -0.04, -0.4, 0.949, 0.951, 999.95, 999999.5, 1234567.891, 1e15, 1e21, 1.7976931348623157e308,
  5e-324, 1e-7, 123456789012345680000, NaN, Infinity, -Infinity, null, 9.95, 9.949999999999999, 0.1 + 0.2, 1.1 * 3, 59.99999999999999, 11.95, 11.949];
for (let i = 0; i < 900; i++) numbers.push(pick([() => rnd() * 1000, () => (rnd() - 0.5) * 1e7, () => int(-9999, 9999) / 100, () => int(-99999, 99999) / 1000, () => int(0, 2000) / 20])());
for (const n of numbers) {
  ask('fmtETB', [n], () => web.fmtETB(n));
  ask('fmtBarrels', [n], () => web.fmtBarrels(n));
  for (const d of [0, 1, 2]) ask('fmtNum', [n, d], () => web.fmtNum(n, d));
  if (typeof n === 'number' && Number.isFinite(n)) { ask('fmtHistoryValue', [n], () => web.fmtHistoryValue(n)); ask('string', [n], () => String(n)); }
}

for (let i = 0; i < 350; i++) {
  const primary = i % 2 === 1;
  const inp = inputs(primary);
  const logs = newestFirst(list(14, log));
  const txs = newestFirst(list(16, tx(primary ? web.PRIMARY_CATEGORIES : web.CATEGORIES)));
  const shafts = list(5, shaft);
  const own = () => pick([...shafts.map((s) => s.id), 'gone']);
  const sacks = newestFirst(list(18, (k) => ({ id: `c${k}`, shaft_id: own(), date: day(), sacks: odd(int(0, 40)), depth_m: pick([null, undefined, '', 0, 4.5, '7.5', 12]), vein: pick([null, undefined, 'found', 'lost', 'lost', 'not_reached']) })));
  const results = newestFirst(list(14, (k) => ({ id: `m${k}`, shaft_id: own(), date: day(), sacks_milled: odd(int(0, 60)), gold_g: odd(int(0, 300) / 10) })));
  const exc = newestFirst(list(12, (k) => ({ id: `e${k}`, date: day(20), exploration_hrs: hours(), production_hrs: hours(), idle_hrs: hours(), excavator_fuel_barrels: odd(int(0, 6) / 2), mill_fuel_barrels: odd(int(0, 4) / 2) })));
  const resets = newestFirst(list(3, reset));
  const site = primary ? { id: 'site', site_type: 'primary' } : pick([{ id: 'site' }, { id: 'site', site_type: null }, { id: 'site', site_type: 'alluvial' }]);
  const week = web.weekStart(day());
  ask('weeklySnap', [inp, logs, txs, week], () => web.weeklySnap(inp, logs, txs, week));
  ask('dashboardSnap', [inp, logs, txs], () => web.dashboardSnap(inp, logs, txs));
  ask('primarySnap', [inp, shafts, sacks, results, exc, txs], () => web.primarySnap(inp, shafts, sacks, results, exc, txs));
  ask('shaftStats', [shafts, sacks, results, 0.4], () => web.shaftStats(shafts, sacks, results, 0.4));
  const dates = [day(), day(), web.todayISO()];
  ask('siteBalance', [site, inp, logs, txs, resets, shafts, results, exc, dates], () => {
    const b = web.siteBalance(site, inp, logs, txs, resets, shafts, results, exc);
    const at = dates.map((d) => { const s = b.at(d); return { fuelRemainingBarrels: s.fuelRemainingBarrels, machineHrsRemaining: s.machineHrsRemaining, cashOnHand: s.cashOnHand }; });
    // What the Dashboard then shows from those rows.
    const shown = primary ? web.primarySnap(inp, shafts, sacks, results, exc, b.transactions) : web.dashboardSnap(inp, logs, b.transactions);
    return { transactions: b.transactions, gaps: b.gaps, at, shown };
  });
  ask('openFirst', [shafts], () => [...shafts].sort(web.openFirst).map((s) => s.id));
  ask('byNewest', [sacks], () => [...sacks].sort(web.byNewest).map((s) => s.id));
  for (const s of shafts) {
    ask('pitProgress', [s.id, sacks], () => web.pitProgress(s.id, sacks));
    ask('phaseHistory', [s], () => web.phaseHistory(s));
    const d = day();
    ask('resultPhase', [s, d], () => web.resultPhase(s, d));
    ask('mapUrl', [s], () => web.mapUrl(s));
  }
}
ask('weeklySnap', [null, [], [], '2026-03-02'], () => web.weeklySnap(null, [], [], '2026-03-02'));
ask('weeklySnap', [inputs(false), [], [], null], () => web.weeklySnap(inputs(false), [], [], null));
ask('phaseHistory', [null], () => web.phaseHistory(null));

for (const role of ['super_admin', 'site_manager', 'partner', null]) {
  ask('canAddPrimary', [{ id: 'u1', role }], () => web.canAddPrimary({ id: 'u1', role }));
  for (const by of ['u1', 'u2', null]) ask('canEditPrimary', [{ id: 'u1', role }, { logged_by: by }], () => web.canEditPrimary({ id: 'u1', role }, { logged_by: by }));
}

// Change History entries: what each says about an added, changed or deleted record.
const historyRow = {
  daily_logs: () => ({ ...log(1), notes: pick([null, 'Rain', '']), logged_by: 'u1', updated_at: 'x' }),
  transactions: () => ({ ...tx(web.CATEGORIES)(1), paid_by: pick(['Armada', '']), notes: 'n', week_start: '2026-03-02' }),
  inputs: () => ({ ...inputs(true), royalty_rate: 0.07 }),
  shafts: () => shaft(1),
  sack_counts: () => ({ date: day(), shaft_id: pick(['s1', 's9']), sacks: int(0, 9), depth_m: pick([null, 3.25]), vein: pick([null, 'lost', 'found']), notes: null }),
  shaft_samples: () => ({ date: day(), shaft_id: 's1', depth_m: 2, sample_type: pick(['quartz', 'other', null]), visible_gold: pick([true, false]), description: 'White', photo_paths: pick([[], ['a.jpg', 'b.jpg'], null]) }),
  milling_results: () => ({ date: day(), shaft_id: 's1', sacks_milled: int(0, 50), gold_g: int(0, 99999) / 1000, notes: '' }),
  excavator_logs: () => ({ date: day(), exploration_hrs: hours(), production_hrs: hours(), idle_hrs: 0, excavator_fuel_barrels: 2, mill_fuel_barrels: 0.5, notes: null }),
  balance_resets: () => ({ date: day(), fuel_barrels: pick([null, 4]), machine_hrs: 10.12345, cash_etb: 1234567.891, reason: 'Counted', created_by: 'u1' }),
  sites: () => ({ name: pick(['A', 'B']), location: 'x', tags: ['a', 1, null], nested: { a: 1, b: 'q"x' } }),
};
for (const [table, make] of Object.entries(historyRow)) {
  for (let i = 0; i < 40; i++) {
    const action = pick(['insert', 'update', 'delete']);
    const before = make();
    const after = { ...before, ...Object.fromEntries(Object.entries(make()).filter(() => rnd() < 0.4)) };
    const entry = {
      id: i, table_name: table, action, old_data: action === 'insert' ? null : before, new_data: action === 'delete' ? null : after,
      changed_by: pick(['u1', null]), changed_by_name: pick(['Abebe', null, '']), created_at: '2026-03-01T10:00:00+00:00',
    };
    ask('historyText', [entry, { s1: 'Pit 1' }], () => web.historyText(entry, { s1: 'Pit 1' }));
  }
}

// Demo Mode's sample records, and what its database does with each kind of change.
const TABLES = ['users', 'sites', 'shafts', 'sack_counts', 'shaft_samples', 'milling_results', 'excavator_logs', 'inputs', 'daily_logs', 'transactions', 'balance_resets', 'translations'];
const done = (promise) => { let out; promise.then((r) => { out = r; }); return () => out; };
for (const table of TABLES) { web.mock(table)._load(); ask('demoRecords', [table], () => web.stored(table)); }
const steps = [];
const step = (args, promise) => steps.push([args, done(promise)]);
step(['select', 'daily_logs', 'site_id', 'demo-site-id', 'date', false], web.mock('daily_logs').select('*').eq('site_id', 'demo-site-id').order('date', { ascending: false }).then((r) => r));
step(['select', 'sites', null, null, 'name', true], web.mock('sites').select('*').order('name').then((r) => r));
step(['selectOne', 'inputs', 'site_id', 'demo-primary-site-id'], web.mock('inputs').select('*').eq('site_id', 'demo-primary-site-id').maybeSingle());
step(['selectOne', 'inputs', 'site_id', 'nowhere'], web.mock('inputs').select('*').eq('site_id', 'nowhere').maybeSingle());
step(['insert', 'transactions', { site_id: 'demo-site-id', date: '2026-01-05', amount: 12.5, type: 'credit', category: 'Loan', notes: null }], web.mock('transactions').insert({ site_id: 'demo-site-id', date: '2026-01-05', amount: 12.5, type: 'credit', category: 'Loan', notes: null }));
step(['insertMany', 'daily_logs', [{ site_id: 'x', date: '2026-01-05' }, { site_id: 'x', date: '2026-01-06', id: 'mine' }]], web.mock('daily_logs').insert([{ site_id: 'x', date: '2026-01-05' }, { site_id: 'x', date: '2026-01-06', id: 'mine' }]));
step(['upsert', 'daily_logs', { site_id: 'x', date: '2026-01-05', gold_g: 3 }, 'site_id,date'], web.mock('daily_logs').upsert({ site_id: 'x', date: '2026-01-05', gold_g: 3 }, { onConflict: 'site_id,date' }));
step(['upsert', 'daily_logs', { site_id: 'x', date: '2026-01-09', gold_g: 3 }, 'site_id,date'], web.mock('daily_logs').upsert({ site_id: 'x', date: '2026-01-09', gold_g: 3 }, { onConflict: 'site_id,date' }));
step(['upsertMany', 'translations', [{ locale: 'am', key: 'a', value: 'b' }, { locale: 'am', key: 'a', value: 'c' }, { locale: 'om', key: 'a', value: 'd' }], 'locale,key'], web.mock('translations').upsert([{ locale: 'am', key: 'a', value: 'b' }, { locale: 'am', key: 'a', value: 'c' }, { locale: 'om', key: 'a', value: 'd' }], { onConflict: 'locale,key' }));
step(['update', 'shafts', 'demo-pit-2', { closed_on: '2026-02-01', notes: null }], web.mock('shafts').update({ closed_on: '2026-02-01', notes: null }).eq('id', 'demo-pit-2').select());
step(['update', 'shafts', 'nope', { closed_on: '2026-02-01' }], web.mock('shafts').update({ closed_on: '2026-02-01' }).eq('id', 'nope').select());
step(['delete', 'sack_counts', 'demo-sacks-demo-pit-1-3'], web.mock('sack_counts').delete().eq('id', 'demo-sacks-demo-pit-1-3').select());
step(['select', 'transactions', 'site_id', 'demo-site-id', 'date', false], web.mock('transactions').select('*').eq('site_id', 'demo-site-id').order('date', { ascending: false }).then((r) => r));
await new Promise((r) => setTimeout(r, 50));
steps.forEach(([args, result]) => ask('demoStep', args, () => result().data));
for (const table of TABLES) ask('demoStored', [table], () => web.stored(table));

for (const name of ['CATEGORIES', 'CREDIT_CATEGORIES', 'PRIMARY_CATEGORIES', 'EXCAVATOR_FIELDS', 'MONTH_NAMES', 'DAY_NAMES', 'VEIN_STATES', 'HISTORY_FIELDS', 'HISTORY_TITLE_FIELDS', 'HISTORY_PAGE_SIZE', 'TELEGRAM_BOT_VERSION', 'SUPPORTED_LOCALES']) {
  ask('list', [name], () => web[name]);
}
ask('list', ['HISTORY_IGNORED_FIELDS'], () => [...web.HISTORY_IGNORED_FIELDS]);
for (const on of [true, false]) ask('primaryCategories', [on], () => web.primaryCategories(on));
ask('withThumbs', [['a/b/1.jpg', 'c.jpg']], () => web.withThumbs(['a/b/1.jpg', 'c.jpg']));
ask('texts', [], () => Object.entries(web.EN_STRINGS));

writeFileSync(outFile, JSON.stringify({ zone: process.env.TZ, now, cases }));
console.log(`${process.env.TZ}: ${cases.length} questions`);
