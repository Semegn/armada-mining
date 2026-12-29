// Runs parts of the website's own source (src/App.jsx) outside a browser, for the tests and the
// generated files of the Android app. Nothing here changes the website.
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

export const app = readFileSync(new URL('../../src/App.jsx', import.meta.url), 'utf8');

// A top-level `const name = ...`, `function name(...)` or `class name`: from its first line up to the
// first line where it is a complete piece of JavaScript.
const lines = app.split('\n');
export const grab = (name) => {
  const start = lines.findIndex((l) => l.startsWith(`const ${name} = `) || l.startsWith(`function ${name}(`) || l.startsWith(`class ${name} `));
  for (let end = start; start >= 0 && end < lines.length; end++) {
    if (!/[;}]$/.test(lines[end])) continue;
    const code = lines.slice(start, end + 1).join('\n');
    try { new vm.Script(code); return code; } catch { /* not complete yet */ }
  }
  throw new Error(`${name} was not found in src/App.jsx`);
};

// The Dashboard keeps its formulas inside the component, so they are cut out of its useMemo.
export const dashboardCalc = () => {
  const body = app.match(/^function Dashboard\([\s\S]*?useMemo\(\(\) => \{([\s\S]*?)\n  \}, \[inputs, logs, transactions\]\);/m)?.[1];
  if (!body) throw new Error('The Dashboard formulas were not found in src/App.jsx');
  return `function dashboardSnap(inputs, logs, transactions) {${body}\n}`;
};

// App() joins the balances and the resets in one useMemo.
export const balanceMemo = () => {
  const body = app.match(/const balance = useMemo\(\(\) => \{([\s\S]*?)\n  \}, \[site, inputs, logs/)?.[1];
  if (!body) throw new Error('The balance formula was not found in src/App.jsx');
  return `function siteBalance(site, inputs, logs, transactions, resets, shafts, millingResults, excavatorLogs) {${body}\n}`;
};

// A place to run website code with a fixed moment as "now". The time zone comes from the TZ setting.
export const sandbox = (names, { now, extra = '' } = {}) => {
  const store = new Map();
  const context = vm.createContext({
    Intl, JSON, Math, Number, String, Object, Array, Set, Map, Promise, console,
    localStorage: { getItem: (k) => store.get(k) ?? null, setItem: (k, v) => store.set(k, v), removeItem: (k) => store.delete(k) },
  });
  if (now !== undefined) {
    vm.runInContext(`{ const Real = Date; globalThis.Date = class extends Real {
      constructor(...a) { if (a.length) super(...a); else super(${now}); }
      static now() { return ${now}; }
    }; }`, context);
  }
  const code = names.map(grab).join('\n');
  return vm.runInContext(`(() => { ${code}\n${extra}\nreturn { ${[...names, ...[...extra.matchAll(/^function (\w+)\(/gm)].map((m) => m[1])].join(', ')} }; })()`, context);
};
