// The made-up people, sites and records the mock server starts with. None of it is real.
export const PASSWORD = 'mock-password'; // Opens nothing but this server.

export const uuid = (n) => `00000000-0000-4000-8000-${n.toString(16).padStart(12, '0')}`;
/** The date some days ago, in UTC like the app's own "today". */
export const day = (ago) => new Date(Date.now() - ago * 86400000).toISOString().slice(0, 10);
const monday = (date) => { const d = new Date(`${date}T12:00:00Z`); d.setUTCDate(d.getUTCDate() - ((d.getUTCDay() + 6) % 7)); return d.toISOString().slice(0, 10); };

const [ADMIN, MANAGER, PARTNER, ONE_SITE, NO_SITE, NO_PROFILE] = [1, 2, 3, 4, 5, 6].map(uuid);
export const accounts = [
  { id: ADMIN, email: 'admin@mock.test' }, { id: MANAGER, email: 'manager@mock.test' }, { id: PARTNER, email: 'partner@mock.test' },
  { id: ONE_SITE, email: 'onesite@mock.test' }, { id: NO_SITE, email: 'nosite@mock.test' }, { id: NO_PROFILE, email: 'noprofile@mock.test' },
];
export const [RIVER, ROCK, HILL] = [0x11, 0x12, 0x13].map(uuid);
const [PIT, SHAFT, OLD] = [0x21, 0x22, 0x23].map(uuid);

const inputs = {
  gold_price: 8000, fuel_price: 120, rental_rate: 2000, royalty_rate: 0.07, landowner_share: 0.3, target_cash_reserve: 100000, efficiency_threshold: 2,
  opening_cash: 900000, machine_hrs_opening: 500, fuel_barrels_opening: 40, fuel_per_barrel: 200, cleaning_fuel_rate: 25, prep_fuel_rate: 20,
};

/** Records in the order they were entered: [who, table, row]. */
export function records() {
  const out = [
    [ADMIN, 'users', { id: ADMIN, name: 'Mock Admin', role: 'super_admin' }], [ADMIN, 'users', { id: MANAGER, name: 'Mock Manager', role: 'site_manager' }],
    [ADMIN, 'users', { id: PARTNER, name: 'Mock Partner', role: 'partner' }], [ADMIN, 'users', { id: ONE_SITE, name: 'Mock One Site', role: 'site_manager' }],
    [ADMIN, 'users', { id: NO_SITE, name: 'Mock No Site', role: 'partner' }],
    [ADMIN, 'sites', { id: RIVER, name: 'Mock River', location: 'Made-up Valley', site_type: 'alluvial' }],
    [ADMIN, 'sites', { id: ROCK, name: 'Mock Rock', location: 'Made-up Hills', site_type: 'primary' }],
    [ADMIN, 'sites', { id: HILL, name: 'Mock Hill', location: null, site_type: 'alluvial' }],
    ...[[MANAGER, RIVER], [MANAGER, ROCK], [PARTNER, RIVER], [PARTNER, ROCK], [ONE_SITE, ROCK]]
      .map(([user_id, site_id]) => [ADMIN, 'site_users', { user_id, site_id, role_at_site: 'member' }]),
    [ADMIN, 'inputs', { site_id: RIVER, ...inputs }], [ADMIN, 'inputs', { site_id: HILL, ...inputs }],
    [ADMIN, 'inputs', { site_id: ROCK, ...inputs, sack_kg: 25, cutoff_g_per_sack: 0.4, excavator_on: true }],
    [MANAGER, 'shafts', { id: PIT, site_id: ROCK, name: 'Pit 1', kind: 'pit', opened_on: day(40), production_from: day(20), phase_history: [{ phase: 'production', from: day(20) }], latitude: 10.5, longitude: 34.25, notes: 'Made-up pit.' }],
    [ADMIN, 'shafts', { id: SHAFT, site_id: ROCK, name: 'Shaft 1', kind: 'shaft', opened_on: day(30), latitude: null, longitude: null, map_link: 'https://maps.example.test/shaft-1' }],
    [MANAGER, 'shafts', { id: OLD, site_id: ROCK, name: 'Shaft 0', kind: 'shaft', opened_on: day(60), closed_on: day(35) }],
  ];
  for (let ago = 60; ago >= 0; ago--) {
    const [n, date] = [60 - ago, day(ago)];
    out.push([n % 9 ? MANAGER : ADMIN, 'daily_logs', { site_id: RIVER, date, cleaning_hrs: 4 + (n % 5), prep_hrs: n % 4, idle_hrs: n % 7 ? 0 : 1.5, gold_g: 10 + ((n * 7) % 23) / 2, fuel_received_barrels: 1 + (n % 3) / 2, notes: n % 6 ? null : `Note of day ${n}` }]);
    if (n % 2) out.push([n % 3 ? MANAGER : PARTNER, 'transactions', {
      site_id: RIVER, date, week_start: monday(date), type: n % 5 ? 'expense' : 'credit', category: n % 5 ? ['Fuel', 'Crew Salaries', 'Maintenance'][n % 3] : 'Gold Sale', amount: 5000 + n * 1234.5,
      gold_grams_sold: n % 5 ? null : 12.5, fuel_barrels_topped_up: n % 5 && n % 3 === 0 ? 4 : null, machine_hrs_topped_up: null, paid_by: n % 4 ? 'Mock Partner' : null, notes: null,
    }]);
    if (ago < 30 && n % 3 === 0) {
      out.push([MANAGER, 'sack_counts', { site_id: ROCK, shaft_id: PIT, date, sacks: 10 + (n % 6), depth_m: 5 + n / 10, vein: 'found', notes: null }]);
      out.push([ADMIN, 'sack_counts', { site_id: ROCK, shaft_id: SHAFT, date, sacks: 3 + (n % 4), depth_m: 2 + n / 12, vein: n % 2 ? 'lost' : 'not_reached', notes: null }]);
      out.push([MANAGER, 'milling_results', { site_id: ROCK, shaft_id: n % 2 ? PIT : SHAFT, date, sacks_milled: 6 + (n % 5), gold_g: 2.5 + (n % 7), notes: null }]);
      out.push([MANAGER, 'excavator_logs', { site_id: ROCK, date, exploration_hrs: n % 3, production_hrs: 4.5, idle_hrs: 0, excavator_fuel_barrels: 0.5, mill_fuel_barrels: 0.25, notes: null }]);
      out.push([MANAGER, 'transactions', { site_id: ROCK, date, week_start: monday(date), type: 'expense', category: 'Fuel', amount: 24000, gold_grams_sold: null, fuel_barrels_topped_up: 1, machine_hrs_topped_up: null, paid_by: null, notes: null }]);
    }
  }
  out.push([MANAGER, 'shaft_samples', { site_id: ROCK, shaft_id: PIT, date: day(4), depth_m: 7.5, sample_type: 'quartz', visible_gold: true, description: 'Made-up sample without a photo', photo_paths: [] }]);
  out.push([ADMIN, 'balance_resets', { site_id: RIVER, date: day(10), fuel_barrels: 6.5, machine_hrs: 120, cash_etb: 400000, reason: 'Made-up count' }]);
  return out;
}

