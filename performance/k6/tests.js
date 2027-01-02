// Performance tests of the LMS. See ../README.md for the commands.
import http from 'k6/http';
import exec from 'k6/execution';
import { Counter } from 'k6/metrics';

// Test data created by data/seed.sql.
const GENRES = 20, AUTHORS = 2500, BOOKS = 5000, READERS = 3000, LENDINGS = 30000, OPEN_FROM = 2501;
const PASSWORD = 'LoadTest!2026';

const BASE = __ENV.BASE_URL || 'http://localhost:18080';
const RATES = (__ENV.RATES || '10,20,40,80,160').split(',').map(Number); // requests per second of each step
const STEP_TIME = Number(__ENV.STEP_TIME || 60);                         // seconds of each step
const ONLY = __ENV.ONLY || '';                                           // a module (authors) or an operation (authors.top5)
const MAX_VUS = Math.min(Number(__ENV.MAX_VUS || 300), OPEN_FROM - 1);   // requests that can wait at the same time
const CHECK = __ENV.CHECK === '1';                                       // runs each operation three times, without load
const PAUSE = 10;                                                        // seconds between steps
const SLOW_MS = 2000, MAX_BAD = 0.05;                                    // limits of PF1

const bad = new Counter('bad_requests'); // slow or failed
// The monolith gives the same number to lendings created at the same moment and rejects all but one (409).
// This is a defect and not a lack of capacity, so it has its own column and does not count as failed.
const rejected = new Counter('rejected_lendings');

// ---------- Requests ----------
const pick = n => 1 + Math.floor(Math.random() * n);
const pad = (n, size) => String(n).padStart(size, '0');
const day = offset => new Date(Date.now() + offset * 86400000).toISOString().slice(0, 10);
const unique = () => `${exec.vu.idInTest}-${Date.now()}-${pick(9999)}`;
const ninth = () => pad(pick(99999999) * 10 + pick(9), 9);

function isbn13(prefix, nine) {
  const digits = prefix + nine;
  let sum = 0;
  for (let i = 0; i < 12; i++) sum += Number(digits[i]) * (i % 2 ? 3 : 1);
  return digits + ((10 - (sum % 10)) % 10);
}
const isbn = n => isbn13('978', pad(n, 9));

let data;       // tokens and lending numbers from setup()
const own = {}; // what this virtual user is changing

const me = () => data.readers[(exec.vu.idInTest - 1) % data.readers.length];
const reader = () => me().token;

function send(name, method, path, token, body, extra = {}) {
  const headers = Object.assign({}, extra.headers);
  if (token) headers.Authorization = `Bearer ${token}`;
  let payload = body;
  if (body && !extra.form) {
    headers['Content-Type'] = 'application/json';
    payload = JSON.stringify(body);
  }
  const response = http.request(method, BASE + path, payload || null, {
    headers, tags: { op: name, name }, responseType: extra.read ? 'text' : 'none',
  });
  const failed = response.status < 200 || response.status > 299;
  const collision = name === 'lending.create' && response.status === 409;
  if (collision) rejected.add(1);
  if ((failed && !collision) || response.timings.duration > SLOW_MS) bad.add(1);
  if (failed && (CHECK || __ENV.SHOW_ERRORS)) console.error(`${name}: ${method} ${path} -> ${response.status} ${response.error || ''}`);
  return response;
}
const get = (name, path, token) => send(name, 'GET', path, token);
const post = (name, path, token, body, extra) => send(name, 'POST', path, token, body, extra);
const page = (query, number = 1) => ({ page: { number, limit: 10 }, query });

// Sends an update with the version from the last answer. Reads the version first when it is not known.
function update(name, key, readName, path, token, form) {
  if (own[key] === undefined) own[key] = get(readName, path, token).headers.Etag;
  const response = send(name, 'PATCH', path, token, form, { form: true, headers: { 'If-Match': own[key] } });
  own[key] = response.status === 200 ? response.headers.Etag : undefined;
}

