import { Suspense, lazy } from "react";
import { Navigate, Outlet, Route, Routes, useLocation } from "react-router-dom";
import { useAppSelector } from "../store/hooks";
import AuthLayout from "../layout/AuthLayout";
import LoginPage from "../features/auth/pages/LoginPage";
import { AppLoader } from "../design-system/components";
import RouteErrorBoundary from "./RouteErrorBoundary";
import { PLATFORM_PAGE_ACTIONS, canOpenPlatformConsole, platformLandingPath } from "../features/platform/platformAccess";
import PlatformConsoleRoute, { PlatformPageGate } from "./PlatformConsoleRoute";
import PlatformOwnerRoute from "./PlatformOwnerRoute";
import PrivateRoute from "./PrivateRoute";
import PublicRoute from "./PublicRoute";
import ActionGate from "./ActionGate";
import SectionHub from "./SectionHub";
import NotFoundPage from "./NotFoundPage";
import TenantUserRoute from "./TenantUserRoute";
import { TENANT_ROUTE_ACTIONS } from "./tenantRouteActions";
import { isSharedLandingHost } from "../lib/tenantHost";
import { useSupportSession } from "../features/support/useSupportSession";
import { useHasSession } from "./useHasSession";

const AppLayout = lazy(() => import("../layout/AppLayout"));
const LandingPage = lazy(() => import("../features/landing/LandingPage"));

const ApplicantPortalPage = lazy(() => import("../features/admissions/pages/ApplicantPortalPage"));
const AdmissionCyclesPage = lazy(() => import("../features/admissions/pages/AdmissionCyclesPage"));
const ApplicationScrutinyPage = lazy(() => import("../features/admissions/pages/ApplicationScrutinyPage"));
const MeritListGenerationPage = lazy(() => import("../features/admissions/pages/MeritListGenerationPage"));
const YearEndOperationsPage = lazy(() => import("../features/institution-admin/pages/YearEndOperationsPage"));

const StudentDirectoryPage = lazy(() => import("../features/students/pages/StudentDirectoryPage").then((m) => ({ default: m.StudentDirectoryPage })));
const StudentDetailPage = lazy(() => import("../features/students/pages/StudentDirectoryPage").then((m) => ({ default: m.StudentDetailPage })));
const StudentSubrecordDetailPage = lazy(() => import("../features/students/pages/StudentDirectoryPage").then((m) => ({ default: m.StudentSubrecordDetailPage })));

// Lazy-loaded feature pages
const ChangePasswordPage = lazy(() => import("../features/auth/pages/ChangePasswordPage"));
const DashboardPage = lazy(() => import("../features/dashboard/pages/DashboardPage"));
const EngagementOverviewPage = lazy(() => import("../features/dashboard/components/EngagementPanels").then((m) => ({ default: m.EngagementOverviewPage })));
const ApprovalInboxPage = lazy(() => import("../features/approvals/pages/ApprovalInboxPage"));
const CommunityPage = lazy(() => import("../features/community/pages/CommunityPage"));
const RoleDashboardPage = lazy(() => import("../features/role-previews/RoleDashboardPage"));
const ProfilePage = lazy(() => import("../features/profile/pages/ProfilePage"));
const SelfServicePage = lazy(() => import("../features/self-service/pages/SelfServicePage"));
const StudentLeavePage = lazy(() => import("../features/student-leave/pages/StudentLeavePage"));
const NoticeBulletinPage = lazy(() => import("../features/campus-operations/pages/NoticeBulletinPage"));
const MessageComposerPage = lazy(() => import("../features/campus-operations/pages/MessageComposerPage"));
const LibraryCatalogPage = lazy(() => import("../features/campus-operations/pages/LibraryCatalogPage"));
const TransportRoutePage = lazy(() => import("../features/campus-operations/pages/TransportRoutePage"));
const ExecutiveDashboardPage = lazy(() => import("../features/campus-operations/pages/ExecutiveDashboardPage"));
const SessionsPage = lazy(() => import("../features/sessions/pages/SessionsPage"));
const FeeStructureManagementPage = lazy(() => import("../features/finance/pages/FeeStructureManagementPage"));
const LateFeesPage = lazy(() => import("../features/finance/pages/LateFeesPage"));
const StudentFeeInvoicesPage = lazy(() => import("../features/finance/pages/StudentFeeInvoicesPage"));
const CollectFeesPage = lazy(() => import("../features/finance/pages/CollectFeesPage"));
const ScholarshipsPage = lazy(() => import("../features/finance/pages/ScholarshipsPage"));
const FeePaymentPortalPage = lazy(() => import("../features/finance/pages/FeePaymentPortalPage"));
const StudentAccountPage = lazy(() => import("../features/finance/pages/StudentAccountPage"));
const ReceiptsPage = lazy(() => import("../features/finance/pages/ReceiptsPage"));
const DiscountRequestsPage = lazy(() => import("../features/finance/pages/DiscountRequestsPage"));
const IdCardManagementPage = lazy(() => import("../features/documents/pages/IdCardManagementPage"));
const CertificateRequestPage = lazy(() => import("../features/documents/pages/CertificateRequestPage"));
const PublicIdCardPage = lazy(() => import("../features/documents/pages/PublicIdCardPage"));
const PublicCertificateVerificationPage = lazy(() => import("../features/documents/pages/PublicCertificateVerificationPage"));
const GrievanceCaseManagementPage = lazy(() => import("../features/governance/pages/GrievanceCaseManagementPage"));
const DisciplinaryIncidentManagementPage = lazy(() => import("../features/governance/pages/DisciplinaryIncidentManagementPage"));
const TenantSupportPage = lazy(() => import("../features/institution-admin/pages/TenantSupportPage"));
const StaffRecordsPage = lazy(() => import("../features/institution-admin/pages/StaffRecordsPage"));
const PayrollPage = lazy(() => import("../features/payroll/pages/PayrollPage"));
const MyPayslipsPage = lazy(() => import("../features/payroll/pages/MyPayslipsPage"));
const StaffPeopleReadinessPage = lazy(() => import("../features/institution-admin/pages/StaffPeopleReadinessPage"));
const UnpaidLeavePage = lazy(() => import("../features/leave/pages/UnpaidLeavePage"));
const ApprovedLeavePage = lazy(() => import("../features/leave/pages/ApprovedLeavePage"));
const StudentLeaveListPage = lazy(() => import("../features/leave/pages/StudentLeaveListPage"));
const LeavePolicyEntryPage = lazy(() => import("../features/institution-admin/pages/LeavePolicyEntryPage"));
const StaffLeavePolicyPage = lazy(() => import("../features/institution-admin/pages/StaffLeavePolicyPage"));
const StaffLeaveCalendarPage = lazy(() => import("../features/institution-admin/pages/StaffLeaveCalendarPage"));
const StaffAppraisalPage = lazy(() => import("../features/staff/pages/StaffAppraisalPage"));
const StaffAttendanceCheckInPage = lazy(() => import("../features/staff/pages/StaffAttendancePages").then((m) => ({ default: m.StaffAttendanceCheckInPage })));
const StaffAttendanceRegisterPage = lazy(() => import("../features/staff/pages/StaffAttendancePages").then((m) => ({ default: m.StaffAttendanceRegisterPage })));
const StaffAttendanceMonthlyReportPage = lazy(() => import("../features/staff/pages/StaffAttendancePages").then((m) => ({ default: m.StaffAttendanceMonthlyReportPage })));
const StaffAttendanceRulesPage = lazy(() => import("../features/staff/pages/StaffAttendancePages").then((m) => ({ default: m.StaffAttendanceRulesPage })));

