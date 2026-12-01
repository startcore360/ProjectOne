import http from 'k6/http';
import { check } from 'k6';

export const options = {
  vus: 1,
  iterations: 1,
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<120000'],
  },
};

export default function () {
  if (!__ENV.TIMETABLE_GENERATE_URL || !__ENV.TIMETABLE_PAYLOAD_JSON || !__ENV.INSTITUTION_ID
      || !__ENV.EDU360_BEARER_TOKEN) {
    throw new Error('Set TIMETABLE_GENERATE_URL, TIMETABLE_PAYLOAD_JSON, INSTITUTION_ID and EDU360_BEARER_TOKEN.');
  }
  const payload = JSON.parse(__ENV.TIMETABLE_PAYLOAD_JSON);
  if (payload.institutionId !== __ENV.INSTITUTION_ID || !payload.academicSessionId
      || !payload.validFrom || !payload.validTo || payload.scopeType !== 'ALL') {
    throw new Error('TIMETABLE_PAYLOAD_JSON must target the prepared institution/session and use scopeType=ALL.');
  }

  const response = http.post(__ENV.TIMETABLE_GENERATE_URL, JSON.stringify(payload), {
    headers: {
      Authorization: `Bearer ${__ENV.EDU360_BEARER_TOKEN}`,
      'Content-Type': 'application/json',
    },
    timeout: '150s',
  });
  check(response, {
    '40x40 timetable generation returned a draft': (r) => r.status === 201
      && !!(r.json('generation_run_id') || r.json('generationRunId')),
    'solver returned a placement summary': (r) => r.status === 201
      && (r.json('placed_period_count') !== undefined || r.json('placedPeriodCount') !== undefined),
    'solver returned unplaced-period detail': (r) => r.status === 201
      && (r.json('unplaced_period_count') !== undefined || r.json('unplacedPeriodCount') !== undefined),
  });
}
