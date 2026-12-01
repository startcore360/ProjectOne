import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import { institutionService } from "../../institution-admin/api/institutionService";
import { communityApi, type CommunityEvent } from "../api/communityApi";
import CommunityPage from "./CommunityPage";

vi.mock("../../institution-admin/hooks/useActiveInstitutionId",()=>({useActiveInstitutionId:()=> "institution-1"}));
vi.mock("../../institution-admin/api/institutionService",()=>({institutionService:{listInstitutions:vi.fn()}}));
vi.mock("../api/communityApi",()=>({communityApi:{
  audiences:vi.fn(),feed:vi.fn(),events:vi.fn(),studentTagCandidates:vi.fn(),eventStudentTagCandidates:vi.fn(),tagGalleryStudent:vi.fn(),moderation:vi.fn(),photoConsents:vi.fn(),recordPhotoConsent:vi.fn(),upload:vi.fn(),createPost:vi.fn(),
  like:vi.fn(),comments:vi.fn(),comment:vi.fn(),report:vi.fn(),reportComment:vi.fn(),pin:vi.fn(),hideComment:vi.fn(),gallery:vi.fn(),addGalleryItem:vi.fn(),
  resolveReport:vi.fn(),rejectPost:vi.fn(),setWordFilter:vi.fn(),proposeEvent:vi.fn(),rsvp:vi.fn(),cancelRsvp:vi.fn(),markAttendance:vi.fn(),
}}));

function renderCommunity(actions:string[],institutionType:"SCHOOL"|"COLLEGE"="COLLEGE",roleCode="CLASS_TEACHER",initialEntry="/community",eventRows:CommunityEvent[]=[]){
  const store=configureStore({reducer:{auth:authReducer,tenantPermissions:tenantPermissionsReducer}});
  store.dispatch(setUser({id:"user-1",displayName:"Staff member",tenantId:"tenant-1",userType:"STAFF",platformRole:null,roleCode,roleName:roleCode,photoUrl:null,mustChangePassword:false}));
  store.dispatch(setTenantPermissions({tenantId:"tenant-1",userAccountId:"user-1",activeRoleCode:roleCode,activeRoleName:roleCode,scopeType:"INSTITUTION",institutionId:"institution-1",departmentId:null,allowedActions:actions}));
  vi.mocked(institutionService.listInstitutions).mockResolvedValue({items:[{institutionId:"institution-1",institutionType,institutionName:"Institution"}]} as never);
  vi.mocked(communityApi.audiences).mockResolvedValue([{institutionId:"institution-1",kind:"INSTITUTION",targetId:null}]);
  vi.mocked(communityApi.feed).mockResolvedValue([{community_post_id:"post-1",author_user_id:"user-2",post_text:"Welcome back",status:"PUBLISHED",audience_kind:"INSTITUTION",audience_target_id:null,published_at:new Date().toISOString(),created_at:new Date().toISOString(),is_pinned:false,likes:2,comments:0}]);
  vi.mocked(communityApi.events).mockResolvedValue(eventRows);\n  vi.mocked(communityApi.studentTagCandidates).mockResolvedValue([]);\n  vi.mocked(communityApi.eventStudentTagCandidates).mockResolvedValue([]);
  vi.mocked(communityApi.moderation).mockResolvedValue([]);
  render(<Provider store={store}><MemoryRouter initialEntries={[initialEntry]}><CommunityPage/></MemoryRouter></Provider>);
}

