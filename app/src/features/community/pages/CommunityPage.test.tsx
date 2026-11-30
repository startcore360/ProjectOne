import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../../store/slices/tenantPermissionsSlice";
import { institutionService } from "../../institution-admin/api/institutionService";
import { communityApi } from "../api/communityApi";
import CommunityPage from "./CommunityPage";

vi.mock("../../institution-admin/hooks/useActiveInstitutionId",()=>({useActiveInstitutionId:()=> "institution-1"}));
vi.mock("../../../institution-admin/api/institutionService",()=>({institutionService:{listInstitutions:vi.fn()}}));
vi.mock("../api/communityApi",()=>({communityApi:{
  audiences:vi.fn(),feed:vi.fn(),events:vi.fn(),moderation:vi.fn(),upload:vi.fn(),createPost:vi.fn(),
  like:vi.fn(),comments:vi.fn(),comment:vi.fn(),report:vi.fn(),pin:vi.fn(),hideComment:vi.fn(),
  resolveReport:vi.fn(),rejectPost:vi.fn(),setWordFilter:vi.fn(),proposeEvent:vi.fn(),rsvp:vi.fn(),cancelRsvp:vi.fn(),
}}));

function renderCommunity(actions:string[],institutionType:"SCHOOL"|"COLLEGE"="COLLEGE"){
  const store=configureStore({reducer:{auth:authReducer,tenantPermissions:tenantPermissionsReducer}});
  store.dispatch(setUser({id:"user-1",displayName:"Staff member",tenantId:"tenant-1",userType:"STAFF",platformRole:null,roleCode:"CLASS_TEACHER",roleName:"Class Teacher",photoUrl:null,mustChangePassword:false}));
  store.dispatch(setTenantPermissions({tenantId:"tenant-1",userAccountId:"user-1",activeRoleCode:"CLASS_TEACHER",activeRoleName:"Class Teacher",scopeType:"INSTITUTION",institutionId:"institution-1",departmentId:null,allowedActions:actions}));
  vi.mocked(institutionService.listInstitutions).mockResolvedValue({items:[{institutionId:"institution-1",institutionType,institutionName:"Institution"}]} as never);
  vi.mocked(communityApi.audiences).mockResolvedValue([{institutionId:"institution-1",kind:"INSTITUTION",targetId:null}]);
  vi.mocked(communityApi.feed).mockResolvedValue([{community_post_id:"post-1",author_user_id:"user-2",post_text:"Welcome back",status:"PUBLISHED",audience_kind:"INSTITUTION",audience_target_id:null,published_at:new Date().toISOString(),created_at:new Date().toISOString(),is_pinned:false,likes:2,comments:0}]);
  vi.mocked(communityApi.events).mockResolvedValue([]);
  vi.mocked(communityApi.moderation).mockResolvedValue([]);
  render(<Provider store={store}><MemoryRouter><CommunityPage/></MemoryRouter></Provider>);
}

describe("CommunityPage",()=>{
  beforeEach(()=>vi.clearAllMocks());

  it("shows the School vocabulary and a read-only feed when publishing is not granted",async()=>{
    renderCommunity(["COMMUNITY_LIKE_COMMENT"],"SCHOOL");
    expect(await screen.findByText("Welcome back")).toBeInTheDocument();
    expect(screen.getByText(/School updates and events/)).toBeInTheDocument();
    expect(screen.getByText(/Publishing is not enabled for your current role/)).toBeInTheDocument();
    expect(screen.queryByRole("heading",{name:"Create a post"})).not.toBeInTheDocument();
  });

  it("uses College event wording for a College institution",async()=>{
    renderCommunity(["COMMUNITY_LIKE_COMMENT"],"COLLEGE");
    expect(await screen.findByText("Welcome back")).toBeInTheDocument();
    expect(screen.getByText(/Institution updates, academic community discussions and college events/)).toBeInTheDocument();
    expect(screen.getByRole("tab",{name:/College events/})).toBeInTheDocument();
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