/** History entries that ordinary use seldom makes: other tables, unknown people, changes nobody can see. */
export const oddHistory = [
  { table_name: 'daily_logs', action: 'update', changed_by: MANAGER, old_data: { site_id: RIVER, date: day(2), gold_g: 1200.5, notes: null, updated_at: 'a' }, new_data: { site_id: RIVER, date: day(2), gold_g: 1350.12345, notes: 'Corrected', updated_at: 'b' } },
  { table_name: 'daily_logs', action: 'update', changed_by: ADMIN, old_data: { site_id: RIVER, date: day(2), updated_at: 'a' }, new_data: { site_id: RIVER, date: day(2), updated_at: 'b' } },
  { table_name: 'transactions', action: 'delete', changed_by: null, old_data: { site_id: RIVER, date: day(3), type: 'credit', category: 'Loan', amount: 1000000, gold_grams_sold: 0 }, new_data: null },
  { table_name: 'inputs', action: 'update', changed_by: uuid(0x99), old_data: { site_id: RIVER, gold_price: 7900, excavator_on: false }, new_data: { site_id: RIVER, gold_price: 8000, excavator_on: true, extra: { a: [1, 2] } } },
  { table_name: 'something_else', action: 'insert', changed_by: ADMIN, old_data: null, new_data: { site_id: RIVER, date: day(1) } },
  { table_name: 'shafts', action: 'update', changed_by: MANAGER, old_data: { site_id: ROCK, name: 'Pit 1', phase_history: [] }, new_data: { site_id: ROCK, name: 'Pit 1', phase_history: [{ phase: 'production', from: day(20) }, { phase: 'exploration', from: day(5) }] } },
  { table_name: 'shaft_samples', action: 'insert', changed_by: MANAGER, old_data: null, new_data: { site_id: ROCK, shaft_id: PIT, date: day(4), depth_m: 7.5, sample_type: 'quartz', visible_gold: false, description: 'Two lines\nof text', photo_paths: ['a.jpg', 'b.jpg'] } },
  { table_name: 'sack_counts', action: 'delete', changed_by: ADMIN, old_data: { site_id: ROCK, shaft_id: uuid(0x98), date: day(6), sacks: 4, vein: 'lost' }, new_data: null },
];

export const channels = [{ id: -1001, title: 'Mock reports', type: 'channel' }, { id: -1002, title: 'Mock group', type: 'supergroup' }];
