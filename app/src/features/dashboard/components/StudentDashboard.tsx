import { useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { Icon } from "../../../components/ui/Icon";
import { ErrorState, SkeletonText } from "../../../design-system/components";
import { TENANT_ROUTE_ACTIONS } from "../../../routes/tenantRouteActions";
import { formatDay, formatTime, getLocalDateString } from "../../../utils/dateUtils";
import { renderGreeting } from "../../../utils/greeting";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { useEngagementData } from "../hooks/useEngagementData";
import { useStudentFeed, type StudentFeed } from "../hooks/useStudentFeed";
import { ButtonLink } from "./ButtonLink";
import { ClassTimeline } from "./ClassTimeline";
import { EngagementStudentPanel } from "./EngagementPanels";
import { ExamHallTicketPanel, type ExamListPaper } from "./ExamHallTicketPanel";
import { HomeworkList, type HomeworkItem } from "./HomeworkList";
import { StudyMaterialList, SyllabusList } from "./LearningViews";
import { FamilyRiskView } from "../../risk/components/FamilyRiskView";
import { DashboardHero, DashboardShell, DashColumns, KpiRow, ShortcutGrid, WorkList, type DashboardHeroProps, type DashCard, type Shortcut, type WorkItem } from "./kit";
import { PublishedResultsFeed, type PublishedResult } from "./PublishedResultsFeed";
import { isStillDue, localDay, splitHomework, timeClasses, whenLabel, type ClassSlot, type TimedClass } from "./studentDay";
import "./studentDashboard.css";

export interface StudentDashboardProps {
  name: string;
  tenantId: string;
  roleCode?: string | null;
}

type AttendanceSummary = { present_sessions?: number | null; attendance_percentage?: number | string | null };
type FeeInstalment = { item_key?: string; billed_amount?: number | string | null; due_date?: string | null };
type CalendarFeed = { items?: { kind: string; title: string; startDate: string; endDate: string }[] };
type StudentNotice = { noticeId: string; title: string; publishedAt?: string | null; institutionId?: string | null };

const HOMEWORK_PAGE = "/student/portal?view=homework";
const CLOCK_TICK_MS = 30_000;
const HOMEWORK_ROWS = 5;
const CARD_COUNT = 4;
const CALENDAR_DAYS = 60;

const rows = <T,>(feed: StudentFeed<T[]>): T[] => (Array.isArray(feed.data) ? feed.data : []);
const things = (count: number) => `${count} thing${count === 1 ? "" : "s"}`;
const capital = (text: string) => text.charAt(0).toUpperCase() + text.slice(1);
const rupees = (amount: number) => `₹${amount.toLocaleString("en-IN", { maximumFractionDigits: 2 })}`;
const cardStatus = (feed: StudentFeed<unknown>): DashCard["status"] =>
  feed.status === "loading" ? "loading" : feed.status === "error" ? "error" : "ready";

/** Re-reads the clock so "Now" and "Next up" stay right while the page is open. */
function useClock(): Date {
  const [now, setNow] = useState(() => new Date());
  useEffect(() => {
    const timer = window.setInterval(() => setNow(new Date()), CLOCK_TICK_MS);
    return () => window.clearInterval(timer);
  }, []);
  return now;
}

/** One true message. It never says "all caught up" when something could not be read. */
function heroMessage({ timetable, homework, classes, due, now, teacher }: {
  timetable: StudentFeed<ClassSlot[]>; homework: StudentFeed<HomeworkItem[]>; classes: TimedClass[]; due: HomeworkItem[]; now: Date; teacher: string;
}): DashboardHeroProps {
  const today = due.filter((item) => whenLabel(localDay(item.due_at), now) === "today").length;
  const toHomework = due.length > 0 ? { to: HOMEWORK_PAGE, action: "See homework" } : {};
  const homeworkLine = today > 0 ? ` ${things(today)} due today.` : "";
  const current = classes.find((slot) => slot.state === "now");
  const next = classes.find((slot) => slot.state === "next");
  if (current) {
    const after = next ? ` ${next.subject_name ?? "Another class"} is next.` : "";
    const until = current.end_time ? `Until ${formatTime(current.end_time)}.` : "In class now.";
    return { kicker: "Happening now", title: `${current.subject_name ?? "Your class"} is on now`, text: `${until}${after}${homeworkLine}`, ...toHomework };
  }
  if (next) {
    return { kicker: "Next up", title: `${next.subject_name ?? "Your next class"} at ${formatTime(next.start_time)}`, text: `Your next class today.${homeworkLine}`, ...toHomework };
  }
  if (timetable.status === "loading" || homework.status === "loading") {
    return { kicker: "Today", title: "Getting your day ready", text: "This takes a moment." };
  }
  if (due.length > 0) {
    const first = due[0];
    return {
      kicker: "Homework", title: today > 0 ? `${things(today)} due today` : `${things(due.length)} coming up`,
      text: `First: ${first.title}, due ${whenLabel(localDay(first.due_at), now)}.`, ...toHomework,
    };
  }
  if (timetable.status === "ready" && homework.status === "ready") {
    return { kicker: "Today", title: "You’re all caught up", text: classes.length > 0 ? "Classes are done for today and no homework is due." : "No classes today and no homework is due." };
  }
  if (timetable.status === "error" || homework.status === "error") {
    return { kicker: "Today", title: "Part of your day did not load", text: "Use Try again below, or refresh the page." };
  }
  if (timetable.status === "ready" || homework.status === "ready") {
    return { kicker: "Today", title: "Here’s your day", text: homework.status === "ready" ? "No homework is due right now." : classes.length > 0 ? "Classes are done for today." : "No classes today." };
  }
  return { kicker: "Today", title: "Your page is not ready yet", text: `Ask your ${teacher} or the office to check your student account.` };
}

/**
 * Cards that take the place of a figure this student may not see, so there are always four (user decision 25 Dec 2026).
 * The last four are open to every signed-in student, so four cards are possible even when all school records are closed.
 */
function fillerCards({ timetable, classes, results, unread, notices, noticeCount, calendar, now }: {
  timetable: StudentFeed<ClassSlot[]>; classes: TimedClass[]; results: StudentFeed<PublishedResult[]>; unread: StudentFeed<{ unreadCount?: number }>;
  notices: StudentFeed<StudentNotice[]>; noticeCount: number; calendar: StudentFeed<CalendarFeed>; now: Date;
}): DashCard[] {
  const openStatus = (feed: StudentFeed<unknown>): DashCard["status"] => (feed.status === "ready" || feed.status === "loading" ? feed.status : "error");
  const cards: DashCard[] = [];
  if (timetable.status !== "denied") {
    const left = classes.filter((slot) => slot.state === "next" || slot.state === "later").length;
    cards.push({ key: "classes", label: "Classes today", icon: "clock", value: classes.length, status: cardStatus(timetable), onRetry: timetable.retry, context: classes.length === 0 ? "No classes today" : left > 0 ? `${left} still to come` : "None left to start" });
  }
  if (results.status !== "denied") cards.push({ key: "results", label: "Published results", icon: "file-text", value: rows(results).length, status: cardStatus(results), onRetry: results.retry, context: "Ready for you to read" });
  const unreadCount = unread.data?.unreadCount ?? 0;
  cards.push({ key: "unread", label: "Unread notifications", icon: "bell", value: unreadCount, to: "/self-service", status: openStatus(unread), onRetry: unread.retry, context: unreadCount === 0 ? "You’re all caught up" : "Messages for you" });
  cards.push({ key: "notices", label: "Notices for you", icon: "file-text", value: noticeCount, status: openStatus(notices), onRetry: notices.retry, context: noticeCount === 0 ? "No notices yet" : "From your institution" });
  for (const [key, label, icon, kind] of [["holidays", "Holidays coming up", "sun", "HOLIDAY"], ["events", "Events coming up", "calendar", "EVENT"]] as const) {
    const items = (calendar.data?.items ?? []).filter((item) => item.kind === kind).sort((a, b) => a.startDate.localeCompare(b.startDate));
    cards.push({ key, label, icon, value: items.length, to: "/calendar", status: openStatus(calendar), onRetry: calendar.retry, context: items[0] ? `${items[0].title}, ${whenLabel(localDay(items[0].startDate), now)}` : `None in the next ${CALENDAR_DAYS} days` });
  }
  return cards;
}

/** Latest published result. Only published marks reach this feed. */
function latestResultCard(results: StudentFeed<PublishedResult[]>): DashCard {
  const to = "/student/portal?view=results";
  const latest = [...rows(results)].sort((a, b) => String(b.published_at ?? "").localeCompare(String(a.published_at ?? "")))[0];
  const percent = latest?.percentage == null || latest.percentage === "" ? null : Number(latest.percentage);
  const value = percent != null && Number.isFinite(percent) ? `${Math.round(percent * 10) / 10}%` : latest?.grade_letter ? latest.grade_letter : latest ? "Published" : "—";
  return { key: "result", to: latest ? to : undefined, label: "Latest result", icon: "chart", value, context: latest ? latest.exam_name ?? "Published result" : "No results published yet", status: cardStatus(results), onRetry: results.retry };
}

function StudentOverview({ name, tenantId, roleCode }: StudentDashboardProps) {
  const { can, canAny, loading: accessLoading, error: accessError, permissions } = useTenantAccess();
  const allowed = (action: string) => !accessLoading && !accessError && can(action);
  const now = useClock();
  const [refreshKey, setRefreshKey] = useState(0);
  const college = roleCode === "STUDENT_COLLEGE";
  const group = college ? "program and semester" : "class and section";
  const teacher = college ? "Faculty" : "Class Teacher";

  const base = tenantId ? `/api/tenants/${tenantId}/portal/student` : null;
  const at = (path: string) => (base ? `${base}/${path}` : null);
  const timetable = useStudentFeed<ClassSlot[]>(at("timetable"), refreshKey);
  const homework = useStudentFeed<HomeworkItem[]>(at("homework/list"), refreshKey);
  const attendance = useStudentFeed<AttendanceSummary>(at("attendance"), refreshKey);
  const exams = useStudentFeed<ExamListPaper[]>(at("exams"), refreshKey);
  const results = useStudentFeed<PublishedResult[]>(at("results"), refreshKey);
  // Fees are asked for only when the account may see its own fees.
  const showFees = allowed("FEE_VIEW_OWN");
  const fees = useStudentFeed<FeeInstalment[]>(showFees ? at("fees") : null, refreshKey);
  // The self-service list is open to every signed-in student and already limited to their audience. The notice
  // board list behind NoticesPanel needs SELF_SERVICE_VIEW, which student roles do not hold.
  const notices = useStudentFeed<StudentNotice[]>(tenantId ? `/api/tenants/${tenantId}/notices` : null, refreshKey);
  const unread = useStudentFeed<{ unreadCount?: number }>(tenantId ? `/api/tenants/${tenantId}/me/notifications/summary` : null, refreshKey);
  // Read only when the student's own school records cannot fill four cards.
  const ownInstitution = permissions?.institutionId;
  const openRecords = [timetable, homework, attendance, exams, results, fees].filter((feed) => feed.status !== "denied").length;
  const lastDay = new Date(now.getFullYear(), now.getMonth(), now.getDate() + CALENDAR_DAYS);
  const calendar = useStudentFeed<CalendarFeed>(tenantId && ownInstitution && openRecords < CARD_COUNT
    ? `/api/tenants/${tenantId}/calendar-feed?institutionId=${encodeURIComponent(ownInstitution)}&from=${getLocalDateString(now)}&to=${getLocalDateString(lastDay)}` : null, refreshKey);
  const engagementEndpoint = `/api/tenants/${tenantId}/engagement/student`;
  const engagement = useEngagementData<{ attendance?: { currentDays?: number } }>(tenantId ? engagementEndpoint : null);

  const classes = timeClasses(rows(timetable), now);
  const split = splitHomework(rows(homework), now);
  const due = split.due.filter(isStillDue);
  const past = split.past.filter(isStillDue);
  const dueToday = due.filter((item) => whenLabel(localDay(item.due_at), now) === "today").length;
  const canPay = allowed("FEE_PAY_ONLINE");

  const cards: DashCard[] = [];
  if (homework.status !== "denied") cards.push({
    key: "homework", label: "Homework due", icon: "book", value: due.length, to: HOMEWORK_PAGE, status: cardStatus(homework), onRetry: homework.retry,
    context: due.length === 0 ? "Nothing due right now" : dueToday > 0 ? `${things(dueToday)} due today` : `Next one due ${whenLabel(localDay(due[0].due_at), now)}`,
  });
  if (attendance.status !== "denied") {
    const raw = attendance.data?.attendance_percentage;
    const percent = raw == null || raw === "" ? null : Math.round(Number(raw));
    cards.push({
      key: "attendance", label: "Attendance", icon: "check-circle", value: percent == null ? "—" : `${percent}%`, status: cardStatus(attendance), onRetry: attendance.retry,
      context: percent == null ? "Not marked yet" : `Present ${attendance.data?.present_sessions ?? 0} time${attendance.data?.present_sessions === 1 ? "" : "s"} so far`,
      progress: percent == null ? undefined : [percent, 100, "Attendance so far"],
    });
  }
  if (exams.status !== "denied") {
    // No dates set yet reads as "No exam dates yet". A failure says so and offers a retry, so an outage is never shown as "no exams".
    const paper = rows(exams)[0];
    const day = localDay(paper?.exam_date);
    cards.push({
      key: "exam", label: "Next exam", icon: "calendar", status: cardStatus(exams), onRetry: exams.retry,
      value: day ? capital(whenLabel(day, now)) : "—",
      context: day ? [paper.subject_name ?? paper.exam_name, formatDay(day), paper.start_time ? formatTime(paper.start_time) : null].filter(Boolean).join(" · ") : "No exam dates yet",
    });
  }
  if (showFees && fees.status !== "denied") {
    const unpaid = rows(fees);
    const total = unpaid.reduce((sum, item) => sum + Number(item.billed_amount ?? 0), 0);
    const first = unpaid[0];
    cards.push({
      key: "fees", label: "Fees due", icon: "wallet", value: rupees(total), status: cardStatus(fees), onRetry: fees.retry,
      context: first ? `Due ${formatDay(localDay(first.due_date))}${canPay ? " · Pay fees" : ""}` : "No fees due",
      to: canPay && first ? `/student/payments${first.item_key ? `?instalment=${encodeURIComponent(first.item_key)}` : ""}` : undefined,
    });
  }
  if (results.status !== "denied") cards.push(latestResultCard(results));
  const ownNotices = rows(notices).filter((notice) => !notice.institutionId || !ownInstitution || notice.institutionId === ownInstitution);
  cards.push(...fillerCards({ timetable, classes, results, unread, notices, noticeCount: ownNotices.length, calendar, now }));
  const cardsLoading = accessLoading || (Boolean(tenantId) && [homework, attendance, exams, results].every((feed) => feed.status === "loading"));

  const homeworkItems: WorkItem[] = [
    ...due.map((item): WorkItem => ({
      key: item.assignment_id, icon: "book", tone: "info", title: item.title,
      detail: [item.subject_name, `Due ${whenLabel(localDay(item.due_at), now)}`].filter(Boolean).join(" · "),
    })),
    ...past.map((item): WorkItem => ({
      key: item.assignment_id, icon: "clock", title: item.title,
      detail: [item.subject_name, `Past due date (${formatDay(localDay(item.due_at))})`].filter(Boolean).join(" · "),
    })),
  ].slice(0, HOMEWORK_ROWS);

  const canOpenNotices = !accessLoading && !accessError && canAny(TENANT_ROUTE_ACTIONS.notices);
  const noticeItems = ownNotices
    .slice(0, 3)
    .map((notice): WorkItem => ({
      key: notice.noticeId, icon: "bell", title: notice.title, detail: notice.publishedAt ? formatDay(notice.publishedAt) : undefined,
      ...(canOpenNotices ? { to: "/notices", action: "Read" } : {}),
    }));

  const shortcuts: Shortcut[] = [];
  if (allowed("ASSIGNMENT_VIEW_OWN")) shortcuts.push({ label: "Homework", description: "Everything set for you", to: HOMEWORK_PAGE });
  if (allowed("STUDY_MATERIAL_VIEW")) shortcuts.push({ label: "Study material", description: "Notes and files from your teachers", to: "/student/portal?view=materials" });
  if (allowed("SYLLABUS_VIEW")) shortcuts.push({ label: "Syllabus", description: "What you will study", to: "/student/portal?view=syllabus" });
  if (allowed("TIMETABLE_VIEW")) shortcuts.push({ label: "Timetable", description: "See your whole week", to: "/academic/timetable" });
  if (allowed("BOOK_SEARCH_RESERVE")) shortcuts.push({ label: "Library", description: "Find and reserve a book", to: "/library" });
  if (canPay) shortcuts.push({ label: "Pay fees", description: "Pay online and get receipts", to: "/student/payments" });
  if (allowed("STUDENT_LEAVE_APPLY")) shortcuts.push({ label: "Medical exemption", description: "Tell us about time off sick", to: "/student/medical-exemptions" });
  if (allowed("CERTIFICATE_REQUEST")) shortcuts.push({ label: "Certificates", description: "Ask for an official letter", to: "/documents/certificates" });
  shortcuts.push({ label: "My profile", description: "Your details and password", to: "/profile" });

  const streakDays = engagement.data?.attendance?.currentDays ?? 0;
  const refreshing = [timetable, homework, attendance, exams, results, fees, notices, unread, calendar].some((feed) => feed.busy);
  const refresh = () => { setRefreshKey((value) => value + 1); engagement.retry(); };

  return (
    <DashboardShell
      variant="student" title={renderGreeting(name)} subtitle="Student" onRefresh={refresh} refreshing={refreshing}
      updatedAt={timetable.loadedAt ?? homework.loadedAt}
      actions={streakDays > 1 ? <span className="student-streak"><Icon name="star" size={16} />{streakDays}-day attendance streak</span> : undefined}
    >
      <DashboardHero {...heroMessage({ timetable, homework, classes, due, now, teacher })} />
      <KpiRow cards={cards.slice(0, CARD_COUNT)} loading={cardsLoading} />

      <DashColumns>
        {timetable.status !== "denied" && (
          <ClassTimeline classes={classes} status={timetable.status} onRetry={timetable.retry} tenantId={tenantId}
            emptyText={`Nothing is on the timetable for your ${group}. If you expected a class, ask your ${teacher}.`}
            missingText={`Your timetable will show here once your ${group} is set. Ask your ${teacher} if you need help.`} />
        )}
        {homework.status !== "denied" && (
          <WorkList title="Homework" description={`Set for your ${group}`} items={homeworkItems} loading={homework.status === "loading"}
            error={homework.status === "error" ? "Homework could not be loaded. Check your connection and try again." : null} onRetry={homework.retry}
            emptyTitle="You’re all caught up" emptyText="No homework is due right now." link={{ label: "All homework", to: HOMEWORK_PAGE }} />
        )}
      </DashColumns>

      {(exams.status === "loading" || exams.status === "ready" || exams.status === "error") && (
        <ExamHallTicketPanel status={exams.status} papers={rows(exams)} onRetry={exams.retry} />
      )}

      {base && (
        <DashColumns>
          {results.status !== "denied" && (
            <PublishedResultsFeed key={`results-${refreshKey}`} endpoint={`${base}/results`} description="Shown after they are published"
              emptyMessage="Your results will show here once they are published." />
          )}
          <div className="app-dashboard__extension-slot" data-feature-slot="C19">
            <EngagementStudentPanel key={`engagement-${refreshKey}`} endpoint={engagementEndpoint} />
          </div>
        </DashColumns>
      )}

      <DashColumns>
        {notices.status !== "denied" && (
          <WorkList title="Latest notices" description="News from your institution" items={noticeItems} loading={notices.status === "loading"}
            error={notices.status === "error" ? "Notices could not be loaded. Try again." : null} onRetry={notices.retry}
            emptyTitle="No notices yet" emptyText="Published notices will appear here."
            link={canOpenNotices ? { label: "All notices", to: "/notices" } : undefined} />
        )}
        <ShortcutGrid items={shortcuts} title="Shortcuts" description="Jump straight to a page" />
      </DashColumns>
    </DashboardShell>
  );
}

/** FN-52: the Homework menu item opens /student/portal?view=homework, a view-only list of the student's homework. */
function StudentHomework({ tenantId, roleCode }: StudentDashboardProps) {
  const { can, loading, error } = useTenantAccess();
  const college = roleCode === "STUDENT_COLLEGE";
  const teacher = college ? "Faculty" : "Class Teacher";
  return (
    <DashboardShell variant="student" title="Homework" subtitle={college ? "For your program and semester" : "For your class and section"}
      actions={<ButtonLink variant="tertiary" to="/dashboard">Back to overview</ButtonLink>}>
      {loading && <div role="status" aria-busy="true"><span className="sr-only">Loading homework…</span><SkeletonText lines={4} /></div>}
      {!loading && error && <ErrorState title="Could not check your access" message="Refresh the page to try again." />}
      {!loading && !error && (can("ASSIGNMENT_VIEW_OWN")
        ? <HomeworkList endpoint={`/api/tenants/${tenantId}/portal/student/homework/list`} teacherLabel={teacher}
            tenantId={tenantId} canHandIn={can("ASSIGNMENT_SUBMIT")} />
        : <p className="app-data-note">Homework is not available for your account. Ask your {teacher}.</p>)}
    </DashboardShell>
  );
}

/** Study material and syllabus, from /student/portal?view=materials or ?view=syllabus. */
function StudentLearning({ tenantId, roleCode, view }: StudentDashboardProps & { view: "materials" | "syllabus" }) {
  const { can, loading, error } = useTenantAccess();
  const teacher = roleCode === "STUDENT_COLLEGE" ? "Faculty" : "Class Teacher";
  const title = view === "materials" ? "Study material" : "Syllabus";
  const base = `/api/tenants/${tenantId}/portal/student`;
  return (
    <DashboardShell variant="student" title={title} subtitle="For your subjects"
      actions={<ButtonLink variant="tertiary" to="/dashboard">Back to overview</ButtonLink>}>
      {loading && <div role="status" aria-busy="true"><span className="sr-only">Loading…</span><SkeletonText lines={4} /></div>}
      {!loading && error && <ErrorState title="Could not check your access" message="Refresh the page to try again." />}
      {!loading && !error && (!can(view === "materials" ? "STUDY_MATERIAL_VIEW" : "SYLLABUS_VIEW")
        ? <p className="app-data-note">{title} is not available for your account. Ask your {teacher}.</p>
        : view === "materials"
          ? <StudyMaterialList tenantId={tenantId} endpoint={`${base}/study-materials`} teacherLabel={teacher} />
          : <SyllabusList tenantId={tenantId} endpoint={`${base}/syllabus`} teacherLabel={teacher} />)}
    </DashboardShell>
  );
}

/** Attendance level, reasons and shared remarks. College only: a school student has no RISK_VIEW_OWN (D2 173). */
function StudentSupport({ tenantId }: StudentDashboardProps) {
  const { can, loading, error } = useTenantAccess();
  return (
    <DashboardShell variant="student" title="Progress and support" subtitle="How you are doing, and who can help"
      actions={<ButtonLink variant="tertiary" to="/dashboard">Back to overview</ButtonLink>}>
      {loading && <div role="status" aria-busy="true"><span className="sr-only">Loading…</span><SkeletonText lines={4} /></div>}
      {!loading && error && <ErrorState title="Could not check your access" message="Refresh the page to try again." />}
      {!loading && !error && (can("RISK_VIEW_OWN")
        ? <FamilyRiskView endpoint={`/api/tenants/${tenantId}/risk/me`} teacherLabel="Faculty" />
        : <p className="app-data-note">This page is not available for your account. Ask your teacher.</p>)}
    </DashboardShell>
  );
}

/** EX-27: the Results menu item, and the "Open Results" notification, need a page of their own. */
function StudentResults({ tenantId, roleCode }: StudentDashboardProps) {
  const { can, loading, error } = useTenantAccess();
  const teacher = roleCode === "STUDENT_COLLEGE" ? "Faculty" : "Class Teacher";
  return (
    <DashboardShell variant="student" title="Results" subtitle="Your published marks"
      actions={<ButtonLink variant="tertiary" to="/dashboard">Back to overview</ButtonLink>}>
      {loading && <div role="status" aria-busy="true"><span className="sr-only">Loading results…</span><SkeletonText lines={4} /></div>}
      {!loading && error && <ErrorState title="Could not check your access" message="Refresh the page to try again." />}
      {!loading && !error && (can("RESULT_VIEW_OWN")
        ? <PublishedResultsFeed canDownload endpoint={`/api/tenants/${tenantId}/portal/student/results`} description="Approved and published marks, subject by subject"
            emptyMessage={`Your results will show here once they are published. Ask your ${teacher} for an update.`} />
        : <p className="app-data-note">Results are not available for your account. Ask your {teacher}.</p>)}
    </DashboardShell>
  );
}

/**
 * Student home on the shared dashboard kit. Same structure as every other role; the student look is accents only
 * (studentDashboard.css). Each feed loads on its own and is limited by the server to the signed-in student's
 * active enrolment. Unpublished marks and other people's data are never shown, missing data is never replaced
 * with sample figures, and low attendance or marks are never coloured or worded as a warning.
 */
export function StudentDashboard(props: StudentDashboardProps) {
  const [params] = useSearchParams();
  const view = params.get("view");
  if (view === "homework") return <StudentHomework {...props} />;
  if (view === "results") return <StudentResults {...props} />;
  if (view === "support") return <StudentSupport {...props} />;
  if (view === "materials" || view === "syllabus") return <StudentLearning {...props} view={view} />;
  return <StudentOverview {...props} />;
}
