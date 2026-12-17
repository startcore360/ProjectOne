import http from "k6/http";
import { check, fail } from "k6";
import { sleep } from "k6";

/*
 * C12 timetable solver load scenario.
 * Prepare an isolated fixture tenant with exactly 40 sections and 40 active teachers
 * eligible for the selected session. This script does not create or modify those fixtures.
 */
export const options = {
  vus: 1,
  iterations: 1,
  thresholds: {
    http_req_duration: ["p(95)<600000"],
    http_req_failed: ["rate<0.01"],
  },
};

function required(name) {
  const value = __ENV[name];
  if (!value) fail("Missing required environment setting: " + name);
  return value;
}

export default function () {
  if (!["load", "staging"].includes(__ENV.C12_TARGET_ENV)) {
    fail("Refusing to run outside an isolated load or staging environment.");
  }
  const baseUrl = required("BASE_URL").replace(/\/$/, "");
  const tenantId = required("TENANT_ID");
  const institutionId = required("INSTITUTION_ID");
  const academicSessionId = required("ACADEMIC_SESSION_ID");
  const token = required("AUTH_TOKEN");
  const headers = { Authorization: "Bearer " + token, "Content-Type": "application/json" };
  const body = {
    institutionId,
    academicSessionId,
    validFrom: __ENV.VALID_FROM || "2026-12-01",
    validTo: __ENV.VALID_TO || "2027-03-31",
    seed: Number(__ENV.SOLVER_SEED || "120012"),
    scopeType: "ALL",
    scopeId: null,
  };

  const response = http.post(
    baseUrl + "/v1/tenants/" + tenantId + "/academic/timetable/generation/runs",
    JSON.stringify(body),
    { headers, tags: { scenario: "c12_timetable_40x40" }, timeout: "600s" }
  );
  check(response, {
    "40-section x 40-teacher solver accepted": (r) => r.status === 201,
    "solver returned a run identifier": (r) => r.status === 201 && Boolean(r.json("generation_run_id")),
    "solver returned placement and unplaced counts": (r) => r.status === 201
      && Number.isFinite(Number(r.json("placed_period_count")))
      && Number.isFinite(Number(r.json("unplaced_period_count"))),
    "solver returned explicit constraint report": (r) => r.status === 201 && Boolean(r.json("report_json")),
  });
  if (response.status !== 201) fail("Timetable generation did not return CREATED.");
  sleep(1);
}
