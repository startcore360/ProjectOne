import { fireEvent, render, screen, within } from "@testing-library/react";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { beforeEach, describe, expect, it } from "vitest";
import { NavSearch } from "./NavSearch";
import { TENANT_FEATURES, searchNav } from "./navFeatures";
import { usePinnedNav } from "./usePinnedNav";
import { renderHook, act } from "@testing-library/react";

const PAGES = [
  { label: "Students", to: "/tenants/students", group: "People" },
  { label: "Staff", to: "/university/staff", group: "People" },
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
    expect(searchNav("add a student", PAGES, TENANT_FEATURES).find((hit) => hit.label === "Add a student")?.to).toBe("/tenants/students?add=1");
  });

  it("finds a tab inside a page, such as Subjects, and opens that tab", () => {
    const pages = [{ label: "Classes & structure", to: "/university/setup/structure", group: "Classes & teaching" }];
    const hit = searchNav("subject", pages, TENANT_FEATURES)[0];
    expect(hit).toMatchObject({ label: "Subjects", to: "/university/setup/structure?tab=subjects", where: "Classes & structure" });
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
    expect(screen.getByTestId("where")).toHaveTextContent("/tenants/students?add=1");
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
    act(() => first.result.current.toggle("/tenants/students"));
    expect(first.result.current.isPinned("/tenants/students")).toBe(true);
    expect(renderHook(() => usePinnedNav("u1")).result.current.pinned).toEqual(["/tenants/students"]);
    expect(renderHook(() => usePinnedNav("u2")).result.current.pinned).toEqual([]);
    act(() => first.result.current.toggle("/tenants/students"));
    expect(first.result.current.pinned).toEqual([]);
  });

  it("keeps at most 8 pins", () => {
    const hook = renderHook(() => usePinnedNav("u3"));
    for (let i = 0; i < 10; i += 1) act(() => hook.result.current.toggle(`/p${i}`));
    expect(hook.result.current.pinned).toHaveLength(8);
    expect(hook.result.current.pinned[7]).toBe("/p9");
  });
});
