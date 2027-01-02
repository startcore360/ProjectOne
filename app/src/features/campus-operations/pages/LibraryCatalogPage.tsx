import { useCallback, useEffect, useState, type FormEvent } from "react";
import {
  Form,
  Button, CheckboxField, DataTable, EmptyState, ErrorState, Notice, PageHeader, Panel, SelectField, SkeletonCard, SkeletonText,
  StatusBadge, Tabs, TextField,
} from "../../../design-system/components";
import { feedback, useConfirm, useDebounce } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { userManagementService, type UserSummary } from "../../user-management/api/userManagementService";
import { formatDay } from "../../institution-admin/lib/formatDate";
import {
  campusOperationsApi, type BookCopy, type CatalogBook, type Circulation, type FinePolicy,
  type LibraryFine, type LibraryReservation,
} from "../api/campusOperationsApi";
import { PersonPicker } from "../components/PersonPicker";
import { personBody } from "../components/personBody";
import "./campusOperations.css";

const NO_ACTIONS: string[] = [];
const money = (value: number | string) => `INR ${Number(value).toFixed(2)}`;
const weekdays = [{ id: 1, label: "Mon" }, { id: 2, label: "Tue" }, { id: 3, label: "Wed" },
  { id: 4, label: "Thu" }, { id: 5, label: "Fri" }, { id: 6, label: "Sat" }, { id: 7, label: "Sun" }];

