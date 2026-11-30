import { describe,it,expect,vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import NoticeBulletinPage from "./NoticeBulletinPage";
const mockState = vi.hoisted(() => ({ auth: { user: { tenantId: "tenant-1" } }, tenantPermissions: { current: { institutionId: "inst-1", allowedActions: ["NOTICE_PUBLISH_INSTITUTION"] } } }));
vi.mock("../../../store/hooks",()=>({useAppSelector:(fn:(state:typeof mockState)=>unknown)=>fn(mockState)}));
vi.mock("../api/t10Api",()=>({t10Api:{notices:vi.fn().mockResolvedValue([]),noticeAudiences:vi.fn().mockResolvedValue([{value:"class-1",label:"Year 8"}]),saveNoticeDraft:vi.fn().mockResolvedValue({noticeId:"draft-1"}),publishNoticeDraft:vi.fn().mockResolvedValue({status:"PUBLISHED"}),approveNotice:vi.fn(),publishNotice:vi.fn(),acknowledge:vi.fn()}}));
describe("NoticeBulletinPage",()=>{it("shows publisher controls and a useful empty state",async()=>{render(<NoticeBulletinPage/>);expect(screen.getByText("Notice Board & Circulars")).toBeInTheDocument();expect(screen.getByText("Create a notice or circular")).toBeInTheDocument();expect(await screen.findByText("No notices for this audience")).toBeInTheDocument();});
 it("offers institution-scoped class audience choices",async()=>{render(<NoticeBulletinPage/>);fireEvent.change(screen.getByLabelText("Audience"),{target:{value:"CLASS"}});expect(await screen.findByText("Year 8")).toBeInTheDocument();});});
