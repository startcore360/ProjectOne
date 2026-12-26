import { beforeEach,describe,it,expect,vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import MessageComposerPage from "./MessageComposerPage";
import { clearInstitutionsCache } from "../../../hooks";
const mockState = vi.hoisted(() => ({ auth: { user: { tenantId: "tenant-1" } }, institutionType: "SCHOOL", tenantPermissions: { current: { institutionId: "inst-1", allowedActions: ["MESSAGE_SEND","DELIVERY_FAILURES_VIEW"] } } }));
import { campusOperationsApi } from "../api/campusOperationsApi";
vi.mock("../../../store/hooks",()=>({useAppSelector:(fn:(state:typeof mockState)=>unknown)=>fn(mockState)}));
vi.mock("../api/campusOperationsApi",()=>({campusOperationsApi:{dispatch:vi.fn().mockResolvedValue({status:"WAITING_PROVIDER",message:"Messages are saved but not sent yet. Ask your Admin to connect a provider."}),dispatchGroup:vi.fn().mockResolvedValue({status:"WAITING_PROVIDER"}),dispatchHistory:vi.fn().mockResolvedValue([]),myDispatches:vi.fn().mockResolvedValue([{id:"d-1",channel:"IN_APP",status:"DELIVERED",recipient:"Parent One",message_body:"Holiday tomorrow",failure_reason:null,sent_at:null,delivered_at:"2026-12-22T11:00:00Z",created_at:"2026-12-22T10:59:00Z"}]),messageTemplates:vi.fn().mockResolvedValue([{id:"template-1",template_code:"PARENT_UPDATE",channel:"IN_APP",subject:null,body:"Hello {{child_name}}"}]),messageAudiences:vi.fn().mockResolvedValue([{value:"class-1",label:"Grade 7"}]),saveMessageTemplate:vi.fn().mockResolvedValue({status:"SAVED"}),studentChoices:vi.fn().mockResolvedValue([{studentProfileId:"student-1",fullName:"Asha Rao",studentCode:"S-1",classLabel:"Grade 1 - A",hasSignIn:false,reachable:true}])}}));
vi.mock("../../user-management/api/userManagementService",()=>({userManagementService:{listUsers:vi.fn().mockResolvedValue({data:{users:[{userAccountId:"user-1",displayName:"Parent One",email:"parent@example.test",userType:"PARENT"}]}})}}));
vi.mock("../../institution-admin/hooks/useActiveInstitutionId",()=>({useActiveInstitutionId:()=> "inst-1"}));
vi.mock("../../institution-admin/api/institutionService",()=>({institutionService:{listInstitutions:vi.fn().mockImplementation(async()=>({items:[{institutionId:"inst-1",institutionType:mockState.institutionType}]}))}}));
describe("MessageComposerPage",()=>{
  beforeEach(()=>{clearInstitutionsCache();});
  it("shows composer and empty dispatch history",async()=>{
    render(<MessageComposerPage/>);
    expect(screen.getByText("Communications & Dispatch")).toBeInTheDocument();
    expect(await screen.findByText(/No messages have been sent from this institution yet/)).toBeInTheDocument();
  });
  it("offers parent and staff group targeting with saved templates",async()=>{
    render(<MessageComposerPage/>);
    fireEvent.change(screen.getByLabelText("Message type"),{target:{value:"GROUP"}});
    expect(await screen.findByText("Grade 7")).toBeInTheDocument();
    expect(screen.getByLabelText("Send to")).toBeInTheDocument();
    expect(screen.getByLabelText("Message template")).toBeInTheDocument();
    expect(screen.getByText("Create or update a template")).toBeInTheDocument();
  });
  it("uses Class and Section scope choices for a school",async()=>{
    mockState.institutionType="SCHOOL";
    render(<MessageComposerPage/>);
    fireEvent.change(screen.getByLabelText("Message type"),{target:{value:"GROUP"}});
    expect(await screen.findByRole("option",{name:"Class"})).toBeInTheDocument();
    expect(screen.getByRole("option",{name:"Section"})).toBeInTheDocument();
    expect(screen.queryByRole("option",{name:"Program"})).not.toBeInTheDocument();
  });
  it("uses Program and Semester scope choices for a college",async()=>{
    mockState.institutionType="COLLEGE";
    render(<MessageComposerPage/>);
    fireEvent.change(screen.getByLabelText("Message type"),{target:{value:"GROUP"}});
    expect(await screen.findByRole("option",{name:"Program"})).toBeInTheDocument();
    expect(screen.getByRole("option",{name:"Semester"})).toBeInTheDocument();
    expect(screen.queryByRole("option",{name:"Class"})).not.toBeInTheDocument();
  });
  it("clearly says a message is saved but not sent when no provider is configured",async()=>{
    render(<MessageComposerPage/>);
    fireEvent.change(await screen.findByLabelText(/^Recipient/),{target:{value:"user:user-1"}});
    fireEvent.change(screen.getByLabelText("Message *"),{target:{value:"Term update"}});
    fireEvent.click(screen.getByRole("button",{name:"Queue dispatch"}));
    expect(await screen.findByText("Messages are saved but not sent yet. Ask your Admin to connect a provider.")).toBeInTheDocument();
    expect(campusOperationsApi.dispatch).toHaveBeenCalledWith("tenant-1",expect.objectContaining({recipientUserId:"user-1"}));
  });
  it("sends to a student by their student record, even without a sign-in account (148)",async()=>{
    render(<MessageComposerPage/>);
    const picker=await screen.findByLabelText(/^Recipient/);
    await screen.findByRole("option",{name:/Asha Rao · Student · Grade 1 - A · S-1/});
    fireEvent.change(picker,{target:{value:"student:student-1"}});
    fireEvent.change(screen.getByLabelText("Message *"),{target:{value:"Bring your book"}});
    fireEvent.click(screen.getByRole("button",{name:"Queue dispatch"}));
    await screen.findByText("Messages are saved but not sent yet. Ask your Admin to connect a provider.");
    expect(campusOperationsApi.dispatch).toHaveBeenLastCalledWith("tenant-1",expect.objectContaining({recipientStudentId:"student-1"}));
    expect(screen.queryByText(/Dispatch queued:/)).not.toBeInTheDocument();
  });
  it("says a message goes to the guardian when the student has no contact of their own", async () => {
    vi.mocked(campusOperationsApi.studentChoices).mockResolvedValueOnce([
      { studentProfileId: "student-2", fullName: "Ira Das", studentCode: "S-2", classLabel: null, hasSignIn: false, reachable: true, viaGuardian: true },
    ] as never);
    render(<MessageComposerPage/>);
    expect(await screen.findByRole("option", { name: "Ira Das · Student · S-2 · goes to the guardian" })).toBeEnabled();
  });
  it("turns a space in a template name into _ and flags other characters", async () => {
    render(<MessageComposerPage/>);
    fireEvent.change(screen.getByLabelText("Message type"),{target:{value:"GROUP"}});
    const name = await screen.findByLabelText("Template name");
    fireEvent.change(name, { target: { value: "parent update" } });
    expect(name).toHaveValue("PARENT_UPDATE");
    expect(screen.queryByText("Use only letters, numbers, - and _.")).not.toBeInTheDocument();
    fireEvent.change(name, { target: { value: "fees!" } });
    expect(screen.getByText("Use only letters, numbers, - and _.")).toBeInTheDocument();
  });
  it("lists the sender's own messages under My sent messages (retest 22 Dec)",async()=>{
    render(<MessageComposerPage/>);
    expect(await screen.findByText("My sent messages")).toBeInTheDocument();
    expect(await screen.findByText("Holiday tomorrow")).toBeInTheDocument();
    expect(campusOperationsApi.myDispatches).toHaveBeenCalledWith("tenant-1","inst-1");
  });
  it("sends text that reached the box through a paste or input event, and only once on a double click",async()=>{
    let finish:(v:unknown)=>void=()=>{};
    vi.mocked(campusOperationsApi.dispatch).mockClear().mockImplementationOnce(()=>new Promise((resolve)=>{finish=resolve;}) as never);
    render(<MessageComposerPage/>);
    fireEvent.change(await screen.findByLabelText(/^Recipient/),{target:{value:"user:user-1"}});
    const box=screen.getByLabelText("Message *") as HTMLTextAreaElement;
    box.value="Pasted notice";
    fireEvent.input(box);
    const button=screen.getByRole("button",{name:"Queue dispatch"});
    fireEvent.click(button);
    fireEvent.click(button);
    finish({status:"QUEUED"});
    await screen.findByText(/Message saved to the dispatch queue/);
    expect(campusOperationsApi.dispatch).toHaveBeenCalledTimes(1);
    expect(campusOperationsApi.dispatch).toHaveBeenCalledWith("tenant-1",expect.objectContaining({body:"Pasted notice"}));
  });
});
