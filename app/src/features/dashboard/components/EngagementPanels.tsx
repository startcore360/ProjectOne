import { useCallback, useEffect, useId, useState } from "react";
import { Button, ErrorState, PageHeader, Panel, SkeletonText, Switch, TextField } from "../../../design-system/components";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { engagementError, useEngagementData, type EngagementData } from "../hooks/useEngagementData";
import { ButtonLink } from "./ButtonLink";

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

/** Loading skeleton that still tells screen readers what is loading. */
function TileLoading({ text }: { text: string }) {
  return (
    <div role="status" aria-busy="true" className="app-dashboard__data-status">
      <span className="sr-only">{text}</span>
      <SkeletonText lines={3} />
    </div>
  );
}

/** Error (or no-access) state with a Retry button only when retrying can help. */
function TileError<T>({ state }: { state: EngagementData<T> }) {
  if (!state.error) return null;
  return (
    <ErrorState
      title={state.denied ? "No access" : "Could not load this"}
      message={state.error}
      action={!state.denied ? <Button size="sm" variant="secondary" onClick={state.retry}>Retry</Button> : undefined}
    />
  );
}

function StatCard({ label, value, note }: { label: string; value: string | number; note?: string }) {
  return (
    <article className="app-engagement__stat">
      <span>{label}</span>
      <strong>{value}</strong>
      {note ? <small>{note}</small> : null}
    </article>
  );
}

const days = (count: number) => `${count} day${count === 1 ? "" : "s"}`;

function ClassGoalBlock({ data }: { data: StudentView }) {
  return (
    <div>
      <h3>Class monthly goal</h3>
      <p className="app-engagement__muted">Shared progress for your class</p>
      <ProgressBar
        value={data.classProgress.attendancePercent}
        label={data.classProgress.targetPercent == null ? "Attendance · class goal not set" : `Attendance · target ${data.classProgress.targetPercent}%`}
      />
    </div>
  );
}

function WeeklyGoalBlock({ data, intro }: { data: StudentView; intro?: string }) {
  return (
    <div>
      <h3>Your weekly goal</h3>
      {intro ? <p className="app-engagement__muted">{intro}</p> : null}
      {data.weeklyGoal.target > 0
        ? <GoalRing progress={data.weeklyGoal.progress} target={data.weeklyGoal.target} />
        : <p className="app-engagement__muted">No scheduled attendance days this week.</p>}
    </div>
  );
}

export function EngagementStudentPanel({ endpoint, title = "Your streaks and badges" }: { endpoint: string; title?: string }) {
  const state = useEngagementData<StudentView>(endpoint);
  const { data, loading, error, disabled } = state;
  if (disabled) return null;
  const empty = data && data.attendance.currentDays === 0 && data.homework.currentDays === 0
    && data.library.currentDays === 0 && data.badges.length === 0;
  const streaks: Array<[string, Streak]> = data
    ? [["Attendance", data.attendance], ["On-time homework", data.homework], ["Library returns", data.library]]
    : [];
  return (
    <Panel title={title} description="Small steps, steady progress. Just your own activity.">
      {loading && <TileLoading text="Loading your progress…" />}
      {!loading && <TileError state={state} />}
      {!loading && !error && data && empty && (
        <div className="app-dashboard__data-status" role="status">
          <strong>Start your first streak today</strong>
          <p>Every positive step counts. Your progress will appear here as your school records are updated.</p>
          <div className="app-engagement__lower">
            <WeeklyGoalBlock data={data} />
            <ClassGoalBlock data={data} />
          </div>
        </div>
      )}
      {!loading && !error && data && !empty && (
        <>
          <div className="app-engagement__grid">
            {streaks.map(([label, streak]) => (
              <StatCard key={label} label={label} value={days(streak.currentDays)} note={`Best: ${days(streak.bestDays)}`} />
            ))}
          </div>
          <div className="app-engagement__lower">
            <WeeklyGoalBlock data={data} intro="A little progress each week adds up." />
            <ClassGoalBlock data={data} />
          </div>
          <div className="app-engagement__badge-section"><h3>Badges earned</h3><BadgeList badges={data.badges} /></div>
        </>
      )}
    </Panel>
  );
}

