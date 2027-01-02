import { useCallback, useEffect, useState } from "react";
import { useFeedback, useInstitutions } from "../../../hooks";
import {
  Button,
  DataTable,
  DateField,
  EmptyState,
  ErrorState,
  PageHeader,
  Pagination,
  Panel,
  PermissionDeniedState,
  SearchBox,
  SelectField,
  SkeletonTable,
  StatusBadge,
} from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import { leaveService, type StudentLeaveRow } from "../api/leaveService";
import { useLoad } from "../hooks/useLoad";
import { leaveDates, leaveLength } from "../utils/leaveText";

const PAGE_SIZE = 25;
const STATUSES = [
  { value: "", label: "All" },
  { value: "PENDING", label: "Waiting" },
  { value: "APPROVED", label: "Approved" },
  { value: "REJECTED", label: "Rejected" },
  { value: "CANCELLED", label: "Cancelled" },
];
const NO_FILTER = { institutionId: "", status: "", from: "", to: "", search: "" };

/** UD-54: student leave for staff. The server decides which students, and who gets the reason and the medical paper. */
export default function StudentLeaveListPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { institutions } = useInstitutions(tenantId);
  const toast = useFeedback();
  const [filter, setFilter] = useState(NO_FILTER);
  const [typed, setTyped] = useState("");
  const [page, setPage] = useState(1);
  const [opening, setOpening] = useState("");

  const change = (next: Partial<typeof NO_FILTER>) => {
    setFilter((current) => ({ ...current, ...next }));
    setPage(1);
  };

  // Search after a short pause, so each letter does not start its own request.
  useEffect(() => {
    if (typed === filter.search) return undefined;
    const timer = window.setTimeout(() => {
      setFilter((current) => ({ ...current, search: typed }));
      setPage(1);
    }, 350);
    return () => window.clearTimeout(timer);
  }, [typed, filter.search]);

  const wrongDates = Boolean(filter.from && filter.to && filter.to < filter.from);
  const load = useCallback(
    () => leaveService.studentLeave(tenantId ?? "", { ...filter, page, pageSize: PAGE_SIZE }),
    [tenantId, filter, page],
  );
  const { data, loading, error, denied, reload } = useLoad(load, Boolean(tenantId) && !wrongDates);

  async function openPaper(row: StudentLeaveRow) {
    if (!tenantId || !row.documentFileId) return;
    setOpening(row.leaveRequestId);
    try {
      await leaveService.downloadPaper(tenantId, row.documentFileId, `medical-paper-${row.studentCode ?? "student"}`);
    } catch (cause) {
      toast.error(cause, { title: "The medical paper could not be opened" });
    } finally {
      setOpening("");
    }
  }

  const filtered = Boolean(filter.institutionId || filter.status || filter.from || filter.to || filter.search);
  const severalInstitutions = institutions.length > 1;
  // Someone who gets no reasons or papers does not need two empty columns.
  const withDetails = Boolean(data?.items.some((row) => row.detailsVisible));
  const headers = [
    "Student", "Class", ...(severalInstitutions ? ["Institution"] : []), "Dates", "Length", "Status",
    ...(withDetails ? ["Reason", "Medical paper"] : []),
  ];

  return (
    <div className="app-page">
      <PageHeader
        title="Student leave"
        description="Leave of the students you teach or manage. Approved leave still counts as absent."
      />
      {denied ? (
        <PermissionDeniedState details={denied} />
      ) : (
        <Panel
          title="Leave requests"
          description="Only the approver and the College or School Admin see the reason and the medical paper. Each time a paper is opened, it is recorded."
        >
          <div className="app-filter-bar" role="search">
            <SearchBox label="Search" value={typed} onChange={setTyped} placeholder="Student name or code" />
            {severalInstitutions && (
              <SelectField
                id="student-leave-institution"
                label="Institution"
                value={filter.institutionId}
                onChange={(event) => change({ institutionId: event.target.value })}
                options={[
                  { value: "", label: "All institutions" },
                  ...institutions.map((item) => ({ value: item.institutionId, label: item.institutionName })),
                ]}
              />
            )}
            <SelectField id="student-leave-status" label="Status" value={filter.status} onChange={(event) => change({ status: event.target.value })} options={STATUSES} />
            <DateField id="student-leave-from" label="From date" value={filter.from} onChange={(event) => change({ from: event.target.value })} />
            <DateField
              id="student-leave-to"
              label="To date"
              value={filter.to}
              min={filter.from || undefined}
              error={wrongDates ? "This is before the From date." : undefined}
              onChange={(event) => change({ to: event.target.value })}
            />
            {filtered && (
              <Button variant="secondary" onClick={() => { setTyped(""); setFilter(NO_FILTER); setPage(1); }}>Clear filters</Button>
            )}
          </div>
          {wrongDates ? null : error ? (
            <ErrorState title="Student leave could not be loaded" message={error} action={<Button variant="secondary" onClick={reload}>Try again</Button>} />
          ) : !data ? (
            <SkeletonTable columns={6} rows={6} />
          ) : data.items.length === 0 ? (
            <EmptyState
              icon="calendar"
              title={filtered ? "No leave matches these filters" : "No student leave yet"}
              description={filtered ? "Change or clear the filters to see more." : "Leave that students or parents ask for appears here."}
            />
          ) : (
            <>
              <DataTable headers={headers} pagination={false} ariaLabel="Student leave">
                {data.items.map((row) => (
                  <tr key={row.leaveRequestId}>
                    <td>
                      <strong>{row.studentName}</strong>
                      {row.studentCode && <p className="app-card__meta">{row.studentCode}</p>}
                    </td>
                    <td>{row.sectionLabel || "—"}</td>
                    {severalInstitutions && <td>{row.institutionName}</td>}
                    <td>{leaveDates(row.fromDate, row.toDate)}</td>
                    <td>{leaveLength(row.unit, row.days)}</td>
                    <td><StatusBadge status={row.status} label={STATUSES.find((item) => item.value === row.status)?.label} /></td>
                    {withDetails && <td>{row.reason || "—"}</td>}
                    {withDetails && (
                      <td>
                        {row.documentFileId ? (
                          <Button
                            size="sm"
                            variant="secondary"
                            busy={opening === row.leaveRequestId}
                            aria-label={`Open the medical paper of ${row.studentName}`}
                            onClick={() => void openPaper(row)}
                          >
                            Open paper
                          </Button>
                        ) : "—"}
                      </td>
                    )}
                  </tr>
                ))}
              </DataTable>
              <Pagination
                ariaLabel="Student leave pages"
                currentPage={data.page}
                totalPages={Math.ceil(data.totalCount / data.pageSize)}
                totalItems={data.totalCount}
                pageSize={data.pageSize}
                currentItemsCount={data.items.length}
                disabled={loading}
                onPageChange={setPage}
              />
            </>
          )}
        </Panel>
      )}
    </div>
  );
}
