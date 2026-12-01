import http from 'k6/http';
import { check } from 'k6';

export const options = {
  scenarios: {
    dashboard_reads: {
      executor: 'constant-vus',
      vus: 500,
      duration: '2m',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<2000', 'p(99)<5000'],
  },
};

export default function () {
  if (!__ENV.DASHBOARD_URL || !__ENV.EDU360_BEARER_TOKEN) {
    throw new Error('Set DASHBOARD_URL and EDU360_BEARER_TOKEN for the 500-concurrent-read scenario.');
  }
  const response = http.get(__ENV.DASHBOARD_URL, {
    headers: { Authorization: `Bearer ${__ENV.EDU360_BEARER_TOKEN}` },
    tags: { scenario: 'dashboard_reads' },
    timeout: '10s',
  });
  check(response, {
    'dashboard responds successfully': (r) => r.status === 200,
    'dashboard response is not empty': (r) => r.body !== null && r.body.length > 0,
  });
}
