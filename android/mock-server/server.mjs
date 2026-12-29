// A made-up Supabase for testing the app's "mockserver" build: sign-in, records with the database's
// access rules, photos, Change History and the Telegram bot. It keeps everything in memory, listens on
// this computer only, and never sends anything anywhere.
//   node android/mock-server/server.mjs
// Tests steer it with POST /__reset (start again), POST /__seed (other records), POST /__control (faults, see
// `control`), GET /__idle (answers once nothing has been asked for a moment), GET /__state and GET /__log.
import http from 'node:http';
import { PASSWORD, accounts, channels, oddHistory, records, uuid, day } from './data.mjs';

const PORT = Number(process.env.PORT ?? 54399);
let tables, history, photos, tokens, renewals, log, ids, clock, control;
let busy = 0, lastAnswer = 0;

function reset() {
  tables = Object.fromEntries(['users', 'sites', 'site_users', 'inputs', 'daily_logs', 'transactions', 'balance_resets', 'shafts', 'sack_counts',
    'milling_results', 'excavator_logs', 'shaft_samples', 'site_telegram', 'translations'].map((t) => [t, []]));
  history = []; photos = new Map(); tokens = new Map(); renewals = new Map(); log = []; ids = 0x1000;
  clock = Date.parse(`${day(3)}T06:00:00Z`);
  control = {
    expiresIn: 3600,               // how long a sign-in lasts, in seconds
    down: false,                   // no connection at all
    faults: [],                    // { match: 'POST /rest/v1/sites', status, body, ms, drop, times }: answer this instead, later, or never
    botVersion: '7638b1d94b', channels, past: [[20, 25], [20, 5], [5, 0]], // what the Telegram bot says; past = [posted, remaining] per call
    noResets: false,               // the balance_resets table doesn't exist yet
  };
  for (const [who, table, row] of records()) add(table, row, who);
  for (const entry of oddHistory) history.push({ id: uuid(ids++), created_at: now(), ...entry });
}

/** A clock of its own, one minute per record, so two runs of the same steps give the same times. */
const now = () => new Date(clock += 60000).toISOString().replace('Z', '123+00:00');

// ---- Who may do what (as docs/migrations sets it up) ---------------------------------------------

const roleOf = (id) => tables.users.find((u) => u.id === id)?.role;
const isAdmin = (me) => roleOf(me) === 'super_admin';
const mayRead = (me, site) => isAdmin(me) || tables.site_users.some((x) => x.user_id === me && x.site_id === site);
const mayWrite = (me, site) => mayRead(me, site) && roleOf(me) !== 'partner';
const OWNER = { daily_logs: 'logged_by', transactions: 'entered_by', shafts: 'logged_by', sack_counts: 'logged_by', milling_results: 'logged_by', excavator_logs: 'logged_by', shaft_samples: 'logged_by', balance_resets: 'created_by' };
const ADMIN_ONLY = ['sites', 'inputs', 'balance_resets', 'site_telegram', 'translations', 'users', 'site_users'];
const RULES = {
  read: (t, r, me) => (t === 'translations' ? !!me : t === 'users' ? r.id === me || isAdmin(me) : t === 'site_telegram' ? isAdmin(me) : mayRead(me, t === 'sites' ? r.id : r.site_id)),
  add: (t, r, me) => (ADMIN_ONLY.includes(t) ? isAdmin(me) : t === 'transactions' ? mayRead(me, r.site_id) : mayWrite(me, r.site_id)) && (!OWNER[t] || r[OWNER[t]] === me),
  change: (t, r, me) => isAdmin(me) || (!ADMIN_ONLY.includes(t) && t !== 'transactions' && mayWrite(me, r.site_id) && (t === 'shafts' || r.logged_by === me)),
  remove: (t, r, me) => isAdmin(me),
};

// ---- Records ----------------------------------------------------------------------------------------