function libraryStatusLabel(value: string): string {
  const labels: Record<string, string> = {
    AVAILABLE: "Available", ISSUED: "Issued", OVERDUE: "Overdue", LOST: "Lost", WITHDRAWN: "Withdrawn",
    PENDING: "Awaiting approval", APPROVED: "Approved", REJECTED: "Not approved", WAIVED: "Waived",
    OUTSTANDING: "Outstanding", PAID: "Paid", WAITING: "Waiting",
  };
  return labels[value] ?? (value ? value.replaceAll("_", " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) : "Not set");
}

type MemberPolicy = { member_type: "STUDENT" | "STAFF"; grace_period_days: number; daily_amount: number; maximum_amount: number; max_renewals: number };
type FineWaiver = { reason: string; status: string; requested_at: string; decided_at: string | null; title: string; borrower_role: string; amount: number; amount_paid: number; waived_amount: number; outstanding_balance: number };
type OverdueRow = { circulation_id: string; title: string; borrower_user_id: string | null; borrower_name?: string | null; borrower_role: string; due_date: string; calendar_days_overdue: number; accrued_fine: number };

export default function LibraryCatalogPage() {
  const tenant = useAppSelector((s) => s.auth.user?.tenantId ?? "");
  const institution = useActiveInstitutionId();
  const actions = useAppSelector((s) => s.tenantPermissions.current?.allowedActions ?? NO_ACTIONS);
  const can = useCallback((action: string) => actions.includes(action), [actions]);
  const canView = ["BOOK_SEARCH_RESERVE", "BOOK_ISSUE_RETURN", "RESERVATION_MANAGE", "FINE_COLLECT",
    "CONCESSION_REQUEST", "CONCESSION_APPROVE", "LIBRARY_SETTINGS_SET", "CATALOG_MANAGE"].some(can);
  const { confirm, dialog: confirmDialog } = useConfirm();

  const [query, setQuery] = useState("");
  const search = useDebounce(query, 350); // one reload after typing stops, not one per key
  // One job per tab instead of eight panels in one long page. Empty = the first tab this person may use.
  const [tab, setTab] = useState("");
  const [books, setBooks] = useState<CatalogBook[]>([]);
  const [copies, setCopies] = useState<BookCopy[]>([]);
  const [circulations, setCirculations] = useState<Circulation[]>([]);
  const [fines, setFines] = useState<LibraryFine[]>([]);
  const [fineWaivers, setFineWaivers] = useState<FineWaiver[]>([]);
  const [waiverReasons, setWaiverReasons] = useState<Record<string, string>>({});
  const [reservations, setReservations] = useState<LibraryReservation[]>([]);
  const [overdue, setOverdue] = useState<OverdueRow[]>([]);
  const [borrowers, setBorrowers] = useState<UserSummary[]>([]);
  const [renewalDueDates, setRenewalDueDates] = useState<Record<string, string>>({});
  const [policy, setPolicy] = useState<FinePolicy | null>(null);
  const [memberPolicies, setMemberPolicies] = useState<MemberPolicy[]>([]);
  const [error, setError] = useState("");
  const [loadError, setLoadError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  // Messages shown next to the field the server complained about.
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const clearField = (name: string) => setFieldErrors((old) => { if (!old[name]) return old; const next = { ...old }; delete next[name]; return next; });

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
    setLoading(true); setLoadError(""); setBooks([]); setCirculations([]); setReservations([]); setFines([]); setPolicy(null); setCopies([]); setManagedCopies([]);
    try {
      if (can("BOOK_SEARCH_RESERVE") || can("BOOK_ISSUE_RETURN") || can("CATALOG_MANAGE")) {
        setBooks(await campusOperationsApi.catalog(tenant, institution, search));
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
      setLoadError("We could not load the library data. Check your connection and institution access, then try again.");
    } finally { setLoading(false); }
  }, [tenant, institution, search, can, canView]);

  useEffect(() => { void load(); }, [load]);
  useEffect(() => {
    if (!tenant || !institution || !(can("BOOK_ISSUE_RETURN") || can("RESERVATION_MANAGE") || can("CONCESSION_REQUEST"))) return;
    // The members list is refused without this permission; students are still listed by the picker.
    if (!can("USER_VIEW")) return;
    userManagementService.listUsers(tenant, { scopeType: "INSTITUTION", institutionId: institution })
      .then((result) => setBorrowers(result.data?.users ?? []))
      .catch(() => { setBorrowers([]); setError("We could not load the list of members. Borrower names may be missing until you reload the page."); });
  }, [tenant, institution, can]);

  // The server sends the borrower's name (student record or account); the users list is only a fallback for old rows.
  const borrowerName = (row: { borrower_name?: string | null; borrower_user_id?: string | null }) =>
    row.borrower_name || borrowers.find((person) => person.userAccountId === row.borrower_user_id)?.displayName || "Assigned member";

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
      setError("We could not load the available copies. Choose the title again, or contact your Library Admin.");
    }
  }, [tenant, institution, can]);

  useEffect(() => { void loadCopies(issueBookId); }, [issueBookId, loadCopies]);

  const loadManagedCopies = useCallback(async () => {
    if (!tenant || !institution || !manageBookId || !can("CATALOG_MANAGE")) { setManagedCopies([]); return; }
    setManagedCopies([]);
    try { setManagedCopies(await campusOperationsApi.copies(tenant, institution, manageBookId)); }
    catch { setManagedCopies([]); setError("We could not load the copies for this book. Choose the book again, or contact your Library Admin."); }
  }, [tenant, institution, manageBookId, can]);
  useEffect(() => { void loadManagedCopies(); }, [loadManagedCopies]);

  /** Runs one save/update, then refreshes. Server sentences are shown as written; field problems appear by the field. */
  async function run(task: () => Promise<unknown>, success: string, failure: string, after?: () => void, copiesFor = issueBookId) {
    setBusy(true); setError(""); setNotice(""); setFieldErrors({});
    try {
      const result = await task();
      const serverMessage = result && typeof result === "object" && "message" in result ? String((result as { message?: unknown }).message ?? "") : "";
      setNotice(serverMessage || success);
      after?.();
      await load();
      // load() empties the copy lists; bring back the ones on screen so they never show a stale "No copies".
      await Promise.all([loadManagedCopies(), loadCopies(copiesFor)]);
    } catch (err) {
      setFieldErrors(feedback.fieldErrors(err));
      setError(feedback.formError(err, failure));
    } finally { setBusy(false); }
  }
  function submit(event: FormEvent, task: () => Promise<unknown>, success: string, after?: () => void, copiesFor?: string) {
    event.preventDefault();
    return run(task, success, "The change could not be saved. Check the details and try again, or contact your Admin if it keeps failing.", after, copiesFor);
  }

  async function addBook(event: FormEvent) {
    event.preventDefault();
    const copies = Number(copyCount);
    if (copies === 0) {
      const go = await confirm({ title: "Add this book with no copies?", message: "A book with no copies cannot be issued until you add a copy under Manage individual copies.", confirmLabel: "Add without copies", confirmTone: "primary" });
      if (!go) return;
    }
    setBusy(true); setError(""); setNotice(""); setFieldErrors({});
    try {
      // A blank ISBN is left out, so more than one book without an ISBN can be saved.
      await campusOperationsApi.addBook(tenant, { institutionId: institution, title, author, isbn: isbn.trim() || undefined, category, copies });
      setNotice("Book and copies added to the catalogue.");
      setTitle(""); setAuthor(""); setIsbn(""); setCategory(""); setCopyCount("1");
      await load();
      await Promise.all([loadManagedCopies(), loadCopies(issueBookId)]);
    } catch (err) {
      const duplicate = (err as { response?: { status?: number } })?.response?.status === 409 && isbn.trim();
      const message = duplicate ? "A book with this ISBN is already in the catalogue." : "";
      setFieldErrors(message ? { isbn: message } : feedback.fieldErrors(err));
      setError(message || feedback.formError(err, "The book could not be added. Check the details and try again."));
    } finally { setBusy(false); }
  }

  async function withdrawCopy(copy: BookCopy) {
    const go = await confirm({ title: "Withdraw this copy?", message: `Copy ${copy.accession_number} is taken out of circulation and cannot be issued any more.`, confirmLabel: "Withdraw copy" });
    if (!go) return;
    await run(async () => { return campusOperationsApi.withdrawCopy(tenant, institution, copy.id); },
      "The copy was withdrawn from circulation.", "The copy was not withdrawn. It may already be issued. Refresh the copy list and try again.");
  }
  async function returnBook(item: Circulation) {
    const go = await confirm({ title: "Return this book?", message: `${item.title} is marked as returned and any overdue fine is worked out.`, confirmLabel: "Return book", confirmTone: "primary" });
    if (!go) return;
    await run(() => campusOperationsApi.returnBook(tenant, institution, item.id),
      "The book was returned and any overdue fine was added. Check the fines list.", "The book was not returned. Check that it is still out on loan, then try again.");
  }
  async function renewBook(item: OverdueRow) {
    await run(() => campusOperationsApi.renewBook(tenant, institution, item.circulation_id, renewalDueDates[item.circulation_id]),
      "The renewal was saved with the new due date.", "The book was not renewed. Check the renewal limit, any waiting reservation and the new due date.");
  }
  /** The fee screens already took the money; this only closes the library's copy of the fine. */
  async function closePaidFine(fine: LibraryFine) {
    const go = await confirm({ title: "Mark this fine as paid?", message: `${fine.title}: this fine was already paid with the student's fees. Do not collect money again.`, confirmLabel: "Mark as paid", confirmTone: "primary" });
    if (!go) return;
    await run(() => campusOperationsApi.payFine(tenant, institution, fine.id),
      "The fine is marked as paid.", "The fine was not marked as paid. Refresh the list, then try again.");
  }
  async function payFine(fine: LibraryFine) {
    const go = await confirm({ title: "Collect the full fine?", message: `${fine.title}: INR ${Number(fine.outstanding).toFixed(2)} is recorded as paid.`, confirmLabel: "Collect fine", confirmTone: "primary" });
    if (!go) return;
    await run(() => campusOperationsApi.payFine(tenant, institution, fine.id),
      "The payment was recorded and this fine is settled.", "The payment was not recorded. Check that the fine is still outstanding, then try again.");
  }
  async function requestWaiver(fine: LibraryFine) {
    const go = await confirm({ title: "Ask for this fine to be waived?", message: "The request goes to a different approver. The balance changes only if they approve it.", confirmLabel: "Send request", confirmTone: "primary" });
    if (!go) return;
    await run(() => campusOperationsApi.requestFineWaiver(tenant, institution, fine.id, waiverReasons[fine.id].trim()),
      "The waiver request was sent for approval. A different approver must decide it before the balance changes.",
      "The waiver request was not sent. Give a reason and check that the fine is still outstanding.",
      () => setWaiverReasons((current) => ({ ...current, [fine.id]: "" })));
  }
  async function saveMemberRules(item: MemberPolicy, event: FormEvent) {
    event.preventDefault();
    await run(() => campusOperationsApi.updateMemberFinePolicy(tenant, { institutionId: institution, memberType: item.member_type, gracePeriodDays: item.grace_period_days, dailyAmount: item.daily_amount, maximumAmount: item.maximum_amount, maxRenewals: item.max_renewals }),
      (item.member_type === "STUDENT" ? "Student" : "Staff") + " fine rules were saved.", "The fine rules were not saved. Check the grace days, daily fine, maximum fine and renewal limit.");
  }
  const setMember = (type: MemberPolicy["member_type"], patch: Partial<MemberPolicy>) =>
    setMemberPolicies((current) => current.map((p) => p.member_type === type ? { ...p, ...patch } : p));

  const tabItems = [
    ...((can("BOOK_SEARCH_RESERVE") || can("BOOK_ISSUE_RETURN") || can("CATALOG_MANAGE")) ? [{ id: "catalog", label: "Catalogue" }] : []),
    ...(can("BOOK_ISSUE_RETURN") ? [{ id: "circulation", label: "Issue and return" }] : []),
    ...(can("RESERVATION_MANAGE") ? [{ id: "reservations", label: "Reservations" }] : []),
    ...((can("FINE_COLLECT") || can("CONCESSION_REQUEST")) ? [{ id: "fines", label: "Fines" }] : []),
    ...(can("LIBRARY_SETTINGS_SET") ? [{ id: "rules", label: "Fine rules" }] : []),
  ];
  const activeTab = tabItems.some((item) => item.id === tab) ? tab : (tabItems[0]?.id ?? "");
  const issueBlocker = !issueBookId ? "Choose a book." : !issueCopyId ? "This book has no available copy." : !borrowerId ? "Choose a borrower." : !dueDate ? "Choose a due date." : "";
  const tableLoading = loading && !loadError;
  return <div className="app-page">
    {confirmDialog}
    <PageHeader title="Library" description="Manage the catalogue, circulation, reservations and member-specific fines for this institution. Borrower rules distinguish students and staff." />
    {!canView && <Notice tone="warning">You do not have permission to view library operations for this institution. Ask your Admin to grant the appropriate library access.</Notice>}
    {loadError && <ErrorState title="Library data did not load" message={loadError} action={<Button variant="secondary" size="sm" onClick={() => void load()}>Try again</Button>} />}
    {error && <Notice tone="danger">{error}</Notice>}
    {notice && <Notice tone="success">{notice}</Notice>}
    {canView && !can("USER_VIEW") && (can("BOOK_ISSUE_RETURN") || can("RESERVATION_MANAGE")) && (
      <Notice tone="info">Only students can be chosen as borrowers, because your role cannot see the staff list.</Notice>
    )}
    {loading && !tabItems.length && canView && <div role="status" aria-label="Loading library"><SkeletonCard><SkeletonText height="1.25rem" width="30%" /><SkeletonText lines={3} /></SkeletonCard></div>}
    {tabItems.length > 0 && <Tabs ariaLabel="Library sections" activeId={activeTab} onChange={setTab} items={tabItems} />}

    {activeTab === "catalog" && <Panel title="Catalogue"><div className="app-panel__body app-stack">
      <TextField id="library-search" label="Search title or ISBN" value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Search books" />
      {can("CATALOG_MANAGE") && <div className="campus-section"><h3 className="campus-section__title">Add a book</h3><Form className="app-form-grid" noValidate onSubmit={(e) => void addBook(e)}>
        <TextField id="library-title" label="Title" required value={title} error={fieldErrors.title} onChange={(e) => { setTitle(e.target.value); clearField("title"); }} />
        <TextField id="library-author" label="Author" value={author} error={fieldErrors.author} onChange={(e) => setAuthor(e.target.value)} />
        <TextField id="library-isbn" label="ISBN" value={isbn} error={fieldErrors.isbn} onChange={(e) => { setIsbn(e.target.value); clearField("isbn"); }} />
        <TextField id="library-category" label="Category" value={category} error={fieldErrors.category} onChange={(e) => setCategory(e.target.value)} />
        <TextField id="library-copies" label="Number of copies" required type="number" min="0" max="500" value={copyCount} hint="Use 1 or more, so the book can be issued." error={fieldErrors.copies} onChange={(e) => { setCopyCount(e.target.value); clearField("copies"); }} />
        <div className="campus-form-actions">
          <Button busy={busy} disabled={!title.trim()} type="submit">Add book</Button>
          {!title.trim() && <p className="eds-field__hint">Enter a title first.</p>}
        </div>
      </Form></div>}
      {!loading && books.length === 0 ? (
        <EmptyState icon="file-text" title="No books in the catalogue yet"
          description="No catalogue items match this institution yet. Add a book if you have library-management access, or ask your Admin to check the catalogue setup." />
      ) : (
        <DataTable ariaLabel="Catalogue" loading={tableLoading && books.length === 0} loadingLabel="Loading catalogue" showPageSize={false}
          headers={["Title", "Author", "ISBN", "Available", "Total"]}>
          {books.map((book) => <tr key={book.id}><td>{book.title}</td><td>{book.author ?? "—"}</td><td>{book.isbn ?? "—"}</td><td>{book.available_copies}</td><td>{book.total_copies}</td></tr>)}
        </DataTable>
      )}
      {can("CATALOG_MANAGE") && <div className="campus-section">
        <h3 className="campus-section__title">Manage individual copies</h3>
        <SelectField id="library-manage-book" label="Book" value={manageBookId} onChange={(e) => setManageBookId(e.target.value)}>
          <option value="">Select a book</option>{books.map((book) => <option key={book.id} value={book.id}>{book.title}</option>)}
        </SelectField>
        <Form className="app-form-grid" noValidate onSubmit={(e) => submit(e, async () => {
          await campusOperationsApi.addCopy(tenant, manageBookId, { institutionId: institution, accessionNumber });
        }, "Book copy added.", () => setAccessionNumber(""))}>
          <TextField id="library-accession" label="Accession number" required maxLength={80} value={accessionNumber} error={fieldErrors.accessionNumber} onChange={(e) => { setAccessionNumber(e.target.value); clearField("accessionNumber"); }} />
          <div className="campus-form-actions">
            <Button type="submit" busy={busy} disabled={!manageBookId || !accessionNumber.trim()}>Add copy</Button>
            {(!manageBookId || !accessionNumber.trim()) && <p className="eds-field__hint">{!manageBookId ? "Choose a book first." : "Enter an accession number."}</p>}
          </div>
        </Form>
        {manageBookId && (managedCopies.length === 0 ? <EmptyState icon="file-text" title="No copies recorded" description="No individual copies are recorded for this book yet." /> :
          <ul className="campus-list">{managedCopies.map((copy) => <li key={copy.id} className="campus-list__item">
            <span>{copy.accession_number} <StatusBadge value={copy.status} label={libraryStatusLabel(copy.status)} /></span>
            {copy.status === "AVAILABLE" && <Button size="sm" variant="secondary" disabled={busy} onClick={() => void withdrawCopy(copy)}>Withdraw</Button>}
          </li>)}</ul>)}
      </div>}
    </div></Panel>}

    {activeTab === "circulation" && <Panel title="Issue a copy"><div className="app-panel__body app-stack">
      <Form className="app-form-grid" noValidate onSubmit={(e) => submit(e, () => campusOperationsApi.issueBook(tenant, {
        institutionId: institution, bookId: issueBookId, copyId: issueCopyId,
        ...personBody(borrowerId, "borrowerUserId", "borrowerStudentId"), dueDate,
      }), "Book copy issued.", () => { setIssueBookId(""); setIssueCopyId(""); setBorrowerId(""); }, "")}>
        <SelectField id="library-issue-book" label="Book" required value={issueBookId} error={fieldErrors.bookId} onChange={(e) => setIssueBookId(e.target.value)}>
          <option value="">Select a book</option>{books.filter((b) => b.available_copies > 0).map((b) => <option key={b.id} value={b.id}>{b.title} ({b.available_copies} available)</option>)}
        </SelectField>
        <SelectField id="library-issue-copy" label="Available copy" required value={issueCopyId} error={fieldErrors.copyId} onChange={(e) => setIssueCopyId(e.target.value)}>
          <option value="">Select copy</option>{copies.map((copy) => <option key={copy.id} value={copy.id}>{copy.accession_number}</option>)}
        </SelectField>
        <PersonPicker id="library-issue-borrower" label="Borrower" required tenant={tenant ?? ""} institution={institution}
          people={borrowers.filter((person) => person.userType === "STAFF")} peopleWord={() => "Staff"}
          value={borrowerId} error={fieldErrors.borrowerUserId || fieldErrors.borrowerStudentId} onChange={setBorrowerId} />
        <TextField id="library-issue-due" label="Due date" required type="date" value={dueDate} error={fieldErrors.dueDate} onChange={(e) => { setDueDate(e.target.value); clearField("dueDate"); }} />
        <div className="campus-form-actions">
          <Button type="submit" busy={busy} disabled={Boolean(issueBlocker)}>Issue book</Button>
          {issueBlocker && <p className="eds-field__hint">{issueBlocker}</p>}
        </div>
      </Form>
    </div></Panel>}

    {activeTab === "circulation" && <Panel title="Circulation register"><div className="app-panel__body app-stack">
      {!loading && circulations.length === 0 ? (
        <EmptyState icon="file-text" title="No books out on loan" description="Issued books appear here until they are returned." />
      ) : (
        <DataTable ariaLabel="Circulation register" loading={tableLoading && circulations.length === 0} loadingLabel="Loading circulation" showPageSize={false}
          headers={["Book / Copy", "Borrower", "Due", "Status", "Accrued fine", "Action"]}>
          {circulations.map((item) => <tr key={item.id}><td>{item.title} / {item.accession_number ?? "—"}</td><td>{borrowerName(item)}</td><td>{formatDay(item.due_date)}</td>
            <td><StatusBadge value={item.status} label={libraryStatusLabel(item.status)} /></td><td>{money(item.current_fine)}</td>
            <td>{!item.returned_at && <Button size="sm" variant="secondary" disabled={busy} onClick={() => void returnBook(item)}>Return</Button>}</td></tr>)}
        </DataTable>
      )}
    </div></Panel>}

    {activeTab === "circulation" && <Panel title="Overdue register"><div className="app-panel__body app-stack">
      {!loading && overdue.length === 0 ? (
        <EmptyState icon="check-circle" title="Nothing is overdue" description="No overdue books are recorded right now." />
      ) : (
        <DataTable ariaLabel="Overdue register" loading={tableLoading && overdue.length === 0} loadingLabel="Loading overdue books" showPageSize={false}
          headers={["Book", "Borrower", "Due date", "Days overdue", "Fine", "Renew"]}>
          {overdue.map((item) => <tr key={item.circulation_id}>
            <td>{item.title}</td><td>{borrowerName(item)}</td><td>{formatDay(item.due_date)}</td>
            <td>{item.calendar_days_overdue}</td><td>{money(item.accrued_fine)}</td>
            <td><div className="campus-row-actions">
              <TextField id={"renew-" + item.circulation_id} label={"New due date for " + item.title} type="date" value={renewalDueDates[item.circulation_id] ?? ""} onChange={(e) => setRenewalDueDates((current) => ({ ...current, [item.circulation_id]: e.target.value }))} />
              <Button size="sm" variant="secondary" disabled={busy || !renewalDueDates[item.circulation_id]} title={renewalDueDates[item.circulation_id] ? undefined : "Choose a new due date first"} onClick={() => void renewBook(item)}>Renew</Button>
            </div></td>
          </tr>)}
        </DataTable>
      )}
    </div></Panel>}

    {activeTab === "reservations" && <Panel title="Reservations"><div className="app-panel__body app-stack">
      <Form className="app-form-grid" noValidate onSubmit={(e) => submit(e, () => campusOperationsApi.reserveBook(tenant, {
        institutionId: institution, bookId: reserveBookId, ...personBody(reserveBorrowerId, "borrowerUserId", "borrowerStudentId"),
      }), "Reservation added to the queue.", () => { setReserveBookId(""); setReserveBorrowerId(""); })}>
        <SelectField id="library-reserve-book" label="Book" required value={reserveBookId} error={fieldErrors.bookId} onChange={(e) => setReserveBookId(e.target.value)}>
          <option value="">Select a book</option>{books.map((b) => <option key={b.id} value={b.id}>{b.title}</option>)}
        </SelectField>
        <PersonPicker id="library-reserve-borrower" label="Borrower" required tenant={tenant ?? ""} institution={institution}
          people={borrowers.filter((person) => person.userType === "STAFF")} peopleWord={() => "Staff"}
          value={reserveBorrowerId} error={fieldErrors.borrowerUserId || fieldErrors.borrowerStudentId} onChange={setReserveBorrowerId} />
        <div className="campus-form-actions">
          <Button type="submit" busy={busy} disabled={!reserveBookId || !reserveBorrowerId}>Reserve book</Button>
          {(!reserveBookId || !reserveBorrowerId) && <p className="eds-field__hint">Choose a book and a borrower.</p>}
        </div>
      </Form>
      {!loading && reservations.length === 0 ? (
        <EmptyState icon="file-text" title="No reservations" description="Reservations appear here in queue order." />
      ) : (
        <ul className="campus-list">{reservations.map((r) => <li key={r.id} className="campus-list__item">{r.title} — queue #{r.queue_position} — {borrowerName(r)}</li>)}</ul>
      )}
    </div></Panel>}

    {activeTab === "rules" && <Panel title="Member-type fine rules"><div className="app-panel__body app-stack">
      <p className="campus-banner-text">Set grace days, daily fine, maximum fine and renewal limit separately for students and staff.</p>
      {memberPolicies.map((item) => <Form key={item.member_type} className="app-form-grid" noValidate onSubmit={(e) => void saveMemberRules(item, e)}>
        <h3 className="campus-section__title campus-span-all">{item.member_type === "STUDENT" ? "Students" : "Staff"}</h3>
        <TextField id={`rules-${item.member_type}-grace`} label="Grace days" type="number" min="0" required value={item.grace_period_days} onChange={(e) => setMember(item.member_type, { grace_period_days: Number(e.target.value) })} />
        <TextField id={`rules-${item.member_type}-daily`} label="Daily fine (INR)" type="number" min="0" step="0.01" required value={item.daily_amount} onChange={(e) => setMember(item.member_type, { daily_amount: Number(e.target.value) })} />
        <TextField id={`rules-${item.member_type}-max`} label="Maximum fine (INR)" type="number" min="0" step="0.01" required value={item.maximum_amount} onChange={(e) => setMember(item.member_type, { maximum_amount: Number(e.target.value) })} />
        <TextField id={`rules-${item.member_type}-renewals`} label="Maximum renewals" type="number" min="0" required value={item.max_renewals} onChange={(e) => setMember(item.member_type, { max_renewals: Number(e.target.value) })} />
        <div className="campus-form-actions"><Button type="submit" busy={busy}>Save {item.member_type === "STUDENT" ? "student" : "staff"} rules</Button></div>
      </Form>)}
      {memberPolicies.length === 0 && !loading && <EmptyState icon="file-text" title="No member fine rules yet" description="Ask your Admin to review the library settings." />}
    </div></Panel>}

    {activeTab === "rules" && <Panel title="Overdue fine policy"><div className="app-panel__body app-stack">
      {policy?.is_placeholder_default && <Notice tone="warning">This is a placeholder policy that nobody has approved. Review it and save your institution's real policy before you rely on fine amounts.</Notice>}
      <Form className="app-form-grid" noValidate onSubmit={(e) => submit(e, () => campusOperationsApi.updateFinePolicy(tenant, {
        institutionId: institution, gracePeriodDays: Number(grace), calculationMode: "FLAT_DAILY_AMOUNT",
        dailyAmount: Number(dailyAmount), dayBasis, fineCap: Number(cap), workingDays,
      }), "Fine policy saved.")}>
        <TextField id="policy-grace" label="Grace period (days)" required type="number" min="0" value={grace} error={fieldErrors.gracePeriodDays} onChange={(e) => setGrace(e.target.value)} />
        <TextField id="policy-daily" label="Daily fine amount (INR)" required type="number" min="0" step="0.01" value={dailyAmount} error={fieldErrors.dailyAmount} onChange={(e) => setDailyAmount(e.target.value)} />
        <SelectField id="policy-basis" label="Day basis" value={dayBasis} onChange={(e) => setDayBasis(e.target.value as "CALENDAR_DAYS" | "WORKING_DAYS")}>
          <option value="CALENDAR_DAYS">Calendar days</option><option value="WORKING_DAYS">Selected working days</option>
        </SelectField>
        <TextField id="policy-cap" label="Fine cap (INR)" required type="number" min="0" step="0.01" value={cap} error={fieldErrors.fineCap} onChange={(e) => setCap(e.target.value)} />
        {dayBasis === "WORKING_DAYS" && <fieldset className="campus-days"><legend>Working days</legend>{weekdays.map((day) => <CheckboxField key={day.id} id={`policy-day-${day.id}`} label={day.label}
          checked={workingDays.includes(day.id)} onChange={(e) => setWorkingDays((current) =>
            e.target.checked ? [...current, day.id].sort() : current.filter((d) => d !== day.id))} />)}</fieldset>}
        <div className="campus-form-actions">
          <Button type="submit" busy={busy} disabled={dayBasis === "WORKING_DAYS" && workingDays.length === 0}>Save fine policy</Button>
          {dayBasis === "WORKING_DAYS" && workingDays.length === 0 && <p className="eds-field__hint">Select at least one working day.</p>}
        </div>
      </Form>
    </div></Panel>}

    {activeTab === "fines" && <Panel title="Outstanding assessed fines"><div className="app-panel__body app-stack">
      {!loading && fines.length === 0 ? (
        <EmptyState icon="check-circle" title="No outstanding fines" description="Assessed fines that still need paying appear here." />
      ) : (
        <DataTable ariaLabel="Outstanding fines" loading={tableLoading && fines.length === 0} loadingLabel="Loading fines" showPageSize={false}
          headers={["Book", "Borrower", "Fine", "Outstanding", "Action"]}>
          {fines.map((fine) => <tr key={fine.id}><td>{fine.title}</td><td>{borrowerName(fine)}</td><td>{money(fine.amount)}</td><td>{money(fine.outstanding)}</td><td>
            <div className="campus-row-actions">
              {can("FINE_COLLECT") && (fine.fee_installment_status === "UNPAID"
                ? <p className="eds-field__hint">This fine is on the student's fee account. Ask the Accountant or School Admin to collect it on the Collect fees page.</p>
                : fine.fee_installment_status === "PAID"
                  ? <Button size="sm" variant="secondary" disabled={busy} onClick={() => void closePaidFine(fine)}>Mark as paid</Button>
                  : <Button size="sm" variant="secondary" disabled={busy} onClick={() => void payFine(fine)}>Collect full fine</Button>)}
              {can("CONCESSION_REQUEST") && <>
                <TextField id={"waiver-" + fine.id} label={"Reason for waiver for " + fine.title} value={waiverReasons[fine.id] ?? ""} maxLength={1000}
                  onChange={(event) => setWaiverReasons((current) => ({ ...current, [fine.id]: event.target.value }))} placeholder="Reason for waiver" />
                <Button size="sm" variant="secondary" disabled={busy || !waiverReasons[fine.id]?.trim()} title={waiverReasons[fine.id]?.trim() ? undefined : "Write a reason first"} onClick={() => void requestWaiver(fine)}>Request waiver approval</Button>
              </>}
            </div>
          </td></tr>)}
        </DataTable>
      )}
      {fineWaivers.length > 0 && <div className="campus-section">
        <h3 className="campus-section__title">Fine waiver requests</h3>
        <DataTable ariaLabel="Fine waiver requests" showPageSize={false} headers={["Book", "Member type", "Reason", "Status", "Waived", "Remaining"]}>
          {fineWaivers.map((item) => <tr key={`${item.requested_at}-${item.title}-${item.reason}`}>
            <td>{item.title}</td><td>{item.borrower_role === "STUDENT" ? "Student" : "Staff"}</td><td>{item.reason}</td>
            <td><StatusBadge value={item.status} label={libraryStatusLabel(item.status)} /></td><td>INR {Number(item.waived_amount).toFixed(2)}</td><td>INR {Number(item.outstanding_balance).toFixed(2)}</td>
          </tr>)}
        </DataTable>
      </div>}
    </div></Panel>}
  </div>;
}
