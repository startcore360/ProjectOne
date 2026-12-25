import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { documentsApi, type IdCardTemplate } from "../api/documentsApi";
import IdCardManagementPage from "./IdCardManagementPage";

// Card designs could be created but never edited; the PUT endpoint existed with no button on the screen.

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "t1", id: "u1" } } }),
}));
vi.mock("../../profile/hooks/useTenantAccess", () => ({
  useTenantAccess: () => ({
    can: (action: string) => action === "ID_CARD_TEMPLATE_MANAGE",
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
};

describe("IdCardManagementPage card design editing", () => {
  beforeEach(() => {
    vi.mocked(documentsApi.idCardTemplates).mockReset().mockResolvedValue([template]);
    vi.mocked(documentsApi.updateIdCardTemplate).mockReset().mockResolvedValue({ ...template, rowVersion: 4 });
    vi.mocked(documentsApi.createIdCardTemplate).mockReset();
  });

  it("loads a design into the form and saves it with its version", async () => {
    render(<IdCardManagementPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Edit Staff card" }));

    expect(screen.getByText("Editing: Staff card")).toBeInTheDocument();
    expect(screen.getByLabelText(/Design name/)).toHaveValue("Staff card");
    expect(screen.getByLabelText(/Layout/)).toHaveValue("LANDSCAPE");

    fireEvent.change(screen.getByLabelText(/Design name/), { target: { value: "Staff card 2027" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() =>
      expect(documentsApi.updateIdCardTemplate).toHaveBeenCalledWith("t1", "tpl1", 3, {
        name: "Staff card 2027",
        layout: "LANDSCAPE",
        backgroundImageRef: null,
        fieldsConfigJson: '{"showQr":false}',
      }),
    );
    expect(documentsApi.createIdCardTemplate).not.toHaveBeenCalled();
    expect(await screen.findByRole("button", { name: "Create design" })).toBeInTheDocument();
  });

  it("cancel returns the form to create mode", async () => {
    render(<IdCardManagementPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Edit Staff card" }));
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    expect(screen.queryByText("Editing: Staff card")).not.toBeInTheDocument();
    expect(screen.getByLabelText(/Design name/)).toHaveValue("Standard identity card");
    expect(screen.getByRole("button", { name: "Create design" })).toBeInTheDocument();
  });

  it("explains a version conflict in plain words", async () => {
    vi.mocked(documentsApi.updateIdCardTemplate).mockRejectedValue({ response: { status: 409, data: {} } });
    render(<IdCardManagementPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Edit Staff card" }));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(await screen.findByText(/Someone else changed this design/)).toBeInTheDocument();
  });
});