const UNIQUE = { daily_logs: ['site_id', 'date'], shafts: ['site_id', 'name'], site_telegram: ['site_id'], translations: ['locale', 'key'], inputs: ['site_id'] };
const DEFAULTS = {
  sites: { site_type: 'alluvial', location: null }, shafts: { kind: 'shaft', production_from: null, closed_on: null, latitude: null, longitude: null, map_link: null, notes: null, phase_history: [] },
  inputs: { sack_kg: 25, cutoff_g_per_sack: 0.4, excavator_on: false }, shaft_samples: { photo_paths: [] },
};
class Refused extends Error { constructor(status, code, message) { super(message); this.status = status; this.code = code; } }

function record(table, action, me, before, after) {
  const site = (after ?? before).site_id;
  if (site && table !== 'site_users' && table !== 'site_telegram') history.push({ id: uuid(ids++), created_at: now(), table_name: table, action, changed_by: me, old_data: before && { ...before }, new_data: after && { ...after } });
}
function check(table, row) {
  for (const [k, v] of Object.entries(row)) if (/^date$|_on$|_from$/.test(k) && v !== null && typeof v === 'string' && !/^\d{4}-\d\d-\d\d$/.test(v)) throw new Refused(400, '22007', `invalid input syntax for type date: "${v}"`);
  if ('date' in row && !row.date) throw new Refused(400, '23502', `null value in column "date" of relation "${table}" violates not-null constraint`);
}
function add(table, given, me) {
  const row = { id: uuid(ids++), ...DEFAULTS[table], ...(OWNER[table] ? { [OWNER[table]]: me } : {}), created_at: now(), ...given };
  check(table, row);
  if (!RULES.add(table, row, me) && tables.users.length > 4) throw new Refused(me ? 403 : 401, '42501', `new row violates row-level security policy for table "${table}"`);
  const key = UNIQUE[table];
  if (key && tables[table].some((r) => key.every((k) => r[k] === row[k]))) throw new Refused(409, '23505', `duplicate key value violates unique constraint "${table}_${key.join('_')}_key"`);
  tables[table].push(row);
  record(table, 'insert', me, null, row);
  return row;
}
function change(table, row, changes, me) {
  const before = { ...row };
  check(table, changes);
  const key = UNIQUE[table];
  if (key && tables[table].some((r) => r !== row && key.every((k) => r[k] === (changes[k] ?? row[k])))) throw new Refused(409, '23505', `duplicate key value violates unique constraint "${table}_${key.join('_')}_key"`);
  Object.assign(row, changes);
  record(table, 'update', me, before, row);
  return row;
}
function remove(table, row, me) {
  if (table === 'shafts') for (const t of ['sack_counts', 'milling_results', 'shaft_samples']) {
    if (tables[t].some((r) => r.shaft_id === row.id)) throw new Refused(409, '23503', `update or delete on table "shafts" violates foreign key constraint "${t}_shaft_id_site_id_fkey" on table "${t}"`);
  }
  tables[table].splice(tables[table].indexOf(row), 1);
  record(table, 'delete', me, row, null);
  return row;
}