const TenantDataProtectionPage = lazy(() => import("../features/dataprotection/TenantDataProtectionPage"));
const StaffCheckInPage = lazy(() => import("../features/staff-checkin/pages/StaffCheckInPage"));
const StaffCheckInReviewPage = lazy(() => import("../features/staff-checkin/pages/StaffCheckInReviewPage"));
const CheckInLocationSettingsPage = lazy(() => import("../features/staff-checkin/pages/CheckInLocationSettingsPage"));

// Lazy-loaded platform pages
const PlatformOverviewPage = lazy(() => import("../features/platform/components/overview/PlatformOverviewView").then((m) => ({ default: m.PlatformOverviewPage })));
const TenantsPage = lazy(() => import("../features/platform/components/tenants/TenantsView").then((m) => ({ default: m.TenantsPage })));
const PlansPage = lazy(() => import("../features/platform/components/plans/PlansView").then((m) => ({ default: m.PlansPage })));
const InvoicesPage = lazy(() => import("../features/platform/components/billing/InvoicesView").then((m) => ({ default: m.InvoicesPage })));
const ReleasesPage = lazy(() => import("../features/platform/components/release/ReleasesView").then((m) => ({ default: m.ReleasesPage })));
const ReportsPage = lazy(() => import("../features/platform/components/reports/ReportsView").then((m) => ({ default: m.ReportsPage })));
const SecurityPolicyPage = lazy(() => import("../features/platform/components/security/SecurityPolicyView").then((m) => ({ default: m.SecurityPolicyPage })));
const TicketsPage = lazy(() => import("../features/platform/components/support/TicketsView").then((m) => ({ default: m.TicketsPage })));
const PlatformUserDetailPage = lazy(() => import("../features/platform/pages/PlatformDetailPages").then((m) => ({ default: m.PlatformUserDetailPage })));
const PlatformUsersPage = lazy(() => import("../features/platform/components/users/PlatformUsersView").then((m) => ({ default: m.PlatformUsersPage })));
const PlatformRolesPage = lazy(() => import("../features/platform/components/roles/RolesView").then((m) => ({ default: m.PlatformRolesPage })));
const PlatformRoleTemplatesPage = lazy(() => import("../features/platform/components/roles/TemplatesView").then((m) => ({ default: m.PlatformRoleTemplatesPage })));
const SupportAccessPage = lazy(() => import("../features/platform/components/support/SupportAccessView").then((m) => ({ default: m.SupportAccessPage })));
const AuditLogPage = lazy(() => import("../features/platform/components/observability/AuditLogView").then((m) => ({ default: m.AuditLogPage })));
const UsageCountsPage = lazy(() => import("../features/platform/components/observability/UsageCountsView").then((m) => ({ default: m.UsageCountsPage })));
const BackupStatusPage = lazy(() => import("../features/platform/components/observability/BackupStatusView").then((m) => ({ default: m.BackupStatusPage })));
const IntegrationTypesPage = lazy(() => import("../features/platform/components/integrations/IntegrationTypesView").then((m) => ({ default: m.IntegrationTypesPage })));
const DataProtectionWorkspacePage = lazy(() => import("../features/platform/components/dataprotection/DataProtectionWorkspaceView").then((m) => ({ default: m.DataProtectionWorkspacePage })));
const PlatformLandingCmsPage = lazy(() => import("../features/platform/components/landing/PlatformLandingCmsView").then((m) => ({ default: m.PlatformLandingCmsPage })));

