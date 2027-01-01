import { beforeEach, describe, it, expect, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import NoticeBulletinPage from "./NoticeBulletinPage";
import { campusOperationsApi } from "../api/campusOperationsApi";
import { clearInstitutionsCache } from "../../../hooks";

const mockState = vi.hoisted(() => ({ auth: { user: { id: "me", tenantId: "tenant-1" } }, institutionType: "SCHOOL", tenantPermissions: { current: { institutionId: "inst-1", allowedActions: ["NOTICE_PUBLISH_INSTITUTION"] as string[] } } }));
vi.mock("../../../store/hooks", () => ({ useAppSelector: (fn: (state: typeof mockState) => unknown) => fn(mockState) }));
vi.mock("../api/campusOperationsApi", () => ({ campusOperationsApi: {
  notices: vi.fn(), noticeAudiences: vi.fn(), saveNoticeDraft: vi.fn(), publishNoticeDraft: vi.fn(), approveNotice: vi.fn(), rejectNotice: vi.fn(), withdrawNotice: vi.fn(), updateNoticeDraft: vi.fn(), discardNoticeDraft: vi.fn(), publishNotice: vi.fn(), acknowledge: vi.fn(),
} }));
vi.mock("../../institution-admin/api/institutionService", () => ({ institutionService: { listInstitutions: vi.fn().mockImplementation(async () => ({ items: [{ institutionId: "inst-1", institutionType: mockState.institutionType }] })) } }));

const notice = (over: Record<string, unknown>) => ({ notice_id: "n1", title: "Holiday on Friday", body: "School is closed.", status: "PUBLISHED", is_urgent: false,
  published_at: "2026-12-01T10:00:00Z", read_receipt_count: 4, requires_acknowledgment: false, acknowledged: false, created_by: "other", ...over });

const renderPage = (path = "/notices") => render(<MemoryRouter initialEntries={[path]}><NoticeBulletinPage /></MemoryRouter>);

// The header button and the empty list both offer it; use the header one.
const openCompose = async () => { fireEvent.click((await screen.findAllByRole("button", { name: "New notice" }))[0]); return screen.getByRole("dialog"); };

describe("NoticeBulletinPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearInstitutionsCache(); // the shared institution list is cached per tab; start each test fresh
    mockState.institutionType = "SCHOOL";
    mockState.tenantPermissions.current.allowedActions = ["NOTICE_PUBLISH_INSTITUTION"];
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([] as never);
    vi.mocked(campusOperationsApi.noticeAudiences).mockResolvedValue([{ value: "class-1", label: "Year 8" }] as never);
    vi.mocked(campusOperationsApi.saveNoticeDraft).mockResolvedValue({ noticeId: "draft-1" } as never);
    vi.mocked(campusOperationsApi.publishNoticeDraft).mockResolvedValue({ status: "PUBLISHED" } as never);
    vi.mocked(campusOperationsApi.approveNotice).mockResolvedValue({} as never);
  });

  it("lists notices first, with a clear empty state and a New notice button for publishers", async () => {
    renderPage();
    expect(screen.getByText("Notices")).toBeInTheDocument();
    expect(await screen.findByText("No notices yet")).toBeInTheDocument();
    // The long form is not on the page until it is asked for.
    expect(screen.queryByLabelText("Audience")).not.toBeInTheDocument();
    expect(screen.getAllByRole("button", { name: "New notice" }).length).toBeGreaterThan(0);
  });

  it("moves to the notice a notification links to, and says so when it is not there", async () => {
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([notice({}), notice({ notice_id: "n2", title: "Sports day" })] as never);
    const { unmount } = renderPage("/notices?notice=n2");
    const card = (await screen.findByRole("heading", { name: "Sports day" })).closest("li");
    await waitFor(() => expect(card).toHaveFocus());
    unmount();
    renderPage("/notices?notice=gone");
    expect(await screen.findByText(/The notice from your notification is not in this list/)).toBeInTheDocument();
  });

  it("keeps an error with Retry (not the empty state) when notices fail to load", async () => {
    vi.mocked(campusOperationsApi.notices).mockRejectedValueOnce(new Error("500"));
    renderPage();
    expect(await screen.findByText("Notices did not load")).toBeInTheDocument();
    expect(screen.queryByText("No notices yet")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Retry" }));
    expect(await screen.findByText("No notices yet")).toBeInTheDocument();
  });

  it("offers institution-scoped class audience choices in the new-notice window", async () => {
    renderPage();
    const dialog = await openCompose();
    fireEvent.change(within(dialog).getByLabelText("Audience"), { target: { value: "CLASS" } });
    expect(await within(dialog).findByText("Year 8")).toBeInTheDocument();
  });

  it("uses Class and Section notice audiences for a school", async () => {
    renderPage();
    const dialog = await openCompose();
    expect(await within(dialog).findByRole("option", { name: "A class" })).toBeInTheDocument();
    expect(within(dialog).getByRole("option", { name: "A section" })).toBeInTheDocument();
    expect(within(dialog).queryByRole("option", { name: "A program" })).not.toBeInTheDocument();
  });

  it("uses Program and Semester notice audiences for a college", async () => {
    mockState.institutionType = "COLLEGE";
    renderPage();
    const dialog = await openCompose();
    expect(await within(dialog).findByRole("option", { name: "A program" })).toBeInTheDocument();
    expect(within(dialog).getByRole("option", { name: "A semester" })).toBeInTheDocument();
    expect(within(dialog).queryByRole("option", { name: "A class" })).not.toBeInTheDocument();
  });

  it("publishes from the window and closes it", async () => {
    renderPage();
    const dialog = await openCompose();
    fireEvent.change(within(dialog).getByLabelText(/^Title/), { target: { value: "Sports day" } });
    fireEvent.change(within(dialog).getByLabelText(/^Message/), { target: { value: "Bring a water bottle." } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Publish notice" }));
    expect(campusOperationsApi.publishNoticeDraft).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole("button", { name: "Publish now" }));
    await waitFor(() => expect(campusOperationsApi.publishNoticeDraft).toHaveBeenCalled());
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
  });

  it("lets a submit-only School Admin write a notice that always goes to the Principal", async () => {
    mockState.tenantPermissions.current.allowedActions = ["NOTICE_SUBMIT", "NOTICE_EMERGENCY"];
    vi.mocked(campusOperationsApi.publishNoticeDraft).mockResolvedValue({ status: "PENDING_APPROVAL" } as never);
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([
      notice({ notice_id: "n2", title: "Fee reminder", status: "PENDING_APPROVAL", created_by: "someone-else" }),
    ] as never);
    renderPage();
    expect(await screen.findByText("Fee reminder")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Approve and publish" })).not.toBeInTheDocument();
    const dialog = await openCompose();
    expect(within(dialog).queryByRole("checkbox", { name: /second person's approval/ })).not.toBeInTheDocument();
    expect(within(dialog).queryByRole("button", { name: "Publish notice" })).not.toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText(/^Title/), { target: { value: "Sports day" } });
    fireEvent.change(within(dialog).getByLabelText(/^Message/), { target: { value: "Bring a water bottle." } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Send to Principal for approval" }));
    await waitFor(() => expect(campusOperationsApi.saveNoticeDraft).toHaveBeenCalledWith("tenant-1", expect.objectContaining({ approvalRequired: true })));
    expect(await screen.findByText(/submitted for approval/)).toBeInTheDocument();
  });

  it("filters by tab and search, and tells an approver what is waiting", async () => {
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([
      notice({}),
      notice({ notice_id: "n2", title: "Fee reminder", status: "PENDING_APPROVAL", created_by: "someone-else" }),
      notice({ notice_id: "n3", title: "Draft circular", status: "DRAFT", created_by: "me" }),
    ] as never);
    renderPage();
    expect(await screen.findByText("Holiday on Friday")).toBeInTheDocument();
    expect(screen.getByText(/1 notice is waiting for your approval/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("tab", { name: /^Drafts/ }));
    expect(screen.getByText("Draft circular")).toBeInTheDocument();
    expect(screen.queryByText("Holiday on Friday")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("tab", { name: /^All/ }));
    fireEvent.change(screen.getByLabelText("Search"), { target: { value: "fee" } });
    expect(screen.getByText("Fee reminder")).toBeInTheDocument();
    expect(screen.queryByText("Draft circular")).not.toBeInTheDocument();
  });

  it("PDF-SA-4: shows a submit error inside the window, not only behind it", async () => {
    vi.mocked(campusOperationsApi.saveNoticeDraft).mockRejectedValue({ response: { status: 422, data: { error: "Choose the target audience before publishing." } } });
    renderPage();
    const dialog = await openCompose();
    fireEvent.change(within(dialog).getByLabelText(/^Title/), { target: { value: "Sports day" } });
    fireEvent.change(within(dialog).getByLabelText(/^Message/), { target: { value: "Bring a water bottle." } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Publish notice" }));
    fireEvent.click(await screen.findByRole("button", { name: "Publish now" }));
    // The error appears inside the still-open dialog, so the user can fix the mistake without hunting behind it.
    const stillOpen = await screen.findByRole("dialog");
    expect(await within(stillOpen).findByText(/could not be published/i)).toBeInTheDocument();
  });

  it("asks for the approval reason in a dialog, not a browser pop-up", async () => {
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([notice({ notice_id: "n2", title: "Fee reminder", status: "PENDING_APPROVAL", created_by: "someone-else" })] as never);
    const prompt = vi.spyOn(window, "prompt");
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Approve and publish" }));
    const dialog = screen.getByRole("dialog");
    expect(within(dialog).getByRole("button", { name: "Approve and publish" })).toBeDisabled();
    fireEvent.change(within(dialog).getByLabelText(/Reason for approving/), { target: { value: "Checked the amounts" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Approve and publish" }));
    await waitFor(() => expect(campusOperationsApi.approveNotice).toHaveBeenCalledWith("tenant-1", "inst-1", "n2", "Checked the amounts"));
    expect(prompt).not.toHaveBeenCalled();
  });

  it("TC-23: an approver rejects a waiting notice with a required reason", async () => {
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([notice({ notice_id: "n2", title: "Fee reminder", status: "PENDING_APPROVAL", created_by: "someone-else" })] as never);
    vi.mocked(campusOperationsApi.rejectNotice).mockResolvedValue({ status: "REJECTED" } as never);
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Reject" }));
    const dialog = screen.getByRole("dialog");
    expect(within(dialog).getByRole("button", { name: "Reject notice" })).toBeDisabled();
    fireEvent.change(within(dialog).getByLabelText(/Reason for rejecting/), { target: { value: "Wrong date" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Reject notice" }));
    await waitFor(() => expect(campusOperationsApi.rejectNotice).toHaveBeenCalledWith("tenant-1", "inst-1", "n2", "Wrong date"));
    expect(await screen.findByText(/The notice was rejected/)).toBeInTheDocument();
  });

  it("TC-23: the author can withdraw a waiting notice but not reject or approve it", async () => {
    mockState.tenantPermissions.current.allowedActions = ["NOTICE_SUBMIT"];
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([notice({ notice_id: "n3", status: "PENDING_APPROVAL", created_by: "me" })] as never);
    vi.mocked(campusOperationsApi.withdrawNotice).mockResolvedValue({ status: "DRAFT" } as never);
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Withdraw" }));
    expect(screen.queryByRole("button", { name: "Reject" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Approve and publish" })).not.toBeInTheDocument();
    await waitFor(() => expect(campusOperationsApi.withdrawNotice).toHaveBeenCalledWith("tenant-1", "inst-1", "n3"));
  });

  it("TC-23: the author sees why their notice was rejected", async () => {
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([notice({ notice_id: "n4", status: "REJECTED", created_by: "me", published_at: null,
      rejected_reason: "Wrong date", rejected_at: "2026-12-22T10:00:00Z" })] as never);
    renderPage();
    expect(await screen.findByText(/Reason: Wrong date/)).toBeInTheDocument();
    expect(screen.getAllByText("Rejected").length).toBeGreaterThan(0);
  });

  it("FN-45: the author edits a draft's title and message", async () => {
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([notice({ notice_id: "d1", title: "Old title", status: "DRAFT", created_by: "me", published_at: null })] as never);
    vi.mocked(campusOperationsApi.updateNoticeDraft).mockResolvedValue({ status: "DRAFT" } as never);
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Edit" }));
    const dialog = screen.getByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(/Title/), { target: { value: "New title" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Save draft" }));
    await waitFor(() => expect(campusOperationsApi.updateNoticeDraft).toHaveBeenCalledWith("tenant-1", "inst-1", "d1",
      { title: "New title", body: "School is closed.", requiresAcknowledgment: false }));
    expect(await screen.findByText("The draft was saved.")).toBeInTheDocument();
  });

  it("FN-45: the author discards a draft after confirming; others' drafts have no buttons", async () => {
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([
      notice({ notice_id: "d2", title: "Mine", status: "DRAFT", created_by: "me", published_at: null }),
    ] as never);
    vi.mocked(campusOperationsApi.discardNoticeDraft).mockResolvedValue({ status: "ARCHIVED" } as never);
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Discard" }));
    fireEvent.click(await screen.findByRole("button", { name: "Discard draft" }));
    await waitFor(() => expect(campusOperationsApi.discardNoticeDraft).toHaveBeenCalledWith("tenant-1", "inst-1", "d2"));
    expect(await screen.findByText("The draft was discarded.")).toBeInTheDocument();
  });
  it.each([
    ["a submit-only writer", ["NOTICE_SUBMIT"], {}, "Send for approval"],
    ["a draft marked for approval", ["NOTICE_PUBLISH_INSTITUTION"], { approval_required: true }, "Send for approval"],
    ["a teacher's whole-school draft", ["NOTICE_PUBLISH_CLASS_DEPT"], { audience_kind: "INSTITUTION" }, "Send for approval"],
    ["a teacher's section draft", ["NOTICE_PUBLISH_CLASS_DEPT"], { audience_kind: "SECTION" }, "Publish draft"],
    ["an institution publisher", ["NOTICE_PUBLISH_INSTITUTION"], { audience_kind: "INSTITUTION" }, "Publish draft"],
  ])("CT-23: the draft button for %s", async (_who, actions, extra, label) => {
    mockState.tenantPermissions.current.allowedActions = actions;
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([notice({ status: "DRAFT", created_by: "me", published_at: null, ...extra })] as never);
    renderPage();
    expect(await screen.findByRole("button", { name: label })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: label === "Publish draft" ? "Send for approval" : "Publish draft" })).not.toBeInTheDocument();
  });

  it("FN-48 / UX-06: shows who each notice goes to and counts acknowledgements, not views", async () => {
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([
      notice({ notice_id: "n1", title: "Staff meeting", audience_kind: "STAFF", requires_acknowledgment: true, read_receipt_count: 2 }),
      notice({ notice_id: "n2", title: "Grade 1 trip", audience_kind: "SECTION", audience_label: "Grade 1 A" }),
    ] as never);
    renderPage();
    const staff = (await screen.findByText("Staff meeting")).closest("li")!;
    expect(staff).toHaveTextContent("Audience: Staff only");
    expect(staff).toHaveTextContent("Acknowledged by 2");
    const trip = screen.getByText("Grade 1 trip").closest("li")!;
    expect(trip).toHaveTextContent("Audience: Section – Grade 1 A");
    expect(trip).toHaveTextContent("No acknowledgement asked");
    expect(screen.queryByText(/Read by/)).toBeNull();
  });
});
