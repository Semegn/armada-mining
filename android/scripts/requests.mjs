// Records the requests the website's own Supabase library sends for everything the website does
// with it. Nothing is really sent: a stand-in for fetch writes each request down and answers.
// RequestsTest in android/core does the same with the Android client and compares.
//   node android/scripts/requests.mjs <output file>
import { writeFileSync } from 'node:fs';
import { createRequire } from 'node:module';
const { createClient } = createRequire(new URL('../../package.json', import.meta.url))('@supabase/supabase-js');

const URL_BASE = 'https://demo.supabase.co';
const session = (over = {}) => ({
  access_token: 'token-1', refresh_token: 'refresh-1', token_type: 'bearer', expires_in: 3600, expires_at: Math.floor(Date.now() / 1000) + 3600, user: { id: 'u1', email: 'a@b.c' }, ...over,
});
const recorded = {};
let current;
const answers = { token: session({ access_token: 'token-2', refresh_token: 'refresh-2' }) };
const fetchStandIn = async (input, init) => {
  const url = new URL(typeof input === 'string' ? input : input.url);
  const headers = Object.fromEntries(new Headers(init.headers).entries());
  let body = init.body ?? null;
  if (body instanceof ArrayBuffer || ArrayBuffer.isView(body)) body = `bytes:${body.byteLength}`;
  else if (typeof body === 'string') { try { body = JSON.parse(body); } catch { /* text */ } }
  recorded[current].push({ method: init.method, path: url.pathname, query: [...url.searchParams.entries()], headers, body });
  const data = url.pathname.endsWith('/token') ? answers.token : url.pathname.includes('/sign/') ? (url.pathname.endsWith('/samples') ? [] : { signedURL: '/x' }) : url.pathname.includes('/object/') ? { Id: 'i', Key: 'k' } : [];
  return new Response(init.method === 'DELETE' && !url.pathname.includes('/object/') ? '[]' : JSON.stringify(data), { status: 200, headers: { 'content-type': 'application/json' } });
};
const client = (stored) => {
  const map = new Map(stored ? [['sb-demo-auth-token', JSON.stringify(stored)]] : []);
  return createClient(URL_BASE, 'anon-key', {
    global: { fetch: fetchStandIn },
    auth: { autoRefreshToken: true, persistSession: true, detectSessionInUrl: false, storage: { getItem: (k) => map.get(k) ?? null, setItem: (k, v) => map.set(k, v), removeItem: (k) => map.delete(k) } },
  });
};
const ops = {
  signIn: [null, (s) => s.auth.signInWithPassword({ email: 'a@b.c', password: 'pw' })],
  signOut: [session(), (s) => s.auth.signOut()],
  readWithExpiredSession: [session({ expires_at: 1000 }), (s) => s.from('sites').select('*').order('name')],
  readSignedOut: [null, (s) => s.from('sites').select('*').order('name')],
  sites: [session(), (s) => s.from('sites').select('*').order('name')],
  profile: [session(), (s) => s.from('users').select('*').eq('id', 'u1').maybeSingle()],
  logs: [session(), (s) => s.from('daily_logs').select('*').eq('site_id', 'site 1&x').order('date', { ascending: false })],
  translations: [session(), (s) => s.from('translations').select('key,value').eq('locale', 'am')],
  insert: [session(), (s) => s.from('transactions').insert({ amount: 12.5, category: 'Fuel', notes: null, date: '2026-01-05', sacks: 6 })],
  insertMany: [session(), (s) => s.from('daily_logs').insert([{ a: 1, b: 'x' }, { a: 2, c: true }])],
  insertAndReturn: [session(), (s) => s.from('sites').insert({ name: 'N', location: '' }).select().single()],
  upsert: [session(), (s) => s.from('daily_logs').upsert({ site_id: 's', date: 'd', gold_g: 1 }, { onConflict: 'site_id,date' })],
  upsertMany: [session(), (s) => s.from('translations').upsert([{ locale: 'am', key: 'k', value: 'v', updated_by: 'u' }], { onConflict: 'locale,key' })],
  upsertAndReturn: [session(), (s) => s.from('site_telegram').upsert({ site_id: 's', chat_id: '-100' }, { onConflict: 'site_id' }).select().maybeSingle()],
  update: [session(), (s) => s.from('shafts').update({ closed_on: null, name: 'Pit "1"' }).eq('id', 'x1').select()],
  updateOnly: [session(), (s) => s.from('inputs').update({ gold_price: 8000, updated_by: 'u' }).eq('id', 'x1')],
  delete: [session(), (s) => s.from('shafts').delete().eq('id', 'x1').select()],
  deleteWhere: [session(), (s) => s.from('site_telegram').delete().eq('site_id', 's')],
  rpc: [session(), (s) => s.rpc('site_change_history', { p_site_id: 's', p_before_time: null, p_before_id: null, p_limit: 50 })],
  upload: [session(), (s) => s.storage.from('samples').upload('site/shaft/1-0.jpg', new Uint8Array(5), { contentType: 'image/jpeg' })],
  signedUrls: [session(), (s) => s.storage.from('samples').createSignedUrls(['a/b.jpg', 'c.jpg'], 3600)],
  signedUrl: [session(), (s) => s.storage.from('samples').createSignedUrl('a/b/c.jpg', 3600)],
  removePhotos: [session(), (s) => s.storage.from('samples').remove(['a/b.jpg', 'a/b.thumb.jpg'])],
  invoke: [session(), (s) => s.functions.invoke('telegram-reports', { body: { action: 'version', site_id: 's' } })],
};
for (const [name, [stored, run]] of Object.entries(ops)) { current = name; recorded[name] = []; await run(client(stored)); }
writeFileSync(process.argv[2], JSON.stringify(recorded, null, 1));
console.log(`${Object.keys(recorded).length} operations recorded`);
process.exit(0);