// Lazy-loaded institution admin pages
const InstitutionsPage = lazy(() => import("../features/institution-admin/pages/InstitutionAdminPages").then((m) => ({ default: m.InstitutionsPage })));

const InstitutionDetailPage = lazy(() => import("../features/institution-admin/pages/InstitutionDetailPage"));
const DepartmentDetailPage = lazy(() => import("../features/institution-admin/pages/DepartmentDetailPage"));
const ProgramDetailPage = lazy(() => import("../features/institution-admin/pages/ProgramDetailPage"));
const SectionDetailPage = lazy(() => import("../features/institution-admin/pages/SectionDetailPage"));
const AcademicSessionDetailPage = lazy(() => import("../features/institution-admin/pages/AcademicSessionDetailPage"));
const AssignmentManagementPage = lazy(() => import("../features/academic/pages/AssignmentManagementPage"));
const HomeworkCompliancePage = lazy(() => import("../features/academic/pages/HomeworkCompliancePage"));
const AssignmentSubmissionReviewPage = lazy(() => import("../features/academic/pages/AssignmentSubmissionReviewPage"));
const StudyMaterialPage = lazy(() => import("../features/learning/pages/StudyMaterialPage"));
const SyllabusPage = lazy(() => import("../features/learning/pages/SyllabusPage"));
const StudentsAtRiskPage = lazy(() => import("../features/risk/pages/StudentsAtRiskPage"));
const RiskLimitsPage = lazy(() => import("../features/risk/pages/RiskLimitsPage"));
const ExamSchedulePage = lazy(() => import("../features/academic/pages/ExamSchedulePage"));
const HallTicketManagementPage = lazy(() => import("../features/academic/pages/HallTicketManagementPage"));
const TimetableGridView = lazy(() => import("../features/academic/pages/TimetableGridView"));
const TimetableGridPage = lazy(() => import("../features/academic/pages/TimetableGridPage"));
const DailyAttendanceSheetPage = lazy(() => import("../features/academic/pages/DailyAttendanceSheetPage"));
const AttendanceOversightPage = lazy(() => import("../features/academic/pages/AttendanceOversightPage"));
const AttendanceRegisterPage = lazy(() => import("../features/academic/pages/AttendanceRegisterPage"));
const AttendanceCorrectionRequestPage = lazy(() => import("../features/academic/pages/AttendanceCorrectionRequestPage"));
const AttendanceBulkUploadPage = lazy(() => import("../features/academic/pages/AttendanceBulkUploadPage"));
const AttendanceShortagePage = lazy(() => import("../features/academic/pages/AttendanceShortagePage"));
const AttendanceRulesPage = lazy(() => import("../features/academic/pages/AttendanceRulesPage"));
const StudentMedicalExemptionPage = lazy(() => import("../features/academic/pages/StudentMedicalExemptionPage"));
const MedicalExemptionReviewPage = lazy(() => import("../features/academic/pages/MedicalExemptionReviewPage"));
const MarksEntrySheetPage = lazy(() => import("../features/academic/pages/MarksEntrySheetPage"));
const ReportCardViewerPage = lazy(() => import("../features/academic/pages/ReportCardViewerPage"));
const ResultsAndMarksheetPage = lazy(() => import("../features/academic/pages/ResultsAndMarksheetPage"));
const ResultsAnalysisPage = lazy(() => import("../features/academic/pages/ResultsAnalysisPage"));
const StudentRecordsCorrectionPage = lazy(() => import("../features/academic/pages/StudentRecordsCorrectionPage"));

const MissingRolesPage = lazy(() => import("../features/institution-admin/pages/InstitutionAdminPages").then((m) => ({ default: m.MissingRolesPage })));
const RolesPermissionsPage = lazy(() => import("../features/institution-admin/pages/InstitutionAdminPages").then((m) => ({ default: m.RolesPermissionsPage })));

