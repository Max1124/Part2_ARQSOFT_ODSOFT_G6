// Fake external services for the performance tests: Google Books, Open Library and API Ninjas.
const fs = require('fs');
const http = require('http');
const https = require('https');

const delay = Number(process.env.MOCK_DELAY_MS || 0);

function answer(url) {
  if (url.pathname === '/health') return { status: 'UP' };
  if (url.pathname === '/google') {
    const isbn = (url.searchParams.get('q') || '').replace('isbn:', '');
    return { totalItems: 1, items: [{ volumeInfo: {
      title: `Book ${isbn}`, authors: ['Author 00001'], categories: ['Genre 01'],
      industryIdentifiers: [{ identifier: isbn }],
    } }] };
  }
  if (url.pathname === '/open-library') {
    const key = url.searchParams.get('bibkeys');
    return { [key]: {
      title: `Book ${key}`, description: 'Description from the second source.',
      authors: [{ name: 'Author 00001' }], subjects: [{ name: 'Genre 01' }],
    } };
  }
  if (url.pathname === '/v1/historicalevents') {
    const [year, month] = [url.searchParams.get('year'), url.searchParams.get('month')];
    return Array.from({ length: 10 }, (_, i) => ({ year, month, day: String(i + 1), event: `Test event ${i + 1}` }));
  }
  return null;
}

function handle(request, response) {
  const body = answer(new URL(request.url, 'http://mocks'));
  setTimeout(() => {
    response.writeHead(body ? 200 : 404, { 'Content-Type': 'application/json' });
    response.end(JSON.stringify(body || { error: 'Not found' }));
  }, delay);
}

http.createServer(handle).listen(8000);
// The monolith has the HTTPS address of API Ninjas fixed in its code, so this mock answers in its place.
https.createServer({ pfx: fs.readFileSync('/data/tls/mocks.p12'), passphrase: 'loadtest' }, handle).listen(443);
