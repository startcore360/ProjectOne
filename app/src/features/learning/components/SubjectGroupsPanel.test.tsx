import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { configure, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import { ToastHost } from "../../../design-system/components";
import authReducer from "../../../store/slices/authSlice";
import tenantPermissionsReducer, {
  setTenantPermissions,
} from "../../../store/slices/tenantPermissionsSlice";
import { SubjectGroupsPanel } from "./SubjectGroupsPanel";

configure({ asyncUtilTimeout: 5000 });
vi.setConfig({ testTimeout: 20000 });

vi.mock("../../../services/axios", () => ({
  SUPPORT_SESSION_TOKEN_KEY: "test.support.token",
  SUPPORT_SESSION_EXPIRY_KEY: "test.support.expiry",
  SUPPORT_SESSION_TICKET_KEY: "test.support.ticket",
  SUPPORT_SESSION_PLATFORM_ORIGIN_KEY: "test.support.origin",
  default: { put: vi.fn(), get: vi.fn(), post: vi.fn(), delete: vi.fn() },
}));

const get = api.get as ReturnType<typeof vi.fn>;
const post = api.post as ReturnType<typeof vi.fn>;
const put = api.put as ReturnType<typeof vi.fn>;
const del = api.delete as ReturnType<typeof vi.fn>;

const T = "11111111-1111-1111-1111-111111111111";
const I = "55555555-5555-5555-5555-555555555555";
const GROUPS = `/api/tenants/${T}/subject-groups`;

const HINDI = {
  id: "g1",
  institutionId: I,
  courseOfferingId: "off-1",
  groupName: "Hindi A",
  status: "ACTIVE",
  version: 4,
  subjectName: "Hindi",
  className: "Grade 8",
  academicSessionName: "2026-27",
  memberCount: 1,
  teachers: null,
};
const OLD = {
  ...HINDI,
  id: "g2",
  groupName: "Old French",
  status: "ARCHIVED",
  version: 2,
  subjectName: "French",
};
const MEMBERS = {
  members: [
    {
      memberId: "m1",
      enrollmentId: "e1",
      studentName: "Asha Rao",
      studentCode: "S1",
      sectionName: "A",
    },
  ],
  candidates: [
    { enrollmentId: "e2", studentName: "Ben Jacob", studentCode: "S2", sectionName: "B" },
  ],
};

const httpError = (status: number, data: object) => ({
  isAxiosError: true,
  response: { status, data },
});

let groups: unknown[];
let allocations: unknown[];

function mockGet() {
  get.mockImplementation((url: string) => {
    const data = (value: unknown) => Promise.resolve({ data: value });
    if (url === GROUPS) return data(groups);
    if (url.endsWith("/members")) return data(MEMBERS);
    if (url.includes("/subject-allocations")) return data(allocations);
    if (url.endsWith("/staff"))
      return data({
        items: [{ staffAssignmentId: "st-1", fullName: "Meera Nair", designation: "Teacher" }],
      });
    if (url.endsWith("/academic-sessions"))
      return data([
        { academicSessionId: "y1", sessionLabel: "2026-27", status: "ACTIVE" },
        { academicSessionId: "y0", sessionLabel: "2025-26", status: "CLOSED" },
      ]);
    if (url.endsWith("/subjects"))
      return data([{ subjectId: "s1", subjectName: "Physics", status: "ACTIVE" }]);
    if (url.endsWith("/course-offerings"))
      return data([
        {
          courseOfferingId: "off-sem",
          subjectId: "s1",
          academicSessionId: "y1",
          semesterId: "sem-1",
          classId: null,
        },
        {
          courseOfferingId: "off-old",
          subjectId: "s1",
          academicSessionId: "y0",
          semesterId: "sem-1",
          classId: null,
        },
      ]);
    if (url.endsWith("/programs")) return data([{ programId: "p1", programName: "BSc Physics" }]);
    if (url.endsWith("/years")) return data([{ programYearId: "py1" }]);
    if (url.endsWith("/semesters")) return data([{ semesterId: "sem-1", label: "Semester 1" }]);
    return data([]);
  });
}

function renderPanel(actions = ["STRUCTURE_MANAGE", "SUBJECT_ALLOCATE"], readOnly = false) {
  const store = configureStore({
    reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer },
  });
  store.dispatch(
    setTenantPermissions({
      tenantId: T,
      userAccountId: "u-1",
      activeRoleCode: "COLLEGE_ADMIN",
      activeRoleName: "College Admin",
      scopeType: "INSTITUTION",
      institutionId: I,
      departmentId: null,
      allowedActions: actions,
    }),
  );
  return render(
    <Provider store={store}>
      <SubjectGroupsPanel tenantId={T} institutionId={I} readOnly={readOnly} />
      <ToastHost />
    </Provider>,
  );
}

