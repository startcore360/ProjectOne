import http from "k6/http";
import { check, fail } from "k6";
import { sleep } from "k6";

/* C12 500-concurrent authenticated dashboard reads across synthetic tenant accounts. */
export const options = {
  scenarios: {
    dashboard_reads: {
      executor: "constant-vus",
      vus: 500,
      duration: "2m",
      exec: "dashboardReads",
    },
  },
  thresholds: {
    http_req_duration: ["p(95)<2000", "p(99)<5000"],
    http_req_failed: ["rate<0.01"],
  },
};

function required(name) {
  const value = __ENV[name];
  if (!value) fail("Missing required environment setting: " + name);
  return value;
}

export function dashboardReads() {
  if (!["load", "staging"].includes(__ENV.C12_TARGET_ENV)) {
    fail("Refusing to run outside an isolated load or staging environment.");
  }
  const baseUrl = required("BASE_URL").replace(/\/$/, "");
  const tenantId = required("TENANT_ID");
  let tokens;
  try { tokens = JSON.parse(required("AUTH_TOKENS_JSON")); } catch (_) { fail("AUTH_TOKENS_JSON must be a JSON array of bearer tokens."); }
  if (!Array.isArray(tokens) || tokens.length < 500) fail("Provide at least 500 distinct synthetic-user tokens in AUTH_TOKENS_JSON.");
  const token = tokens[(__VU - 1) % tokens.length];
  const response = http.get(
    baseUrl + "/v1/tenants/" + tenantId + "/dashboard/summary",
    {
      headers: { Authorization: "Bearer " + token },
      tags: { scenario: "c12_dashboard_500_concurrent" },
      timeout: "15s",
    }
  );
  check(response, {
    "dashboard read returns success": (r) => r.status === 200,
    "dashboard response is JSON": (r) => {
      try { JSON.parse(r.body); return true; } catch (_) { return false; }
    },
  });
  sleep(0.1);
}
