import { useCallback, useEffect, useState } from "react";
import {
  Badge,
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  PageHeader,
  Pagination,
  Panel,
  PermissionDeniedState,
  SelectField,
} from "../../../design-system/components";
import { useFeedback, useInstitutions } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useInstitutionList } from "../../learning/api/useInstitutionList";
import { RISK_PAGE_SIZE, riskApi, type RiskClass, type RiskLevelFilter, type RiskRow } from "../api/riskApi";
import { RiskStudentDialog } from "../components/RiskStudentDialog";
import { STAFF_LEVEL, percentText, staffReason } from "../riskText";
import "../risk.css";

const START = { level: "AT_RISK" as RiskLevelFilter, sectionId: "", reason: "", page: 0 };

export default function StudentsAtRiskPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const toast = useFeedback();
  const institutionList = useInstitutions(tenantId);
  const [institutionId, setInstitutionId] = useState("");
  const [filters, setFilters] = useState(START);
  const [classes, setClasses] = useState<{ institutionId: string; rows: RiskClass[] } | null>(null);
  const [open, setOpen] = useState<RiskRow | null>(null);

  const { level, sectionId, reason, page } = filters;
  const load = useCallback(
    () => riskApi.list(tenantId, institutionId, { level, sectionId, reason, page }),
    [tenantId, institutionId, level, sectionId, reason, page],
  );
  const list = useInstitutionList(
    tenantId && institutionId ? [tenantId, institutionId, level, sectionId, reason, page].join("|") : "",
    load,
  );

  useEffect(() => {
    if (!tenantId || !institutionId) return undefined;
    let active = true;
    // The class filter is a help only: without it the list still works.
    riskApi
      .classes(tenantId, institutionId)
      .then((rows) => active && setClasses({ institutionId, rows }))
      .catch(() => active && setClasses({ institutionId, rows: [] }));
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);

  const chooseInstitution = useCallback((id: string) => {
    setInstitutionId(id);
    setFilters(START);
  }, []);
  const filter = (change: Partial<typeof START>) => setFilters((old) => ({ ...old, page: 0, ...change }));

  const data = list.data;
  const rows = data?.items ?? [];
  const classRows = classes?.institutionId === institutionId ? classes.rows : [];
  const filtered = Boolean(sectionId || reason) || level !== "AT_RISK";
  const counts = data?.counts;

  return (
    <div className="app-page">
      <PageHeader title="Students at risk" description="Students who may need help, and why." />
      <InstitutionPicker
        id="risk-institution"
        institutions={institutionList.institutions}
        loading={institutionList.loading}
        value={institutionId}
        onChange={chooseInstitution}
      />
      {institutionList.error ? (
        <ErrorState
          title="Institutions could not be loaded"
          message={toast.message(institutionList.error)}
          action={
            <Button variant="secondary" onClick={() => void institutionList.reload()}>
              Try again
            </Button>
          }
        />
      ) : list.denied ? (
        <PermissionDeniedState details={list.denied} />
      ) : !institutionId && !institutionList.loading ? (
        <EmptyState title="Choose an institution" description="Choose an institution to see its students at risk." />
      ) : (
        <Panel
          title="Students"
          description={
            counts
              ? `${counts.atRisk} at risk: ${counts.critical} critical attendance, ${counts.warning} warning attendance`
              : "The list updates within a few minutes after attendance or results change."
          }
        >
          <div className="app-filter-bar">
            <SelectField
              id="risk-level"
              label="Level"
              value={level}
              onChange={(event) => filter({ level: event.target.value as RiskLevelFilter })}
              options={[
                { value: "AT_RISK", label: "All at risk" },
                { value: "CRITICAL", label: "Critical attendance" },
                { value: "WARNING", label: "Warning attendance" },
                { value: "ALL", label: "All students" },
              ]}
            />
            <SelectField
              id="risk-class"
              label="Class"
              value={sectionId}
              onChange={(event) => filter({ sectionId: event.target.value })}
              options={[
                { value: "", label: "All classes" },
                ...classRows.map((item) => ({ value: item.sectionId, label: item.className })),
              ]}
            />
            <SelectField
              id="risk-reason"
              label="Reason"
              value={reason}
              onChange={(event) => filter({ reason: event.target.value })}
              options={[
                { value: "", label: "Any reason" },
                { value: "LOW_ATTENDANCE", label: "Low attendance" },
                { value: "ABSENT_IN_A_ROW", label: "Absent in a row" },
                { value: "LOW_MARKS", label: "Below pass mark" },
                { value: "MISSED_ASSIGNMENTS", label: "Missed assignments" },
              ]}
            />
          </div>
          {list.error ? (
            <ErrorState
              title="Students could not be loaded"
              message={list.error}
              action={
                <Button variant="secondary" onClick={() => void list.reload()}>
                  Try again
                </Button>
              }
            />
          ) : (
            <>
              <DataTable
                ariaLabel="Students at risk"
                headers={["Student", "Class", "Attendance", "Level", "Reasons", "Actions"]}
                pagination={false}
                loading={list.loading || institutionList.loading}
                loadingLabel="Loading students"
                empty={rows.length === 0}
                emptyMessage={
                  filtered ? "No students match these filters." : "No students are at risk right now."
                }
              >
                {rows.map((row) => {
                  const badge = STAFF_LEVEL[row.level ?? "NORMAL"];
                  return (
                    <tr key={row.enrollmentId}>
                      <td>
                        {row.studentName}
                        <p className="app-hint">{row.studentCode}</p>
                      </td>
                      <td>{row.className}</td>
                      <td>{percentText(row.attendancePercent)}</td>
                      <td>
                        <Badge tone={badge.tone}>{badge.label}</Badge>
                      </td>
                      <td>
                        {row.reasons.length === 0 ? (
                          "None"
                        ) : (
                          <ul className="risk-reasons risk-reasons--plain">
                            {row.reasons.map((item) => (
                              <li key={item}>{staffReason(item, row)}</li>
                            ))}
                          </ul>
                        )}
                      </td>
                      <td>
                        <Button
                          size="sm"
                          variant="secondary"
                          aria-label={`Remarks for ${row.studentName}`}
                          onClick={() => setOpen(row)}
                        >
                          {row.remarkCount > 0 ? `Remarks (${row.remarkCount})` : "Remarks"}
                        </Button>
                      </td>
                    </tr>
                  );
                })}
              </DataTable>
              {data && data.total > RISK_PAGE_SIZE && (
                <Pagination
                  currentPage={page + 1}
                  totalPages={Math.ceil(data.total / RISK_PAGE_SIZE)}
                  totalItems={data.total}
                  pageSize={RISK_PAGE_SIZE}
                  currentItemsCount={rows.length}
                  showPageSize={false}
                  ariaLabel="Students at risk pages"
                  onPageChange={(next) => setFilters((old) => ({ ...old, page: next - 1 }))}
                />
              )}
            </>
          )}
        </Panel>
      )}
      {open && (
        <RiskStudentDialog
          key={open.enrollmentId}
          tenantId={tenantId}
          institutionId={institutionId}
          row={open}
          onClose={() => setOpen(null)}
          onChanged={() => void list.reload()}
        />
      )}
    </div>
  );
}
