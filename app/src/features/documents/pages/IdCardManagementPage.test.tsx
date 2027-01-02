import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { documentsApi, type IdCardTemplate } from "../api/documentsApi";
import { designApi } from "../designer/designApi";
import IdCardManagementPage from "./IdCardManagementPage";

// Saved card designs open on the design screen; copying and switching off never lose a setting.

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "t1", id: "u1" } } }),
}));
const access = vi.hoisted(() => ({ actions: ["ID_CARD_TEMPLATE_MANAGE"] }));
vi.mock("../../students/components/StudentPicker", () => ({ StudentPicker: ({ onChange }: { onChange: (id: string) => void }) => <button type="button" onClick={() => onChange("s1")}>Pick student</button> }));
vi.mock("../../institution-admin/components/StaffPicker", () => ({ StaffPicker: () => <span>Staff list</span> }));
vi.mock("../../../components/common/PersonPhoto", () => ({ PersonPhoto: ({ onKnown }: { onKnown: (has: boolean) => void }) => <button type="button" onClick={() => onKnown(false)}>Photo loaded</button> }));
vi.mock("../../profile/hooks/useTenantAccess", () => ({
  useTenantAccess: () => ({
    can: (action: string) => access.actions.includes(action),
    canAny: () => true,
    loading: false,
    error: null,
    permissions: null,
  }),
}));
vi.mock("../../../hooks", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../../hooks")>()),
  useInstitutions: () => ({
    institutions: [{ institutionId: "i1", institutionName: "Main School", institutionType: "SCHOOL" }],
    loading: false,
    error: null,
    reload: vi.fn(),
  }),
}));
vi.mock("../api/documentsApi", () => ({
  documentsApi: {
    idCardTemplates: vi.fn(),
    createIdCardTemplate: vi.fn(),
    updateIdCardTemplate: vi.fn(),
    idCards: vi.fn(), idCardBatchAudiences: vi.fn(), checkIdCardBatch: vi.fn(), issueIdCardBatch: vi.fn(), issueIdCard: vi.fn(), idCardSvg: vi.fn(),
  },
}));

const template: IdCardTemplate = {
  templateId: "tpl1",
  institutionId: "i1",
  name: "Staff card",
  layout: "LANDSCAPE",
  backgroundImageRef: null,
  fieldsConfigJson: '{"showQr":false}',
  status: "ACTIVE",
  rowVersion: 3,
  holderType: "STAFF",
};

const placed = JSON.stringify({ version: 2, kind: "ID_CARD", page: { width: 85.6, height: 54 }, back: null,
  front: { elements: [{ id: "e1", type: "TEXT", name: "Title", x: 5, y: 5, w: 40, h: 6, text: "{{fullName}}" }] } });
vi.mock("../designer/designApi", () => ({ designApi: { library: vi.fn(), preview: vi.fn() } }));

