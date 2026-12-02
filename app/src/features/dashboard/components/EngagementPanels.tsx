import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { Button, PageHeader, Panel } from "../../../design-system/components";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";

type Badge = { code: string; earnedOn: string; reason: string };
type Streak = { current: string; currentDays: number; bestDays: number };
type StudentView = {
  attendance: Streak;
  homework: Streak;
  library: Streak;
  weeklyGoal: { progress: number; target: number };
  classProgress: { attendancePercent: number; targetPercent: number | null };
  badges: Badge[];
};
type TeacherView = {
  marking: Streak;
  allHomeworkCheckedThisWeek: boolean;
  classesTakenThisWeek: number;
  homeworkCheckedThisWeek: number;
  homeworkSubmittedThisWeek: number;
  classSectionRef?: string | null;
  classGoalPercent?: number | null;
  badges: Badge[];
};
type ClassSummary = {
  institutionLabel: string;
  classOrProgram: string;
  sectionOrSemester: string;
  progressPercent: number;
  targetPercent: number | null;
  sectionRef?: string | null;
  programRef?: string | null;
  semesterRef?: string | null;
};
type LeadershipView = {
  activeAttendanceStreakPercent: number;
  homeworkOnTimeRateThisWeek: number;
  badgesEarnedThisWeek: number;
  teachersOnMarkingStreak: number;
  classes: ClassSummary[];
};

function message(error: unknown) {
  const status = (error as { response?: { status?: number } })?.response?.status;
  return {
    denied: status === 401 || status === 403,
    text: status === 401 || status === 403
      ? "Your account does not have access to this information. Contact your institution Admin if you need access."
      : "This information could not be loaded. Check your connection and try again.",
  };
}
function titleFor(code: string) {
  return code.toLowerCase().split("_").map((part) => part.charAt(0).toUpperCase() + part.slice(1)).join(" ");
}
function ProgressBar({ value, label }: { value: number; label: string }) {
  const percent = Math.max(0, Math.min(100, Number(value) || 0));
  return <div className="app-engagement__progress">
    <div className="app-engagement__progress-label"><span>{label}</span><strong>{percent.toFixed(0)}%</strong></div>
    <div className="app-engagement__track" role="progressbar" aria-label={label} aria-valuemin={0} aria-valuemax={100} aria-valuenow={percent}>
      <span style={{ width: percent + "%" }} />
    </div>
  </div>;
}
function GoalRing({ progress, target }: { progress: number; target: number }) {
  const safeTarget = Math.max(1, target);
  const ratio = Math.max(0, Math.min(1, progress / safeTarget));
  const offset = 264 - 264 * ratio;
  return <div className="app-engagement__ring-wrap">
    <svg className="app-engagement__ring" viewBox="0 0 100 100" role="progressbar"
      aria-label="Weekly goal" aria-valuemin={0} aria-valuemax={safeTarget}
      aria-valuenow={Math.min(progress,safeTarget)} aria-valuetext={`${progress} of ${safeTarget} days`}>
      <circle cx="50" cy="50" r="42" className="app-engagement__ring-track" />
      <circle cx="50" cy="50" r="42" className="app-engagement__ring-value" strokeDasharray="264" strokeDashoffset={offset} />
    </svg>
    <div className="app-engagement__ring-copy"><strong>{progress}/{safeTarget}</strong><span>days this week</span></div>
  </div>;
}
function BadgeList({ badges }: { badges: Badge[] }) {
  if (!badges.length) return <p className="app-engagement__muted">Your first badge is waiting. Keep showing up and your progress will add up.</p>;
  return <ul className="app-engagement__badges">
    {badges.slice(0, 6).map((badge) => <li key={badge.code}>
      <span className="app-engagement__badge-mark" aria-hidden="true">★</span>
      <span><strong>{titleFor(badge.code)}</strong><small>{badge.reason} · {new Date(badge.earnedOn).toLocaleDateString()}</small></span>
    </li>)}
  </ul>;
}