// "change" operations do one step per call: create, change and then finish the same item.
const operations = {
  'authors.get': n => get(n, `/api/authors/${pick(AUTHORS)}`, reader()),
  'authors.search': n => get(n, `/api/authors?name=Author%20${pad(pick(249), 4)}`, reader()),
  'authors.books': n => get(n, `/api/authors/${pick(AUTHORS)}/books`, reader()),
  'authors.coauthors': n => get(n, `/api/authors/${pick(AUTHORS)}/coauthors`, reader()),
  'authors.top5': n => get(n, '/api/authors/top5', reader()),
  'authors.photo': n => get(n, `/api/authors/${pick(AUTHORS / 10) * 10}/photo`, reader()),
  'authors.create': n => post(n, '/api/authors', data.librarian, { name: `New author ${unique()}`, bio: 'Biography.' }, { form: true }),
  'authors.update': n => update(n, 'author', 'authors.get', `/api/authors/${exec.vu.idInTest}`, data.librarian, { bio: `Biography ${unique()}` }),

  'books.get': n => get(n, `/api/books/${isbn(pick(BOOKS))}`, reader()),
  'books.searchTitle': n => get(n, `/api/books?title=Title%20${pad(pick(499), 4)}`, reader()),
  'books.searchGenre': n => get(n, `/api/books?genre=Genre%20${pad(pick(GENRES), 2)}`, reader()),
  'books.searchAuthor': n => get(n, `/api/books?authorName=Author%20${pad(pick(AUTHORS), 5)}`, reader()),
  'books.search': n => post(n, '/api/books/search', reader(), page({ genre: `Genre ${pad(pick(GENRES), 2)}` }, pick(10))),
  'books.photo': n => get(n, `/api/books/${isbn(pick(BOOKS / 10) * 10)}/photo`, reader()),
  'books.top5': n => get(n, '/api/books/top5', data.librarian),
  'books.suggestions': n => get(n, '/api/books/suggestions', reader()),
  'books.avgDuration': n => get(n, `/api/books/${isbn(pick(500))}/avgDuration`, data.librarian),
  'books.lookupIsbn': n => get(n, `/api/bibliographic/${isbn13('979', ninth())}`, data.librarian),
  'books.registerIsbn': n => post(n, `/api/bibliographic/${isbn13('979', ninth())}/registration`, data.librarian, { genre: 'Genre 01', authorIds: [pick(AUTHORS)] }),
  'books.create': n => send(n, 'PUT', `/api/books/${isbn13('979', ninth())}`, data.librarian, { title: `New book ${unique()}`, description: 'Description.', genre: `Genre ${pad(pick(GENRES), 2)}`, authors: String(pick(AUTHORS)) }, { form: true }),
  'books.update': n => update(n, 'book', 'books.get', `/api/books/${isbn(exec.vu.idInTest)}`, data.librarian, { description: `Description ${unique()}` }),

  'genres.list': n => get(n, '/api/genres', data.librarian),
  'genres.top5': n => get(n, '/api/genres/top5', data.librarian),
  'genres.avgLendings': n => post(n, '/api/genres/avgLendingsPerGenre', data.librarian, page({ year: Number(day(-40).slice(0, 4)), month: Number(day(-40).slice(5, 7)) })),
  'genres.lendingsPerMonth': n => get(n, '/api/genres/lendingsPerMonthLastTwelveMonths', data.librarian),
  'genres.avgDurationPerMonth': n => get(n, `/api/genres/lendingsAverageDurationPerMonth?startDate=${day(-180)}&endDate=${day(0)}`, data.librarian),
  'genres.change': () => {
    if (!own.genre) {
      const name = `Test ${unique()}`;
      if (post('genres.create', '/api/genres', data.librarian, { genre: name }).status === 201) own.genre = { name };
    } else if (!own.genre.renamed) {
      const name = `${own.genre.name} B`;
      const done = send('genres.rename', 'PUT', `/api/genres/${encodeURIComponent(own.genre.name)}`, data.librarian, { genre: name });
      own.genre = done.status === 200 ? { name, renamed: true } : undefined;
    } else {
      send('genres.delete', 'DELETE', `/api/genres/${encodeURIComponent(own.genre.name)}`, data.librarian);
      own.genre = undefined;
    }
  },

  'readers.me': n => get(n, '/api/readers', reader()),
  'readers.get': n => get(n, `/api/readers/${data.year}/${pick(READERS)}`, data.librarian),
  'readers.byPhone': n => get(n, `/api/readers?phoneNumber=9${pad(MAX_VUS + pick(READERS - MAX_VUS), 8)}`, data.librarian),
  'readers.byName': n => get(n, `/api/readers?name=Reader%20${pad(pick(299), 4)}`, data.librarian),
  'readers.search': n => post(n, '/api/readers/search', data.librarian, page({ name: `Reader ${pad(pick(29), 3)}` })),
  'readers.photo': n => get(n, `/api/readers/${data.year}/${pick(READERS / 10) * 10}/photo`, data.librarian),
  'readers.lendings': n => get(n, `/api/readers/${me().number}/lendings?isbn=${me().isbn}`, reader()),
  'readers.top5': n => get(n, '/api/readers/top5', data.librarian),
  'readers.top5ByGenre': n => get(n, `/api/readers/top5ByGenre?genre=Genre%20${pad(pick(GENRES), 2)}&startDate=${day(-180)}&endDate=${day(0)}`, data.librarian),
  'readers.register': n => post(n, '/api/readers', null, { username: `new-${unique()}@example.com`, password: PASSWORD, fullName: 'Test Person', birthDate: '1990-05-17', phoneNumber: `2${pad(pick(99999999), 8)}`, gdpr: 'true', marketing: 'false', thirdParty: 'false' }, { form: true }),
  'readers.update': n => update(n, 'reader', 'readers.me', '/api/readers', reader(), { phoneNumber: `2${pad(pick(99999999), 8)}` }),
  'readers.channels': n => send(n, 'PUT', '/api/readers/notification-channels', reader(), { channels: pick(2) === 1 ? ['email'] : ['email', 'sms'] }),
  'readers.listAll': n => get(n, '/api/readers', data.librarian),

  'lending.get': n => get(n, `/api/lendings/${data.lendings[pick(data.lendings.length) - 1]}`, data.librarian),
  'lending.search': n => post(n, '/api/lendings/search', data.librarian, page({ readerNumber: `${data.year}/${pick(READERS)}` })),
  'lending.overdue': n => send(n, 'GET', '/api/lendings/overdue', data.librarian, { number: pick(10), limit: 10 }),
  'lending.avgDuration': n => get(n, '/api/lendings/avgDuration', data.librarian),
  'lending.change': () => {
    if (!own.lending) {
      const created = post('lending.create', '/api/lendings', data.librarian, { isbn: isbn(pick(BOOKS)), readerNumber: me().number }, { read: true });
      if (created.status === 201) own.lending = { number: created.json('lendingNumber'), version: created.headers.Etag };
    } else if (!own.lending.renewed) {
      const renewed = post('lending.renew', `/api/lendings/${own.lending.number}/renewal`, reader(), null, { headers: { 'If-Match': own.lending.version } });
      own.lending.renewed = true;
      if (renewed.status === 200) own.lending.version = renewed.headers.Etag;
    } else {
      send('lending.return', 'PATCH', `/api/lendings/${own.lending.number}`, reader(), { commentary: 'Returned in the test.' }, { headers: { 'If-Match': own.lending.version } });
      own.lending = undefined;
    }
  },

  'users.login': n => post(n, '/api/public/login', null, { username: me().username, password: PASSWORD }),
  'users.search': n => post(n, '/api/admin/users/search', data.admin, page({ username: `reader${pad(pick(READERS), 5)}@example.com` })),
  'users.get': n => get(n, `/api/admin/users/${100 + pick(READERS)}`, data.admin),
  'users.change': () => {
    if (!own.user) {
      const created = post('users.create', '/api/admin/users', data.admin, { username: `user-${unique()}@example.com`, password: PASSWORD, name: 'Test Person', role: 'READER' }, { read: true });
      if (created.status === 200) own.user = { id: created.json('id') };
    } else if (!own.user.updated) {
      send('users.update', 'PUT', `/api/admin/users/${own.user.id}`, data.admin, { name: 'Changed Person', authorities: ['READER'] });
      own.user.updated = true;
    } else {
      send('users.delete', 'DELETE', `/api/admin/users/${own.user.id}`, data.admin);
      own.user = undefined;
    }
  },
};
const steps = {
  'genres.change': ['genres.create', 'genres.rename', 'genres.delete'],
  'lending.change': ['lending.create', 'lending.renew', 'lending.return'],
  'users.change': ['users.create', 'users.update', 'users.delete'],
};

