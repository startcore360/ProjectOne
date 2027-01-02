import { fireEvent, render, screen, within } from "@testing-library/react";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { beforeEach, describe, expect, it } from "vitest";
import { NavSearch } from "./NavSearch";
import { TENANT_FEATURES, searchNav } from "./navFeatures";
import { usePinnedNav } from "./usePinnedNav";
import { renderHook, act } from "@testing-library/react";

const PAGES = [
  { label: "Students", to: "/admin/students", group: "People" },
  { label: "Staff", to: "/admin/staff", group: "People" },
  { label: "Fee invoices", to: "/finance/invoices", group: "Money" },
];

describe("searchNav", () => {
  it("finds a page by name and ranks the label match first", () => {
    const hits = searchNav("stud", PAGES, TENANT_FEATURES);
    expect(hits[0]).toMatchObject({ label: "Students", kind: "page" });
  });

  it("finds an action by what the person wants to do, including extra words", () => {
    const hits = searchNav("forgot password", PAGES, TENANT_FEATURES);
    expect(hits.map((hit) => hit.label)).toContain("Reset a student's password or unlock their account");
  });

  it("never offers an action whose page is not in the person's menu", () => {
    const hits = searchNav("add a staff member", [PAGES[0]], TENANT_FEATURES);
    expect(hits.find((hit) => hit.label === "Add a staff member")).toBeUndefined();
  });

  it("opens an action straight to its dialog where the page supports it", () => {
    expect(searchNav("add a student", PAGES, TENANT_FEATURES).find((hit) => hit.label === "Add a student")?.to).toBe("/admin/students?add=1");
  });

  it("finds a tab inside a page, such as Subjects, and opens that tab", () => {
    const pages = [{ label: "Classes & structure", to: "/admin/setup/structure", group: "Classes & teaching" }];
    const hit = searchNav("subject", pages, TENANT_FEATURES)[0];
    expect(hit).toMatchObject({ label: "Subjects", to: "/admin/setup/structure?tab=subjects", where: "Classes & structure" });
  });

  it("finds the bell schedule and the subject teachers tab by the words people use", () => {
    const pages = [
      { label: "Classes & structure", to: "/admin/setup/structure", group: "Classes & teaching" },
      { label: "Academic governance", to: "/admin/setup/academic-governance", group: "Exams & results" },
    ];
    expect(searchNav("bell", pages, TENANT_FEATURES)[0]).toMatchObject({
      label: "Bell schedule",
      to: "/admin/setup/structure?tab=bell",
      where: "Classes & structure",
    });
    expect(searchNav("period timings", pages, TENANT_FEATURES)[0]?.label).toBe("Bell schedule");
    expect(searchNav("assign teacher", pages, TENANT_FEATURES).map((hit) => hit.label)).toContain("Teacher for each subject");
  });

  it("keeps every tab of the tabbed setup pages searchable", () => {
    // A tab is only found when it is listed in TENANT_FEATURES. Add a line here when a tab is added to these pages.
    const tabs = [
      "/admin/setup/structure?tab=classes", "/admin/setup/structure?tab=subjects", "/admin/setup/structure?tab=bell",
      "/admin/setup/structure?tab=departments", "/admin/setup/structure?tab=programmes",
      "/admin/setup/structure?tab=curriculum", "/admin/setup/structure?tab=semesters",
      "/admin/setup/academic-governance?tab=rules", "/admin/setup/academic-governance?tab=grading",
      "/admin/setup/academic-governance?tab=exam-rules", "/admin/setup/academic-governance?tab=exam-patterns",
      "/admin/setup/academic-governance?tab=allocation", "/admin/setup/academic-governance?tab=promotion",
      "/calendar?tab=events", "/calendar?tab=weekly-off", "/calendar?tab=years",
      "/approvals?tab=delegations", "/governance?tab=grievances", "/governance?tab=raise", "/governance?tab=disciplinary",
    ];
    const listed = new Set(TENANT_FEATURES.map((feature) => feature.to));
    expect(tabs.filter((to) => !listed.has(to))).toEqual([]);
  });

  it("CT-18: names the action needed for entries only some readers of a page may do", () => {
    const needs = (label: string) => TENANT_FEATURES.find((feature) => feature.label === label)?.anyOf;
    expect(needs("Publish report cards")).toEqual(["RESULT_PUBLISH"]);
    expect(needs("Add a guardian to a student")).toEqual(["GUARDIAN_LINK"]);
    expect(needs("Add a student")).toEqual(["USER_CREATE"]);
    expect(needs("Build the timetable")).toEqual(["TIMETABLE_BUILD"]);
    expect(needs("Issue an ID card")).toEqual(["ID_CARD_ISSUE"]);
    expect(needs("Add a holiday or event")).toEqual(["CALENDAR_LOCAL_SET"]);
    expect(needs("Academic years")).toEqual(["CALENDAR_MASTER_SET"]);
  });

  it("returns nothing for an empty or unmatched search", () => {
    expect(searchNav("   ", PAGES, TENANT_FEATURES)).toEqual([]);
    expect(searchNav("zzzz", PAGES, TENANT_FEATURES)).toEqual([]);
  });
});

