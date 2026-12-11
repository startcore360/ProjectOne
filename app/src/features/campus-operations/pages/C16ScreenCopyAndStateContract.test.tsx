/// <reference types="node" />
import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

// The paths below start at the repository root; vitest runs from app/, so step up when needed.
const repoRoot = resolve(process.cwd(), process.cwd().split("\\").join("/").endsWith("/app") ? ".." : ".");

const screens = [
  ["notices", "app/src/features/campus-operations/pages/NoticeBulletinPage.tsx"],
  ["messaging", "app/src/features/campus-operations/pages/MessageComposerPage.tsx"],
  ["library", "app/src/features/campus-operations/pages/LibraryCatalogPage.tsx"],
  ["transport", "app/src/features/campus-operations/pages/TransportRoutePage.tsx"],
  ["identity cards", "app/src/features/documents/pages/IdCardManagementPage.tsx"],
  ["certificates", "app/src/features/documents/pages/CertificateRequestPage.tsx"],
  ["grievances", "app/src/features/governance/pages/GrievanceCaseManagementPage.tsx"],
  ["discipline", "app/src/features/governance/pages/DisciplinaryIncidentManagementPage.tsx"],
] as const;

describe("C16 screen copy and state contract", () => {
  it.each(screens)("%s exposes loading, empty, validation/error and denied/success states", (_name, path) => {
    const source = readFileSync(resolve(repoRoot, path), "utf8");
    expect(source).toMatch(/Loading|loading|Spinner|busy/);
    expect(source).toMatch(/No .*|EmptyState|length\s*===\s*0/);
    expect(source).toMatch(/error|Error|role="alert"|tone="danger"/);
    expect(source).toMatch(/required|validation|setError|invalid/i);
    expect(source).toMatch(/can[A-Z]|actions\.includes|allowedActions/);
    expect(source).toMatch(/notice|Notice|role="status"|success|Success/);
    // Colours come from design tokens: either inline var(--color-*) or a design-system class whose rules use them.
    expect(source).toMatch(/var\(--color-|notice-card|notice-list|design-system\/components/);
    expect(source).toMatch(/md:|lg:|app-stack|app-table-wrap|overflow-x|notice-list|DataTable|app-form-grid|docs-|campus-/);
  });

  it("uses school Class/Section and college Program/Semester labels", () => {
    const notices = readFileSync(resolve(repoRoot, screens[0][1]), "utf8");
    const messages = readFileSync(resolve(repoRoot, screens[1][1]), "utf8");
    const cards = readFileSync(resolve(repoRoot, screens[4][1]), "utf8");
    const certificates = readFileSync(resolve(repoRoot, screens[5][1]), "utf8");
    const grievances = readFileSync(resolve(repoRoot, screens[6][1]), "utf8");
    for (const source of [notices, messages, cards]) {
      expect(source).toContain("Class");
      expect(source).toContain("Program");
    }
    for (const source of [certificates, grievances]) {
      expect(source).toContain("Principal");
      expect(source).toContain("Dean or HOD");
    }
    const discipline = readFileSync(resolve(repoRoot, screens[7][1]), "utf8");
    expect(grievances).toContain("categoryLabel(c.category)");
    expect(discipline).toContain("severityLabel(row.severity)");
    expect(grievances).not.toContain("{c.category}");
    expect(discipline).not.toContain("{row.severity}");
    expect(grievances).not.toMatch(/(?<!key=)\{(?:row|selected)\.(?:grievanceCaseId|institutionId|accusedUserId)\}/);
    expect(discipline).not.toMatch(/(?<!key=)\{(?:row|selected)\.(?:incidentId|studentId|institutionId)\}/);
  });
});
