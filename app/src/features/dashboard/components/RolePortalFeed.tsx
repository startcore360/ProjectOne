import { useCallback, useEffect, useRef, useState } from "react";
import { Button, EmptyState, ErrorState, Panel, SkeletonText } from "../../../design-system/components";
import { ButtonLink } from "./ButtonLink";
import { sharedGet } from "../api/sharedGet";
import { formatTime, formatDay, formatDateTime } from "../../../utils/dateUtils";

type FeedRow = Record<string, unknown>;

// day_of_week is 1 = Monday … 7 = Sunday (matches the timetable's DAYS[dayOfWeek - 1]).
const WEEKDAYS = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"];

const FRIENDLY_KEYS: Record<string, string> = {
  installment_no: "Instalment", installmentNo: "Instalment", billed_amount: "Amount", billedAmount: "Amount",
  net_amount: "Amount", netAmount: "Amount", due_date: "Due", dueDate: "Due", outstanding_amount: "Still to pay",
  outstandingAmount: "Still to pay", paid_amount: "Paid", paidAmount: "Paid",
  // UX-32: plain labels for timetable feed fields that used to read as raw column names.
  start_time: "Starts", startTime: "Starts", end_time: "Ends", endTime: "Ends",
  day_of_week: "Day", dayOfWeek: "Day", period_no: "Period", periodNo: "Period",
};
/** Plain label for a data field, never the raw column name. */
function friendlyKey(key: string): string {
  if (FRIENDLY_KEYS[key]) return FRIENDLY_KEYS[key];
  const words = key.replace(/([A-Z])/g, " $1").replace(/_/g, " ").trim().toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
}
/** Money fields show with the rupee sign and two decimals; times and weekdays read for people (UX-32). */
function friendlyValue(key: string, value: unknown): string {
  if (/amount/i.test(key) && value != null && value !== "" && !Number.isNaN(Number(value))) {
    return "₹" + Number(value).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  }
  // UX-32: "09:00:00" -> "9:00 am", "2" (day_of_week) -> "Tuesday".
  if (/(^|_)time$|Time$/.test(key) && typeof value === "string" && /^\d{1,2}:\d{2}(:\d{2})?$/.test(value)) {
    return formatTime(value);
  }
  if ((key === "day_of_week" || key === "dayOfWeek") && value != null && WEEKDAYS[Number(value) - 1]) {
    return WEEKDAYS[Number(value) - 1];
  }
  return displayValue(value);
}

function displayValue(value: unknown): string {
  if (value == null || value === "") return "—";
  if (typeof value === "boolean") return value ? "Yes" : "No";
  // UX-NEW-03/04/05: dates read "18 Dec 2026", not ISO or US MM/DD/YYYY.
  if (typeof value === "string" && /^\d{4}-\d{2}-\d{2}T/.test(value)) return formatDateTime(value);
  if (typeof value === "string" && /^\d{4}-\d{2}-\d{2}$/.test(value)) return formatDay(value);
  return String(value);
}

export function RolePortalFeed({ title, endpoint, emptyTitle, emptyMessage, description, actionHref, actionLabel, actionHrefField, actionQueryParam, notAssignedMessage }:{
  title:string; endpoint:string; emptyTitle:string; emptyMessage:string; description:string; actionHref?:string; actionLabel?:string; actionHrefField?:string; actionQueryParam?:string; notAssignedMessage?:string;
}) {
  const [rows,setRows]=useState<FeedRow[]>([]);
  const [loading,setLoading]=useState(true);
  const [error,setError]=useState<string|null>(null);
  const [denied,setDenied]=useState(false);
  // 404 means "nothing assigned to you yet", not a broken connection, so retrying cannot help.
  const [notAssigned,setNotAssigned]=useState(false);
  const requestVersion=useRef(0);
  const load=useCallback(async()=>{
    const version=++requestVersion.current;
    setLoading(true); setError(null); setDenied(false); setNotAssigned(false);
    try {
      const response=await sharedGet<FeedRow[]|FeedRow>(endpoint);
      const data=response.data;
      if (version===requestVersion.current) setRows(Array.isArray(data) ? data : data && typeof data==="object" ? [data] : []);
    } catch(cause) {
      const status=(cause as {response?:{status?:number}})?.response?.status;
      if (version!==requestVersion.current) return;
      setDenied(status===401 || status===403);
      if (status===404) { setNotAssigned(true); setError(notAssignedMessage ?? "Nothing is assigned to you yet. Your school admin assigns classes and subjects."); return; }
      setError(status===401 || status===403
        ? "You don't have access to this. Ask your school admin if you need it."
        : "Couldn't load this. Check your connection and try again.");
    } finally { if (version===requestVersion.current) setLoading(false); }
  },[endpoint,notAssignedMessage]);
  useEffect(()=>{ void load(); return ()=>{ requestVersion.current += 1; }; },[load]);

  return (
    <Panel title={title} description={description}>
      {loading && (
        <div role="status" aria-busy="true" className="app-dashboard__data-status">
          <span className="sr-only">Loading {title.toLowerCase()}…</span>
          <SkeletonText lines={3} />
        </div>
      )}
      {!loading && error && (
        <ErrorState
          title={notAssigned ? "Nothing assigned yet" : denied ? "No access" : "Could not load this"}
          message={error}
          action={!denied && !notAssigned ? <Button size="sm" variant="secondary" onClick={()=>void load()}>Retry</Button> : undefined}
        />
      )}
      {!loading && !error && rows.length===0 && <EmptyState title={emptyTitle} description={emptyMessage} icon="check-circle" />}
      {!loading && !error && rows.length>0 && (
        <ul className="app-dashboard__feed-list">
          {rows.map((row,index)=>{
            const titleText=displayValue(row.title ?? row.examName ?? row.exam_name ?? row.subjectName ?? row.subject_name ?? row.class_or_program ?? row.sectionName ?? row.receiptLabel ?? row.receipt_label ?? (row.installment_no ? "Installment " + row.installment_no : row.attendance_percentage != null ? "Attendance summary" : row.remainingDays != null ? "Leave balance" : "Update"));
            const detail=Object.entries(row).filter(([key,value])=>!/(?:_id|Id|_key|Key)$/i.test(key) && key.toLowerCase()!=="id" && value!=null && !["title","examName","exam_name","subjectName","subject_name","sectionName","section_name","class_or_program","receiptLabel","receipt_label"].includes(key)).slice(0,3);
            return <li key={String(row.item_key ?? row.slot_key ?? `${titleText}-${index}`)}><strong>{titleText}</strong>{detail.length>0 && <span>{detail.map(([key,value])=>friendlyKey(key)+": "+friendlyValue(key,value)).join(" · ")}</span>}{actionHref && (!actionHrefField || row[actionHrefField] != null) && <ButtonLink to={actionHrefField ? `${actionHref}${actionQueryParam ? `${actionHref.includes("?") ? "&" : "?"}${actionQueryParam}=${encodeURIComponent(String(row[actionHrefField]))}` : ""}` : actionHref}>{actionLabel ?? "Open"}</ButtonLink>}</li>;
          })}
        </ul>
      )}
    </Panel>
  );
}
