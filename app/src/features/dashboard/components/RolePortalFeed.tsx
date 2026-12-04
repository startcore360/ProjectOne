import { useCallback, useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { Button, Panel } from "../../../design-system/components";
import api from "../../../services/axios";

type FeedRow = Record<string, unknown>;

function displayValue(value: unknown): string {
  if (value == null || value === "") return "—";
  if (typeof value === "boolean") return value ? "Yes" : "No";
  if (typeof value === "string" && /^\d{4}-\d{2}-\d{2}T/.test(value)) return new Date(value).toLocaleString();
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
      const response=await api.get<FeedRow[]|FeedRow>(endpoint);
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
      {loading && <div role="status" aria-busy="true" className="app-dashboard__data-status">Loading {title.toLowerCase()}…</div>}
      {!loading && error && (
        <div role="alert" className="app-dashboard__data-status">
          <p>{error}</p>
          {!denied && !notAssigned && <Button size="sm" variant="secondary" onClick={()=>void load()}>Retry</Button>}
        </div>
      )}
      {!loading && !error && rows.length===0 && (
        <div className="app-dashboard__data-status" role="status">
          <strong>{emptyTitle}</strong><p>{emptyMessage}</p>
        </div>
      )}
      {!loading && !error && rows.length>0 && (
        <ul className="app-dashboard__feed-list">
          {rows.map((row,index)=>{
            const titleText=displayValue(row.title ?? row.examName ?? row.exam_name ?? row.subjectName ?? row.subject_name ?? row.class_or_program ?? row.sectionName ?? row.receiptLabel ?? row.receipt_label ?? (row.installment_no ? "Installment " + row.installment_no : row.attendance_percentage != null ? "Attendance summary" : row.remainingDays != null ? "Leave balance" : "Portal item"));
            const detail=Object.entries(row).filter(([key,value])=>!/(?:_id|Id|_key|Key)$/i.test(key) && key.toLowerCase()!=="id" && value!=null && !["title","examName","subjectName","sectionName","receiptLabel","receipt_label"].includes(key)).slice(0,3);
            return <li key={String(row.item_key ?? row.slot_key ?? index)}><strong>{titleText}</strong>{detail.length>0 && <span>{detail.map(([key,value])=>key.replace(/([A-Z])/g," $1").replace(/_/g," ")+": "+displayValue(value)).join(" · ")}</span>}{actionHref && (!actionHrefField || row[actionHrefField] != null) && <Link className="app-action-tile" to={actionHrefField ? `${actionHref}${actionQueryParam ? `?${actionQueryParam}=${encodeURIComponent(String(row[actionHrefField]))}` : ""}` : actionHref}>{actionLabel ?? "Open"}</Link>}</li>;
          })}
        </ul>
      )}
    </Panel>
  );
}