export function EngagementClassGoalEditor({ tenantId, sectionRef, programRef, semesterRef, targetPercent }: {
  tenantId: string; sectionRef?: string | null; programRef?: string | null;
  semesterRef?: string | null; targetPercent: number | null;
}) {
  const fieldId = useId();
  const [value, setValue] = useState(targetPercent == null ? "" : String(targetPercent));
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const empty = !value.trim();
  const invalid = empty || !Number.isFinite(Number(value)) || Number(value) < 0 || Number(value) > 100;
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
    } catch (cause) {
      setError(engagementError(cause).text);
    } finally {
      setSaving(false);
    }
  };
  return (
    <div className="app-engagement__goal-editor">
      <TextField
        id={`goal-${fieldId}`}
        label="Monthly attendance goal (%)"
        type="number"
        min="0"
        max="100"
        step="1"
        placeholder="e.g. 90"
        value={value}
        onChange={(event) => setValue(event.target.value)}
        hint={empty ? "Enter a goal to save it." : invalid ? "Enter a whole number from 0 to 100." : undefined}
      />
      <Button size="sm" variant="secondary" busy={saving} disabled={invalid} onClick={() => void save()}>
        {saving ? "Saving…" : "Save class goal"}
      </Button>
      {saved && <span role="status">Class goal saved.</span>}
      {error && <span role="alert">{error}</span>}
    </div>
  );
}

export function EngagementTeacherPanel({ tenantId, endpoint }: { tenantId: string; endpoint: string }) {
  const state = useEngagementData<TeacherView>(endpoint);
  const { data, loading, error, denied, disabled } = state;
  // The streak is a bonus: when it cannot load, stay quiet instead of showing an error card at the top.
  if (disabled || (error && !denied)) return null;
  const hasActivity = data && (data.marking.currentDays > 0 || data.classesTakenThisWeek > 0
    || data.homeworkCheckedThisWeek > 0 || data.homeworkSubmittedThisWeek > 0 || data.badges.length > 0);
  return (
    <Panel title="Your teaching streak" description="Consistent attendance marking and homework review">
      {loading && <TileLoading text="Loading your progress…" />}
      {!loading && <TileError state={state} />}
      {!loading && !error && data && !hasActivity && (
        <div className="app-dashboard__data-status" role="status">
          <strong>Your first teaching streak starts with the next attendance session.</strong>
          <p>Small, consistent steps make a difference. Your weekly wrap-up will appear here as records are updated.</p>
          {data.classSectionRef && <EngagementClassGoalEditor tenantId={tenantId} sectionRef={data.classSectionRef} targetPercent={data.classGoalPercent ?? null} />}
        </div>
      )}
      {!loading && !error && data && hasActivity && (
        <>
          <div className="app-engagement__grid">
            <StatCard label="On-time marking streak" value={days(data.marking.currentDays)} note={`Best: ${data.marking.bestDays} days`} />
            <StatCard label="Classes taken this week" value={data.classesTakenThisWeek} note="From recorded attendance sessions" />
            <StatCard label="Homework checked this week" value={data.homeworkCheckedThisWeek} note={`${data.homeworkSubmittedThisWeek} submissions in your homework this week`} />
          </div>
          <p className="app-engagement__teacher-note">{data.allHomeworkCheckedThisWeek ? "Lovely work — all submitted homework is checked this week." : "A steady rhythm makes a difference. Keep going at a pace that works."}</p>
          {data.classSectionRef && <EngagementClassGoalEditor tenantId={tenantId} sectionRef={data.classSectionRef} targetPercent={data.classGoalPercent ?? null} />}
          <div className="app-engagement__badge-section"><h3>Badges earned</h3><BadgeList badges={data.badges} /></div>
        </>
      )}
    </Panel>
  );
}

function LeadershipStats({ data }: { data: LeadershipView }) {
  return (
    <div className="app-engagement__grid app-engagement__grid--leadership">
      <StatCard label="Students with an active attendance streak" value={`${data.activeAttendanceStreakPercent.toFixed(1)}%`} />
      <StatCard label="Homework on-time rate this week" value={`${data.homeworkOnTimeRateThisWeek.toFixed(1)}%`} />
      <StatCard label="Badges earned this week" value={data.badgesEarnedThisWeek} />
      <StatCard label="Teachers on a marking streak" value={data.teachersOnMarkingStreak} />
    </div>
  );
}

