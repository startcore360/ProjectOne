import { useCallback, useEffect, useMemo, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import {
  Badge, Button, CheckboxField, EmptyState, Notice, PageHeader, Panel, SelectField,
  ErrorState, SkeletonCard, SkeletonText, StatusBadge, Tabs, TextAreaField, TextField,
} from "../../../design-system/components";
import { useConfirm, useInstitutions } from "../../../hooks";
import "./community.css";
import { formatDateTime } from "../../../utils/dateUtils";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { institutionService } from "../../institution-admin/api/institutionService";
import { useAppSelector } from "../../../store/hooks";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { communityApi, type Audience, type CommunityEvent, type CommunityPost, type StudentTagCandidate } from "../api/communityApi";

type Section = "feed" | "events" | "moderation";
const formatDate = (value?: string | null) => value ? formatDateTime(value) : "Time unavailable";

/** Real names of classes, sections, departments and programs. A kind this person may not read is left out. */
async function audienceNames(tenant: string, institution: string, kinds: Set<string>): Promise<Record<string,string>> {
  const names: Record<string,string> = {};
  const safe = async (task: () => Promise<void>) => { try { await task(); } catch { /* the numbered label is shown instead */ } };
  await Promise.all([
    kinds.has("CLASS") || kinds.has("SECTION") ? safe(async () => {
      const classes = await institutionService.listSchoolClasses(tenant, institution);
      classes.forEach((item) => { names[item.classId] = item.className; });
    }) : null,
    kinds.has("DEPARTMENT") ? safe(async () => {
      (await institutionService.listDepartments(tenant, institution)).forEach((item) => { names[item.departmentId] = item.departmentName; });
    }) : null,
    kinds.has("PROGRAM") ? safe(async () => {
      (await institutionService.listPrograms(tenant, institution)).forEach((item) => { names[item.programId] = item.programName; });
    }) : null,
  ]);
  // Sections come after classes, so "A" can be shown as "Class 5 - A".
  if (kinds.has("SECTION")) await safe(async () => {
    (await institutionService.listSections(tenant, institution)).forEach((item) => {
      const className = item.classId ? names[item.classId] : "";
      names[item.sectionId] = className ? `${className} - ${item.sectionName}` : item.sectionName;
    });
  });
  return names;
}
const readable = (value: string) => value.replaceAll("_", " ").toLowerCase().replace(/\b\w/g, (x) => x.toUpperCase());

export default function CommunityPage() {
  const tenant = useAppSelector((s) => s.auth.user?.tenantId ?? "");
  const signedInUserId = useAppSelector((s) => s.auth.user?.id ?? "");
  const actions = useAppSelector((s) => s.tenantPermissions.current?.allowedActions ?? []);
  const activeRole = useAppSelector((s) => s.tenantPermissions.current?.activeRoleCode ?? "");
  const institution = useActiveInstitutionId();
  const [searchParams] = useSearchParams();
  const { institutions, error: institutionsError, reload: reloadInstitutions } = useInstitutions(tenant);
  const { confirm, dialog: confirmDialog } = useConfirm();
  const institutionType: "SCHOOL" | "COLLEGE" = institutions.find((item) => item.institutionId === institution)?.institutionType ?? "COLLEGE";
  const [audiences, setAudiences] = useState<Audience[]>([]);
  const [posts, setPosts] = useState<CommunityPost[]>([]);
  const [events, setEvents] = useState<CommunityEvent[]>([]);
  const [queue, setQueue] = useState<Array<{ object_type: string; object_id: string; flag_reason: string; status: string; created_at: string; target_type?: string; target_id?: string; content_excerpt?: string }>>([]);
  const [hiddenComments, setHiddenComments] = useState<Array<{community_comment_id:string;comment_text:string;hidden_at:string;hide_reason:string}>>([]);
  const [children, setChildren] = useState<Array<{student_profile_id:string;full_name:string;community_consent:boolean;event_gallery_consent:boolean}>>([]);
  const [consentReason, setConsentReason] = useState<Record<string,string>>({});
  const [names, setNames] = useState<Record<string,string>>({});
  const [section, setSection] = useState<Section>(() => searchParams.get("view") === "events" ? "events" : "feed");
  const [eventView, setEventView] = useState<"list"|"calendar">("list");
  const [calendarMonth, setCalendarMonth] = useState(new Date());
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [loadError, setLoadError] = useState("");
  const [denied, setDenied] = useState(false);
  const [success, setSuccess] = useState("");
  const [postText, setPostText] = useState("");
  const [audienceChoice, setAudienceChoice] = useState("");
  const [studentTagCandidates, setStudentTagCandidates] = useState<StudentTagCandidate[]>([]);
  const [selectedStudentTags, setSelectedStudentTags] = useState<string[]>([]);
  const [studentTagsLoading, setStudentTagsLoading] = useState(false);
  const [direct, setDirect] = useState(false);
  const [photoConsent, setPhotoConsent] = useState(false);
  const [selectedFiles, setSelectedFiles] = useState<File[]>([]);
  const [commentText, setCommentText] = useState<Record<string,string>>({});
  const [commentReportReason, setCommentReportReason] = useState<Record<string,string>>({});
  const [reportText, setReportText] = useState<Record<string,string>>({});
  const [selectedEvent, setSelectedEvent] = useState("");
  const [eventTitle, setEventTitle] = useState("");
  const [eventDescription, setEventDescription] = useState("");
  const [eventPlace, setEventPlace] = useState("");
  const [eventStarts, setEventStarts] = useState("");
  const [eventEnds, setEventEnds] = useState("");
  const [eventAudience, setEventAudience] = useState("");
  const [eventCapacity, setEventCapacity] = useState("");
  const [eventFee, setEventFee] = useState("");
  const [eventRegistrationForm, setEventRegistrationForm] = useState("");
  const [attendees, setAttendees] = useState<Array<{user_account_id:string;display_name:string;status:string}>>([]);
  const [selectedAttendee, setSelectedAttendee] = useState("");
  const [attendanceStatus, setAttendanceStatus] = useState("PRESENT");
  const [galleryItems, setGalleryItems] = useState<Array<{gallery_item_id:string;file_id:string;caption:string;original_filename:string;content_type:string;previewUrl:string|null}>>([]);
  const [galleryFile, setGalleryFile] = useState<File | null>(null);
  const [galleryCaption, setGalleryCaption] = useState("");
  const [galleryConsent, setGalleryConsent] = useState(false);
  const [galleryTagCandidates, setGalleryTagCandidates] = useState<StudentTagCandidate[]>([]);
  const [galleryStudentTags, setGalleryStudentTags] = useState<string[]>([]);
  const [galleryTagsLoading, setGalleryTagsLoading] = useState(false);
  const [wordFilter, setWordFilter] = useState("");
  // One reason box per post or queue item, so a reason typed for one is never sent for another.
  const [pinReason, setPinReason] = useState<Record<string,string>>({});
  const [moderationReason, setModerationReason] = useState<Record<string,string>>({});
  const reasonFor = (key: string) => moderationReason[key] ?? "";
  const setReasonFor = (key: string, value: string) => setModerationReason((old) => ({ ...old, [key]: value }));
  const [postComments, setPostComments] = useState<Record<string, Array<{community_comment_id:string;comment_text:string;created_at:string}>>>({});
  const [expandedPost, setExpandedPost] = useState("");

  const canDirect = actions.includes("COMMUNITY_POST_DIRECT");
  const canSubmit = actions.includes("COMMUNITY_POST_SUBMIT");
  const canComment = actions.includes("COMMUNITY_LIKE_COMMENT");
  const canModerate = actions.includes("COMMUNITY_COMMENT_HIDE");
  const canApprovePost = actions.includes("COMMUNITY_POST_APPROVE");
  const canProposeEvent = actions.includes("EVENT_PROPOSE");
  const canApproveEvent = actions.includes("EVENT_APPROVE");
  const canRsvp = actions.includes("EVENT_RSVP");
  const isParent = activeRole === "PARENT_SCHOOL" || activeRole === "PARENT_COLLEGE";
  const school = institutionType === "SCHOOL" || activeRole.includes("SCHOOL");
  const currentEvent=events.find((event)=>event.community_event_id===selectedEvent);
  // The effects below depend only on which event is open and its status, not on the whole object
  // (which is replaced on every list refresh), so they read these two values.
  const currentEventId=currentEvent?.community_event_id;
  const currentEventStatus=currentEvent?.status;

  const audienceOptions = useMemo(() => audiences.map((a, index) => ({
    value: `${a.kind}|${a.targetId ?? ""}`,
    label: a.kind === "INSTITUTION" ? "Whole institution"
      : a.kind === "STAFF" ? "Staff only"
      : a.kind === "PARENTS" ? "Parents only"
      : a.targetId && names[a.targetId] ? `${readable(a.kind)}: ${names[a.targetId]}`
      : `${school ? (a.kind === "CLASS" ? "Class" : a.kind === "SECTION" ? "Section" : readable(a.kind))
        : (a.kind === "PROGRAM" ? "Program" : a.kind === "SEMESTER" ? "Semester" : readable(a.kind))} audience ${index + 1}`,
  })), [audiences, school, names]);

  useEffect(() => {
    const kinds = new Set(audiences.filter((a) => a.targetId).map((a) => a.kind));
    // Parents and students cannot read the setup lists, so no calls are made for them.
    if (!tenant || !institution || isParent || activeRole.startsWith("STUDENT") || kinds.size === 0) return;
    let active = true;
    void audienceNames(tenant, institution, kinds).then((result) => { if (active) setNames(result); });
    return () => { active = false; };
  }, [tenant, institution, audiences, isParent, activeRole]);

  const load = useCallback(async () => {
    if (!tenant || !institution) { setLoading(false); setLoadError("No institution is selected. Choose one of your institutions, or ask your Admin."); return; }
    setLoading(true); setLoadError(""); setDenied(false);
    try {
      const [audienceRows, feedRows, eventRows, childRows] = await Promise.all([
        communityApi.audiences(tenant,institution), communityApi.feed(tenant,institution), communityApi.events(tenant,institution),
        isParent ? communityApi.photoConsents(tenant,institution) : Promise.resolve([]),
      ]);
      setAudiences(audienceRows); setPosts(feedRows); setEvents(eventRows); setChildren(childRows);
      if (audienceRows.length) setAudienceChoice((current) => current || `${audienceRows[0].kind}|${audienceRows[0].targetId ?? ""}`); // FE-PERF-001: no state in deps, so no second load
      if (audienceRows.length) setEventAudience((current) => current || `${audienceRows[0].kind}|${audienceRows[0].targetId ?? ""}`);
      if (canModerate) { const [items, hidden] = await Promise.all([communityApi.moderation(tenant,institution),communityApi.hiddenComments(tenant,institution)]); setQueue(items); setHiddenComments(hidden); }
    } catch (e) {
      const status=(e as {response?:{status?:number}})?.response?.status;
      setDenied(status===403);
      setLoadError(status===403
        ? "Your role cannot open this Community area. Ask your Admin if this is wrong."
        : "Community could not be loaded. Check your connection and try again.");
    } finally { setLoading(false); }
  },[tenant,institution,canModerate,isParent]);

  useEffect(() => { void load(); }, [load]);
  useEffect(() => {
    if (!tenant || !institution || !audienceChoice || (!canDirect && !canSubmit)) {
      setStudentTagCandidates([]);
      setSelectedStudentTags([]);
      setStudentTagsLoading(false);
      return;
    }
    let active=true;
    const [kind,target]=audienceChoice.split("|");
    setStudentTagCandidates([]);
    setStudentTagsLoading(true);
    setSelectedStudentTags([]);
    communityApi.studentTagCandidates(tenant,institution,kind,target||null)
      .then((rows)=>{if(active)setStudentTagCandidates(rows);})
      .catch(()=>{if(active){setStudentTagCandidates([]);setError("The students could not be loaded for tagging. Choose the audience again.");}})
      .finally(()=>{if(active)setStudentTagsLoading(false);});
    return ()=>{active=false;};
  },[tenant,institution,audienceChoice,canDirect,canSubmit]);

  const submitPost = async () => {
    if(!tenant||!institution||!postText.trim()||!audienceChoice) { setError("Write the post and choose an audience first."); return; }
    if(selectedFiles.length&&!photoConsent) { setError("Not sent: the photo declaration is missing. Tick it, or remove the photos."); return; }
    setBusy(true);setError("");setSuccess("");
    try {
      const fileRows=await Promise.all(selectedFiles.map((file)=>communityApi.upload(tenant,institution,file)));
      if(fileRows.some((row)=>(row.scanStatus??row.scan_status)==="PENDING")) {
        setError("Files are waiting for the virus check. Wait a little, then send the post again.");
        return;
      }
      const fileIds=fileRows.map((row)=>row.fileId??row.file_id).filter((id):id is string=>Boolean(id));
      if(fileIds.length!==selectedFiles.length) throw new Error("The uploaded file reference was not returned.");
      const [kind,target]=audienceChoice.split("|");
      const result=await communityApi.createPost(tenant,{institutionId:institution,text:postText.trim(),audienceKind:kind,audienceTargetId:target||null,fileIds,studentTags:selectedStudentTags,direct:canDirect&&(!canSubmit||direct),photoConsentDeclaration:photoConsent});
      setPostText("");setSelectedFiles([]);setPhotoConsent(false);setSelectedStudentTags([]);
      setSuccess(result.status==="PUBLISHED"?"Your post is published.":"Your post was sent for approval. Follow it under Approvals, My requests.");
      await load();
    } catch(e) {
      const status=(e as {response?:{status?:number}})?.response?.status;
      setDenied(status===403);
      setError(status===403?"Nothing was published: your role cannot post to this audience. Choose another audience.":getApiErrorMessage(e)||"Your post could not be sent. Try again.");
    } finally {setBusy(false);}
  };

  const showComments = async (post:CommunityPost) => {
    if(!tenant||!institution)return;
    if(expandedPost===post.community_post_id){setExpandedPost("");return;}
    try{const rows=await communityApi.comments(tenant,institution,post.community_post_id);setPostComments((old)=>({...old,[post.community_post_id]:rows}));setExpandedPost(post.community_post_id);}
    catch{setError("Comments could not be loaded. Try again.");}
  };
  const downloadAttachment = async (fileId:string,fileName:string) => {
    if(!tenant)return;
    try{
      const blob=await communityApi.download(tenant,fileId);
      const url=URL.createObjectURL(blob);
      const anchor=document.createElement("a");anchor.href=url;anchor.download=fileName||"community-file";
      document.body.appendChild(anchor);anchor.click();anchor.remove();URL.revokeObjectURL(url);
    }catch{
      setError("The file could not be downloaded. It may have been removed, or you may not be allowed to see it.");
    }
  };
  const like = async (post:CommunityPost) => {
    if(!tenant||!institution)return;setBusy(true);setError("");setSuccess("");
    try{await communityApi.like(tenant,institution,post.community_post_id);await load();}
    catch{setError("Your like was not saved. Try again.");}
    finally{setBusy(false);}
  };
  const comment = async (post:CommunityPost) => {
    const value=commentText[post.community_post_id]?.trim();if(!tenant||!institution||!value)return;
    setBusy(true);setError("");try{await communityApi.comment(tenant,institution,post.community_post_id,value);setCommentText((old)=>({...old,[post.community_post_id]:""}));setSuccess("Your comment was added.");await load();}
    catch{setError("Your comment was not added. Try a shorter one.");}finally{setBusy(false);}
  };
  const report = async (post:CommunityPost) => {
    const reason=reportText[post.community_post_id]?.trim();if(!tenant||!institution||!reason){setError("Write a short reason, then send the report.");return;}
    setBusy(true);setError("");try{await communityApi.report(tenant,institution,post.community_post_id,reason);setReportText((old)=>({...old,[post.community_post_id]:""}));setSuccess("Your report was sent. A moderator will look at it.");}
    catch{setError("The report was not sent. Try again.");}finally{setBusy(false);}
  };

  const reportComment = async (commentId:string) => {
    const reason=commentReportReason[commentId]?.trim();if(!tenant||!institution||!reason){setError("Write a short reason, then send the report.");return;}
    setBusy(true);setError("");
    try{await communityApi.reportComment(tenant,institution,commentId,reason);setCommentReportReason((old)=>({...old,[commentId]:""}));setSuccess("Your report was sent. A moderator will look at it.");await load();}
    catch{setError("The report was not sent. Try again.");}
    finally{setBusy(false);}
  };
  const proposeEvent = async () => {
    if(!tenant||!institution||!eventTitle.trim()||!eventPlace.trim()||!eventStarts||!eventEnds||!eventAudience){setError("Fill in the title, start, end, place and audience.");return;}
    if(new Date(eventEnds)<=new Date(eventStarts)){setError("The end time must be after the start time.");return;}
    let registrationForm:Record<string,unknown>|null=null;
    if(eventRegistrationForm.trim()){
      try{const parsed=JSON.parse(eventRegistrationForm);if(!parsed||typeof parsed!=="object"||Array.isArray(parsed))throw new Error("object required");registrationForm=parsed as Record<string,unknown>;}
      catch{setError("The extra registration questions are not in the right format. Leave the box empty, or ask your Admin.");return;}
    }
    setBusy(true);setError("");try{const [kind,target]=eventAudience.split("|");await communityApi.proposeEvent(tenant,{institutionId:institution,title:eventTitle.trim(),description:eventDescription,startsAt:new Date(eventStarts).toISOString(),endsAt:new Date(eventEnds).toISOString(),place:eventPlace.trim(),audienceKind:kind,audienceTargetId:target||null,capacity:eventCapacity?Number(eventCapacity):null,feeAmount:eventFee?Number(eventFee):null,registrationForm});setEventTitle("");setEventDescription("");setEventPlace("");setEventStarts("");setEventEnds("");setEventCapacity("");setEventFee("");setEventRegistrationForm("");setSuccess("Your event was sent for approval. It appears in the calendar once approved.");await load();}
    catch(e){setError(getApiErrorMessage(e)||"The event was not sent. Check the details and try again.");}finally{setBusy(false);}
  };
  const rsvp = async (event:CommunityEvent) => {
    if(!tenant||!institution)return;setBusy(true);setError("");try{const result=await communityApi.rsvp(tenant,institution,event.community_event_id);setSuccess(result.status==="CONFIRMED"?"Your place is confirmed.":"The event is full, so you are on the waiting list. You get a notification if a seat opens.");await load();}
    catch{setError("You were not registered. The event may be closed. Refresh and try again.");}finally{setBusy(false);}
  };
  const cancelRsvp = async (event:CommunityEvent) => {
    if(!tenant||!institution)return;setBusy(true);setError("");try{await communityApi.cancelRsvp(tenant,institution,event.community_event_id);setSuccess("Your registration was cancelled.");await load();}
    catch{setError("Your registration was not cancelled. Refresh and try again.");}finally{setBusy(false);}
  };
  useEffect(()=>{
    let active=true;
    if(!tenant||!institution||!currentEventId||currentEventStatus!=="COMPLETED"){setGalleryItems([]);return ()=>{active=false;};}
    const previewUrls:string[]=[];
    communityApi.gallery(tenant,institution,currentEventId)
      .then(async(rows)=>{
        const enriched=await Promise.all(rows.map(async(item)=>{
          if(!item.content_type?.startsWith("image/"))return {...item,previewUrl:null};
          const url=URL.createObjectURL(await communityApi.download(tenant,item.file_id));previewUrls.push(url);
          return {...item,previewUrl:url};
        }));
        if(active)setGalleryItems(enriched);else previewUrls.forEach((url)=>URL.revokeObjectURL(url));
      })
      .catch(()=>{if(active)setError("The event photos could not be loaded.");});
    return ()=>{active=false;previewUrls.forEach((url)=>URL.revokeObjectURL(url));};
  },[tenant,institution,currentEventId,currentEventStatus]);

  const saveAttendance = async () => {
    if(!tenant||!institution||!currentEvent||!selectedAttendee)return;
    setBusy(true);setError("");
    try{await communityApi.markAttendance(tenant,institution,currentEvent.community_event_id,selectedAttendee,attendanceStatus as "PRESENT"|"ABSENT"|"EXCUSED");setSuccess("Attendance saved.");}
    catch{setError("Attendance was not saved. Choose a person with a confirmed place.");}
    finally{setBusy(false);}
  };
  const sendReminder = async () => {
    if(!tenant||!institution||!currentEvent)return;
    setBusy(true);setError("");
    try{await communityApi.sendReminder(tenant,institution,currentEvent.community_event_id);setSuccess("Reminders will be sent to people with a confirmed place.");}
    catch{setError("Reminders were not sent. Check that someone has a confirmed place, then try again.");}
    finally{setBusy(false);}
  };
  const completeEvent = async () => {
    if(!tenant||!institution||!currentEvent)return;
    setBusy(true);setError("");
    try{await communityApi.completeEvent(tenant,institution,currentEvent.community_event_id);setSuccess("The event is marked complete. You can now add photos.");await load();}
    catch{setError("The event cannot be marked complete before its end time.");}
    finally{setBusy(false);}
  };
  const addGallery = async () => {
    if(!tenant||!institution||!currentEvent||!galleryFile)return;
    if(!galleryConsent){setError("Tick the photo declaration first.");return;}
    setBusy(true);setError("");
    let createdGalleryItemId:string|null=null;
    try {
      const file=await communityApi.upload(tenant,institution,galleryFile);
      if((file.scanStatus??file.scan_status)==="PENDING"){
        setError("Files are waiting for the virus check. Wait a little, then add the photo again.");
        return;
      }
      const fileId=file.fileId??file.file_id;
      if(!fileId)throw new Error("No file reference returned");
      const created=await communityApi.addGalleryItem(tenant,institution,currentEvent.community_event_id,fileId,galleryCaption,galleryConsent);
      createdGalleryItemId=created.galleryItemId;
      for(const studentId of galleryStudentTags)
        await communityApi.tagGalleryStudent(tenant,institution,created.galleryItemId,studentId);
      setGalleryItems((await communityApi.gallery(tenant,institution,currentEvent.community_event_id)).map((item)=>({...item,previewUrl:null})));
      setGalleryFile(null);setGalleryCaption("");setGalleryConsent(false);setGalleryStudentTags([]);
      setSuccess("The photo and the student tags were saved.");
    } catch {
      setError(createdGalleryItemId
        ? "The photo was saved, but some student tags were not. Check that each tagged student has consent."
        : "The photo was not added. The event must be complete and the file must pass the virus check.");
    } finally {setBusy(false);}
  };

  const updatePhotoConsent = async (studentId:string,scope:"COMMUNITY"|"EVENT_GALLERY",status:"GRANTED"|"WITHDRAWN") => {
    if(!tenant||!institution)return;
    const why=(consentReason[studentId]??"").trim();
    if(status==="WITHDRAWN"&&!why){setError("Write a reason to withdraw consent.");return;}
    setBusy(true);setError("");
    try{await communityApi.recordPhotoConsent(tenant,institution,studentId,scope,status,status==="WITHDRAWN"?why:undefined);setConsentReason((old)=>({...old,[studentId]:""}));setSuccess(status==="GRANTED"?"Photo consent was saved.":"Photo consent was withdrawn. New tagged photos are blocked.");await load();}
    catch{setError("Photo consent was not saved. Only a verified parent or guardian can change it.");}
    finally{setBusy(false);}
  };

  const addWordFilter = async () => {
    if(!tenant||!institution||wordFilter.trim().length<2){setError("Enter at least two characters.");return;}
    setBusy(true);try{await communityApi.setWordFilter(tenant,institution,wordFilter.trim(),true);setWordFilter("");setSuccess("Word filter saved. Matching posts and comments are flagged for review.");}
    catch{setError("The word filter was not saved. Try again.");}finally{setBusy(false);}
  };

  const monthStart=new Date(calendarMonth.getFullYear(),calendarMonth.getMonth(),1);
  const daysInMonth=new Date(calendarMonth.getFullYear(),calendarMonth.getMonth()+1,0).getDate();
  const eventsByDay=useMemo(()=>{
    const map=new Map<number,CommunityEvent[]>();
    for(const event of events){
      const date=new Date(event.starts_at);
      if(date.getFullYear()!==calendarMonth.getFullYear()||date.getMonth()!==calendarMonth.getMonth())continue;
      map.set(date.getDate(),[...(map.get(date.getDate())??[]),event]);
    }
    return map;
  },[events,calendarMonth]);
  const calendarCells=Array.from({length:Math.ceil((monthStart.getDay()+daysInMonth)/7)*7},(_,index)=>index-monthStart.getDay()+1);
  const monthLabel=calendarMonth.toLocaleDateString(undefined,{month:"long",year:"numeric"});

  const currentEventManager=Boolean(currentEvent&&((canProposeEvent&&currentEvent.proposed_by_user_id===signedInUserId)||(canApproveEvent&&currentEvent.proposed_by_user_id!==signedInUserId)));
  useEffect(()=>{
    let active=true;
    if(!tenant||!institution||!currentEventId||!currentEventManager){setAttendees([]);return ()=>{active=false;};}
    communityApi.attendees(tenant,institution,currentEventId)
      .then((rows)=>{if(active){setAttendees(rows);setSelectedAttendee(rows[0]?.user_account_id??"");}})
      .catch(()=>{if(active)setError("The list of attendees could not be loaded.");});
    return ()=>{active=false;};
  },[tenant,institution,currentEventId,currentEventManager]);
  useEffect(()=>{
    let active=true;
    if(!tenant||!institution||!currentEventId||!currentEventManager||currentEventStatus!=="COMPLETED"){
      setGalleryTagCandidates([]);setGalleryStudentTags([]);return ()=>{active=false;};
    }
    setGalleryTagsLoading(true);setGalleryStudentTags([]);
    communityApi.eventStudentTagCandidates(tenant,institution,currentEventId)
      .then((rows)=>{if(active)setGalleryTagCandidates(rows);})
      .catch(()=>{if(active){setGalleryTagCandidates([]);setError("The students could not be loaded for tagging.");}})
      .finally(()=>{if(active)setGalleryTagsLoading(false);});
    return ()=>{active=false;};
  },[tenant,institution,currentEventId,currentEventStatus,currentEventManager]);
  const confirmThen = async (options:{title:string;message:string;confirmLabel:string},action:()=>Promise<unknown>) => {
    if(!(await confirm({...options,confirmTone:"danger"})))return new Promise<never>(()=>{}); // cancelled: never settle, so the success and error handlers chained after this call do not run
    return action();
  };
  const tabs=[{id:"feed",label:"Feed",count:posts.length},{id:"events",label:school?"School events":"College events",count:events.length},...(canModerate?[{id:"moderation",label:"Moderation",count:queue.length}]:[])];

  return (
    <div className="app-page">
      <PageHeader title="Community" description={school
        ? "School updates and events for staff, students' linked parents and permitted audiences. School students do not have Community access."
        : "Institution updates, academic community discussions and college events for permitted audiences."}
        actions={<Button variant="secondary" size="sm" onClick={()=>void load()} disabled={loading||busy}>Refresh</Button>} />
      {loadError&&<Notice tone={denied?"danger":"warning"} inline>{loadError}</Notice>}
      {error&&<Notice tone="warning" popup onDismiss={()=>setError("")}>{error}</Notice>}
      {success&&<Notice tone="success" onDismiss={()=>setSuccess("")}>{success}</Notice>}
      {denied&&<Panel title="Access restricted" description="Ask your Admin to check your role."><span /></Panel>}
      <Tabs items={tabs} activeId={section} onChange={(id)=>setSection(id as Section)} ariaLabel="Community sections" />
      {loading?<Panel title="Loading Community"><div role="status" aria-label="Loading posts, audiences and events"><SkeletonCard /><SkeletonText lines={3} /></div></Panel>:null}
      {Boolean(institutionsError)&&<ErrorState title="Institution type did not load" message="We could not confirm whether this is a school or a college, so the wording below may be wrong. Try again." action={<Button variant="secondary" size="sm" onClick={reloadInstitutions}>Try again</Button>} />}

      {!loading&&section==="feed"&&<>
        {isParent&&<Panel title="Children's photo consent" description="Only linked, verified guardians can grant or withdraw consent. Consent changes are recorded with who and when.">
          <div className="app-panel__body">
          {children.length===0?<EmptyState title="No linked children" description="No active guardian links were found for this institution. Contact your institution Admin if a link is missing." icon="users"/>:
            children.map((child)=><div key={child.student_profile_id} className="community-row">
              <strong>{child.full_name}</strong>
              <p>Community photos: {child.community_consent?"Consent recorded":"No current consent"}</p>
              <div className="community-actions">
                <Button size="sm" variant="secondary" disabled={busy||child.community_consent} onClick={()=>void updatePhotoConsent(child.student_profile_id,"COMMUNITY","GRANTED")}>Allow Community photos</Button>
                <Button size="sm" variant="tertiary" disabled={busy||!child.community_consent||!(consentReason[child.student_profile_id]??"").trim()} onClick={()=>void updatePhotoConsent(child.student_profile_id,"COMMUNITY","WITHDRAWN")}>Withdraw Community consent</Button>
              </div>
              <p>Event gallery photos: {child.event_gallery_consent?"Consent recorded":"No current consent"}</p>
              <div className="community-actions">
                <Button size="sm" variant="secondary" disabled={busy||child.event_gallery_consent} onClick={()=>void updatePhotoConsent(child.student_profile_id,"EVENT_GALLERY","GRANTED")}>Allow event gallery photos</Button>
                <Button size="sm" variant="tertiary" disabled={busy||!child.event_gallery_consent||!(consentReason[child.student_profile_id]??"").trim()} onClick={()=>void updatePhotoConsent(child.student_profile_id,"EVENT_GALLERY","WITHDRAWN")}>Withdraw gallery consent</Button>
              </div>
              <TextField id={`community-consent-reason-${child.student_profile_id}`} label="Reason for withdrawal (required to withdraw)" value={consentReason[child.student_profile_id]??""} onChange={(e)=>setConsentReason((old)=>({...old,[child.student_profile_id]:e.target.value}))} maxLength={1000}/>
            </div>)}
          </div>
        </Panel>}
        {(canDirect||canSubmit)&&<Panel title="Create a post" description="Share text, photos or files with an audience you can post to.">
          <div className="app-panel__body app-stack">
          <TextAreaField id="community-post-text" label="Post" value={postText} onChange={(e)=>setPostText(e.target.value)} rows={4} maxLength={5000} hint="Do not include a child's full name in an institution-wide post." />
          <SelectField id="community-post-audience" label="Audience" value={audienceChoice} onChange={(e)=>setAudienceChoice(e.target.value)} options={audienceOptions} />
          {canDirect&&canSubmit&&<CheckboxField id="community-post-direct" label="Publish directly" checked={direct} onChange={(e)=>setDirect(e.target.checked)} hint="Leave unchecked to submit for approval." />}
          <TextField id="community-post-files" label="Photos or files" type="file" multiple onChange={(e)=>setSelectedFiles(Array.from(e.target.files??[]))} />
          {selectedFiles.some(file=>file.type.toLowerCase().startsWith("image/")||/\.(jpe?g|png|gif|webp|bmp|heic|tiff?)$/i.test(file.name))&&<CheckboxField id="community-photo-consent" checked={photoConsent} onChange={(e)=>setPhotoConsent(e.target.checked)} label="Every child in these photos has consent, or none is identifiable" hint="This confirmation is recorded in the audit log. Tagged students are checked separately against recorded guardian consent." />}
           <fieldset className="community-student-tag-picker" aria-describedby="community-student-tag-help">
             <legend>Tag students in this post (optional)</legend>
             <p id="community-student-tag-help">Only students in the chosen audience are listed, by first name and class. A student can be tagged only after a parent or guardian gives photo consent.</p>
             {studentTagsLoading?<p role="status">Loading students and photo-consent status…</p>:studentTagCandidates.length===0?<p>No students in this audience can be tagged.</p>:studentTagCandidates.map((candidate)=><label key={candidate.student_profile_id} className="community-tag">
               <input type="checkbox" aria-label={"Tag " + candidate.first_name + ", " + candidate.class_name} checked={selectedStudentTags.includes(candidate.student_profile_id)} disabled={busy||!candidate.photo_consent} onChange={(e)=>setSelectedStudentTags((old)=>e.target.checked?[...old,candidate.student_profile_id]:old.filter((id)=>id!==candidate.student_profile_id))}/>
               <span><strong>{candidate.first_name}</strong> — {candidate.class_name}<small>{candidate.photo_consent?"Photo consent recorded":"No photo consent"}</small></span>
             </label>)}
           </fieldset>
          <Button onClick={()=>void submitPost()} busy={busy} disabled={!postText.trim()||!audienceChoice||(!canDirect&&!canSubmit)}> {canDirect&&(!canSubmit||direct)?"Publish post":"Submit for approval"} </Button>
          </div>
        </Panel>}
        {!canDirect&&!canSubmit&&<Notice tone="info" inline>You can read the posts available to your audience. Publishing is not enabled for your current role; contact your institution Admin if you need it.</Notice>}
        {posts.length===0?<EmptyState title="No posts yet" description="Posts shared with your permitted audiences will appear here." icon="users" />:
          posts.map((post)=><Panel key={post.community_post_id} title={post.is_pinned?"Pinned post":"Community post"} description={formatDate(post.published_at)}>
            <div className="app-panel__body app-stack">
            <p className="community-text">{post.post_text}</p>
            {(post.attachments??[]).length>0&&<div className="community-stack">
              <strong>Attachments</strong>
              {(post.attachments??[]).map((file)=><Button key={file.file_id} size="sm" variant="tertiary" onClick={()=>void downloadAttachment(file.file_id,file.original_filename)}>
                {file.original_filename||"Download attachment"}
              </Button>)}
            </div>}
            <p><Badge>{readable(post.audience_kind)}</Badge> <span>{post.likes} likes · {post.comments} comments</span></p>
            <div className="community-actions">
              {canComment&&<Button size="sm" variant="secondary" disabled={busy} onClick={()=>void like(post)}>Like</Button>}
              <Button size="sm" variant="tertiary" disabled={busy} onClick={()=>void showComments(post)}>{expandedPost===post.community_post_id?"Hide comments":"View comments"}</Button>
              {canApprovePost&&<div className="community-stack--tight">
                <TextField id={`community-pin-reason-${post.community_post_id}`} label={post.is_pinned?"Reason to unpin":"Reason to pin"} value={pinReason[post.community_post_id]??""} onChange={(e)=>setPinReason((old)=>({...old,[post.community_post_id]:e.target.value}))} maxLength={1000}/>
                <Button size="sm" variant="secondary" disabled={busy||!(pinReason[post.community_post_id]??"").trim()} onClick={()=>void communityApi.pin(tenant,institution,post.community_post_id,!post.is_pinned,(pinReason[post.community_post_id]??"").trim()).then(()=>{setPinReason((old)=>({...old,[post.community_post_id]:""}));setSuccess(post.is_pinned?"The post was unpinned.":"The post was pinned to the top.");return load();}).catch(()=>setError("The pin change was not saved. Try again."))}>{post.is_pinned?"Unpin post":"Pin post"}</Button>
              </div>}
            </div>
            {expandedPost===post.community_post_id&&<div className="community-stack">
              {(postComments[post.community_post_id]??[]).length===0?<EmptyState title="No comments yet" description="Comments for this post will appear here." icon="users"/>:
                (postComments[post.community_post_id]??[]).map((item)=><div key={item.community_comment_id} className="community-row">
                  <p>{item.comment_text}</p>
                  <small>{formatDate(item.created_at)}</small>
                  {canComment&&<details><summary>Report this comment</summary><div className="community-stack">
                    <TextField id={`comment-report-${item.community_comment_id}`} label="Report this comment" value={commentReportReason[item.community_comment_id]??""} onChange={(e)=>setCommentReportReason((old)=>({...old,[item.community_comment_id]:e.target.value}))} maxLength={1000}/>
                    <Button size="sm" variant="tertiary" disabled={busy||!(commentReportReason[item.community_comment_id]??"").trim()} onClick={()=>void reportComment(item.community_comment_id)}>Report comment</Button>
                  </div></details>}
                </div>)}
            </div>}
            {canComment&&<div className="community-stack">
              <TextField id={`community-comment-${post.community_post_id}`} label="Add a comment" value={commentText[post.community_post_id]??""} onChange={(e)=>setCommentText((old)=>({...old,[post.community_post_id]:e.target.value}))} maxLength={3000} />
              <Button size="sm" disabled={busy||!(commentText[post.community_post_id]??"").trim()} onClick={()=>void comment(post)}>Comment</Button>
            </div>}
            {canComment&&<details><summary>Report this post</summary><div className="community-stack">
              <TextField id={`community-report-${post.community_post_id}`} label="Report a concern" value={reportText[post.community_post_id]??""} onChange={(e)=>setReportText((old)=>({...old,[post.community_post_id]:e.target.value}))} maxLength={1000} />
              <Button size="sm" variant="tertiary" disabled={busy||!(reportText[post.community_post_id]??"").trim()} onClick={()=>void report(post)}>Report post</Button>
            </div></details>}
            </div>
          </Panel>)}
      </>}

      {!loading&&section==="events"&&<>
        {canProposeEvent&&<Panel title="Propose an event" description={school?"Annual day, sports day, parent-teacher meeting or field trip.":"Fest, seminar, placement drive or guest lecture."}>
          <div className="app-panel__body app-stack">
          <TextField id="event-title" label="Event title" value={eventTitle} onChange={(e)=>setEventTitle(e.target.value)} maxLength={200} />
          <TextAreaField id="event-description" label="Description" value={eventDescription} onChange={(e)=>setEventDescription(e.target.value)} maxLength={5000} />
          <TextField id="event-place" label="Place" value={eventPlace} onChange={(e)=>setEventPlace(e.target.value)} maxLength={200} />
          <TextField id="event-start" label="Starts" type="datetime-local" value={eventStarts} onChange={(e)=>setEventStarts(e.target.value)} />
          <TextField id="event-end" label="Ends" type="datetime-local" value={eventEnds} onChange={(e)=>setEventEnds(e.target.value)} />
          <SelectField id="event-audience" label="Audience" value={eventAudience} onChange={(e)=>setEventAudience(e.target.value)} options={audienceOptions} />
          <TextField id="event-capacity" label="Seat limit (optional)" type="number" min="1" value={eventCapacity} onChange={(e)=>setEventCapacity(e.target.value)} />
          <TextField id="event-fee" label="Optional event fee" type="number" min="0" step="0.01" value={eventFee} onChange={(e)=>setEventFee(e.target.value)} hint="Leave empty if the event is free." />
          <details><summary>Advanced: extra registration questions</summary><TextAreaField id="event-registration-form" label="Extra registration questions (optional)" value={eventRegistrationForm} onChange={(e)=>setEventRegistrationForm(e.target.value)} rows={3} maxLength={10000} hint='Technical format, for example {"mealChoice": "Veg or Non-veg"}. Most events can leave this empty.'/></details>
          <Button onClick={()=>void proposeEvent()} busy={busy}>Submit event proposal</Button>
          </div>
        </Panel>}
        {(canApproveEvent||canApprovePost)&&<Notice tone="info" inline>Posts and events are approved in <Link to="/approvals">Approvals</Link>. Approved events are added to the academic calendar.</Notice>}
        {currentEvent&&<Panel title="Event details" description="Registration, attendance and post-event gallery">
          <div className="app-panel__body app-stack">
          <p>{currentEvent.title}</p><p>{currentEvent.description}</p><p>{formatDate(currentEvent.starts_at)} · {currentEvent.place}</p>
          {canRsvp&&currentEvent.status==="APPROVED"&&(!currentEvent.my_rsvp_status||currentEvent.my_rsvp_status==="CANCELLED")&&<Button size="sm" disabled={busy} onClick={()=>void rsvp(currentEvent)}>RSVP for this event</Button>}
          {canRsvp&&currentEvent.status==="APPROVED"&&currentEvent.my_rsvp_status&&currentEvent.my_rsvp_status!=="CANCELLED"&&<div className="community-actions"><Badge>{currentEvent.my_rsvp_status==="WAITLISTED"?"Waiting list":"Registered"}</Badge><Button size="sm" variant="tertiary" disabled={busy} onClick={()=>void cancelRsvp(currentEvent)}>Cancel RSVP</Button></div>}
          {currentEventManager&&currentEvent.status==="APPROVED"&&<Button size="sm" variant="secondary" disabled={busy} onClick={()=>void completeEvent()}>Mark event complete</Button>}
          {currentEventManager&&currentEvent.status==="APPROVED"&&<Button size="sm" variant="secondary" disabled={busy} onClick={()=>void sendReminder()}>Send reminder</Button>}
          {currentEventManager&&currentEvent.status==="APPROVED"&&<div className="community-stack">
            <strong>Attendance</strong>
            <SelectField id="community-attendee" label="Confirmed attendee" value={selectedAttendee} onChange={(e)=>setSelectedAttendee(e.target.value)} options={attendees.map((a)=>({value:a.user_account_id,label:a.display_name}))}/>
            <SelectField id="community-attendance-status" label="Attendance status" value={attendanceStatus} onChange={(e)=>setAttendanceStatus(e.target.value)} options={[{value:"PRESENT",label:"Present"},{value:"ABSENT",label:"Absent"},{value:"EXCUSED",label:"Excused"}]}/>
            <Button size="sm" disabled={busy||!selectedAttendee} onClick={()=>void saveAttendance()}>Save attendance</Button>
          </div>}
          {currentEvent.status==="COMPLETED"&&<div className="community-stack">
            <strong>Post-event gallery</strong>
            {galleryItems.length===0?<p>No approved gallery photos are available for this event yet.</p>:galleryItems.map((item)=><div key={item.gallery_item_id} className="community-stack--tight">
              {item.previewUrl&&<img src={item.previewUrl} alt={item.caption||"Approved event gallery photo"} className="community-photo"/>}
              <span>{item.caption||item.original_filename||"Event photo"}</span>
              <Button size="sm" variant="tertiary" onClick={()=>void downloadAttachment(item.file_id,item.original_filename)}>Download photo</Button>
            </div>)}
          </div>}
          {currentEventManager&&currentEvent.status==="COMPLETED"&&<div className="community-stack">
            <strong>Post-event gallery</strong>
            <TextField id="community-gallery-file" label="Gallery photo" type="file" accept="image/*" onChange={(e)=>setGalleryFile(e.target.files?.[0]??null)}/>
            <TextField id="community-gallery-caption" label="Caption (optional)" value={galleryCaption} onChange={(e)=>setGalleryCaption(e.target.value)} maxLength={1000}/>
            {galleryFile&&<CheckboxField id="community-gallery-consent" checked={galleryConsent} onChange={(e)=>setGalleryConsent(e.target.checked)} label="Every child in these photos has consent, or none is identifiable" hint="The declaration is recorded in the audit log. Tagged students still require recorded guardian consent."/>}
            <fieldset className="community-student-tag-picker" aria-describedby="community-gallery-tag-help">
              <legend>Tag students in this gallery photo (optional)</legend>
              <p id="community-gallery-tag-help">Only students in this event's audience are listed, by first name and class. A student can be tagged only after a parent or guardian gives gallery photo consent.</p>
              {galleryTagsLoading?<p role="status">Loading students and photo-consent status…</p>:galleryTagCandidates.length===0?<p>No students in this event audience can be tagged.</p>:galleryTagCandidates.map((candidate)=><label key={candidate.student_profile_id} className="community-tag">
                <input type="checkbox" aria-label={"Tag " + candidate.first_name + ", " + candidate.class_name} checked={galleryStudentTags.includes(candidate.student_profile_id)} disabled={busy||!candidate.photo_consent} onChange={(e)=>setGalleryStudentTags((old)=>e.target.checked?[...old,candidate.student_profile_id]:old.filter((id)=>id!==candidate.student_profile_id))}/>
                <span><strong>{candidate.first_name}</strong> — {candidate.class_name}<small>{candidate.photo_consent?"Gallery photo consent recorded":"No gallery photo consent"}</small></span>
              </label>)}
            </fieldset>
            <Button size="sm" disabled={busy||!galleryFile||!galleryConsent||galleryTagsLoading} onClick={()=>void addGallery()}>Add gallery photo</Button>
          </div>}
          <Button size="sm" variant="secondary" onClick={()=>setSelectedEvent("")}>Close details</Button>
          </div>
        </Panel>}
        <Tabs items={[{id:"list",label:"List"},{id:"calendar",label:"Calendar"}]} activeId={eventView} onChange={(id)=>setEventView(id as "list"|"calendar")} ariaLabel="Event views"/>
        {events.length===0?<EmptyState title="No events scheduled" description="Approved events for your permitted audiences will appear here." icon="calendar" />:
          eventView==="list"?<Panel title="Events and academic calendar" description="Approved events also appear in the academic calendar.">
            <div className="app-panel__body">
            {events.map((event)=><div key={event.community_event_id} className="community-row">
              <div className="community-split">
                <strong>{event.title}</strong><StatusBadge value={event.status}/>
              </div>
              <p>{formatDate(event.starts_at)} – {formatDate(event.ends_at)} · {event.place}</p>
              {event.description&&<p>{event.description}</p>}
              {event.capacity&&<p>Seat limit: {event.capacity}</p>}
              <p>{event.confirmed_rsvp_count??0} confirmed · {event.waitlist_count??0} waiting</p>
              {event.calendar_event_id&&<Badge>Academic calendar</Badge>}
              <div className="community-actions">
                <Button size="sm" variant="secondary" onClick={()=>setSelectedEvent(event.community_event_id)}>Event details</Button>
                {canRsvp&&event.status==="APPROVED"&&(!event.my_rsvp_status||event.my_rsvp_status==="CANCELLED")&&<Button size="sm" disabled={busy} onClick={()=>void rsvp(event)}>RSVP</Button>}
                {canRsvp&&event.status==="APPROVED"&&event.my_rsvp_status&&event.my_rsvp_status!=="CANCELLED"&&<><Badge>{event.my_rsvp_status==="WAITLISTED"?"Waiting list":"Registered"}</Badge><Button size="sm" variant="tertiary" disabled={busy} onClick={()=>void cancelRsvp(event)}>Cancel RSVP</Button></>}
              </div>
            </div>)}
            </div>
          </Panel>:<Panel title={monthLabel} description="Events published to the academic calendar.">
            <div className="app-panel__body">
            <div className="community-calendar-nav">
              <Button size="sm" variant="secondary" onClick={()=>setCalendarMonth(new Date(calendarMonth.getFullYear(),calendarMonth.getMonth()-1,1))}>Previous month</Button>
              <strong>{monthLabel}</strong>
              <Button size="sm" variant="secondary" onClick={()=>setCalendarMonth(new Date(calendarMonth.getFullYear(),calendarMonth.getMonth()+1,1))}>Next month</Button>
            </div>
            <div className="community-calendar-scroll"><div className="community-calendar">
              {["Sun","Mon","Tue","Wed","Thu","Fri","Sat"].map((day)=><strong key={day} className="community-calendar__head">{day}</strong>)}
              {calendarCells.map((day)=><div key={day} className={day<1||day>daysInMonth?"community-calendar__cell community-calendar__cell--blank":"community-calendar__cell"}>
                {day>0&&day<=daysInMonth&&<><strong>{day}</strong>{(eventsByDay.get(day)??[]).map((event)=><Button key={event.community_event_id} size="sm" variant="tertiary" block onClick={()=>setSelectedEvent(event.community_event_id)}>{event.title}</Button>)}</>}
              </div>)}
            </div></div>
            </div>
          </Panel>}
      </>}

      {!loading&&section==="moderation"&&canModerate&&<Panel title="Moderation queue" description="Reports and word-filter matches are reviewed here. Nothing is deleted without a decision.">
        <div className="app-panel__body app-stack">
        {queue.length===0?<EmptyState title="Queue is clear" description="New reports and configured word-filter matches will appear here." icon="shield"/>:
          queue.map((item,index)=><div key={`${item.object_type}-${item.object_id}`} className="community-row">
            <strong>{readable(item.object_type)} awaiting review</strong><p>{item.flag_reason} · {formatDate(item.created_at)}</p>{item.target_type&&<p><strong>Reported content ({readable(item.target_type)}):</strong> {item.content_excerpt?.slice(0,280)||"Content is no longer available."}</p>}
            <TextField id={`moderation-reason-${index}`} label="Moderation decision reason" value={reasonFor(item.object_id)} onChange={(e)=>setReasonFor(item.object_id,e.target.value)} maxLength={1000}/>
            {item.object_type==="REPORT"&&<div className="community-actions"><Button size="sm" disabled={busy||!reasonFor(item.object_id).trim()} onClick={()=>void communityApi.resolveReport(tenant,institution,item.object_id,"ACTIONED",reasonFor(item.object_id)).then(()=>{setReasonFor(item.object_id,"");setSuccess("The report was marked actioned.");return load();}).catch(()=>setError("The report outcome was not saved. Refresh and try again."))}>Action report</Button><Button size="sm" variant="secondary" disabled={busy||!reasonFor(item.object_id).trim()} onClick={()=>void communityApi.resolveReport(tenant,institution,item.object_id,"DISMISSED",reasonFor(item.object_id)).then(()=>{setReasonFor(item.object_id,"");setSuccess("The report was dismissed.");return load();}).catch(()=>setError("The report outcome was not saved. Refresh and try again."))}>Dismiss report</Button></div>}
            {item.object_type==="COMMENT"&&<Button size="sm" disabled={busy||!reasonFor(item.object_id).trim()} onClick={()=>void confirmThen({title:"Hide this comment?",message:"The comment is hidden from everyone but stays stored for review.",confirmLabel:"Hide comment"},()=>communityApi.hideComment(tenant,institution,item.object_id,reasonFor(item.object_id),true)).then(()=>{setReasonFor(item.object_id,"");setSuccess("The comment is hidden. It stays stored for review.");return load();}).catch(()=>setError("The comment was not hidden. Try again."))}>Hide comment</Button>}
            {item.object_type==="POST"&&canApprovePost&&<Button size="sm" variant="danger" disabled={busy||!reasonFor(item.object_id).trim()} onClick={()=>void confirmThen({title:"Reject this post?",message:"The post will be rejected and will not appear in the feed. Your reason is kept in the record.",confirmLabel:"Reject post"},()=>communityApi.rejectPost(tenant,institution,item.object_id,reasonFor(item.object_id))).then(()=>{setReasonFor(item.object_id,"");setSuccess("The post was rejected.");return load();}).catch(()=>setError("The post was not rejected. Try again."))}>Reject post</Button>}
          </div>)}
        <div className="community-section-gap">
          <strong>Hidden comments retained for review</strong>
          {hiddenComments.length===0?<p>No hidden comments are awaiting review.</p>:hiddenComments.map((item)=><div key={item.community_comment_id} className="community-row">
            <p>{item.comment_text}</p><p>Hidden: {formatDate(item.hidden_at)} · Reason: {item.hide_reason}</p>
            <TextField id={`community-unhide-reason-${item.community_comment_id}`} label="Reason to unhide" value={reasonFor(item.community_comment_id)} onChange={(e)=>setReasonFor(item.community_comment_id,e.target.value)} maxLength={1000}/>
            <Button size="sm" variant="secondary" disabled={busy||!reasonFor(item.community_comment_id).trim()} onClick={()=>void communityApi.hideComment(tenant,institution,item.community_comment_id,reasonFor(item.community_comment_id),false).then(()=>{setReasonFor(item.community_comment_id,"");setSuccess("The comment is visible again.");return load();}).catch(()=>setError("The comment was not restored. Try again."))}>Unhide comment</Button>
          </div>)}
        </div>
        <div className="community-section-gap">
          <TextField id="community-word-filter" label="Add a moderation word filter" value={wordFilter} onChange={(e)=>setWordFilter(e.target.value)} maxLength={100}/>
          <Button size="sm" disabled={busy||wordFilter.trim().length<2} onClick={()=>void addWordFilter()}>Save word filter</Button>
        </div>
        </div>
      </Panel>}
      {confirmDialog}
    </div>
  );
}