function rest(q, url, body, me) {
  const table = url.pathname.slice('/rest/v1/'.length);
  if (table === 'rpc/site_change_history') {
    const { p_site_id: site, p_before_time: time, p_before_id: id, p_limit: limit } = body;
    if (!mayRead(me, site)) return [200, []];
    const newest = history.filter((h) => (h.new_data ?? h.old_data).site_id === site).sort((a, b) => (a.created_at + a.id < b.created_at + b.id ? 1 : -1));
    return [200, newest.filter((h) => !time || h.created_at + h.id < time + id).slice(0, limit).map((h) => ({ ...h, changed_by_name: tables.users.find((u) => u.id === h.changed_by)?.name ?? null }))];
  }
  if (!tables[table] || (table === 'balance_resets' && control.noResets)) throw new Refused(404, 'PGRST205', `Could not find the table 'public.${table}' in the schema cache`);

  const { select, order, on_conflict: conflict, columns, ...filters } = Object.fromEntries(url.searchParams);
  const wanted = Object.entries(filters).map(([k, v]) => { if (!v.startsWith('eq.')) throw new Refused(400, 'PGRST100', `unknown filter ${v}`); return [k, v.slice(3)]; });
  const mine = tables[table].filter((r) => RULES.read(table, r, me) && wanted.every(([k, v]) => String(r[k]) === v));
  const shown = (rows) => (!select || select === '*' ? rows : rows.map((r) => Object.fromEntries(select.split(',').map((k) => [k, r[k]]))));
  const prefer = q.headers.prefer ?? '';
  const single = q.headers.accept?.includes('vnd.pgrst.object');
  const written = (status, rows) => (!prefer.includes('return=representation') ? [status === 200 ? 204 : status, null] : [status, single ? shown(rows)[0] : shown(rows)]);

  if (q.method === 'GET') {
    if (order) { const [k, way] = order.split('.'); mine.sort((a, b) => (a[k] < b[k] ? -1 : a[k] > b[k] ? 1 : 0) * (way === 'desc' ? -1 : 1)); }
    return [200, shown(mine)];
  }
  if (q.method === 'POST') return written(201, [body].flat().map((row) => {
    const there = conflict && prefer.includes('merge-duplicates') && tables[table].find((r) => conflict.split(',').every((k) => r[k] === row[k]));
    if (!there) return add(table, row, me);
    if (!RULES.change(table, there, me)) throw new Refused(403, '42501', `new row violates row-level security policy (USING expression) for table "${table}"`);
    return change(table, there, row, me);
  }));
  if (q.method === 'PATCH') return written(200, mine.filter((r) => RULES.change(table, r, me)).map((r) => change(table, r, body, me)));
  if (q.method === 'DELETE') return written(200, mine.filter((r) => RULES.remove(table, r, me)).map((r) => remove(table, r, me)));
  throw new Refused(405, 'PGRST117', `Unsupported HTTP method: ${q.method}`);
}

// ---- Sign-in, photos, the Telegram bot --------------------------------------------------------------------

