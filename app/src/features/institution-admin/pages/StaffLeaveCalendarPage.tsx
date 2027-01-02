import { useCallback, useEffect, useMemo, useState } from "react";
import { useParams } from "react-router-dom";
import { useAppSelector } from "../../../store/hooks";
import { institutionService, type DepartmentItem } from "../api/institutionService";
import { useInstitutions } from "../../../hooks";
import { leaveService } from "../../leave/api/leaveService";
import { formatDay, formatMonthYear } from "../lib/formatDate";
import "../institutionAdmin.css";
import { staffLeaveCalendarService, type StaffAwayItem } from "../api/staffLeaveCalendarService";
import { getApiErrorMessage } from "../../../services/apiHelper";
import {
  Button,
  CheckboxField,
  DataTable,
  EmptyState,
  ErrorState,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  SkeletonTable,
  TextField,
  toast,
} from "../../../design-system/components";

function localDate(date: Date) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return year + "-" + month + "-" + day;
}

function uniqueStaff(items: StaffAwayItem[]) {
  return Array.from(new Map(items.map((item) => [item.staffProfileId, item])).values());
}

export default function StaffLeaveCalendarPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const { institutionId = "" } = useParams<{ institutionId: string }>();
  const today = new Date();
  const { institutions } = useInstitutions(tenantId, { enabled: Boolean(institutionId) });
  const institutionType =
    institutions.find((item) => item.institutionId === institutionId)?.institutionType ?? "";
  const [month, setMonth] = useState(
    `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}`,
  );
  const [view, setView] = useState<"MONTH" | "LIST">("MONTH");
  const [departmentId, setDepartmentId] = useState("");
  const [departments, setDepartments] = useState<DepartmentItem[]>([]);
  const [classTeachersOnly, setClassTeachersOnly] = useState(false);
  const [selectedDate, setSelectedDate] = useState("");
  const [items, setItems] = useState<StaffAwayItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [denied, setDenied] = useState(false);
  const [error, setError] = useState("");
  const [openingFile, setOpeningFile] = useState("");

  const [year, monthNumber] = month.split("-").map(Number);
  const from = `${month}-01`;
  const through = localDate(new Date(year, monthNumber, 0));
  const isSchool = institutionType.toUpperCase().includes("SCHOOL");
  const isCollege = institutionType.toUpperCase().includes("COLLEGE");
  const title = isSchool ? "Staff away" : isCollege ? "Faculty away" : "Staff away";
  const monthTitle = formatMonthYear(year, monthNumber);

  const load = useCallback(async () => {
    if (
      !tenantId ||
      !institutionId ||
      !/^\d{4}-\d{2}$/.test(month) ||
      monthNumber < 1 ||
      monthNumber > 12
    ) {
      setError(
        "Choose a valid institution and month. Return to the institution page or contact your Admin.",
      );
      setLoading(false);
      return;
    }
    setLoading(true);
    setError("");
    setDenied(false);
    try {
      const result = await staffLeaveCalendarService.list(tenantId, institutionId, from, through, {
        ...(isCollege && departmentId ? { departmentId } : {}),
        ...(isSchool ? { classTeachersOnly } : {}),
      });
      setItems(result.data);
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(
        status === 403
          ? "You do not have access to view staff absences. Ask your Admin to review your access, or contact EDU 360 support."
          : "Approved leave could not be loaded. Check the selected month and filters, then retry; contact your Admin or EDU 360 support if the problem continues.",
      );
    } finally {
      setLoading(false);
    }
  }, [
    tenantId,
    institutionId,
    month,
    monthNumber,
    from,
    through,
    isCollege,
    departmentId,
    isSchool,
    classTeachersOnly,
  ]);

  useEffect(() => {
    if (!tenantId || !institutionId || !isCollege) {
      setDepartments([]);
      setDepartmentId("");
      return;
    }
    let active = true;
    institutionService
      .listDepartments(tenantId, institutionId)
      .then((result) => {
        if (active) setDepartments(result.filter((item) => item.status === "ACTIVE"));
      })
      .catch(() => {
        if (active) setDepartments([]);
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, isCollege]);

  useEffect(() => {
    void load();
  }, [load]);

  const dayCells = useMemo(() => {
    const firstDayOffset = new Date(year, monthNumber - 1, 1).getDay();
    const dayCount = new Date(year, monthNumber, 0).getDate();
    return [
      ...Array.from({ length: firstDayOffset }, (_, index) => ({
        key: `blank-${index}`,
        day: 0,
        date: "",
      })),
      ...Array.from({ length: dayCount }, (_, index) => {
        const day = index + 1;
        return { key: `day-${day}`, day, date: `${month}-${String(day).padStart(2, "0")}` };
      }),
    ];
  }, [year, monthNumber, month]);

  // Count each day once for the whole month, instead of filtering every item in every cell.
  const awayCountByDate = useMemo(() => {
    const counts = new Map<string, number>();
    for (const cell of dayCells) {
      if (!cell.day) continue;
      counts.set(
        cell.date,
        uniqueStaff(items.filter((item) => item.startDate <= cell.date && item.endDate >= cell.date))
          .length,
      );
    }
    return counts;
  }, [dayCells, items]);

  const selectedItems = useMemo(
    () =>
      selectedDate
        ? uniqueStaff(
            items.filter((item) => item.startDate <= selectedDate && item.endDate >= selectedDate),
          )
        : [],
    [items, selectedDate],
  );

  // Fetched with the sign-in token; a plain link would be refused.
  const openDocument = async (fileId: string) => {
    setOpeningFile(fileId);
    try {
      await leaveService.downloadPaper(tenantId, fileId, "supporting-document");
    } catch (cause) {
      toast.error("The document could not be opened", getApiErrorMessage(cause));
    } finally {
      setOpeningFile("");
    }
  };

  const downloadCell = (item: StaffAwayItem) => {
    if (!item.documentFileId) return "—";
    if (item.documentScanStatus === "PENDING") return "Document scan pending";
    if (item.documentScanStatus !== "CLEAN") return "Document unavailable";
    const fileId = item.documentFileId;
    return (
      <Button
        size="sm"
        variant="secondary"
        busy={openingFile === fileId}
        onClick={() => void openDocument(fileId)}
      >
        Download document
      </Button>
    );
  };

  return (
    <div className="app-page">
      <PageHeader
        title={title}
        description={
          isSchool
            ? "See which staff members are away each day. Use the month grid to check cover needs, or switch to the list view. School filters include class teachers."
            : isCollege
              ? "See which faculty and staff are away each day. Use the month grid to check cover needs, or filter the list by department."
              : "See approved staff absences for the selected month. Ask your Admin to confirm the institution type if this wording is unexpected."
        }
      />
      <div className="app-filter-bar">
        <TextField
          id="away-month"
          label="Month"
          type="month"
          value={month}
          onChange={(event) => {
            setMonth(event.target.value);
            setSelectedDate("");
          }}
        />
        {isCollege && (
          <SelectField
            id="away-department"
            label="Department"
            value={departmentId}
            onChange={(event) => {
              setDepartmentId(event.target.value);
              setSelectedDate("");
            }}
            options={[
              { value: "", label: "All departments" },
              ...departments.map((item) => ({
                value: item.departmentId,
                label: item.departmentName,
              })),
            ]}
          />
        )}
        {isSchool && (
          <CheckboxField
            id="away-class-teachers"
            label="Class teachers only"
            checked={classTeachersOnly}
            onChange={(event) => {
              setClassTeachersOnly(event.target.checked);
              setSelectedDate("");
            }}
          />
        )}
        <Button variant="secondary" onClick={() => void load()} busy={loading} disabled={loading}>
          Refresh calendar
        </Button>
      </div>
      <div className="ia-row" role="group" aria-label="Calendar view">
        <Button
          variant={view === "MONTH" ? "primary" : "secondary"}
          onClick={() => setView("MONTH")}
          aria-pressed={view === "MONTH"}
        >
          Month view
        </Button>
        <Button
          variant={view === "LIST" ? "primary" : "secondary"}
          onClick={() => setView("LIST")}
          aria-pressed={view === "LIST"}
        >
          List view
        </Button>
      </div>
      {denied && (
        <Notice tone="danger" inline>
          {error}
        </Notice>
      )}
      {!denied && error && (
        <ErrorState
          title="Approved leave could not load"
          message={error}
          action={
            <Button variant="secondary" onClick={() => void load()}>
              Retry
            </Button>
          }
        />
      )}
      {loading ? (
        <SkeletonTable rows={5} columns={4} />
      ) : (
        !error && (
          <>
            {view === "MONTH" ? (
              <Panel
                title={monthTitle}
                description="Each day shows the number of distinct staff members away. Select a day to see the names."
              >
                <div className="ia-calendar-scroll">
                <div className="ia-calendar">
                  {["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"].map((day) => (
                    <strong key={day} className="ia-calendar__weekday">
                      {day}
                    </strong>
                  ))}
                  {dayCells.map((cell) => {
                    if (!cell.day) return <div key={cell.key} aria-hidden="true" />;
                    const awayCount = awayCountByDate.get(cell.date) ?? 0;
                    return (
                      <Button
                        key={cell.key}
                        variant={selectedDate === cell.date ? "primary" : "tertiary"}
                        block
                        size="sm"
                        className="app-leave-calendar-day"
                        aria-label={`${formatDay(cell.date)}: ${awayCount} staff away`}
                        aria-pressed={selectedDate === cell.date}
                        onClick={() => setSelectedDate(cell.date)}
                      >
                        <span>{cell.day}</span>
                        <strong>{awayCount} away</strong>
                      </Button>
                    );
                  })}
                </div>
                </div>
                {items.length === 0 && (
                  <EmptyState
                    title="No approved leave this month."
                    description="There are no approved staff absences for this month and filter. If an absence is missing, ask the approver or your Admin to check its status."
                  />
                )}
                {selectedDate && (
                  <div className="app-stack ia-section">
                    <h3>Staff away on {formatDay(selectedDate)}</h3>
                    {selectedItems.length === 0 ? (
                      <Notice tone="info" inline>
                        No staff are recorded as away on this day. If you expected an absence, ask
                        the approver to check its status.
                      </Notice>
                    ) : (
                      <DataTable
                        headers={["Staff member", "Role / designation", "Supporting document"]}
                        empty={false}
                      >
                        {selectedItems.map((item) => (
                          <tr key={item.staffProfileId}>
                            <td>{item.staffName}</td>
                            <td>{item.designation || "Not recorded"}</td>
                            <td>{downloadCell(item)}</td>
                          </tr>
                        ))}
                      </DataTable>
                    )}
                  </div>
                )}
              </Panel>
            ) : items.length === 0 ? (
              <EmptyState
                title="No approved leave this month."
                description="There are no approved staff absences for this month and filter. If an absence is missing, ask the approver or your Admin to check its status."
              />
            ) : (
              <DataTable
                headers={[
                  "Staff member",
                  "Role / designation",
                  "Away dates",
                  "Supporting document",
                ]}
                empty={false}
              >
                {items.map((item, index) => (
                  <tr key={item.staffProfileId + item.startDate + index}>
                    <td>{item.staffName}</td>
                    <td>{item.designation || "Not recorded"}</td>
                    <td>
                      {formatDay(item.startDate)} to {formatDay(item.endDate)}
                    </td>
                    <td>{downloadCell(item)}</td>
                  </tr>
                ))}
              </DataTable>
            )}
          </>
        )
      )}
    </div>
  );
}