describe("IdCardManagementPage card designs", () => {
  beforeEach(() => {
    access.actions = ["ID_CARD_TEMPLATE_MANAGE"];
    vi.mocked(documentsApi.idCardTemplates).mockReset().mockResolvedValue([template]);
    vi.mocked(documentsApi.updateIdCardTemplate).mockReset().mockResolvedValue({ ...template, rowVersion: 4 });
    vi.mocked(documentsApi.createIdCardTemplate).mockReset().mockResolvedValue({ ...template, templateId: "tpl2" });
    vi.mocked(designApi.library).mockReset().mockResolvedValue({ designs: [], fields: [] });
    // The server turns the old settings into a placed design.
    vi.mocked(designApi.preview).mockReset().mockResolvedValue({ designJson: placed, sides: [{ side: "front", background: "<svg/>", items: [] }] });
  });

  it("opens a saved design and saves it with its version", async () => {
    render(<IdCardManagementPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Change Staff card" }));
    fireEvent.click(await screen.findByRole("button", { name: "Next: check it" }));
    fireEvent.change(screen.getByLabelText(/Name of this design/), { target: { value: "Staff card 2027" } });
    fireEvent.click(screen.getByRole("button", { name: "Save design" }));

    await waitFor(() => expect(documentsApi.updateIdCardTemplate).toHaveBeenCalledWith("t1", "tpl1", 3, {
      name: "Staff card 2027", layout: "LANDSCAPE", backgroundImageRef: null, fieldsConfigJson: placed, holderType: "STAFF",
    }));
    expect(documentsApi.createIdCardTemplate).not.toHaveBeenCalled();
    expect(await screen.findByText(/Cards already issued keep their old look/)).toBeInTheDocument();
  });

  it("copies a design and switches it off, keeping every setting", async () => {
    render(<IdCardManagementPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Copy Staff card" }));
    await waitFor(() => expect(documentsApi.createIdCardTemplate).toHaveBeenCalledWith("t1", "i1",
      expect.objectContaining({ name: "Staff card (copy)", fieldsConfigJson: '{"showQr":false}', holderType: "STAFF" })));
    await waitFor(() => expect(screen.getByRole("button", { name: "Switch off Staff card" })).toBeEnabled());
    fireEvent.click(screen.getByRole("button", { name: "Switch off Staff card" }));
    await waitFor(() => expect(documentsApi.updateIdCardTemplate).toHaveBeenCalledWith("t1", "tpl1", 3, expect.objectContaining({ active: false, fieldsConfigJson: '{"showQr":false}' })));
  });

  it("describes only viewing and replacement to someone who cannot issue or design", async () => {
    access.actions = [];
    vi.mocked(documentsApi.idCards).mockResolvedValue([]);
    render(<IdCardManagementPage />);
    expect(await screen.findByText("See the identity cards of students and staff, and ask for a replacement card.")).toBeInTheDocument();
    expect(screen.queryByText(/Set up card designs/)).not.toBeInTheDocument();
  });

  describe("issuing", () => {
    const student: IdCardTemplate = { ...template, templateId: "stu", name: "Student card", holderType: "STUDENT" };
    beforeEach(() => {
      access.actions = ["ID_CARD_ISSUE", "STUDENT_RECORD_EDIT"];
      vi.mocked(documentsApi.idCardTemplates).mockResolvedValue([template, student]);
      vi.mocked(documentsApi.idCards).mockResolvedValue([]);
      vi.mocked(documentsApi.idCardBatchAudiences).mockResolvedValue([{ value: "c8", label: "Class 8 - A" }]);
      vi.mocked(documentsApi.issueIdCardBatch).mockReset().mockResolvedValue([{}, {}] as never);
      vi.mocked(documentsApi.issueIdCard).mockReset().mockResolvedValue({ fullName: "Ravi Rao", issuanceId: "n1" } as never);
      vi.mocked(documentsApi.idCardSvg).mockResolvedValue("<svg/>");
    });

    it("changes the card design with the kind of person", async () => {
      render(<IdCardManagementPage />);
      fireEvent.click(await screen.findByRole("tab", { name: "Issue one card" }));
      const design = await screen.findByLabelText(/Card design/);
      await waitFor(() => expect(design).toHaveValue("stu"));
      fireEvent.change(screen.getByLabelText("Card is for"), { target: { value: "STAFF" } });
      await waitFor(() => expect(design).toHaveValue("tpl1"));
      expect(screen.queryByRole("option", { name: "Student card" })).not.toBeInTheDocument();
    });

    it("asks before one card is made without a photo", async () => {
      render(<IdCardManagementPage />);
      fireEvent.click(await screen.findByRole("tab", { name: "Issue one card" }));
      await waitFor(() => expect(screen.getByLabelText(/Card design/)).toHaveValue("stu"));
      fireEvent.click(screen.getByRole("button", { name: "Pick student" }));
      fireEvent.click(await screen.findByRole("button", { name: "Photo loaded" }));
      fireEvent.click(screen.getByRole("button", { name: "Issue card" }));
      fireEvent.click(await screen.findByRole("button", { name: "Issue without photo" }));
      await waitFor(() => expect(documentsApi.issueIdCard).toHaveBeenCalledWith("t1", expect.objectContaining({ templateId: "stu", acceptedWithoutPhoto: ["s1"] })));
    });

    it("shows who has no photo before a batch, and makes nothing until the user accepts", async () => {
      vi.mocked(documentsApi.checkIdCardBatch).mockResolvedValue({ total: 2, noPhoto: [{ profileId: "p1", fullName: "Ravi Rao", profileCode: "S-1" }] });
      render(<IdCardManagementPage />);
      fireEvent.click(await screen.findByRole("tab", { name: "Issue in bulk" }));
      await waitFor(() => expect(screen.getByRole("button", { name: "Issue cards" })).toBeEnabled());
      fireEvent.click(screen.getByRole("button", { name: "Issue cards" }));
      expect(await screen.findByText("Ravi Rao")).toBeInTheDocument();
      expect(documentsApi.issueIdCardBatch).not.toHaveBeenCalled();
      fireEvent.click(screen.getByRole("button", { name: "Make all 2 without this photo" }));
      await waitFor(() => expect(documentsApi.issueIdCardBatch).toHaveBeenCalledWith("t1", expect.objectContaining({ templateId: "stu", acceptedWithoutPhoto: ["p1"] })));
    });
  });
});
