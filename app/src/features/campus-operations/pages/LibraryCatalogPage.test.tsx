import { describe,it,expect,vi } from "vitest";
import { render,screen } from "@testing-library/react";
import LibraryCatalogPage from "./LibraryCatalogPage";
const mockState = vi.hoisted(() => ({ auth: { user: { tenantId: "tenant-1" } }, tenantPermissions: { current: { institutionId: "inst-1", allowedActions: ["BOOK_SEARCH_RESERVE"] } } }));
vi.mock("../../../store/hooks",()=>({useAppSelector:(fn:(state:typeof mockState)=>unknown)=>fn(mockState)}));
vi.mock("../api/campusOperationsApi",()=>({campusOperationsApi:{catalog:vi.fn().mockResolvedValue([])}}));
describe("LibraryCatalogPage",()=>{it("loads catalog and shows the empty state",async()=>{render(<LibraryCatalogPage/>);expect(screen.getByText("Library Operations")).toBeInTheDocument();expect(await screen.findByText("No catalogue entries match this search. Clear the search or ask your Library Admin to add a title.")).toBeInTheDocument();});});