describe("CommunityPage",()=>{
  beforeEach(()=>{
    vi.clearAllMocks();
    vi.mocked(communityApi.studentTagCandidates).mockResolvedValue([]);
    vi.mocked(communityApi.eventStudentTagCandidates).mockResolvedValue([]);\n    vi.mocked(communityApi.gallery).mockResolvedValue([]);
  });

  it("shows first name and class only, and disables tags without guardian consent",async()=>{
    vi.mocked(communityApi.studentTagCandidates).mockResolvedValue([
      {student_profile_id:"student-1",first_name:"Asha",class_name:"Class 8",photo_consent:true},
      {student_profile_id:"student-2",first_name:"Dev",class_name:"Class 9",photo_consent:false},
    ]);
    vi.mocked(communityApi.createPost).mockResolvedValue({status:"PUBLISHED"} as never);
    renderCommunity(["COMMUNITY_POST_DIRECT"],"SCHOOL");
    await screen.findByText("Asha");
    expect(screen.getByRole("checkbox",{name:"Tag Asha, Class 8"})).toBeEnabled();
    expect(screen.getByRole("checkbox",{name:"Tag Dev, Class 9"})).toBeDisabled();
    expect(screen.queryByText("Asha Sharma")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("checkbox",{name:"Tag Asha, Class 8"}));
    fireEvent.change(screen.getByLabelText("Post"),{target:{value:"Class update"}});
    fireEvent.click(screen.getByRole("button",{name:"Publish post"}));
    await waitFor(()=>expect(communityApi.createPost).toHaveBeenCalledWith("tenant-1",expect.objectContaining({
      studentTags:["student-1"],
    })));
  });

  it("shows the School vocabulary and a read-only feed when publishing is not granted",async()=>{
    renderCommunity(["COMMUNITY_LIKE_COMMENT"],"SCHOOL");
    expect(await screen.findByText("Welcome back")).toBeInTheDocument();
    expect(screen.getByText(/School updates and events/)).toBeInTheDocument();
    expect(screen.getByText(/Publishing is not enabled for your current role/)).toBeInTheDocument();
    expect(screen.queryByRole("heading",{name:"Create a post"})).not.toBeInTheDocument();
  });

  it("lets a verified School parent withdraw linked-child photo consent with a reason",async()=>{
    vi.mocked(communityApi.photoConsents).mockResolvedValue([{
      student_profile_id:"student-internal-id",full_name:"Child Name",community_consent:true,event_gallery_consent:false,
    }]);
    vi.mocked(communityApi.recordPhotoConsent).mockResolvedValue({} as never);
    renderCommunity(["COMMUNITY_LIKE_COMMENT","EVENT_RSVP"],"SCHOOL","PARENT_SCHOOL");
    expect(await screen.findByText("Child Name")).toBeInTheDocument();
    expect(screen.queryByText("student-internal-id")).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Reason for withdrawal (required to withdraw)"),{target:{value:"Guardian request"}});
    fireEvent.click(screen.getByRole("button",{name:"Withdraw Community consent"}));
    await waitFor(()=>expect(communityApi.recordPhotoConsent).toHaveBeenCalledWith(
      "tenant-1","institution-1","student-internal-id","COMMUNITY","WITHDRAWN","Guardian request",
    ));
  });

  it("uses the event audience and consent status in the gallery tag picker",async()=>{
    const event:CommunityEvent={
      community_event_id:"event-1",proposed_by_user_id:"user-1",title:"Science fair",description:"Campus event",
      starts_at:new Date().toISOString(),ends_at:new Date().toISOString(),place:"Main hall",
      audience_kind:"INSTITUTION",audience_target_id:null,capacity:null,status:"COMPLETED",
      fee_amount:null,calendar_event_id:null,confirmed_rsvp_count:0,waitlist_count:0,
    };
    vi.mocked(communityApi.eventStudentTagCandidates).mockResolvedValue([
      {student_profile_id:"student-1",first_name:"Asha",class_name:"Program · Semester 1",photo_consent:true},
      {student_profile_id:"student-2",first_name:"Dev",class_name:"Program · Semester 1",photo_consent:false},
    ]);
    vi.mocked(communityApi.upload).mockResolvedValue({fileId:"gallery-file",scanStatus:"CLEAN"});
    vi.mocked(communityApi.addGalleryItem).mockResolvedValue({galleryItemId:"gallery-1"});
    vi.mocked(communityApi.tagGalleryStudent).mockResolvedValue({} as never);
    renderCommunity(["EVENT_PROPOSE"],"COLLEGE","STAFF","/community?view=events",[event]);
    await screen.findByText("Science fair");
    fireEvent.click(screen.getByRole("button",{name:"Event details"}));
    expect(await screen.findByText("Tag students in this gallery photo (optional)")).toBeInTheDocument();
    expect(screen.getByRole("checkbox",{name:"Tag Asha, Program · Semester 1"})).toBeEnabled();
    expect(screen.getByRole("checkbox",{name:"Tag Dev, Program · Semester 1"})).toBeDisabled();
    fireEvent.click(screen.getByRole("checkbox",{name:"Tag Asha, Program · Semester 1"}));
    fireEvent.change(screen.getByLabelText("Gallery photo"),{target:{files:[new File(["photo"],"event.jpg",{type:"image/jpeg"})]}});
    fireEvent.click(screen.getByLabelText("Every child in these photos has consent, or none is identifiable"));
    fireEvent.click(screen.getByRole("button",{name:"Add gallery photo"}));
    await waitFor(()=>expect(communityApi.tagGalleryStudent).toHaveBeenCalledWith(
      "tenant-1","institution-1","gallery-1","student-1",
    ));
  });

  it("reports a visible comment through the existing like/comment action",async()=>{
    vi.mocked(communityApi.comments).mockResolvedValue([{
      community_comment_id:"comment-internal-id",comment_text:"A concern",created_at:new Date().toISOString(),
    }]);
    vi.mocked(communityApi.reportComment).mockResolvedValue({} as never);
    renderCommunity(["COMMUNITY_LIKE_COMMENT"],"COLLEGE");
    await screen.findByText("Welcome back");
    fireEvent.click(screen.getByRole("button",{name:"View comments"}));
    expect(await screen.findByText("A concern")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Report this comment"),{target:{value:"Abusive language"}});
    fireEvent.click(screen.getByRole("button",{name:"Report comment"}));
    await waitFor(()=>expect(communityApi.reportComment).toHaveBeenCalledWith(
      "tenant-1","institution-1","comment-internal-id","Abusive language",
    ));
  });

  it("opens the events tab from the Upcoming events dashboard hook",async()=>{
    renderCommunity(["COMMUNITY_LIKE_COMMENT","EVENT_RSVP"],"COLLEGE","STUDENT_COLLEGE","/community?view=events");
    expect(await screen.findByText(/No events scheduled/i)).toBeInTheDocument();
    expect(screen.queryByText("Welcome back")).not.toBeInTheDocument();
  });

  it("uses College event wording for a College institution",async()=>{
    renderCommunity(["COMMUNITY_LIKE_COMMENT"],"COLLEGE");
    expect(await screen.findByText("Welcome back")).toBeInTheDocument();
    expect(screen.getByText(/Institution updates, academic community discussions and college events/)).toBeInTheDocument();
    expect(screen.getByRole("tab",{name:/College events/})).toBeInTheDocument();
  });

  it("explains that uploaded files remain hidden while the virus check is pending",async()=>{
    vi.mocked(communityApi.upload).mockResolvedValue({fileId:"file-pending",scanStatus:"PENDING"});
    renderCommunity(["COMMUNITY_POST_DIRECT"],"COLLEGE");
    await screen.findByText("Welcome back");
    fireEvent.change(screen.getByLabelText("Post"),{target:{value:"Campus update"}});
    const file=new File(["photo"],"campus.jpg",{type:"image/jpeg"});
    fireEvent.change(screen.getByLabelText("Photos or files"),{target:{files:[file]}});
    fireEvent.click(screen.getByLabelText("Every child in these photos has consent, or none is identifiable"));
    fireEvent.click(screen.getByRole("button",{name:"Publish post"}));
    expect(await screen.findByText(/Files are waiting for the virus check/)).toBeInTheDocument();
    expect(communityApi.createPost).not.toHaveBeenCalled();
  });

  it("requires the child-photo declaration before a selected file can be attached",async()=>{
    vi.mocked(communityApi.upload).mockResolvedValue({fileId:"file-1"});
    vi.mocked(communityApi.createPost).mockResolvedValue({message:"Your post was submitted."});
    renderCommunity(["COMMUNITY_POST_DIRECT"],"COLLEGE");
    await screen.findByText("Welcome back");
    fireEvent.change(screen.getByLabelText("Post"),{target:{value:"Campus update"}});
    const file=new File(["photo"],"campus.jpg",{type:"image/jpeg"});
    fireEvent.change(screen.getByLabelText("Photos or files"),{target:{files:[file]}});
    fireEvent.click(screen.getByRole("button",{name:"Publish post"}));
    expect(await screen.findByText(/Confirm that every child in these photos/)).toBeInTheDocument();
    expect(communityApi.upload).not.toHaveBeenCalled();

    fireEvent.click(screen.getByLabelText("Every child in these photos has consent, or none is identifiable"));
    fireEvent.click(screen.getByRole("button",{name:"Publish post"}));
    await waitFor(()=>expect(communityApi.createPost).toHaveBeenCalledWith("tenant-1",expect.objectContaining({
      direct:true,photoConsentDeclaration:true,fileIds:["file-1"],
    })));
  });
});
