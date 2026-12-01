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

const headers = () => ({
  Authorization: `Bearer ${__ENV.EDU360_BEARER_TOKEN}`,
  'Content-Type': 'application/json',
});

const csv = () => {
  const columns = [
    'studentName', 'className', 'sectionName', 'academicYear', 'dateOfBirth',
    'admissionDate', 'rollNumber', 'admissionNumber', 'guardian1Name', 'guardian1Relation',
    'guardian1Mobile', 'guardian1Email', 'guardian2Name', 'guardian2Relation', 'guardian2Mobile',
    'guardian2Email', 'gender', 'bloodGroup', 'allergies', 'medicalNote', 'category', 'quota',
    'previousInstitution', 'addressLine1', 'addressLine2', 'city', 'stateRegion', 'postalCode',
    'countryCode', 'emergencyContactName', 'emergencyContactMobile', 'emergencyContactRelationship',
  ];
  const rows = [columns.join(',')];
  for (let i = 1; i <= 5000; i += 1) {
    const n = String(i).padStart(5, '0');
    rows.push([
      `Synthetic Student ${n}`, '8', 'A', '2026-27', '2014-05-12', '2026-06-01',
      String(i), '', `Synthetic Guardian ${n}`, 'Parent', String(9000000000 + i),
      `guardian${n}@example.test`, '', '', '', '', '', '', '', '', '', '', '', '', '',
      '', '', 'IN', '', '', '',
    ].join(','));
  }
  return rows.join('\n');
};

export default function () {
  if (!__ENV.IMPORT_BASE_URL || !__ENV.INSTITUTION_ID || !__ENV.EDU360_BEARER_TOKEN) {
    throw new Error('Set IMPORT_BASE_URL, INSTITUTION_ID and EDU360_BEARER_TOKEN for the synthetic 5,000-row import.');
  }
  const base = __ENV.IMPORT_BASE_URL.replace(/\\/$/, '');
  const payload = {
    csvContent: csv(),
    institutionId: __ENV.INSTITUTION_ID,
    importKind: __ENV.IMPORT_KIND || 'STUDENT_FAMILIES_SCHOOL',
  };
  const response = http.post(`${base}/user-imports`, JSON.stringify(payload), {
    headers: headers(),
    timeout: '90s',
  });
  const accepted = check(response, {
    'import validated': (r) => r.status === 202 && r.json('status') === 'VALIDATED',
  });
  if (!accepted) return;
  const jobId = response.json('importJobId');
  const started = http.post(`${base}/imports/${jobId}/start`, JSON.stringify({ importMode: 'CLEAN_ONLY' }), {
    headers: headers(),
    timeout: '120s',
  });
  check(started, {
    '5,000-row import completed': (r) => r.status === 202 && r.json('status') === 'COMPLETED',
    'all 5,000 rows imported': (r) => r.json('validRows') === 5000 && r.json('errorRows') === 0,
  });
}
