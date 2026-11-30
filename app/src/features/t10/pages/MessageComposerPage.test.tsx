import { describe,it,expect,vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import MessageComposerPage from "./MessageComposerPage";
const mockState = vi.hoisted(() => ({ auth: { user: { tenantId: "tenant-1" } }, tenantPermissions: { current: { institutionId: "inst-1", allowedActions: ["MESSAGE_SEND","DELIVERY_FAILURES_VIEW"] } } }));
vi.mock("../../../store/hooks",()=>({useAppSelector:(fn:(state:typeof mockState)=>unknown)=>fn(mockState)}));
vi.mock("../api/t10Api",()=>({t10Api:{dispatch:vi.fn().mockResolvedValue({status:"WAITING_PROVIDER",message:"Messages are saved but not sent yet. Ask your Admin to connect a provider."}),dispatchHistory:vi.fn().mockResolvedValue([])}}));
vi.mock("../../user-management/api/userManagementService",()=>({userManagementService:{listUsers:vi.fn().mockResolvedValue({data:{users:[{userAccountId:"user-1",displayName:"Parent One",email:"parent@example.test",userType:"PARENT"}]}})}}));
vi.mock("../../institution-admin/hooks/useActiveInstitutionId",()=>({useActiveInstitutionId:()=> "inst-1"}));
describe("MessageComposerPage",()=>{
  it("shows composer and empty dispatch history",async()=>{
    render(<MessageComposerPage/>);
    expect(screen.getByText("Communications & Dispatch")).toBeInTheDocument();
    expect(await screen.findByText("No dispatch attempts recorded for this institution.")).toBeInTheDocument();
  });
  it("clearly says a message is saved but not sent when no provider is configured",async()=>{
    render(<MessageComposerPage/>);
    fireEvent.change(await screen.findByLabelText("Recipient *"),{target:{value:"user-1"}});
    fireEvent.change(screen.getByLabelText("Message *"),{target:{value:"Term update"}});
    fireEvent.click(screen.getByRole("button",{name:"Queue dispatch"}));
    expect(await screen.findByText("Messages are saved but not sent yet. Ask your Admin to connect a provider.")).toBeInTheDocument();
    expect(screen.queryByText(/Dispatch queued:/)).not.toBeInTheDocument();
  });
});
