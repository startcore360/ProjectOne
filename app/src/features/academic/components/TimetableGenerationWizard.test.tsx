import { fireEvent, render, screen } from "@testing-library/react";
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

 it("guides the user through all six setup and review steps", async () => {
  render(<TimetableGenerationPanel {...props}/>);
  expect(await screen.findByText("1. Weekly subject requirements")).toBeInTheDocument();
  const steps = [
   "2. Teacher availability",
   "3. Fixed periods and blocked time",
   "4. Substitute planning",
   "5. Generate a draft",
   "6. Review, adjust and publish"
  ];
  for (const heading of steps) {
   fireEvent.click(screen.getByRole("button",{name:"Continue"}));
   expect(await screen.findByText(heading)).toBeInTheDocument();
  }
  expect(screen.getByText("Step 6 of 6")).toBeInTheDocument();
  expect(screen.queryByRole("button",{name:"Continue"})).not.toBeInTheDocument();
 });
});