export function EngagementLeadershipPanel({ tenantId }: { tenantId: string }) {
  const state = useEngagementData<LeadershipView>(`/api/tenants/${tenantId}/engagement/overview`);
  const { data, loading, error, disabled } = state;
  if (disabled) return null;
  const noActivity = data && data.classes.length === 0 && data.badgesEarnedThisWeek === 0
    && data.activeAttendanceStreakPercent === 0 && data.homeworkOnTimeRateThisWeek === 0
    && data.teachersOnMarkingStreak === 0;
  return (
    <Panel
      title="School-wide engagement"
      description="Institution totals only. No individual student or staff data."
      action={<ButtonLink to="/engagement">View details</ButtonLink>}
    >
      {loading && <TileLoading text="Loading school-wide progress…" />}
      {!loading && <TileError state={state} />}
      {!loading && !error && data && noActivity && <p className="app-engagement__muted">School-wide progress will appear as daily records become available.</p>}
      {!loading && !error && data && !noActivity && <LeadershipStats data={data} />}
    </Panel>
  );
}

export function EngagementFeatureSwitch({ tenantId, institutionId }: { tenantId: string; institutionId: string }) {
  const [enabled, setEnabled] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const endpoint = `/api/tenants/${tenantId}/engagement/settings/${institutionId}`;
  const load = useCallback(async () => {
    setLoading(true); setError(null);
    try {
      const response = await api.get<{ enabled: boolean }>(endpoint);
      setEnabled(Boolean(response.data.enabled));
    } catch (cause) {
      setError(engagementError(cause).text);
    } finally {
      setLoading(false);
    }
  }, [endpoint]);
  useEffect(() => { void load(); }, [load]);
  const toggle = async (next: boolean) => {
    setSaving(true); setError(null);
    try {
      const response = await api.put<{ enabled: boolean }>(endpoint, { enabled: next });
      setEnabled(Boolean(response.data.enabled));
    } catch (cause) {
      setError(engagementError(cause).text);
    } finally {
      setSaving(false);
    }
  };
  return (
    <Panel title="Engagement settings" description="Turn the engagement feature on or off for this institution">
      <p className="app-engagement__muted">When switched off, engagement activity is not calculated and no engagement tiles or summaries are shown for this institution.</p>
      <Switch
        id={`engagement-switch-${institutionId}`}
        label="Engagement for this institution"
        hint={loading ? "Loading the current setting…" : enabled ? "Engagement is on." : "Engagement is off."}
        checked={enabled}
        busy={loading || saving}
        onChange={(next) => void toggle(next)}
      />
      {error && <p role="alert">{error}</p>}
    </Panel>
  );
}

export function EngagementOverviewPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const allowedActions = useAppSelector((state) => state.tenantPermissions?.current?.allowedActions ?? []);
  const canManageStructure = allowedActions.includes("STRUCTURE_MANAGE");
  const state = useEngagementData<LeadershipView>(tenantId ? `/api/tenants/${tenantId}/engagement/overview` : null);
  const { data, loading, error, disabled } = state;
  if (disabled) return null;
  return (
    <div className="app-page">
      <PageHeader title="School-wide engagement" description="A shared view of progress across your institution. This page shows totals and class-level progress only." />
      {!tenantId && <ErrorState title="Not signed in" message="Your tenant session is unavailable. Sign in again." />}
      {tenantId && loading && <TileLoading text="Loading school-wide progress…" />}
      {tenantId && !loading && <TileError state={state} />}
      {!loading && !error && data && (
        <>
          <LeadershipStats data={data} />
          <Panel title="Class and section goals" description="Month-to-date attendance, in alphabetical order">
            {data.classes.length === 0
              ? <p className="app-engagement__muted">Class progress will appear when daily records are available.</p>
              : (
                <div className="app-engagement__class-list">
                  {data.classes.map((item) => (
                    <article key={item.sectionRef ?? `${item.programRef}-${item.semesterRef}`}>
                      <div className="app-engagement__class-heading">
                        <strong>{item.classOrProgram} · {item.sectionOrSemester}<small>{item.institutionLabel}</small></strong>
                        <span>{item.progressPercent.toFixed(1)}% {item.targetPercent == null ? "· goal not set" : `/ ${item.targetPercent.toFixed(1)}%`}</span>
                      </div>
                      <ProgressBar value={item.progressPercent} label="Monthly attendance progress" />
                      {canManageStructure && <EngagementClassGoalEditor tenantId={tenantId} sectionRef={item.sectionRef} programRef={item.programRef} semesterRef={item.semesterRef} targetPercent={item.targetPercent} />}
                    </article>
                  ))}
                </div>
              )}
          </Panel>
        </>
      )}
    </div>
  );
}
