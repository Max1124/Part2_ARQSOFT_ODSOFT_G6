// Small load test for the staging gateway in the CD pipeline. It needs no seed data, only the demo user.
// An empty catalog answers 404 by design, so 404 counts as a good answer; 401 and 5xx do not.
import http from 'k6/http';
import { check } from 'k6';

const BASE = __ENV.BASE_URL || 'http://localhost:18090';
const RATE = Number(__ENV.RATE || 20);
const DURATION = __ENV.DURATION || '30s';

http.setResponseCallback(http.expectedStatuses(200, 404));

export const options = {
  scenarios: {
    reads: { executor: 'constant-arrival-rate', rate: RATE, timeUnit: '1s', duration: DURATION, preAllocatedVUs: 20, maxVUs: 100 },
  },
  thresholds: { http_req_failed: ['rate<0.01'], http_req_duration: ['p(95)<1000'] },
};

export function setup() {
  const response = http.post(`${BASE}/api/public/login`,
    JSON.stringify({ username: 'demo@example.com', password: 'DemoLocal!123' }),
    { headers: { 'Content-Type': 'application/json' } });
  if (response.status !== 200) throw new Error(`Login failed (${response.status})`);
  return { token: response.headers.Authorization };
}

export default function (data) {
  const headers = { headers: { Authorization: `Bearer ${data.token}` } };
  const paths = ['/api/books', '/api/books/top5', '/api/genres/top5', '/api/readers/top5'];
  const path = paths[Math.floor(Math.random() * paths.length)];
  const response = http.get(`${BASE}${path}`, headers);
  check(response, { 'answered by the gateway': r => r.status === 200 || r.status === 404 });
}
