import http from "k6/http";
import { check, fail } from "k6";

/*
 * C12 5,000-row student import scenario.
 * Run only against an isolated synthetic tenant with pre-created institution,
 * class/program, section and academic-year fixtures. No real student data.
 */
export const options = {
  vus: 1,
  iterations: 1,
  thresholds: {
    http_req_duration: ["p(95)<300000"],
    http_req_failed: ["rate<0.01"],
  },
};

function required(name) {
  const value = __ENV[name];
  if (!value) fail("Missing required environment setting: " + name);
  return value;
}

function csvCell(value) {
  const text = String(value ?? "");
  return '"' + text.replace(/"/g, '""') + '"';
}

function buildStudentCsv(kind) {
  const schoolHeaders = [
    "studentName","className","sectionName","academicYear","dateOfBirth","admissionDate","rollNumber","admissionNumber",
    "guardian1Name","guardian1Relation","guardian1Mobile","guardian1Email","guardian2Name","guardian2Relation",
    "guardian2Mobile","guardian2Email","gender","bloodGroup","allergies","medicalNote","category","quota",
    "previousInstitution","addressLine1","addressLine2","city","stateRegion","postalCode","countryCode",
    "emergencyContactName","emergencyContactMobile","emergencyContactRelationship"
  ];
  const collegeHeaders = [
    "studentName","programName","programYear","semester","sectionName","academicYear","dateOfBirth","admissionDate",
    "rollNumber","admissionNumber","guardian1Name","guardian1Relation","guardian1Mobile","guardian1Email",
    "guardian2Name","guardian2Relation","guardian2Mobile","guardian2Email","gender","bloodGroup","allergies",
    "medicalNote","category","quota","previousInstitution","addressLine1","addressLine2","city","stateRegion",
    "postalCode","countryCode","emergencyContactName","emergencyContactMobile","emergencyContactRelationship"
  ];
  const headers = kind === "STUDENT_FAMILIES_COLLEGE" ? collegeHeaders : schoolHeaders;
  const rows = [headers.join(",")];
  for (let i = 1; i <= 5000; i++) {
    const n = String(i).padStart(5, "0");
    const common = {
      studentName: "C12 Synthetic Student " + n,
      className: __ENV.CLASS_NAME || "8",
      sectionName: __ENV.SECTION_NAME || "A",
      academicYear: __ENV.ACADEMIC_YEAR || "2026-2027",
      dateOfBirth: "2014-05-12",
      admissionDate: "2026-06-01",
      rollNumber: String(i),
      admissionNumber: "C12-" + n,
      guardian1Name: "C12 Synthetic Guardian",
      guardian1Relation: "Father",
      guardian1Mobile: String(9000000000 + i),
      guardian1Email: "c12-guardian-" + n + "@example.test",
      guardian2Name: "", guardian2Relation: "", guardian2Mobile: "", guardian2Email: "",
      gender: "", bloodGroup: "", allergies: "", medicalNote: "", category: "", quota: "",
      previousInstitution: "", addressLine1: "", addressLine2: "", city: "", stateRegion: "",
      postalCode: "", countryCode: "", emergencyContactName: "C12 Synthetic Contact",
      emergencyContactMobile: String(9100000000 + i), emergencyContactRelationship: "Guardian",
      programName: __ENV.PROGRAM_NAME || "C12 Synthetic Program",
      programYear: __ENV.PROGRAM_YEAR || "1",
      semester: __ENV.SEMESTER || "1",
    };
    rows.push(headers.map((header) => csvCell(common[header])).join(","));
  }
  return rows.join("\n");
}

export default function () {
  const baseUrl = required("BASE_URL").replace(/\/$/, "");
  const tenantId = required("TENANT_ID");
  const institutionId = required("INSTITUTION_ID");
  const token = required("AUTH_TOKEN");
  const kind = __ENV.INSTITUTION_TYPE === "COLLEGE"
    ? "STUDENT_FAMILIES_COLLEGE"
    : "STUDENT_FAMILIES_SCHOOL";
  const headers = { Authorization: "Bearer " + token, "Content-Type": "application/json" };
  const csvContent = buildStudentCsv(kind);

  const created = http.post(
    baseUrl + "/v1/tenants/" + tenantId + "/user-imports",
    JSON.stringify({ csvContent, institutionId, importKind: kind }),
    { headers, tags: { scenario: "c12_student_import" }, timeout: "300s" }
  );
  check(created, {
    "5,000-row import validation accepted": (r) => r.status === 202,
    "all synthetic rows counted": (r) => {
      try { return Number(JSON.parse(r.body).totalRows) === 5000; } catch (_) { return false; }
    },
  });
  if (created.status !== 202) fail("Student import validation did not return ACCEPTED.");

  const job = JSON.parse(created.body);
  if (!job.importJobId) fail("Student import response did not include a job reference.");

  const started = http.post(
    baseUrl + "/v1/tenants/" + tenantId + "/imports/" + job.importJobId + "/start",
    JSON.stringify({ importMode: "CLEAN_ONLY" }),
    { headers, tags: { scenario: "c12_student_import_execution" }, timeout: "300s" }
  );
  check(started, {
    "student import execution accepted": (r) => r.status === 202,
    "student import reports completed": (r) => {
      try { return JSON.parse(r.body).status === "COMPLETED"; } catch (_) { return false; }
    },
    "all 5,000 rows imported without row errors": (r) => {
      try {
        const result = JSON.parse(r.body);
        return Number(result.validRows) === 5000 && Number(result.errorRows) === 0;
      } catch (_) { return false; }
    },
  });
  if (started.status !== 202) fail("Student import execution did not return ACCEPTED.");
}