function session(account) {
  const [token, renewal] = [`mock-token-${ids++}`, `mock-renewal-${ids++}`];
  const until = Math.floor(Date.now() / 1000) + control.expiresIn;
  tokens.set(token, { me: account.id, until }); renewals.set(renewal, account);
  return { access_token: token, token_type: 'bearer', expires_in: control.expiresIn, expires_at: until, refresh_token: renewal, user: { id: account.id, aud: 'authenticated', email: account.email } };
}
function auth(url, body, me) {
  if (url.pathname.endsWith('/logout')) { for (const [k, a] of renewals) if (a.id === me) renewals.delete(k); return [204, null]; }
  if (url.searchParams.get('grant_type') === 'refresh_token') {
    const account = renewals.get(body.refresh_token);
    renewals.delete(body.refresh_token);
    return account ? [200, session(account)] : [400, { code: 400, error_code: 'refresh_token_not_found', msg: 'Invalid Refresh Token: Refresh Token Not Found' }];
  }
  const account = accounts.find((a) => a.email === body.email?.trim().toLowerCase());
  return account && body.password === PASSWORD ? [200, session(account)] : [400, { code: 400, error_code: 'invalid_credentials', msg: 'Invalid login credentials' }];
}
/** Width and height of a JPEG. */
function sizeOf(jpeg) {
  for (let i = 2; i < jpeg.length; i += 2 + jpeg.readUInt16BE(i + 2)) if (jpeg[i + 1] >= 0xc0 && jpeg[i + 1] <= 0xc2) return `${jpeg.readUInt16BE(i + 7)}x${jpeg.readUInt16BE(i + 5)}`;
  return 'not a JPEG';
}
/** The file itself: the website wraps it in a form, the app sends it as it is. */
function fileIn(raw, type) {
  const edge = /multipart\/form-data; boundary=(.+)/.exec(type)?.[1];
  if (!edge) return raw;
  const start = raw.indexOf('\r\n\r\n', raw.indexOf('filename=')) + 4;
  return raw.subarray(start, raw.indexOf(`\r\n--${edge}`, start));
}
function storage(q, url, body, raw, me) {
  const path = decodeURIComponent(url.pathname.replace(/^\/storage\/v1\/object\/(sign\/)?samples\/?/, ''));
  const refuse = (code, error, message) => [400, { statusCode: `${code}`, error, message }];
  const link = (p) => (photos.has(p) && mayRead(me, p.split('/')[0]) ? `/object/sign/samples/${p}?token=mock` : null);
  if (url.pathname.includes('/object/sign/')) {
    if (q.method === 'GET') return photos.has(path) ? [200, photos.get(path)] : refuse(404, 'not_found', 'Object not found');
    if (path) return link(path) ? [200, { signedURL: link(path) }] : refuse(404, 'not_found', 'Object not found');
    return [200, body.paths.map((p) => ({ path: p, signedURL: link(p), error: link(p) ? null : 'Either the object does not exist or you do not have access to it' }))];
  }
  if (q.method === 'DELETE') return [200, body.prefixes.filter((p) => photos.has(p) && isAdmin(me)).map((p) => { photos.delete(p); return { name: p }; })];
  if (!mayWrite(me, path.split('/')[0])) return refuse(403, 'Unauthorized', 'new row violates row-level security policy');
  if (photos.has(path)) return refuse(409, 'Duplicate', 'The resource already exists');
  photos.set(path, fileIn(raw, q.headers['content-type']));
  return [200, { Key: `samples/${path}`, Id: uuid(ids++) }];
}
function bot(body, me) {
  if (!isAdmin(me)) return [403, { error: 'Only the super admin can do this.' }];
  if (body.action === 'version') return [200, { version: control.botVersion }];
  if (body.action === 'list_channels') return [200, { channels: control.channels }];
  if (!tables.site_telegram.some((r) => r.site_id === body.site_id)) return [500, { error: 'No Telegram channel is connected for this site.' }];
  if (body.action === 'send_test') return [200, { ok: true }];
  if (body.action === 'backfill') { const [posted, remaining] = control.past.shift() ?? [0, 0]; return [200, { posted, remaining, done: remaining === 0 }]; }
  return [400, { error: 'Unknown action.' }];
}

/** Answers like the public translation service, including its less useful answers. */
function translate(url) {
  const [text, language] = [url.searchParams.get('q'), url.searchParams.get('langpair').split('|')[1]];
  switch (text.length % 9) {
    case 3: return [200, { responseData: { translatedText: text }, responseStatus: 200 }];
    case 5: return [200, { responseData: { translatedText: 'PLEASE SELECT TWO DISTINCT LANGUAGES' }, responseStatus: '403' }];
    case 6: return [200, { responseData: { translatedText: '' }, responseStatus: 200 }];
    case 7: return text.length % 2 ? [500, null] : [200, { responseData: null, responseStatus: 200 }];
    default: return [200, { responseData: { translatedText: `${language}: ${text}` }, responseStatus: 200 }];
  }
}

// ---- The server itself -------------------------------------------------------------------------------------------

