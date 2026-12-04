import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Button, PageHeader, Panel, Tabs } from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { userManagementService, type UserSummary } from "../../user-management/api/userManagementService";
import {
  campusOperationsApi, type BookCopy, type CatalogBook, type Circulation, type FinePolicy,
  type LibraryFine, type LibraryReservation,
} from "../api/campusOperationsApi";

const NO_ACTIONS: string[] = [];
const weekdays = [{ id: 1, label: "Mon" }, { id: 2, label: "Tue" }, { id: 3, label: "Wed" },
  { id: 4, label: "Thu" }, { id: 5, label: "Fri" }, { id: 6, label: "Sat" }, { id: 7, label: "Sun" }];

function libraryStatusLabel(value: string): string {
  const labels: Record<string,string> = {
    AVAILABLE:"Available",ISSUED:"Issued",OVERDUE:"Overdue",LOST:"Lost",WITHDRAWN:"Withdrawn",
    PENDING:"Awaiting approval",APPROVED:"Approved",REJECTED:"Not approved",WAIVED:"Waived",
    OUTSTANDING:"Outstanding",PAID:"Paid",WAITING:"Waiting"
  };
  return labels[value] ?? "Status update";
}

export default function LibraryCatalogPage() {
  const tenant = useAppSelector((s) => s.auth.user?.tenantId ?? "");
  const institution = useActiveInstitutionId();
  const actions = useAppSelector((s) => s.tenantPermissions.current?.allowedActions ?? NO_ACTIONS);
  const can = useCallback((action: string) => actions.includes(action), [actions]);
  const canView = ["BOOK_SEARCH_RESERVE","BOOK_ISSUE_RETURN","RESERVATION_MANAGE","FINE_COLLECT",
    "CONCESSION_REQUEST","CONCESSION_APPROVE","LIBRARY_SETTINGS_SET","CATALOG_MANAGE"].some(can);

  const [query, setQuery] = useState("");
  // One job per tab instead of eight panels in one long page. Empty = the first tab this person may use.
  const [tab, setTab] = useState("");
  const [books, setBooks] = useState<CatalogBook[]>([]);
  const [copies, setCopies] = useState<BookCopy[]>([]);
  const [circulations, setCirculations] = useState<Circulation[]>([]);
  const [fines, setFines] = useState<LibraryFine[]>([]);
  const [fineWaivers, setFineWaivers] = useState<Array<{ reason: string; status: string; requested_at: string; decided_at: string | null; title: string; borrower_role: string; amount: number; amount_paid: number; waived_amount: number; outstanding_balance: number }>>([]);
  const [waiverReasons, setWaiverReasons] = useState<Record<string, string>>({});
  const [reservations, setReservations] = useState<LibraryReservation[]>([]);
  const [overdue, setOverdue] = useState<Array<{ circulation_id: string; title: string; borrower_user_id: string; borrower_role: string; due_date: string; calendar_days_overdue: number; accrued_fine: number }>>([]);
  const [borrowers, setBorrowers] = useState<UserSummary[]>([]);
  const [renewalDueDates, setRenewalDueDates] = useState<Record<string, string>>({});
  const [policy, setPolicy] = useState<FinePolicy | null>(null);
  const [memberPolicies, setMemberPolicies] = useState<Array<{ member_type: "STUDENT" | "STAFF"; grace_period_days: number; daily_amount: number; maximum_amount: number; max_renewals: number }>>([]);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);

  const [title, setTitle] = useState("");
  const [author, setAuthor] = useState("");
  const [isbn, setIsbn] = useState("");
  const [category, setCategory] = useState("");
  const [copyCount, setCopyCount] = useState("1");
  const [manageBookId, setManageBookId] = useState("");
  const [accessionNumber, setAccessionNumber] = useState("");
  const [managedCopies, setManagedCopies] = useState<BookCopy[]>([]);

  const [issueBookId, setIssueBookId] = useState("");
  const [issueCopyId, setIssueCopyId] = useState("");
  const [borrowerId, setBorrowerId] = useState("");
  const [dueDate, setDueDate] = useState("");

  const [reserveBookId, setReserveBookId] = useState("");
  const [reserveBorrowerId, setReserveBorrowerId] = useState("");

  const [grace, setGrace] = useState("0");
  const [dailyAmount, setDailyAmount] = useState("5");
  const [dayBasis, setDayBasis] = useState<"CALENDAR_DAYS" | "WORKING_DAYS">("CALENDAR_DAYS");
  const [cap, setCap] = useState("500");
  const [workingDays, setWorkingDays] = useState<number[]>([1, 2, 3, 4, 5, 6]);

  const load = useCallback(async () => {
    if (!tenant || !institution || !canView) {
      setLoading(false); setBooks([]); setCopies([]); setManagedCopies([]); setCirculations([]);
      setReservations([]); setFines([]); setFineWaivers([]); setOverdue([]); setPolicy(null); setMemberPolicies([]);
      return;
    }
    setLoading(true); setError(""); setBooks([]); setCirculations([]); setReservations([]); setFines([]); setPolicy(null); setCopies([]); setManagedCopies([]);
    try {
      if (can("BOOK_SEARCH_RESERVE") || can("BOOK_ISSUE_RETURN") || can("CATALOG_MANAGE")) {
        setBooks(await campusOperationsApi.catalog(tenant, institution, query));
      }
      if (can("BOOK_ISSUE_RETURN")) {
        setCirculations(await campusOperationsApi.circulations(tenant, institution));
        setOverdue(await campusOperationsApi.overdue(tenant, institution));
      }
      if (can("RESERVATION_MANAGE")) setReservations(await campusOperationsApi.reservations(tenant, institution));
      if (can("FINE_COLLECT") || can("CONCESSION_REQUEST")) setFines(await campusOperationsApi.fines(tenant, institution));
      if (can("CONCESSION_REQUEST") || can("CONCESSION_APPROVE")) setFineWaivers(await campusOperationsApi.fineWaivers(tenant, institution));
      if (can("LIBRARY_SETTINGS_SET")) {
        const current = await campusOperationsApi.finePolicy(tenant, institution);
        setPolicy(current);
        setGrace(String(current.grace_period_days));
        setDailyAmount(String(current.daily_amount));
        setDayBasis(current.day_basis);
        setCap(String(current.fine_cap));
        const parsed = Array.isArray(current.working_days) ? current.working_days :
          typeof current.working_days === "string" ? JSON.parse(current.working_days) as number[] : [];
        setWorkingDays(parsed);
        setMemberPolicies(await campusOperationsApi.memberFinePolicies(tenant, institution));
      }
    } catch {
      setError("Library data could not be loaded. Check your institution access or connection, then contact your Library Admin if it continues.");
    } finally { setLoading(false); }
  }, [tenant, institution, query, can, canView]);

  useEffect(() => { void load(); }, [load]);
  useEffect(() => {
    if (!tenant || !institution || !(can("BOOK_ISSUE_RETURN") || can("RESERVATION_MANAGE") || can("CONCESSION_REQUEST"))) return;
    userManagementService.listUsers(tenant, { scopeType: "INSTITUTION", institutionId: institution })
      .then((result) => setBorrowers(result.data?.users ?? []))
      .catch(() => setBorrowers([]));
  }, [tenant, institution, can]);

  const borrowerName = (userId: string) => borrowers.find((person) => person.userAccountId === userId)?.displayName ?? "Assigned member";

  const loadCopies = useCallback(async (bookId: string) => {
    if (!tenant || !institution || !bookId || !(can("BOOK_SEARCH_RESERVE") || can("BOOK_ISSUE_RETURN") || can("CATALOG_MANAGE"))) { setCopies([]); return; }
    setCopies([]);
    try {
      const result = await campusOperationsApi.copies(tenant, institution, bookId);
      const available = result.filter((copy) => copy.status === "AVAILABLE");
      setCopies(available);
      setIssueCopyId(available[0]?.id ?? "");
    } catch {
      setCopies([]);
      setIssueCopyId("");
      setError("Available copies could not be loaded. Check the selected title and institution access, then contact your Library Admin.");
    }
  }, [tenant, institution, can]);

  useEffect(() => { void loadCopies(issueBookId); }, [issueBookId, loadCopies]);

  const loadManagedCopies = useCallback(async () => {
    if (!tenant || !institution || !manageBookId || !can("CATALOG_MANAGE")) { setManagedCopies([]); return; }
    setManagedCopies([]);
    try { setManagedCopies(await campusOperationsApi.copies(tenant, institution, manageBookId)); }
    catch { setManagedCopies([]); setError("Book copies could not be loaded. Check the selected catalogue title and institution access, then contact your Library Admin."); }
  }, [tenant, institution, manageBookId, can]);
  useEffect(() => { void loadManagedCopies(); }, [loadManagedCopies]);

  async function submit(event: FormEvent, task: () => Promise<unknown>, success: string) {
    event.preventDefault();
    setBusy(true); setError(""); setNotice("");
    try { const result = await task(); const resultMessage = result && typeof result === "object" && "message" in result ? String((result as { message?: unknown }).message ?? success) : success + " Check the updated library register; contact your Library Admin if the change does not appear."; setNotice(resultMessage); await load(); }
    catch { setError("The operation could not be completed. Check the selected records and permissions, then contact your Admin if it continues."); }
    finally { setBusy(false); }
  }

  const policyValue = policy;
  const tabItems = [
    ...((can("BOOK_SEARCH_RESERVE") || can("BOOK_ISSUE_RETURN") || can("CATALOG_MANAGE")) ? [{ id: "catalog", label: "Catalogue" }] : []),
    ...(can("BOOK_ISSUE_RETURN") ? [{ id: "circulation", label: "Issue and return" }] : []),
    ...(can("RESERVATION_MANAGE") ? [{ id: "reservations", label: "Reservations" }] : []),
    ...((can("FINE_COLLECT") || can("CONCESSION_REQUEST")) ? [{ id: "fines", label: "Fines" }] : []),
    ...(can("LIBRARY_SETTINGS_SET") ? [{ id: "rules", label: "Fine rules" }] : []),
  ];
  const activeTab = tabItems.some((item) => item.id === tab) ? tab : (tabItems[0]?.id ?? "");
  return <main className="app-page">
    <PageHeader title="Library" description="Manage the catalogue, circulation, reservations and member-specific fines for this institution. Borrower rules distinguish students and staff." />
    {!canView && <p role="alert" className="text-[var(--color-status-warning-fg)]">You do not have permission to view library operations for this institution. Ask your Admin to grant the appropriate library access.</p>}
    {loading && <p role="status">Loading library data…</p>}{busy && <p role="status" className="text-sm text-[var(--color-text-muted)]">A library operation is being saved…</p>}
    {error && <p role="alert">{error}</p>}
    {notice && <p role="status">{notice}</p>}
    {tabItems.length > 0 && <Tabs ariaLabel="Library sections" activeId={activeTab} onChange={setTab} items={tabItems} />}

    {activeTab === "catalog" && <Panel title="Catalog"><div className="app-panel__body app-stack">
      <label className="app-form-field">Search title or ISBN <input className="app-input" value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Search books" /></label>
      {can("CATALOG_MANAGE") && <div className="app-form-section"><h3>Add a book</h3><form className="app-form-grid" onSubmit={(e) => submit(e, () => campusOperationsApi.addBook(tenant, {
        institutionId: institution, title, author, isbn, category, copies: Number(copyCount),
      }), "Book and copies added to the catalog.")}>
        <label className="app-form-field">Title <input className="app-input" required value={title} onChange={(e) => setTitle(e.target.value)} /></label>
        <label className="app-form-field">Author <input className="app-input" value={author} onChange={(e) => setAuthor(e.target.value)} /></label>
        <label className="app-form-field">ISBN <input className="app-input" value={isbn} onChange={(e) => setIsbn(e.target.value)} /></label>
        <label className="app-form-field">Category <input className="app-input" value={category} onChange={(e) => setCategory(e.target.value)} /></label>
        <label className="app-form-field">Number of copies <input className="app-input" required type="number" min="0" max="500" value={copyCount} onChange={(e) => setCopyCount(e.target.value)} /></label>
        <Button disabled={busy || !title.trim()} type="submit">Add book</Button>
      </form></div>}
      <div className="app-table-wrap"><table className="app-table"><thead><tr><th>Title</th><th>Author</th><th>ISBN</th><th>Available</th><th>Total</th></tr></thead>
        <tbody>{books.map((book) => <tr key={book.id}><td>{book.title}</td><td>{book.author ?? "—"}</td><td>{book.isbn ?? "—"}</td><td>{book.available_copies}</td><td>{book.total_copies}</td></tr>)}</tbody>
      </table></div>
      {!loading && books.length === 0 && <p>No catalogue items match this institution yet. Add a book if you have library-management access, or ask your Admin to check the catalogue setup.</p>}
      {can("CATALOG_MANAGE") && <div className="app-form-section">
        <h3>Manage individual copies</h3>
        <label className="app-form-field">Catalog item <select className="app-input" value={manageBookId} onChange={(e) => setManageBookId(e.target.value)}>
          <option value="">Select a book</option>{books.map((book) => <option key={book.id} value={book.id}>{book.title}</option>)}
        </select></label>
        <form className="app-form-grid" onSubmit={(e) => submit(e, async () => {
          await campusOperationsApi.addCopy(tenant, manageBookId, { institutionId: institution, accessionNumber });
          setAccessionNumber(""); await loadManagedCopies();
        }, "Book copy added.")}>
          <label className="app-form-field">Accession number <input className="app-input" required maxLength={80} value={accessionNumber} onChange={(e) => setAccessionNumber(e.target.value)} /></label>
          <Button type="submit" disabled={busy || !manageBookId || !accessionNumber.trim()}>Add copy</Button>
        </form>
        {managedCopies.length === 0 ? <p>No individual copies recorded for this item.</p> :
          <ul>{managedCopies.map((copy) => <li key={copy.id}>{copy.accession_number} — {libraryStatusLabel(copy.status)}
            {copy.status === "AVAILABLE" && <Button size="sm" variant="secondary" disabled={busy} onClick={() => {
              setBusy(true); setError(""); setNotice("");
              void campusOperationsApi.withdrawCopy(tenant, institution, copy.id).then(async () => { setNotice("The available copy was withdrawn from circulation. Refresh the catalogue and contact your Library Admin if the copy still appears."); await loadManagedCopies(); await load(); })
                .catch(() => setError("The copy was not withdrawn because it may already be issued or unavailable. Refresh the copy list and contact your Library Admin if the status looks incorrect.")).finally(() => setBusy(false));
            }}>Withdraw</Button>}
          </li>)}</ul>}
      </div>}
    </div></Panel>}

    {activeTab === "circulation" && <Panel title="Issue a copy"><div className="app-panel__body app-stack">
      <form className="app-form-grid" onSubmit={(e) => submit(e, () => campusOperationsApi.issueBook(tenant, {
        institutionId: institution, bookId: issueBookId, copyId: issueCopyId,
        borrowerUserId: borrowerId, dueDate,
      }), "Book copy issued.")}>
        <label className="app-form-field">Book <select className="app-input" required value={issueBookId} onChange={(e) => setIssueBookId(e.target.value)}>
          <option value="">Select a book</option>{books.filter((b) => b.available_copies > 0).map((b) => <option key={b.id} value={b.id}>{b.title} ({b.available_copies} available)</option>)}
        </select></label>
        <label className="app-form-field">Available copy <select className="app-input" required value={issueCopyId} onChange={(e) => setIssueCopyId(e.target.value)}>
          <option value="">Select copy</option>{copies.map((copy) => <option key={copy.id} value={copy.id}>{copy.accession_number}</option>)}
        </select></label>
        <label className="app-form-field">Borrower <select className="app-input" required value={borrowerId} onChange={(e) => setBorrowerId(e.target.value)}><option value="">Select a student or staff member</option>{borrowers.map((person) => <option key={person.userAccountId} value={person.userAccountId}>{person.displayName} ({person.userType})</option>)}</select></label>
        <label className="app-form-field">Due date <input className="app-input" required type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)} /></label>
        <Button type="submit" disabled={busy || !issueCopyId}>Issue book</Button>
      </form>
    </div></Panel>}

    {activeTab === "circulation" && <Panel title="Circulation register"><div className="app-panel__body app-stack">
      <div className="app-table-wrap"><table className="app-table"><thead><tr><th>Book / Copy</th><th>Borrower</th><th>Due</th><th>Status</th><th>Accrued fine</th><th>Action</th></tr></thead>
        <tbody>{circulations.map((item) => <tr key={item.id}><td>{item.title} / {item.accession_number ?? "—"}</td><td>{borrowerName(item.borrower_user_id)}</td><td>{item.due_date}</td><td>{item.status.replaceAll("_", " ").toLowerCase()}</td><td>{Number(item.current_fine).toFixed(2)}</td><td>{!item.returned_at && <Button size="sm" variant="secondary" disabled={busy} onClick={() => {
          setBusy(true); setError(""); setNotice("");
          void campusOperationsApi.returnBook(tenant, institution, item.id).then(async (result) => {
            const message=result && typeof result==="object" && "message" in result ? String((result as {message?:unknown}).message ?? "") : "";
            setNotice(message || "The book was returned and any applicable overdue fine was assessed. Review the outstanding fines register; contact your Library Admin if the amount looks incorrect.");
            await load();
          })
            .catch(() => setError("The book was not returned. Check that its circulation is still open and the copy belongs to this institution, then contact your Library Admin.")).finally(() => setBusy(false));
        }}>Return</Button>}</td></tr>)}</tbody>
      </table></div>
    </div></Panel>}

    {activeTab === "circulation" && <Panel title="Overdue register"><div className="app-panel__body app-stack">
      <div className="app-table-wrap"><table className="app-table"><thead><tr><th>Book</th><th>Borrower</th><th>Due date</th><th>Days overdue</th><th>Fine</th><th>Renew</th></tr></thead>
        <tbody>{overdue.map((item) => <tr key={item.circulation_id}>
          <td>{item.title}</td><td>{borrowerName(item.borrower_user_id)}</td><td>{item.due_date}</td>
          <td>{item.calendar_days_overdue}</td><td>INR {Number(item.accrued_fine).toFixed(2)}</td>
          <td><input className="app-input" aria-label={"New due date for " + item.title} type="date" value={renewalDueDates[item.circulation_id] ?? ""} onChange={(e) => setRenewalDueDates((current) => ({ ...current, [item.circulation_id]: e.target.value }))} />
            <Button size="sm" variant="secondary" disabled={busy || !renewalDueDates[item.circulation_id]} onClick={() => {
              setBusy(true); setError(""); setNotice("");
              void campusOperationsApi.renewBook(tenant,institution,item.circulation_id,renewalDueDates[item.circulation_id])
                .then(async () => { setNotice("The book renewal was recorded with the new due date. Confirm the updated circulation entry; contact your Library Admin if it does not appear."); await load(); })
                .catch(() => setError("The book was not renewed. Check the member-type renewal limit, any waiting reservation and the new due date, then contact your Library Admin."))
                .finally(() => setBusy(false));
            }}>Renew</Button>
          </td>
        </tr>)}</tbody></table></div>
      {!loading && overdue.length === 0 && <p>No overdue books are currently recorded. Review the circulation list again after the next return, or contact your Library Admin if an item is missing.</p>}
    </div></Panel>}
    {activeTab === "reservations" && <Panel title="Reservations"><div className="app-panel__body app-stack">
      <form className="app-form-grid" onSubmit={(e) => submit(e, () => campusOperationsApi.reserveBook(tenant, {
        institutionId: institution, bookId: reserveBookId, borrowerUserId: reserveBorrowerId,
      }), "Reservation added to the queue.")}>
        <label className="app-form-field">Book <select className="app-input" required value={reserveBookId} onChange={(e) => setReserveBookId(e.target.value)}>
          <option value="">Select a book</option>{books.map((b) => <option key={b.id} value={b.id}>{b.title}</option>)}
        </select></label>
        <label className="app-form-field">Borrower <select className="app-input" required value={reserveBorrowerId} onChange={(e) => setReserveBorrowerId(e.target.value)}><option value="">Select a student or staff member</option>{borrowers.map((person) => <option key={person.userAccountId} value={person.userAccountId}>{person.displayName} ({person.userType})</option>)}</select></label>
        <Button type="submit" disabled={busy}>Reserve book</Button>
      </form>
      <ul>{reservations.map((r) => <li key={r.id}>{r.title} — queue #{r.queue_position} — {borrowerName(r.borrower_user_id)}</li>)}</ul>
    </div></Panel>}

    {activeTab === "rules" && <Panel title="Member-type fine rules"><div className="app-panel__body app-stack">
      <p>Set grace days, daily fine, maximum fine and renewal limit separately for students and staff.</p>
      {memberPolicies.map((item) => <form key={item.member_type} className="app-form-grid" onSubmit={(e) => {
        e.preventDefault(); setBusy(true); setError(""); setNotice("");
        void campusOperationsApi.updateMemberFinePolicy(tenant, { institutionId: institution, memberType: item.member_type, gracePeriodDays: item.grace_period_days, dailyAmount: item.daily_amount, maximumAmount: item.maximum_amount, maxRenewals: item.max_renewals })
          .then(async () => { setNotice(item.member_type + " fine rules were saved."); await load(); })
          .catch(() => setError("The member-type fine rules were not saved. Check grace days, daily fine, maximum fine and renewal limit, then contact your Library Admin."))
          .finally(() => setBusy(false));
      }}>
        <h3>{item.member_type === "STUDENT" ? "Students" : "Staff"}</h3>
        <label className="app-form-field">Grace days <input className="app-input" type="number" min="0" required value={item.grace_period_days} onChange={e => setMemberPolicies(current => current.map(p => p.member_type === item.member_type ? { ...p, grace_period_days: Number(e.target.value) } : p))} /></label>
        <label className="app-form-field">Daily fine (INR) <input className="app-input" type="number" min="0" step="0.01" required value={item.daily_amount} onChange={e => setMemberPolicies(current => current.map(p => p.member_type === item.member_type ? { ...p, daily_amount: Number(e.target.value) } : p))} /></label>
        <label className="app-form-field">Maximum fine (INR) <input className="app-input" type="number" min="0" step="0.01" required value={item.maximum_amount} onChange={e => setMemberPolicies(current => current.map(p => p.member_type === item.member_type ? { ...p, maximum_amount: Number(e.target.value) } : p))} /></label>
        <label className="app-form-field">Maximum renewals <input className="app-input" type="number" min="0" required value={item.max_renewals} onChange={e => setMemberPolicies(current => current.map(p => p.member_type === item.member_type ? { ...p, max_renewals: Number(e.target.value) } : p))} /></label>
        <Button type="submit" disabled={busy}>Save {item.member_type.toLowerCase()} rules</Button>
      </form>)}
      {memberPolicies.length === 0 && !loading && <p>No member-type fine rules are configured yet. Ask your Admin to review library settings.</p>}
    </div></Panel>}

    {activeTab === "rules" && <Panel title="Overdue fine policy"><div className="app-panel__body app-stack">
      {policyValue?.is_placeholder_default && <p role="note">This is an unapproved placeholder policy. Review and save the institution's actual policy before relying on fine amounts.</p>}
      <form className="app-form-grid" onSubmit={(e) => submit(e, () => campusOperationsApi.updateFinePolicy(tenant, {
        institutionId: institution, gracePeriodDays: Number(grace), calculationMode: "FLAT_DAILY_AMOUNT",
        dailyAmount: Number(dailyAmount), dayBasis, fineCap: Number(cap), workingDays,
      }), "Fine policy saved.")}>
        <label className="app-form-field">Grace period (days) <input className="app-input" required type="number" min="0" value={grace} onChange={(e) => setGrace(e.target.value)} /></label>
        <label className="app-form-field">Daily fine amount (INR) <input className="app-input" required type="number" min="0" step="0.01" value={dailyAmount} onChange={(e) => setDailyAmount(e.target.value)} /></label>
        <label className="app-form-field">Day basis <select className="app-input" value={dayBasis} onChange={(e) => setDayBasis(e.target.value as "CALENDAR_DAYS" | "WORKING_DAYS")}>
          <option value="CALENDAR_DAYS">Calendar days</option><option value="WORKING_DAYS">Selected working days</option>
        </select></label>
        <label className="app-form-field">Fine cap (INR) <input className="app-input" required type="number" min="0" step="0.01" value={cap} onChange={(e) => setCap(e.target.value)} /></label>
        {dayBasis === "WORKING_DAYS" && <fieldset><legend>Working days</legend>{weekdays.map((day) => <label key={day.id}>
          <input type="checkbox" checked={workingDays.includes(day.id)} onChange={(e) => setWorkingDays((current) =>
            e.target.checked ? [...current, day.id].sort() : current.filter((d) => d !== day.id))} /> {day.label}
        </label>)}</fieldset>}
        <Button type="submit" disabled={busy || (dayBasis === "WORKING_DAYS" && workingDays.length === 0)}>Save fine policy</Button>
      </form>
    </div></Panel>}

    {activeTab === "fines" && <Panel title="Outstanding assessed fines"><div className="app-panel__body app-stack">
      <div className="app-table-wrap"><table className="app-table"><thead><tr><th>Book</th><th>Borrower</th><th>Fine</th><th>Outstanding</th><th>Action</th></tr></thead>
        <tbody>{fines.map((fine) => <tr key={fine.id}><td>{fine.title}</td><td>{borrowerName(fine.borrower_user_id)}</td><td>{Number(fine.amount).toFixed(2)}</td><td>{Number(fine.outstanding).toFixed(2)}</td><td>
          {can("FINE_COLLECT") && <Button size="sm" variant="secondary" disabled={busy} onClick={() => {
            setBusy(true); setError(""); setNotice("");
            void campusOperationsApi.payFine(tenant, institution, fine.id).then(async () => { setNotice("The fine payment was recorded and the assessed balance is settled. Refresh the fine register; contact your Library Admin if the balance remains outstanding."); await load(); })
              .catch(() => setError("The fine payment was not recorded. Check that the fine is still outstanding and refresh the register, then contact your Library Admin if it continues.")).finally(() => setBusy(false));
          }}>Collect full fine</Button>}
          {can("CONCESSION_REQUEST") && <div className="app-stack">
            <input className="app-input" aria-label={"Reason for waiver for " + fine.title} value={waiverReasons[fine.id] ?? ""} maxLength={1000}
              onChange={(event) => setWaiverReasons((current) => ({ ...current, [fine.id]: event.target.value }))} placeholder="Reason for waiver" />
            <Button size="sm" variant="secondary" disabled={busy || !waiverReasons[fine.id]?.trim()} onClick={() => {
              setBusy(true); setError(""); setNotice("");
              void campusOperationsApi.requestFineWaiver(tenant,institution,fine.id,waiverReasons[fine.id].trim())
                .then(async () => { setWaiverReasons((current) => ({ ...current, [fine.id]: "" })); setNotice("The reasoned waiver request was saved and sent to the existing approval inbox. A different authorised approver must decide it before the balance changes; check the approval inbox for its outcome."); await load(); })
                .catch(() => setError("The waiver request was not submitted. Enter a reason and confirm the fine is still outstanding; contact your Library Admin if it continues."))
                .finally(() => setBusy(false));
            }}>Request waiver approval</Button>
          </div>}
        </td></tr>)}</tbody>
      </table></div>
      {fines.length === 0 && <p>No assessed outstanding fines.</p>}
      {fineWaivers.length > 0 && <div className="app-form-section">
        <h3>Fine waiver requests</h3>
        <div className="app-table-wrap"><table className="app-table"><thead><tr><th>Book</th><th>Member type</th><th>Reason</th><th>Status</th><th>Waived</th><th>Remaining</th></tr></thead>
          <tbody>{fineWaivers.map((item,index) => <tr key={item.requested_at + index}>
            <td>{item.title}</td><td>{item.borrower_role === "STUDENT" ? "Student" : "Staff"}</td><td>{item.reason}</td>
            <td>{libraryStatusLabel(item.status)}</td><td>INR {Number(item.waived_amount).toFixed(2)}</td><td>INR {Number(item.outstanding_balance).toFixed(2)}</td>
          </tr>)}</tbody></table></div>
      </div>}
    </div></Panel>}
  </main>;
}
