import { render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import { TimetableGenerationPanel } from "./TimetableGenerationPanel";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() } }));

describe("TimetableGenerationWizard", () => {
 const props = { tenantId:"tenant-1", institutionId:"institution-1", academicSessionId:"session-1",
  allocations:[{subjectAllocationId:"allocation-1",sectionId:"section-1",subjectGroupId:null,
   status:"ACTIVE",label:"Mathematics · Class 8A · Asha Rao"}] as never,
  sections:[{sectionId:"section-1",sectionName:"Class 8A"}] as never,onRefresh:vi.fn() };
 beforeEach(() => {
  (api.get as ReturnType<typeof vi.fn>).mockImplementation((url:string) => url.endsWith("/teachers")
   ? Promise.resolve({data:[{staff_profile_id:"staff-1",full_name:"Asha Rao",staff_assignment_id:"assignment-1",designation:"Teacher"}]})
   : Promise.resolve({data:[]}));
 });
 afterEach(() => vi.clearAllMocks());

 it("presents all six setup and review steps with plain-language headings", async () => {
  render(<TimetableGenerationPanel {...props}/>);
  expect(await screen.findByText("1. Weekly subject requirements")).toBeInTheDocument();
  expect(screen.getByText("2. Teacher availability")).toBeInTheDocument();
  expect(screen.getByText("3. Fixed periods and blocked time")).toBeInTheDocument();
  expect(screen.getByText("4. Substitute planning")).toBeInTheDocument();
  expect(screen.getByText("5. Generate a draft")).toBeInTheDocument();
  expect(screen.getByText("6. Review, adjust and publish")).toBeInTheDocument();
 });
});