export function EngagementStudentPanel({ endpoint, title = "Your streaks and badges" }: { endpoint: string; title?: string }) {
  const [data, setData] = useState<StudentView | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [denied, setDenied] = useState(false);
  const [disabled, setDisabled] = useState(false);
  const [version, setVersion] = useState(0);
  const load = useCallback(async () => {
    setLoading(true); setError(null); setDenied(false); setDisabled(false);
    try {
      const response = await api.get<StudentView>(endpoint);
      if (response.status === 204 || !response.data || Array.isArray(response.data)) { setDisabled(true); setData(null); }
      else setData(response.data);
    } catch (cause) { const state = message(cause); setDenied(state.denied); setError(state.text); }
    finally { setLoading(false); }
  }, [endpoint, version]);
  useEffect(() => { void load(); }, [load]);
  if (disabled) return null;
  const empty = data && data.attendance.currentDays === 0 && data.homework.currentDays === 0
    && data.library.currentDays === 0 && data.badges.length === 0;
  return <Panel title={title} description="SMALL STEPS, STEADY PROGRESS · JUST YOUR OWN ACTIVITY">
    {loading && <div className="app-dashboard__data-status" role="status" aria-busy="true">Loading your progress…</div>}
    {!loading && error && <div className="app-dashboard__data-status" role="alert"><p>{error}</p>{!denied && <Button size="sm" variant="secondary" onClick={() => setVersion((v) => v + 1)}>Retry</Button>}</div>}
    {!loading && !error && data && empty && <div className="app-dashboard__data-status" role="status">
      <strong>Start your first streak today</strong>
      <p>Every positive step counts. Your progress will appear here as your school records are updated.</p>
      <div className="app-engagement__lower">
        <div><h3>Your weekly goal</h3>{data.weeklyGoal.target>0
          ? <GoalRing progress={data.weeklyGoal.progress} target={data.weeklyGoal.target} />
          : <p className="app-engagement__muted">No scheduled attendance days this week.</p>}</div>
        <div><h3>Class monthly goal</h3><p className="app-engagement__muted">Shared progress for your class</p><ProgressBar value={data.classProgress.attendancePercent} label={data.classProgress.targetPercent == null ? "Attendance · class goal not set" : `Attendance · target ${data.classProgress.targetPercent}%`} /></div>
      </div>
    </div>}
    {!loading && !error && data && !empty && <>
      <div className="app-engagement__grid">
        {[
          ["Attendance", data.attendance],
          ["On-time homework", data.homework],
          ["Library returns", data.library],
        ].map(([label, streak]) => {
          const item = streak as Streak;
          return <article className="app-engagement__stat" key={label as string}>
            <span>{label as string}</span><strong>{item.currentDays} day{item.currentDays === 1 ? "" : "s"}</strong>
            <small>Best: {item.bestDays} day{item.bestDays === 1 ? "" : "s"}</small>
          </article>;
        })}
      </div>
      <div className="app-engagement__lower">
        <div><h3>Your weekly goal</h3><p className="app-engagement__muted">A little progress each week adds up.</p>
          {data.weeklyGoal.target>0 ? <GoalRing progress={data.weeklyGoal.progress} target={data.weeklyGoal.target} />
            : <p className="app-engagement__muted">No scheduled attendance days this week.</p>}</div>
        <div><h3>Class monthly goal</h3><p className="app-engagement__muted">Shared progress for your class</p><ProgressBar value={data.classProgress.attendancePercent} label={data.classProgress.targetPercent == null ? "Attendance · class goal not set" : `Attendance · target ${data.classProgress.targetPercent}%`} /></div>
      </div>
      <div className="app-engagement__badge-section"><h3>Badges earned</h3><BadgeList badges={data.badges} /></div>
    </>}
  </Panel>;
}