// ---------- Choice of operations ----------
const mix = JSON.parse(open('./mix.json'));
const chosen = [];
for (const [module, { share, operations: weights }] of Object.entries(mix).filter(([key]) => key[0] !== '_')) {
  const sum = Object.values(weights).reduce((a, b) => a + b, 0);
  for (const [operation, weight] of Object.entries(weights)) {
    const name = `${module}.${operation}`;
    if (!operations[name]) throw new Error(`mix.json has an unknown operation: ${name}`);
    if (CHECK && (!ONLY || ONLY === module || ONLY === name)) chosen.push({ name, weight: 1 });
    else if (!CHECK && ONLY === name) chosen.push({ name, weight: 1 });
    else if (!CHECK && (!ONLY || ONLY === module) && weight > 0) chosen.push({ name, weight: share * weight / sum });
  }
}
if (!chosen.length) throw new Error(`Unknown module or operation: ${ONLY}`);
const total = chosen.reduce((a, b) => a + b.weight, 0);

function choose() {
  let point = Math.random() * total;
  for (const { name, weight } of chosen) if ((point -= weight) < 0) return name;
  return chosen[chosen.length - 1].name;
}

// ---------- Test plan ----------
const scenarios = {}, thresholds = {};
// k6 only reports a metric per step and operation when it has a threshold, so these always pass.
const keep = (metric, rule) => { thresholds[metric] = [rule]; };
const reported = [...new Set([].concat(...chosen.map(({ name }) => steps[name] || [name]),
  ...['authors.update/authors.get', 'books.update/books.get', 'readers.update/readers.me'].map(x => x.split('/'))
    .filter(([a]) => chosen.some(({ name }) => name === a)).map(([, b]) => [b])))].sort();