// Lazy-loaded institution setup pages
const AcademicGovernancePage = lazy(() => import("../features/institution-admin/pages/InstitutionSetupPages").then((m) => ({ default: m.AcademicGovernancePage })));
const InstitutionLogoPage = lazy(() => import("../features/institution-admin/pages/InstitutionLogoPage"));
const SetupGuideRoute = lazy(() => import("../features/institution-admin/pages/SetupGuideRoute"));
const AcademicStructurePage = lazy(() => import("../features/institution-admin/pages/InstitutionSetupPages").then((m) => ({ default: m.AcademicStructurePage })));
const InstitutionHierarchyPage = lazy(() => import("../features/institution-admin/pages/InstitutionSetupPages").then((m) => ({ default: m.InstitutionHierarchyPage })));
const CalendarEventsPage = lazy(() => import("../features/institution-admin/pages/CalendarRoutePages").then((m) => ({ default: m.CalendarTab })));
const DelegationsApprovalsPage = lazy(() => import("../features/institution-admin/pages/InstitutionSetupPages").then((m) => ({ default: m.DelegationsApprovalsPage })));
const ClassTeacherAssignmentPage = lazy(() => import("../features/institution-admin/pages/InstitutionSetupPages").then((m) => ({ default: m.ClassTeacherAssignmentPage })));
const MentorAssignmentPage = lazy(() => import("../features/institution-admin/pages/InstitutionSetupPages").then((m) => ({ default: m.MentorAssignmentPage })));
const StudentLoginSwitchPage = lazy(() => import("../features/institution-admin/pages/InstitutionSetupPages").then((m) => ({ default: m.StudentLoginSwitchPage })));
const TermLockPage = lazy(() => import("../features/institution-admin/pages/InstitutionSetupPages").then((m) => ({ default: m.TermLockPage })));
const WeeklyOffRulesPage = lazy(() => import("../features/institution-admin/pages/CalendarRoutePages").then((m) => ({ default: m.WeeklyOffTab })));
const AcademicYearsPage = lazy(() => import("../features/institution-admin/pages/CalendarRoutePages").then((m) => ({ default: m.AcademicYearsTab })));

// Lazy-loaded user management pages
const UserListPage = lazy(() => import("../features/user-management/pages/UserManagementPages").then((m) => ({ default: m.UserListPage })));
const UserDetailPage = lazy(() => import("../features/user-management/pages/UserManagementPages").then((m) => ({ default: m.UserDetailPage })));

function LazyRouteView() {
  return (
    <RouteErrorBoundary>
      <Suspense fallback={<AppLoader label="Loading page" />}>
        <Outlet />
      </Suspense>
    </RouteErrorBoundary>
  );
}

// AuthUserResponse (api/.../auth/dto/AuthUserResponse.java) only ever populates platformRole
// for a platform identity, or tenantId+userType for a tenant identity - never a generic "role"
// string. platformRole is real, so this branch can be checked for real.
function RoleHomeRedirect() {
  const platformRole = useAppSelector((state) => state.auth.user?.platformRole);
  if (canOpenPlatformConsole(platformRole)) return <Navigate to={platformLandingPath(platformRole)} replace />;
  // There is no tenant-side "university admin" role on the backend yet (Foundation item 7,
  // not yet built - no role field exists on AuthUserResponse beyond userType), so that branch
  // can't be satisfied by any real login right now. Default everyone else to the one route
  // that actually exists - do NOT point this at "/dashboard/workspace", which doesn't exist
  // and broke login entirely before this fix.
  return <Navigate to="/dashboard" replace />;
}

function RootEntry() {
  // Same rule as PrivateRoute and PublicRoute (see useHasSession).
  const isAuthenticated = useHasSession();
  const mustChangePassword = useAppSelector((state) => state.auth.user?.mustChangePassword);
  const { isSupportSession } = useSupportSession();

  if (isAuthenticated || isSupportSession) {
    if (!isSupportSession && mustChangePassword) {
      return <Navigate to="/change-password" replace />;
    }
    return <RoleHomeRedirect />;
  }

  if (typeof window !== "undefined" && isSharedLandingHost(window.location.hostname)) {
    return (
      <RouteErrorBoundary>
        <Suspense fallback={<AppLoader label="Loading EDU 360" />}>
          <LandingPage />
        </Suspense>
      </RouteErrorBoundary>
    );
  }

  return <Navigate to="/login" replace />;
}

// Server-backed authorization for tenant and university administration routes.
// The backend enforces each endpoint independently via PermissionEvaluatorService.
/** Old addresses (/university/..., /tenants/students, /tenants/users) now live under /admin/. Bookmarks, e-mails and
 *  server-made setup links still arrive with the old prefix, so send them to the same page under the new one. */
function PrefixRedirect({ from }: { from: string }) {
  const location = useLocation();
  const rest = location.pathname.slice(from.length);
  const target = `/admin${from.startsWith("/tenants/") ? from.slice("/tenants".length) : ""}${rest}`;
  return <Navigate to={`${target}${location.search}${location.hash}`} replace />;
}

function UniversityAdminRoute() {
  const userType = useAppSelector((s) => s.auth.user?.userType);
  const location = useLocation();
  if ((userType === "STUDENT" || userType === "GUARDIAN") && !["/student/medical-exemptions", "/academic/timetable", "/student/portal", "/guardian/portal"].includes(location.pathname)) {
    return <Navigate to="/dashboard" replace />;
  }
  return <Outlet />;
}