export function EngagementClassGoalEditor({ tenantId, sectionRef, programRef, semesterRef, targetPercent }: {
  tenantId: string; sectionRef?: string | null; programRef?: string | null;
  semesterRef?: string | null; targetPercent: number | null;
}) {
  const [value, setValue] = useState(targetPercent == null ? "" : String(targetPercent));
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const save = async () => {
    setSaving(true); setSaved(false); setError(null);
    try {
      const now = new Date();
      const month = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-01`;
      const goalPath = sectionRef
        ? `/api/tenants/${tenantId}/engagement/sections/${sectionRef}/goal`
        : `/api/tenants/${tenantId}/engagement/programs/${programRef}/semesters/${semesterRef}/goal`;
      await api.put(goalPath, { targetPercent: Number(value), month });
      setSaved(true);
    } catch (cause) { setError(message(cause).text); }
    finally { setSaving(false); }
  };
  return <div className="app-engagement__goal-editor">
    <label>Monthly attendance goal (%)
      <input type="number" min="0" max="100" step="1" placeholder="e.g. 90" value={value} onChange={(event) => setValue(event.target.value)} />
    </label>
    <Button size="sm" variant="secondary" disabled={saving || !value.trim() || !Number.isFinite(Number(value)) || Number(value) < 0 || Number(value) > 100} onClick={() => void save()}>
      {saving ? "Saving…" : "Save class goal"}
    </Button>
    {saved && <span role="status">Class goal saved.</span>}
    {error && <span role="alert">{error}</span>}
  </div>;
}

export function EngagementTeacherPanel({ tenantId, endpoint }: { tenantId: string; endpoint: string }) {
  const [data, setData] = useState<TeacherView | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [denied, setDenied] = useState(false);
  const [disabled, setDisabled] = useState(false);
  const [version, setVersion] = useState(0);
  const load = useCallback(async () => {
    setLoading(true); setError(null); setDenied(false); setDisabled(false);
    try {
      const response = await api.get<TeacherView>(endpoint);
      if (response.status === 204 || !response.data || Array.isArray(response.data)) { setDisabled(true); setData(null); }
      else setData(response.data);
    } catch (cause) { const state = message(cause); setDenied(state.denied); setError(state.text); }
    finally { setLoading(false); }
  }, [endpoint, version]);
  useEffect(() => { void load(); }, [load]);
  // The streak is a bonus: when it cannot load, stay quiet instead of showing an error card at the top.
  if (disabled || (error && !denied)) return null;
  return <Panel title="Your teaching streak" description="CONSISTENT ATTENDANCE MARKING AND HOMEWORK REVIEW">
    {loading && <div className="app-dashboard__data-status" role="status" aria-busy="true">Loading your progress…</div>}
    {!loading && error && <div className="app-dashboard__data-status" role="alert"><p>{error}</p>{!denied && <Button size="sm" variant="secondary" onClick={() => setVersion((v) => v + 1)}>Retry</Button>}</div>}
    {!loading && !error && data && data.marking.currentDays===0 && data.classesTakenThisWeek===0
      && data.homeworkCheckedThisWeek===0 && data.homeworkSubmittedThisWeek===0 && data.badges.length===0 && <div className="app-dashboard__data-status" role="status">
        <strong>Your first teaching streak starts with the next attendance session.</strong>
        <p>Small, consistent steps make a difference. Your weekly wrap-up will appear here as records are updated.</p>
        {data.classSectionRef && <EngagementClassGoalEditor tenantId={tenantId} sectionRef={data.classSectionRef} targetPercent={data.classGoalPercent ?? null} />}
      </div>}
    {!loading && !error && data && (data.marking.currentDays>0 || data.classesTakenThisWeek>0
      || data.homeworkCheckedThisWeek>0 || data.homeworkSubmittedThisWeek>0 || data.badges.length>0) && <>
      <div className="app-engagement__grid">
        <article className="app-engagement__stat"><span>On-time marking streak</span><strong>{data.marking.currentDays} day{data.marking.currentDays === 1 ? "" : "s"}</strong><small>Best: {data.marking.bestDays} days</small></article>
        <article className="app-engagement__stat"><span>Classes taken this week</span><strong>{data.classesTakenThisWeek}</strong><small>From recorded attendance sessions</small></article>
        <article className="app-engagement__stat"><span>Homework checked this week</span><strong>{data.homeworkCheckedThisWeek}</strong><small>{data.homeworkSubmittedThisWeek} submissions in your homework this week</small></article>
      </div>
      <p className="app-engagement__teacher-note">{data.allHomeworkCheckedThisWeek ? "Lovely work — all submitted homework is checked this week." : "A steady rhythm makes a difference. Keep going at a pace that works."}</p>
      {data.classSectionRef && <EngagementClassGoalEditor tenantId={tenantId} sectionRef={data.classSectionRef} targetPercent={data.classGoalPercent ?? null} />}
      <div className="app-engagement__badge-section"><h3>Badges earned</h3><BadgeList badges={data.badges} /></div>
    </>}
  </Panel>;
}

export function EngagementLeadershipPanel({ tenantId }: { tenantId: string }) {
  const [data, setData] = useState<LeadershipView | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [denied, setDenied] = useState(false);
  const [disabled, setDisabled] = useState(false);
  const [version, setVersion] = useState(0);
  const load = useCallback(async () => {
    setLoading(true); setError(null); setDenied(false); setDisabled(false);
    try {
      const response = await api.get<LeadershipView>(`/api/tenants/${tenantId}/engagement/overview`);
      if (response.status === 204 || !response.data || Array.isArray(response.data)) { setDisabled(true); setData(null); }
      else setData(response.data);
    } catch (cause) { const state = message(cause); setDenied(state.denied); setError(state.text); }
    finally { setLoading(false); }
  }, [tenantId, version]);
  useEffect(() => { void load(); }, [load]);
  if (disabled) return null;
  return <Panel title="School-wide engagement" description="INSTITUTION TOTALS ONLY · NO INDIVIDUAL STUDENT OR STAFF DATA"
    action={<Link to="/engagement" className="app-action-tile">View details</Link>}>
    {loading && <div className="app-dashboard__data-status" role="status" aria-busy="true">Loading school-wide progress…</div>}
    {!loading && error && <div className="app-dashboard__data-status" role="alert"><p>{error}</p>{!denied && <Button size="sm" variant="secondary" onClick={() => setVersion((v) => v + 1)}>Retry</Button>}</div>}
    {!loading && !error && data && data.classes.length===0 && data.badgesEarnedThisWeek===0
      && data.activeAttendanceStreakPercent===0 && data.homeworkOnTimeRateThisWeek===0
      && data.teachersOnMarkingStreak===0 && <p className="app-engagement__muted">School-wide progress will appear as daily records become available.</p>}
    {!loading && !error && data && (data.classes.length>0 || data.badgesEarnedThisWeek>0
      || data.activeAttendanceStreakPercent>0 || data.homeworkOnTimeRateThisWeek>0
      || data.teachersOnMarkingStreak>0) && <div className="app-engagement__grid app-engagement__grid--leadership">
      <article className="app-engagement__stat"><span>Students with an active attendance streak</span><strong>{data.activeAttendanceStreakPercent.toFixed(1)}%</strong></article>
      <article className="app-engagement__stat"><span>Homework on-time rate this week</span><strong>{data.homeworkOnTimeRateThisWeek.toFixed(1)}%</strong></article>
      <article className="app-engagement__stat"><span>Badges earned this week</span><strong>{data.badgesEarnedThisWeek}</strong></article>
      <article className="app-engagement__stat"><span>Teachers on a marking streak</span><strong>{data.teachersOnMarkingStreak}</strong></article>
    </div>}
  </Panel>;
}

export function EngagementFeatureSwitch({ tenantId, institutionId }: { tenantId: string; institutionId: string }) {
  const [enabled, setEnabled] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const endpoint = `/api/tenants/${tenantId}/engagement/settings/${institutionId}`;
  const load = useCallback(async () => {
    setLoading(true); setError(null);
    try { const response = await api.get<{ enabled: boolean }>(endpoint); setEnabled(Boolean(response.data.enabled)); }
    catch (cause) { setError(message(cause).text); }
    finally { setLoading(false); }
  }, [endpoint]);
  useEffect(() => { void load(); }, [load]);
  const toggle = async () => {
    setSaving(true); setError(null);
    try { const response = await api.put<{ enabled: boolean }>(endpoint,{ enabled: !enabled }); setEnabled(Boolean(response.data.enabled)); }
    catch (cause) { setError(message(cause).text); }
    finally { setSaving(false); }
  };
  return <Panel title="Engagement settings" description="INSTITUTION FEATURE CONTROL">
    <p className="app-engagement__muted">When switched off, engagement activity is not calculated and no engagement tiles or summaries are shown for this institution.</p>
    <Button size="sm" variant={enabled ? "primary" : "secondary"} disabled={loading || saving} onClick={() => void toggle()}>
      {loading ? "Loading…" : saving ? "Saving…" : enabled ? "Turn engagement off" : "Turn engagement on"}
    </Button>
    <span className="app-engagement__switch-state" role="status">{loading ? "" : enabled ? "Engagement is on." : "Engagement is off."}</span>
    {error && <p role="alert">{error}</p>}
  </Panel>;
}

export function EngagementOverviewPage() {
  const [data,setData]=useState<LeadershipView|null>(null);
  const [loading,setLoading]=useState(true);
  const [error,setError]=useState<string|null>(null);
  const [denied,setDenied]=useState(false);
  const [disabled,setDisabled]=useState(false);
  const [version,setVersion]=useState(0);
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const allowedActions = useAppSelector((state) => state.tenantPermissions?.current?.allowedActions ?? []);
  const canManageStructure = allowedActions.includes("STRUCTURE_MANAGE");
  const load=useCallback(async()=>{
    if(!tenantId){setError("Your tenant session is unavailable. Sign in again.");setLoading(false);return;}
    setLoading(true);setError(null);setDenied(false);
    try{
      const response=await api.get<LeadershipView>(`/api/tenants/${tenantId}/engagement/overview`);
      if(response.status===204||!response.data||Array.isArray(response.data)){setDisabled(true);setData(null);}else setData(response.data);
    }catch(cause){const state=message(cause);setDenied(state.denied);setError(state.text);}
    finally{setLoading(false);}
  },[tenantId,version]);
  useEffect(()=>{void load();},[load]);
  if(disabled)return null;
  return <div className="app-page">
    <PageHeader title="School-wide engagement" description="A shared view of progress across your institution. This page shows totals and class-level progress only."/>
    {loading&&<div role="status" aria-busy="true" className="app-dashboard__data-status">Loading school-wide progress…</div>}
    {!loading&&error&&<div role="alert" className="app-dashboard__data-status"><p>{error}</p>{!denied&&<Button size="sm" variant="secondary" onClick={()=>setVersion(v=>v+1)}>Retry</Button>}</div>}
    {!loading&&!error&&data&&<>
      <div className="app-engagement__grid app-engagement__grid--leadership">
        <article className="app-engagement__stat"><span>Students with an active attendance streak</span><strong>{data.activeAttendanceStreakPercent.toFixed(1)}%</strong></article>
        <article className="app-engagement__stat"><span>Homework on-time rate this week</span><strong>{data.homeworkOnTimeRateThisWeek.toFixed(1)}%</strong></article>
        <article className="app-engagement__stat"><span>Badges earned this week</span><strong>{data.badgesEarnedThisWeek}</strong></article>
        <article className="app-engagement__stat"><span>Teachers on a marking streak</span><strong>{data.teachersOnMarkingStreak}</strong></article>
      </div>
      <Panel title="Class and section goals" description="MONTH-TO-DATE ATTENDANCE · ALPHABETICAL ORDER">
        {data.classes.length===0?<p className="app-engagement__muted">Class progress will appear when daily records are available.</p>:
          <div className="app-engagement__class-list">{data.classes.map((item)=><article key={item.sectionRef ?? `${item.programRef}-${item.semesterRef}`}>
            <div className="app-engagement__class-heading"><strong>{item.classOrProgram} · {item.sectionOrSemester}<small>{item.institutionLabel}</small></strong><span>{item.progressPercent.toFixed(1)}% {item.targetPercent == null ? "· goal not set" : `/ ${item.targetPercent.toFixed(1)}%`}</span></div>
            <ProgressBar value={item.progressPercent} label="Monthly attendance progress"/>
            {tenantId&&canManageStructure&&<EngagementClassGoalEditor tenantId={tenantId} sectionRef={item.sectionRef} programRef={item.programRef} semesterRef={item.semesterRef} targetPercent={item.targetPercent}/>}
          </article>)}</div>}
      </Panel>
    </>}
  </div>;
}