if (CHECK) {
  scenarios.check = { executor: 'shared-iterations', vus: 1, iterations: chosen.length * 3, maxDuration: '5m' };
} else {
  RATES.forEach((rate, i) => {
    const step = `step${i + 1}`;
    scenarios[step] = {
      executor: 'constant-arrival-rate', rate, timeUnit: '1s', duration: `${STEP_TIME}s`,
      startTime: `${i * (STEP_TIME + PAUSE)}s`, gracefulStop: `${PAUSE - 1}s`,
      preAllocatedVUs: MAX_VUS, maxVUs: MAX_VUS,
    };
    keep(`http_req_duration{scenario:${step}}`, 'p(95)>=0');
    keep(`http_reqs{scenario:${step}}`, 'count>=0');
    keep(`http_req_failed{scenario:${step}}`, 'rate>=0');
    keep(`bad_requests{scenario:${step}}`, 'count>=0');
    keep(`rejected_lendings{scenario:${step}}`, 'count>=0');
    keep(`dropped_iterations{scenario:${step}}`, 'count>=0');
    reported.forEach(op => {
      keep(`http_req_duration{scenario:${step},op:${op}}`, 'p(95)>=0');
      keep(`http_req_failed{scenario:${step},op:${op}}`, 'rate>=0');
    });
  });
}

export const options = {
  scenarios, thresholds, discardResponseBodies: true, setupTimeout: '5m',
  summaryTrendStats: ['count', 'avg', 'med', 'p(95)', 'p(99)', 'max'],
};

export function setup() {
  const login = username => ['POST', `${BASE}/api/public/login`, JSON.stringify({ username, password: PASSWORD }),
    { headers: { 'Content-Type': 'application/json' }, responseType: 'none', timeout: '60s' }];
  const token = response => {
    if (response.status !== 200) throw new Error(`Login failed (${response.status}). Is the test data loaded?`);
    return response.headers.Authorization;
  };
  const [librarian, admin] = http.batch([login('librarian@example.com'), login('admin@example.com')]).map(token);
  const json = { headers: { Authorization: `Bearer ${librarian}`, 'Content-Type': 'application/json' }, responseType: 'text' };

  const readers = [];
  const wanted = CHECK ? 1 : MAX_VUS;
  for (let from = 1; from <= wanted; from += 20) {
    const names = [];
    for (let n = from; n < from + 20 && n <= wanted; n++) names.push(`reader${pad(n, 5)}@example.com`);
    http.batch(names.map(login)).map(token).forEach((value, i) => readers.push({ username: names[i], token: value }));
  }
  const year = http.get(`${BASE}/api/readers`, { headers: { Authorization: `Bearer ${readers[0].token}` }, responseType: 'text' })
    .json('readerNumber').split('/')[0];
  // The same formulas as in seed.sql give a book that each reader has borrowed.
  for (let n = 1, found = 0; n <= LENDINGS && found < readers.length; n++) {
    const who = readers[(n * 13) % READERS];
    if (who && !who.isbn) { who.isbn = isbn(1 + Math.floor((BOOKS - 1) * (((n * 7919) % 10007) / 10007) ** 2)); found++; }
  }
  readers.forEach((who, i) => { who.number = `${year}/${i + 1}`; });

  const lendings = [];
  for (let number = 1; number <= 5; number++) {
    http.post(`${BASE}/api/lendings/search`, JSON.stringify({ page: { number: number * 20, limit: 100 }, query: {} }), json)
      .json('items').forEach(item => lendings.push(item.lendingNumber));
  }
  return { librarian, admin, year, readers, lendings };
}