const click = (name: string | RegExp) => fireEvent.click(screen.getByRole("button", { name }));

describe("Subject groups panel", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    groups = [HINDI, OLD];
    allocations = [];
    mockGet();
  });

  it("lists groups with class, year, students, teachers and status", async () => {
    renderPanel();
    const table = await screen.findByRole("region", { name: "Subject groups" });
    for (const text of ["Hindi A", "Hindi", "No teacher yet"])
      expect(within(table).getAllByText(text).length).toBeGreaterThan(0);
    expect(within(table).getAllByText("Grade 8")).toHaveLength(2);
    expect(within(table).getByRole("button", { name: "Bring back Old French" })).toBeEnabled();
    expect(
      within(table).queryByRole("button", { name: "Rename Old French" }),
    ).not.toBeInTheDocument();
    expect(get).toHaveBeenCalledWith(GROUPS, { params: { institutionId: I } });
  });

  it("shows an empty state", async () => {
    groups = [];
    renderPanel();
    expect(await screen.findByText("No subject groups yet")).toBeInTheDocument();
  });

  it("shows a load error and can try again", async () => {
    get.mockRejectedValueOnce(httpError(500, {}));
    renderPanel();
    expect(await screen.findByText("We could not load the subject groups")).toBeInTheDocument();
    click("Try again");
    expect(await screen.findByText("Hindi A")).toBeInTheDocument();
  });

  it("shows no permission when the server refuses the list", async () => {
    get.mockRejectedValue(httpError(403, {}));
    renderPanel();
    expect(await screen.findByText("You can't do this")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "New group" })).not.toBeInTheDocument();
  });

  it("hides change buttons without the actions, and in support mode", async () => {
    const view = renderPanel([]);
    await screen.findByText("Hindi A");
    expect(
      screen.queryByRole("button", {
        name: /New group|Students of|Teachers of|Rename|Archive|Bring back/,
      }),
    ).toBeNull();
    view.unmount();
    renderPanel(["SUBJECT_ALLOCATE"]);
    expect(await screen.findByRole("button", { name: "Teachers of Hindi A" })).toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: /New group|Students of|Rename|Archive|Bring back/ }),
    ).toBeNull();
  });

  it("hides change buttons when read only", async () => {
    renderPanel(undefined, true);
    await screen.findByText("Hindi A");
    expect(
      screen.queryByRole("button", {
        name: /New group|Students of|Teachers of|Rename|Archive|Bring back/,
      }),
    ).toBeNull();
  });

  it("creates a group, naming the programme and semester and leaving out closed years", async () => {
    post.mockResolvedValue({ data: HINDI });
    renderPanel();
    await screen.findByText("Hindi A");
    click("New group");
    const option = await screen.findByRole("option", {
      name: "Physics — BSc Physics - Semester 1 — 2026-27",
    });
    expect(screen.queryByRole("option", { name: /2025-26/ })).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Subject/, { selector: "select" }), {
      target: { value: (option as HTMLOptionElement).value },
    });
    fireEvent.change(screen.getByLabelText(/Group name/), { target: { value: "  Lab batch 1 " } });
    click("Create group");
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith(GROUPS, {
        institutionId: I,
        courseOfferingId: "off-sem",
        groupName: "Lab batch 1",
      }),
    );
    expect(await screen.findByText('Group "Lab batch 1" was created.')).toBeInTheDocument();
  });

  it("asks for a subject and a name before saving", async () => {
    renderPanel();
    await screen.findByText("Hindi A");
    click("New group");
    await screen.findByRole("option", { name: /BSc Physics/ });
    click("Create group");
    expect(
      (await screen.findAllByText(/Choose a subject\.|Subject is required|Choose.*subject/i))
        .length,
    ).toBeGreaterThan(0);
    expect(post).not.toHaveBeenCalled();
  });

  it("renames with If-Match and shows the server message when refused", async () => {
    put.mockRejectedValue(
      httpError(409, {
        code: "DUPLICATE_RESOURCE",
        message: "This subject already has a group with this name.",
      }),
    );
    renderPanel();
    await screen.findByText("Hindi A");
    click("Rename Hindi A");
    fireEvent.change(screen.getByLabelText(/Group name/), { target: { value: "Hindi B" } });
    click("Save name");
    expect(
      await screen.findByText("This subject already has a group with this name."),
    ).toBeInTheDocument();
    expect(put).toHaveBeenCalledWith(
      `${GROUPS}/g1`,
      { groupName: "Hindi B" },
      { headers: { "If-Match": '"4"' } },
    );
  });

  it("archives after a confirm, and brings back", async () => {
    put.mockResolvedValue({ data: {} });
    renderPanel();
    await screen.findByText("Hindi A");
    click("Archive Hindi A");
    expect(put).not.toHaveBeenCalled();
    click("Archive group");
    await waitFor(() =>
      expect(put).toHaveBeenCalledWith(
        `${GROUPS}/g1`,
        { status: "ARCHIVED" },
        { headers: { "If-Match": '"4"' } },
      ),
    );
    click("Bring back Old French");
    await waitFor(() =>
      expect(put).toHaveBeenCalledWith(
        `${GROUPS}/g2`,
        { status: "ACTIVE" },
        { headers: { "If-Match": '"2"' } },
      ),
    );
  });

  it("adds students", async () => {
    post.mockResolvedValue({ data: MEMBERS });
    renderPanel();
    await screen.findByText("Hindi A");
    click("Students of Hindi A");
    await screen.findByText("Asha Rao");
    click("Add to group");
    expect(screen.getByText("Choose at least one student.")).toBeInTheDocument();
    fireEvent.focus(screen.getByRole("combobox", { name: /Add students/ }));
    fireEvent.click(await screen.findByRole("option", { name: "Ben Jacob (S2) - B" }));
    click("Add to group");
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith(`${GROUPS}/g1/members`, { enrollmentIds: ["e2"] }),
    );
    expect(await screen.findByText("1 student was added.")).toBeInTheDocument();
  });

  it("removes a student only after a confirm, and shows why the server refuses", async () => {
    const reason = "This student already has attendance in this group, so they cannot be removed.";
    del.mockRejectedValue(httpError(409, { code: "SUBJECT_IN_USE", message: reason }));
    renderPanel();
    await screen.findByText("Hindi A");
    click("Students of Hindi A");
    await screen.findByText("Asha Rao");
    click("Remove Asha Rao");
    expect(del).not.toHaveBeenCalled();
    click("Yes, remove");
    expect(await screen.findByText(reason)).toBeInTheDocument();
    expect(del).toHaveBeenCalledWith(`${GROUPS}/g1/members/m1`);
  });

  it("gives a teacher to the group and shows a refused duplicate", async () => {
    post.mockRejectedValue(
      httpError(409, {
        code: "SUBJECT_TEACHER_ALREADY_ASSIGNED",
        message: "This teacher already teaches this group.",
      }),
    );
    renderPanel();
    await screen.findByText("Hindi A");
    click("Teachers of Hindi A");
    await screen.findByRole("option", { name: /Meera Nair/ });
    fireEvent.change(screen.getByLabelText("Teacher"), { target: { value: "st-1" } });
    click("Give teacher");
    expect(await screen.findByText("This teacher already teaches this group.")).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith(`/v1/tenants/${T}/subject-allocations`, {
      institutionId: I,
      courseOfferingId: "off-1",
      subjectGroupId: "g1",
      staffAssignmentId: "st-1",
    });
  });

  it("lists the teachers of the group and removes one after a confirm", async () => {
    allocations = [
      {
        subjectAllocationId: "a1",
        subjectGroupId: "g1",
        staffAssignmentId: "st-1",
        status: "ACTIVE",
      },
      {
        subjectAllocationId: "a2",
        subjectGroupId: "g1",
        staffAssignmentId: "gone",
        status: "ENDED",
      },
    ];
    post.mockResolvedValue({ data: {} });
    renderPanel();
    await screen.findByText("Hindi A");
    click("Teachers of Hindi A");
    fireEvent.click(await screen.findByRole("button", { name: "Remove teacher Meera Nair" }));
    click("Yes, remove");
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith(`/v1/tenants/${T}/subject-allocations/a1/end`),
    );
  });
});