function Where() {
  const location = useLocation();
  return <p data-testid="where">{location.pathname + location.search}</p>;
}

describe("NavSearch", () => {
  const renderSearch = () => render(
    <MemoryRouter initialEntries={["/dashboard"]}>
      <NavSearch pages={PAGES} features={TENANT_FEATURES} />
      <Routes><Route path="*" element={<Where />} /></Routes>
    </MemoryRouter>,
  );

  it("Ctrl+K jumps into the box, results drop down while typing, and Enter opens the chosen one", () => {
    renderSearch();
    fireEvent.keyDown(window, { key: "k", ctrlKey: true });
    const input = screen.getByRole("combobox");
    expect(input).toHaveFocus();
    fireEvent.change(input, { target: { value: "add a student" } });
    expect(screen.queryByRole("dialog")).toBeNull();
    const options = within(screen.getByRole("listbox")).getAllByRole("option");
    expect(options[0]).toHaveTextContent("Add a student");
    fireEvent.keyDown(input, { key: "Enter" });
    expect(screen.getByTestId("where")).toHaveTextContent("/admin/students?add=1");
    expect(screen.queryByRole("listbox")).toBeNull();
  });

  it("moves with the arrow keys and closes with Escape", () => {
    renderSearch();
    const input = screen.getByRole("combobox");
    fireEvent.change(input, { target: { value: "staff" } });
    fireEvent.keyDown(input, { key: "ArrowDown" });
    expect(screen.getAllByRole("option")[1]).toHaveAttribute("aria-selected", "true");
    fireEvent.keyDown(input, { key: "Escape" });
    expect(screen.queryByRole("listbox")).toBeNull();
  });

  it("says so plainly when nothing matches", () => {
    renderSearch();
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "qqqq" } });
    expect(screen.getByRole("status")).toHaveTextContent("No page or action matches");
  });
});

describe("usePinnedNav", () => {
  beforeEach(() => localStorage.clear());

  it("starts with nothing pinned, pins and unpins, and remembers per user", () => {
    const first = renderHook(() => usePinnedNav("u1"));
    expect(first.result.current.pinned).toEqual([]);
    act(() => first.result.current.toggle("/admin/students"));
    expect(first.result.current.isPinned("/admin/students")).toBe(true);
    expect(renderHook(() => usePinnedNav("u1")).result.current.pinned).toEqual(["/admin/students"]);
    expect(renderHook(() => usePinnedNav("u2")).result.current.pinned).toEqual([]);
    act(() => first.result.current.toggle("/admin/students"));
    expect(first.result.current.pinned).toEqual([]);
  });

  it("keeps at most 8 pins", () => {
    const hook = renderHook(() => usePinnedNav("u3"));
    for (let i = 0; i < 10; i += 1) act(() => hook.result.current.toggle(`/p${i}`));
    expect(hook.result.current.pinned).toHaveLength(8);
    expect(hook.result.current.pinned[7]).toBe("/p9");
  });
});