export default function (shared) {
  data = shared;
  const name = CHECK ? chosen[Math.floor(exec.scenario.iterationInTest / 3)].name : choose();
  operations[name](name);
}

// ---------- Report ----------
export function handleSummary(summary) {
  const metric = (name, value) => (summary.metrics[name] || { values: {} }).values[value] || 0;
  if (CHECK) {
    const failures = metric('bad_requests', 'count');
    return { stdout: `\n${chosen.length} operations checked, ${failures} slow or failed requests.\n` };
  }
  const table = RATES.map((rate, i) => {
    const step = `{scenario:step${i + 1}}`;
    const sent = metric(`http_reqs${step}`, 'count'), dropped = metric(`dropped_iterations${step}`, 'count');
    const share = (metric(`bad_requests${step}`, 'count') + dropped) / Math.max(1, sent + dropped);
    return { step: i + 1, target: rate, throughput: sent / STEP_TIME, p95: metric(`http_req_duration${step}`, 'p(95)'),
      rejected: metric(`rejected_lendings${step}`, 'count'), dropped, bad: share, ok: sent > 0 && share <= MAX_BAD };
  });
  if (table.every(row => row.throughput === 0)) return { stdout: '\nThe test did not run. See the error message.\n' };
  const firstBad = table.findIndex(row => !row.ok);
  const good = firstBad < 0 ? table[table.length - 1] : table[firstBad - 1];
  const percent = value => `${(value * 100).toFixed(1)}%`;
  const what = ONLY || 'all modules';
  let text = `# ${what}\n\n${new Date().toISOString().slice(0, 16)} UTC, ${BASE}, ${STEP_TIME} s per step\n\n`
    + '| Step | Target (req/s) | Throughput (req/s) | 95th percentile (ms) | Rejected lendings | Not sent | Slow, failed or not sent | Within limits |\n|---|---|---|---|---|---|---|---|\n';
  table.forEach(r => { text += `| ${r.step} | ${r.target} | ${r.throughput.toFixed(1)} | ${r.p95.toFixed(0)} | ${r.rejected} | ${r.dropped} | ${percent(r.bad)} | ${r.ok ? 'yes' : 'no'} |\n`; });
  text += '\n';
  if (!good) text += 'The first step is already over the limits. Use lower rates.\n';
  else {
    text += `Highest good throughput: **${good.throughput.toFixed(1)} requests/s**. 25% more is ${(good.throughput * 1.25).toFixed(1)} requests/s.\n`;
    if (firstBad < 0) text += 'No step went over the limits, so the real limit is higher. Use higher rates.\n';
  }
  const shown = __ENV.SHOW_ALL === '1' ? RATES.map((_, i) => i) : [...new Set([0, good ? good.step - 1 : 0])];
  shown.forEach(i => {
    text += `\n## Operations at ${RATES[i]} req/s\n\n| Operation | Requests | Median (ms) | 95th percentile (ms) | Failed |\n|---|---|---|---|---|\n`;
    reported.forEach(op => {
      const key = `{scenario:step${i + 1},op:${op}}`, count = metric(`http_req_duration${key}`, 'count');
      if (count) text += `| ${op} | ${count} | ${metric(`http_req_duration${key}`, 'med').toFixed(0)} | ${metric(`http_req_duration${key}`, 'p(95)').toFixed(0)} | ${percent(metric(`http_req_failed${key}`, 'rate'))} |\n`;
    });
  });
  const file = `results/${(ONLY || 'all').replace('.', '-')}-${new Date().toISOString().slice(0, 16).replace(/[-:T]/g, '')}.md`;
  return { stdout: `\n${text}\nSaved in ${file}\n`, [file]: text };
}