function answer(q, url, raw) {
  const kind = q.headers['content-type'] ?? '';
  const body = kind.includes('json') && raw.length ? JSON.parse(raw) : {};
  if (url.pathname === '/__reset') { reset(); return [200, 'ok']; }
  if (url.pathname === '/__seed') { Object.assign(tables, body); history = []; return [200, 'ok']; }
  if (url.pathname === '/__control') {
    Object.assign(control, body);
    if (body.endSessions) renewals.clear(); // Signed out elsewhere: what is open works until it runs out, then can't be renewed.
    if (body.bump) for (const r of tables.daily_logs) r.gold_g = Number(r.gold_g) + 1; // Someone else changed the records.
    if (body.dropThumbs) for (const p of photos.keys()) if (p.endsWith('.thumb.jpg')) photos.delete(p); // As saved before previews existed.
    return [200, 'ok'];
  }
  if (url.pathname.startsWith('/__photo/')) return [200, photos.get(url.pathname.slice(9)) ?? null];
  if (url.pathname === '/__state') return [200, { tables, photos: Object.fromEntries([...photos].map(([k, v]) => [k, { bytes: v.length, size: sizeOf(v) }])), history: history.length }];
  if (url.pathname === '/__log') return [200, log];
  const what = `${q.method} ${url.pathname}`;
  log.push({ at: Date.now(), what, query: url.search, body: kind.includes('json') ? body : raw.length });
  const fault = control.faults.find((f) => new RegExp(f.match).test(what + url.search) && f.times !== 0);
  if (fault?.times) fault.times--;
  if (fault?.status) return [fault.status, fault.body ?? {}, fault.ms];
  const token = q.headers.authorization?.replace('Bearer ', '');
  const known = tokens.get(token);
  if (known && known.until * 1000 < Date.now()) return [401, { code: 'PGRST303', details: null, hint: null, message: 'JWT expired' }];
  const me = known?.me ?? null;
  const [status, data] = url.pathname.startsWith('/auth/v1/') ? auth(url, body, me)
    : url.pathname.startsWith('/rest/v1/') ? rest(q, url, body, me)
      : url.pathname === '/translate' ? translate(url)
      : url.pathname.startsWith('/storage/v1/object/') ? storage(q, url, body, raw, me)
        : url.pathname === '/functions/v1/telegram-reports' ? bot(body, me) : [404, { message: 'Not found' }];
  return [status, data, fault?.ms, fault?.drop];
}

reset();
http.createServer((q, r) => {
  const parts = [];
  q.on('data', (d) => parts.push(d));
  q.on('end', async () => {
    const url = new URL(q.url, `http://127.0.0.1:${PORT}`);
    if (control.down && !url.pathname.startsWith('/__')) return q.socket.destroy();
    r.setHeader('Access-Control-Allow-Origin', '*');
    r.setHeader('Access-Control-Allow-Headers', q.headers['access-control-request-headers'] ?? '*');
    r.setHeader('Access-Control-Allow-Methods', '*');
    if (q.method === 'OPTIONS') return r.end();
    if (url.pathname === '/__idle') { while (busy || Date.now() - lastAnswer < (url.searchParams.get('quiet') ?? 200)) await new Promise((done) => setTimeout(done, 25)); return r.end('ok'); }
    busy++;
    r.on('close', () => { busy--; lastAnswer = Date.now(); });
    let result;
    try { result = answer(q, url, Buffer.concat(parts)); } catch (e) {
      if (!(e instanceof Refused)) console.error(q.method, q.url, e);
      result = [e.status ?? 500, { code: e.code ?? 'XX000', details: null, hint: null, message: e.message }];
    }
    const [status, data, ms, drop] = result;
    if (drop) return q.socket.destroy(); // The request was carried out, but its answer never arrives.
    if (ms) await new Promise((done) => setTimeout(done, ms));
    r.statusCode = status;
    if (Buffer.isBuffer(data)) { r.setHeader('Content-Type', 'image/jpeg'); return r.end(data); }
    if (data === null) return r.end();
    r.setHeader('Content-Type', 'application/json; charset=utf-8');
    r.end(JSON.stringify(data));
  });
}).on('connection', () => log.push({ at: Date.now(), what: 'CONNECTION', query: '', body: 0 })).listen(PORT, '127.0.0.1', () => console.log(`Mock server on http://127.0.0.1:${PORT}`));