export default function AppRoutes() {
  return (
    <Routes>
      <Route path="/" element={<RootEntry />} />
      <Route element={<LazyRouteView />}><Route path="/verify/certificate" element={<PublicCertificateVerificationPage />} /><Route path="/verify/id-card" element={<PublicIdCardPage />} /></Route>
      <Route element={<PublicRoute />}>
        <Route element={<AuthLayout />}>
          <Route path="/login" element={<LoginPage />} />
        </Route>
      </Route>

      <Route element={<PrivateRoute />}>
        <Route element={<LazyRouteView />}>
          <Route path="/change-password" element={<ChangePasswordPage />} />
        </Route>
        <Route element={<UniversityAdminRoute />}>
          <Route element={<AppLayout />}>
            <Route element={<LazyRouteView />}>
              <Route path="/admin/institutions" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.institutions}><InstitutionsPage /></ActionGate>} />
              <Route path="/admin/setup/hierarchy" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.institutions}><InstitutionHierarchyPage /></ActionGate>} />

              <Route path="/admin/institutions/:institutionId" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.institutions}><InstitutionDetailPage /></ActionGate>} />
              <Route path="/admin/setup/structure/:institutionId/departments/:departmentId" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.academicStructure}><DepartmentDetailPage /></ActionGate>} />
              <Route path="/admin/setup/structure/:institutionId/programs/:programId" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.academicStructure}><ProgramDetailPage /></ActionGate>} />
              <Route path="/admin/setup/structure/:institutionId/sections/:sectionId" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.academicStructure}><SectionDetailPage /></ActionGate>} />
              <Route path="/admin/setup/structure/:institutionId/academic-sessions/:academicSessionId" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.academicStructure}><AcademicSessionDetailPage /></ActionGate>} />

              <Route path="/admin/staff/:staffId" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.staffRecords}><StaffRecordsPage /></ActionGate>} />
              <Route path="/school/staff/:staffId" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.staffRecords}><StaffRecordsPage /></ActionGate>} />
              <Route path="/college/staff/:staffId" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.staffRecords}><StaffRecordsPage /></ActionGate>} />
              <Route path="/admin/staff" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.staffRecords}><StaffRecordsPage /></ActionGate>} />
              <Route path="/admin/payroll" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.payroll}><PayrollPage /></ActionGate>} />
              <Route path="/school/payroll" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.payroll}><PayrollPage /></ActionGate>} />
              <Route path="/college/payroll" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.payroll}><PayrollPage /></ActionGate>} />
              <Route path="/admin/institutions/:institutionId/leave-calendar" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.staffRecords}><StaffLeaveCalendarPage /></ActionGate>} />
              <Route path="/admin/unpaid-leave" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.unpaidLeave} allowSupportSession={false}><UnpaidLeavePage /></ActionGate>} />
              <Route path="/admin/setup/leave-policy" element={<ActionGate anyOf={["LEAVE_TYPES_SET"]}><LeavePolicyEntryPage /></ActionGate>} />
              <Route path="/admin/institutions/:institutionId/leave-policy" element={<ActionGate anyOf={["LEAVE_TYPES_SET"]}><StaffLeavePolicyPage /></ActionGate>} />
              <Route path="/admin/institutions/:institutionId/people-readiness" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.staffRecords}><StaffPeopleReadinessPage /></ActionGate>} />
              <Route path="/admin/institutions/:institutionId/appraisals" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.staffRecords}><StaffAppraisalPage /></ActionGate>} />
              <Route path="/admin/institutions/:institutionId/staff-attendance/check-in" element={<ActionGate anyOf={["STAFF_ATTENDANCE_CHECKIN_SUBMIT"]}><StaffAttendanceCheckInPage /></ActionGate>} />
              <Route path="/admin/institutions/:institutionId/staff-attendance/register" element={<ActionGate anyOf={["STAFF_ATTENDANCE_CHECKIN_REVIEW"]}><StaffAttendanceRegisterPage /></ActionGate>} />
              <Route path="/admin/institutions/:institutionId/staff-attendance/approvals" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.approvalsInbox}><ApprovalInboxPage /></ActionGate>} />
              <Route path="/admin/institutions/:institutionId/staff-attendance/monthly-report" element={<ActionGate anyOf={["STAFF_ATTENDANCE_CHECKIN_REVIEW"]}><StaffAttendanceMonthlyReportPage /></ActionGate>} />
              <Route path="/admin/institutions/:institutionId/staff-attendance/rules" element={<ActionGate anyOf={["STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE"]}><StaffAttendanceRulesPage /></ActionGate>} />
              <Route path="/admin/users" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.users}><UserListPage /></ActionGate>} />
              <Route path="/admin/roles" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.roles}><RolesPermissionsPage /></ActionGate>} />
              <Route path="/admin/missing-roles" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.missingRoles}><MissingRolesPage /></ActionGate>} />
              <Route path="/admin/setup/mentor" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.mentorAssignment}><MentorAssignmentPage /></ActionGate>} />
              <Route path="/admin/setup/class-teacher" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.classTeacherAssignment}><ClassTeacherAssignmentPage /></ActionGate>} />
              <Route path="/admin/setup/student-login" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.studentLogin}><StudentLoginSwitchPage /></ActionGate>} />
              <Route path="/admin/setup/calendar-events" element={<Navigate to="/calendar?tab=events" replace />} />
              <Route path="/admin/setup/weekly-off" element={<Navigate to="/calendar?tab=weekly-off" replace />} />
              <Route path="/admin/setup/logo" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.institutionLogo} allowSupportSession={false}><InstitutionLogoPage /></ActionGate>} />
              <Route path="/admin/setup/guide" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.academicStructure}><SetupGuideRoute /></ActionGate>} />
              <Route path="/admin/setup/structure" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.academicStructure}><AcademicStructurePage /></ActionGate>} />
              <Route path="/admin/setup/attendance-rules" element={<ActionGate anyOf={["ATTENDANCE_RULES_SET"]}><AttendanceRulesPage /></ActionGate>} />
              <Route path="/admin/setup/term-lock" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.termLock}><TermLockPage /></ActionGate>} />
              <Route path="/admin/setup/check-in-location" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.staffCheckInLocation}><CheckInLocationSettingsPage /></ActionGate>} />
              <Route path="/admin/setup/delegations" element={<Navigate to="/approvals?tab=delegations" replace />} />
              <Route path="/admin/setup/academic-governance" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.academicGovernance}><AcademicGovernancePage /></ActionGate>} />
              <Route path="/academic/assignments" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.assignments}><AssignmentManagementPage /></ActionGate>} />
              <Route path="/academic/assignments/review" element={<ActionGate anyOf={["ASSIGNMENT_EVALUATE"]}><AssignmentSubmissionReviewPage /></ActionGate>} />
              <Route path="/academic/homework/compliance" element={<ActionGate anyOf={["HOMEWORK_COMPLIANCE_VIEW"]}><HomeworkCompliancePage /></ActionGate>} />
              <Route path="/academic/risk" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.studentsAtRisk}><StudentsAtRiskPage /></ActionGate>} />
              <Route path="/admin/setup/risk-limits" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.riskLimits}><RiskLimitsPage /></ActionGate>} />
              <Route path="/academic/study-material" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.studyMaterial}><StudyMaterialPage /></ActionGate>} />
              <Route path="/academic/student-leave" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.studentLeave} allowSupportSession={false}><StudentLeaveListPage /></ActionGate>} />
              <Route path="/academic/syllabus" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.syllabus}><SyllabusPage /></ActionGate>} />
              <Route path="/academic/exams" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.exams}><ExamSchedulePage /></ActionGate>} />
              <Route path="/academic/hall-tickets" element={<ActionGate anyOf={["HALL_TICKET_GENERATE", "HALL_TICKET_OVERRIDE", "HALL_TICKET_CHECKS_SET"]}><HallTicketManagementPage /></ActionGate>} />
              <Route path="/academic/timetable" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.timetable}><TimetableGridView /></ActionGate>} />
              <Route path="/academic/timetable/grid" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.timetable}><TimetableGridPage /></ActionGate>} />
              <Route path="/academic/attendance" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.attendance}><AttendanceRegisterPage /></ActionGate>} />
              <Route path="/academic/attendance/corrections" element={<ActionGate anyOf={["ATTENDANCE_CORRECTION_REQUEST"]}><AttendanceCorrectionRequestPage /></ActionGate>} />
              <Route path="/academic/attendance/uploads" element={<ActionGate anyOf={["ATTENDANCE_BULK_UPLOAD"]}><AttendanceBulkUploadPage /></ActionGate>} />
              <Route path="/academic/attendance/shortage" element={<ActionGate anyOf={["ATTENDANCE_VIEW"]}><AttendanceShortagePage /></ActionGate>} />
              <Route path="/academic/attendance/daily" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.attendance}><DailyAttendanceSheetPage /></ActionGate>} />
              <Route path="/academic/attendance/oversight" element={<ActionGate anyOf={["ATTENDANCE_CORRECTION_APPROVE"]}><AttendanceOversightPage /></ActionGate>} />
              <Route path="/student/medical-exemptions" element={<ActionGate anyOf={["STUDENT_LEAVE_APPLY"]}><StudentMedicalExemptionPage /></ActionGate>} />
              <Route path="/academic/medical-exemptions/review" element={<ActionGate anyOf={["ATTENDANCE_CORRECTION_APPROVE"]}><MedicalExemptionReviewPage /></ActionGate>} />
              <Route path="/academic/marks" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.marks}><MarksEntrySheetPage /></ActionGate>} />
              <Route path="/academic/report-cards" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.reportCards}><ReportCardViewerPage /></ActionGate>} />
              <Route path="/academic/results" element={<ActionGate anyOf={["RESULT_VIEW", "RESULT_PUBLISH", "RESULT_WITHDRAW"]}><ResultsAndMarksheetPage /></ActionGate>} />
              <Route path="/academic/results/analysis" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.resultsAnalysis}><ResultsAnalysisPage /></ActionGate>} />
              <Route path="/academic/student-records/corrections" element={<ActionGate anyOf={["STUDENT_SEARCH", "NOTE_CORRECT", "RECORD_CORRECTION_APPLY"]}><StudentRecordsCorrectionPage /></ActionGate>} />
              <Route path="/admin/users/:userId" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.users}><UserDetailPage /></ActionGate>} />
              <Route path="/admin/students" element={<ActionGate anyOf={["STUDENT_SEARCH"]}><StudentDirectoryPage /></ActionGate>} />
              <Route path="/admin/students/:studentId" element={<ActionGate anyOf={["STUDENT_SEARCH"]}><StudentDetailPage /></ActionGate>} />
              <Route path="/admin/students/:studentId/guardians/:recordId" element={<ActionGate anyOf={["STUDENT_SEARCH"]}><StudentSubrecordDetailPage /></ActionGate>} />
              <Route path="/admin/students/:studentId/notes/:recordId" element={<ActionGate anyOf={["STUDENT_SEARCH"]}><StudentSubrecordDetailPage /></ActionGate>} />
              <Route path="/admin/students/:studentId/legal-holds/:recordId" element={<ActionGate anyOf={["STUDENT_SEARCH"]}><StudentSubrecordDetailPage /></ActionGate>} />
              <Route path="/tenant/data-protection" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.dataProtection}><TenantDataProtectionPage /></ActionGate>} />
            </Route>
          </Route>
        </Route>
        <Route element={<PlatformConsoleRoute />}>
          <Route element={<AppLayout />}>
            <Route element={<LazyRouteView />}>
              <Route path="/platform" element={<PlatformOverviewPage />} />
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.tenants} />}>
                <Route path="/platform/tenants" element={<TenantsPage />} />
                <Route path="/platform/tenants/:tenantId" element={<TenantsPage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.plans} />}>
                <Route path="/platform/plans" element={<PlansPage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.invoices} />}>
                <Route path="/platform/invoices" element={<InvoicesPage />} />
                <Route path="/platform/invoices/:invoiceId" element={<InvoicesPage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.releases} />}>
                <Route path="/platform/releases" element={<ReleasesPage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.reports} />}>
                <Route path="/platform/reports" element={<ReportsPage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.security} />}>
                <Route path="/platform/security-policy" element={<SecurityPolicyPage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.tickets} />}>
                <Route path="/platform/tickets" element={<TicketsPage />} />
                <Route path="/platform/tickets/:ticketId" element={<TicketsPage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.staff} />}>
                <Route path="/platform/users" element={<PlatformUsersPage />} />
                <Route path="/platform/users/:userId" element={<PlatformUserDetailPage />} />
                <Route path="/platform/roles" element={<PlatformRolesPage />} />
                <Route path="/platform/role-templates" element={<PlatformRoleTemplatesPage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.support} />}>
                <Route path="/platform/support" element={<SupportAccessPage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.audit} />}>
                <Route path="/platform/audit" element={<AuditLogPage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.usage} />}>
                <Route path="/platform/usage-counts" element={<UsageCountsPage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.backup} />}>
                <Route path="/platform/backup-status" element={<BackupStatusPage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.integrations} />}>
                <Route path="/platform/integration-types" element={<IntegrationTypesPage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.dataProtection} />}>
                <Route path="/platform/data-protection" element={<DataProtectionWorkspacePage />} />
              </Route>
              <Route element={<PlatformPageGate anyOf={PLATFORM_PAGE_ACTIONS.landing} />}>
                <Route path="/platform/landing" element={<PlatformLandingCmsPage />} />
              </Route>
            </Route>
          </Route>
        </Route>
        <Route element={<PrivateRoute />}>
          <Route element={<AppLayout />}>
            <Route element={<LazyRouteView />}>
              <Route path="/student/portal" element={<DashboardPage />} />
              <Route path="/guardian/portal" element={<DashboardPage />} />
              <Route path="/student/payments" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.feePayments}><FeePaymentPortalPage /></ActionGate>} />
              <Route path="/guardian/payments" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.feePayments}><FeePaymentPortalPage /></ActionGate>} />
            </Route>
          </Route>
        </Route>
        <Route element={<AppLayout />}>
          <Route element={<LazyRouteView />}>
            <Route path="/dashboard" element={<DashboardPage />} />
            <Route path="/engagement" element={<ActionGate anyOf={["ATTENDANCE_VIEW", "REPORTS_VIEW", "STAFF_RECORD_VIEW"]}><EngagementOverviewPage /></ActionGate>} />
            <Route path="/approvals" element={<ActionGate anyOf={[...TENANT_ROUTE_ACTIONS.approvalsInbox, ...TENANT_ROUTE_ACTIONS.delegations]}><SectionHub ariaLabel="Approvals sections" tabs={[
              { id: "inbox", label: "Approval inbox", anyOf: TENANT_ROUTE_ACTIONS.approvalsInbox, element: <ApprovalInboxPage /> },
              { id: "delegations", label: "Delegations", anyOf: TENANT_ROUTE_ACTIONS.delegations, element: <DelegationsApprovalsPage /> },
              { id: "leave", label: "Approved leave", anyOf: TENANT_ROUTE_ACTIONS.approvedLeave, element: <ApprovedLeavePage /> },
            ]} /></ActionGate>} />
            {/* The server lets every signed-in tenant user list and cancel their own requests, so this has no action gate. */}
            <Route path="/my-requests" element={<TenantUserRoute><ApprovalInboxPage /></TenantUserRoute>} />
            <Route path="/calendar" element={<SectionHub ariaLabel="Calendar sections" tabs={[
              { id: "events", label: "Calendar and events", element: <CalendarEventsPage /> },
              { id: "weekly-off", label: "Weekly off", anyOf: TENANT_ROUTE_ACTIONS.weeklyOff, element: <WeeklyOffRulesPage /> },
              { id: "years", label: "Academic years", anyOf: TENANT_ROUTE_ACTIONS.calendarEvents, element: <AcademicYearsPage /> },
            ]} />} />
            <Route path="/community" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.community}><CommunityPage /></ActionGate>} />
            <Route path="/admissions/apply" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.applicantPortal}><ApplicantPortalPage /></ActionGate>} />
            <Route path="/admissions/cycles" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.admissionCycles}><AdmissionCyclesPage /></ActionGate>} />
            <Route path="/admissions/scrutiny" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.applicationScrutiny}><ApplicationScrutinyPage /></ActionGate>} />
            <Route path="/admissions/merit" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.meritLists}><MeritListGenerationPage /></ActionGate>} />
            <Route path="/academic/year-end" element={<ActionGate anyOf={["PROMOTION_RUN", "CALENDAR_MASTER_SET"]}><YearEndOperationsPage /></ActionGate>} />
            <Route path="/support" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.support}><TenantSupportPage /></ActionGate>} />
            <Route element={<PlatformOwnerRoute />}>
              <Route path="/role-previews" element={<RoleDashboardPage />} />
              <Route path="/role-preview/:roleCode" element={<RoleDashboardPage />} />
            </Route>
            <Route path="/profile" element={<ProfilePage />} />
            <Route path="/self-service" element={<TenantUserRoute><SelfServicePage /></TenantUserRoute>} />
            {/* Selfies are personal data: no support-session bypass on either check-in screen. */}
            <Route path="/attendance/check-in" element={<TenantUserRoute><ActionGate anyOf={TENANT_ROUTE_ACTIONS.staffCheckIn} allowSupportSession={false}><StaffCheckInPage /></ActionGate></TenantUserRoute>} />
            <Route path="/attendance/check-ins/review" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.staffCheckInReview} allowSupportSession={false}><StaffCheckInReviewPage /></ActionGate>} />
            <Route path="/self-service/leave-requests" element={<TenantUserRoute><ActionGate anyOf={["STUDENT_LEAVE_APPLY"]} allowSupportSession={false}><StudentLeavePage /></ActionGate></TenantUserRoute>} />
            <Route path="/self-service/payslips" element={<TenantUserRoute><MyPayslipsPage /></TenantUserRoute>} />
            <Route path="/notices" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.notices}><NoticeBulletinPage /></ActionGate>} />
            <Route path="/communications" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.communications}><MessageComposerPage /></ActionGate>} />
            <Route path="/library" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.library}><LibraryCatalogPage /></ActionGate>} />
            <Route path="/transport" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.transport}><TransportRoutePage /></ActionGate>} />
            <Route path="/executive-dashboard" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.reports}><ExecutiveDashboardPage /></ActionGate>} />
            <Route path="/sessions" element={<SessionsPage />} />
            <Route path="/finance/structures" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.financeConfiguration}><FeeStructureManagementPage /></ActionGate>} />
            <Route path="/finance/invoices" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.feeInvoices}><StudentFeeInvoicesPage /></ActionGate>} />
            <Route path="/finance/collect" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.feeCollection}><CollectFeesPage /></ActionGate>} />
            <Route path="/finance/accounts" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.studentFeeAccount}><StudentAccountPage /></ActionGate>} />
            <Route path="/finance/receipts" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.feeReceipts}><ReceiptsPage /></ActionGate>} />
            <Route path="/finance/discounts" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.discountRequests}><DiscountRequestsPage /></ActionGate>} />
            <Route path="/finance/late-fees" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.lateFees}><LateFeesPage /></ActionGate>} />
            <Route path="/finance/scholarships" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.scholarships}><ScholarshipsPage /></ActionGate>} />
            <Route path="/finance/payments" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.feePayments}><FeePaymentPortalPage /></ActionGate>} />
            <Route path="/documents/id-cards" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.identityCards} allowSupportSession={false}><IdCardManagementPage /></ActionGate>} />
            <Route path="/documents/certificates" element={<ActionGate anyOf={TENANT_ROUTE_ACTIONS.certificates} allowSupportSession={false}><CertificateRequestPage /></ActionGate>} />
            <Route path="/governance" element={<ActionGate allowSupportSession={false} anyOf={[...TENANT_ROUTE_ACTIONS.confidentialGrievances, ...TENANT_ROUTE_ACTIONS.grievanceSubmission, ...TENANT_ROUTE_ACTIONS.disciplinaryIncidents]}><SectionHub allowSupportSession={false} ariaLabel="Governance sections" tabs={[
              { id: "grievances", label: "Grievances", anyOf: TENANT_ROUTE_ACTIONS.confidentialGrievances, element: <GrievanceCaseManagementPage mode="review" /> },
              { id: "raise", label: "Raise a grievance", anyOf: TENANT_ROUTE_ACTIONS.grievanceSubmission, element: <GrievanceCaseManagementPage mode="submit" /> },
              { id: "disciplinary", label: "Disciplinary", anyOf: TENANT_ROUTE_ACTIONS.disciplinaryIncidents, element: <DisciplinaryIncidentManagementPage /> },
            ]} /></ActionGate>} />
            <Route path="/governance/grievances/submit" element={<Navigate to="/governance?tab=raise" replace />} />
            <Route path="/governance/grievances" element={<Navigate to="/governance?tab=grievances" replace />} />
            <Route path="/governance/disciplinary" element={<Navigate to="/governance?tab=disciplinary" replace />} />
          </Route>
        </Route>
      </Route>
      <Route path="/university/*" element={<PrefixRedirect from="/university" />} />
      <Route path="/tenants/students/*" element={<PrefixRedirect from="/tenants/students" />} />
      <Route path="/tenants/students" element={<PrefixRedirect from="/tenants/students" />} />
      <Route path="/tenants/users/*" element={<PrefixRedirect from="/tenants/users" />} />
      <Route path="/tenants/users" element={<PrefixRedirect from="/tenants/users" />} />
      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  );
}
