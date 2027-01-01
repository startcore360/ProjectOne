import { useCallback, useEffect, useState, type FormEvent } from "react";
import {
  Form,
  Button, DataTable, EmptyState, ErrorState, Notice, PageHeader, Panel, SelectField, SkeletonCard, SkeletonText, StatusBadge, Tabs, TextField,
} from "../../../design-system/components";
import { feedback, useConfirm } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import { campusOperationsApi, type RouteStop, type TransportAllocation, type TransportRoute } from "../api/campusOperationsApi";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { userManagementService, type UserSummary } from "../../user-management/api/userManagementService";
import { PersonPicker } from "../components/PersonPicker";
import { personBody } from "../components/personBody";
import "./campusOperations.css";

// "key" is a stable id so removing a middle stop never moves another stop's typed values.
type StopDraft = { key: string; name: string; pickupTime: string; dropTime: string; feeAmount: string; feeStructureReference: string; order: number };
let stopSeq = 0;
const emptyStop = (order: number): StopDraft => ({ key: `stop-${++stopSeq}`, name: "", pickupTime: "", dropTime: "", feeAmount: "0", feeStructureReference: "", order });
const NO_ACTIONS: string[] = [];

export default function TransportRoutePage() {
  const tenant = useAppSelector((s) => s.auth.user?.tenantId ?? "");
  const institution = useActiveInstitutionId();
  const actions = useAppSelector((s) => s.tenantPermissions.current?.allowedActions ?? NO_ACTIONS);
  const canManage = actions.includes("TRANSPORT_MANAGE");
  const canView = canManage || actions.includes("DRIVER_ROUTE_VIEW");
  const { confirm, dialog: confirmDialog } = useConfirm();

  const [tab, setTab] = useState("routes");
  const [routes, setRoutes] = useState<TransportRoute[]>([]);
  const [allocations, setAllocations] = useState<TransportAllocation[]>([]);
  const [passengers, setPassengers] = useState<UserSummary[]>([]);
  const [manifest, setManifest] = useState<Array<{ stop_id: string; stop_order: number; stop_name: string; pickup_time: string | null; drop_time: string | null; passenger_user_id: string | null; passenger_student_profile_id?: string | null; passenger_name?: string | null; student_name: string | null; parent_phone: string | null; pickup_stop_id: string | null; drop_stop_id: string | null; driver_name: string; vehicle_number: string }>>([]);
  const [manifestRoute, setManifestRoute] = useState("");
  const [stops, setStops] = useState<RouteStop[]>([]);
  const [selectedRoute, setSelectedRoute] = useState("");
  const [passengerId, setPassengerId] = useState("");
  const [selectedStop, setSelectedStop] = useState("");
  const [selectedDropStop, setSelectedDropStop] = useState("");
  const [routeName, setRouteName] = useState("");
  const [vehicleNumber, setVehicleNumber] = useState("");
  const [driverName, setDriverName] = useState("");
  const [driverPhone, setDriverPhone] = useState("");
  const [capacity, setCapacity] = useState("40");
  const [feeCode, setFeeCode] = useState("");
  const [stopDrafts, setStopDrafts] = useState<StopDraft[]>(() => [emptyStop(0)]);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  // Messages shown next to the field the server complained about.
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const canListUsers = actions.includes("USER_VIEW");
  const clearField = (name: string) => setFieldErrors((old) => { if (!old[name]) return old; const next = { ...old }; delete next[name]; return next; });

  const load = useCallback(async () => {
    if (!tenant || !institution || !canView) {
      setLoading(false); setRoutes([]); setAllocations([]); setStops([]); setManifest([]);
      setManifestRoute(""); setSelectedRoute(""); setSelectedStop(""); setSelectedDropStop("");
      return;
    }
    setLoading(true); setLoadError(""); setRoutes([]); setAllocations([]); setStops([]);
    try {
      setRoutes(await campusOperationsApi.routes(tenant, institution));
      if (canManage) setAllocations(await campusOperationsApi.allocations(tenant, institution));
    } catch {
      setLoadError("We could not load the transport routes. Check your connection and institution access, then try again.");
    } finally { setLoading(false); }
  }, [tenant, institution, canManage, canView]);

  const loadStops = useCallback(async (routeId: string) => {
    if (!tenant || !institution || !routeId || !canView) { setStops([]); setSelectedStop(""); setSelectedDropStop(""); return; }
    setStops([]); setSelectedStop("");
    try {
      const result = await campusOperationsApi.routeStops(tenant, institution, routeId);
      setStops(result);
      setSelectedStop(result[0]?.id ?? "");
      setSelectedDropStop(result[result.length - 1]?.id ?? "");
    } catch {
      setStops([]);
      setSelectedStop("");
      setError("We could not load the stops for this route. Choose the route again, or contact your Admin.");
    }
  }, [tenant, institution, canView]);

  useEffect(() => { void load(); }, [load]);
  useEffect(() => {
    // The people list is refused without this permission; students are still listed by the picker.
    if (!tenant || !institution || !canManage || !canListUsers) return;
    userManagementService.listUsers(tenant, { scopeType: "INSTITUTION", institutionId: institution })
      .then((result) => setPassengers(result.data?.users ?? []))
      .catch(() => { setPassengers([]); setError("We could not load the list of passengers. Reload the page to try again."); });
  }, [tenant, institution, canManage, canListUsers]);
  useEffect(() => { void loadStops(selectedRoute); }, [selectedRoute, loadStops]);

  /** Runs one save, then refreshes. Server sentences are shown as written; field problems appear by the field. */
  async function run(task: () => Promise<unknown>, success: string, failure: string, after?: () => void) {
    setBusy(true); setError(""); setNotice(""); setFieldErrors({});
    try {
      const result = await task();
      const serverMessage = result && typeof result === "object" && "message" in result ? String((result as { message?: unknown }).message ?? "") : "";
      setNotice(serverMessage || success);
      after?.();
      await load();
    } catch (err) {
      setFieldErrors(feedback.fieldErrors(err));
      setError(feedback.formError(err, failure));
    } finally { setBusy(false); }
  }
  function submit(event: FormEvent, task: () => Promise<unknown>, success: string, after?: () => void) {
    event.preventDefault();
    return run(task, success, "The transport change was not saved. Check the route, stops, passenger and seat limit, then try again.", after);
  }
  const resetRouteForm = () => {
    setRouteName(""); setVehicleNumber(""); setDriverName(""); setDriverPhone(""); setCapacity("40"); setFeeCode("");
    setStopDrafts([emptyStop(0)]);
  };
  const phoneProblem = driverPhone.trim() && (!/^[+\d][\d\s()-]*$/.test(driverPhone.trim()) || driverPhone.replace(/\D/g, "").length < 7)
    ? "Enter a phone number using digits, for example +91 98765 43210." : "";

  async function openManifest(route: TransportRoute) {
    setBusy(true); setError(""); setManifest([]);
    try { setManifest(await campusOperationsApi.routeManifest(tenant, institution, route.id)); setManifestRoute(route.route_name); }
    catch (err) { setError(feedback.formError(err, "We could not load the driver manifest. Check that the route is active and you have transport access, then try again.")); }
    finally { setBusy(false); }
  }
  async function cancelRoute(route: TransportRoute) {
    const go = await confirm({ title: "Cancel this route?", message: `${route.route_name} is closed and every active passenger seat on it is released. This cannot be undone.`, confirmLabel: "Cancel route", cancelLabel: "Keep route" });
    if (!go) return;
    await run(() => campusOperationsApi.cancelRoute(tenant, institution, route.id),
      "The route was cancelled and its passenger seats were released.", "The route could not be cancelled. Check your transport permission, then try again.");
  }
  async function cancelAllocation(allocation: TransportAllocation, passenger: string) {
    const go = await confirm({ title: "Cancel this seat?", message: `${passenger} loses the seat on ${allocation.route_name}. The seat becomes free for someone else.`, confirmLabel: "Cancel seat", cancelLabel: "Keep seat" });
    if (!go) return;
    await run(() => campusOperationsApi.cancelAllocation(tenant, institution, allocation.id),
      "The passenger's seat was cancelled.", "The seat was not cancelled. Check its current status and your transport permission, then try again.");
  }

  const manifestStops = Array.from(new Map(manifest.map((item) => [item.stop_id, item])).values())
    .sort((a, b) => a.stop_order - b.stop_order);

  function updateStop(index: number, field: keyof Omit<StopDraft, "key">, value: string) {
    setStopDrafts((current) => current.map((stop, i) => i === index
      ? { ...stop, [field]: field === "order" ? Number(value) : value } : stop));
  }

  const tabItems = [
    { id: "routes", label: "Routes and seats" },
    ...(canManage ? [{ id: "create", label: "Create route" }, { id: "allocate", label: "Allocate passenger" }, { id: "allocations", label: "Passenger allocations" }] : []),
  ];
  const activeTab = tabItems.some((item) => item.id === tab) ? tab : "routes";
  // The server sends the passenger's name (student record or account); the users list is only a fallback for old rows.
  const passengerName = (row: { passenger_name?: string | null; passenger_user_id?: string | null }) =>
    row.passenger_name || passengers.find((person) => person.userAccountId === row.passenger_user_id)?.displayName || "Assigned passenger";
  const passengerKey = (row: { passenger_user_id?: string | null; passenger_student_profile_id?: string | null }) =>
    row.passenger_student_profile_id ?? row.passenger_user_id ?? "";
  const riderName = (row: { passenger_name?: string | null; student_name?: string | null }) =>
    row.passenger_name ?? row.student_name ?? "Assigned passenger";
  const createBlocker = !routeName.trim() ? "Enter a route name." : !vehicleNumber.trim() ? "Enter the vehicle registration." : !driverName.trim() ? "Enter the driver's name."
    : stopDrafts.some((s) => !s.name.trim()) ? "Give every stop a name."
      : phoneProblem ? "Check the driver phone number."
      : stopDrafts.some((s) => Number(s.feeAmount) > 0 && !s.feeStructureReference.trim()) ? "A stop with a fee needs a fee structure reference." : "";
  const allocateBlocker = !selectedRoute ? "Choose a route." : !selectedStop ? "Choose a pickup stop." : !selectedDropStop ? "Choose a drop stop." : !passengerId.trim() ? "Choose a passenger." : "";
  return <div className="app-page">
    {confirmDialog}
    <PageHeader title="Transport" description="Set up transport routes and stops, assign passengers to routes, and keep track of available seats. Student pickup fees can reference an existing fee structure." />
    {!canView && <Notice tone="warning">You do not have permission to view transport routes for this institution. Ask your Admin to grant transport access.</Notice>}
    {loadError && <ErrorState title="Transport data did not load" message={loadError} action={<Button variant="secondary" size="sm" onClick={() => void load()}>Try again</Button>} />}
    {error && <Notice tone="danger">{error}</Notice>}
    {canManage && !canListUsers && <Notice tone="info">Only students can be chosen as passengers, because your role cannot see the staff list.</Notice>}
    {notice && <Notice tone="success">{notice}</Notice>}
    {loading && !routes.length && canView && <div role="status" aria-label="Loading transport routes"><SkeletonCard><SkeletonText height="1.25rem" width="30%" /><SkeletonText lines={3} /></SkeletonCard></div>}

    <Tabs ariaLabel="Transport sections" activeId={activeTab} onChange={setTab} items={tabItems} />
    {activeTab === "routes" && <Panel title="Routes and seats" description="Each route, its vehicle and how many seats are taken.">
      {!loading && !loadError && routes.length === 0 ? (
        <EmptyState icon="file-text" title="No transport routes yet"
          description="No transport routes are configured for this institution. Add a route and its stops if you manage transport, or contact your Admin to confirm the transport setup." />
      ) : (
        <DataTable ariaLabel="Transport routes" loading={loading && routes.length === 0} loadingLabel="Loading routes" showPageSize={false}
          headers={["Route", "Vehicle", "Driver", "Allocated / Capacity", "Transport fee code", ...(canManage ? ["Actions"] : [])]}>
          {routes.map((route) => <tr key={route.id}>
            <td>{route.route_name}</td><td>{route.vehicle_number}</td><td>{route.driver_name}</td>
            <td>{route.allocated_seats} / {route.total_capacity}</td><td>{route.transport_fee_code ?? "—"}</td>
            {canManage && <td><div className="campus-row-actions">
              <Button variant="secondary" size="sm" disabled={busy} onClick={() => void openManifest(route)}>Driver manifest</Button>
              {route.active ? <Button variant="tertiary" size="sm" disabled={busy} onClick={() => void cancelRoute(route)}>Cancel route</Button> : <StatusBadge value="CANCELLED" label="Cancelled" />}
            </div></td>}
          </tr>)}
        </DataTable>
      )}
    </Panel>}

    {activeTab === "create" && canManage && <Panel title="Create route" description="Add the vehicle, the driver and the stops in the order the bus visits them.">
      <Form className="app-form" noValidate onSubmit={(e) => submit(e, () => campusOperationsApi.createRoute(tenant, {
        institutionId: institution, routeName, vehicleNumber, driverName, driverPhone,
        capacity: Number(capacity), transportFeeCode: feeCode,
        stops: stopDrafts.map((stop) => ({
          name: stop.name, pickupTime: stop.pickupTime, dropTime: stop.dropTime,
          feeAmount: Number(stop.feeAmount), order: stop.order, feeStructureReference: stop.feeStructureReference || undefined,
        })),
      }), "Transport route created.", resetRouteForm)}>
        <div className="app-form-grid">
          <TextField id="transport-route-name" label="Route name" required value={routeName} error={fieldErrors.routeName} onChange={(e) => { setRouteName(e.target.value); clearField("routeName"); }} />
          <TextField id="transport-vehicle-registration" label="Vehicle registration" required value={vehicleNumber} error={fieldErrors.vehicleNumber} onChange={(e) => { setVehicleNumber(e.target.value.toUpperCase()); clearField("vehicleNumber"); }} />
          <TextField id="transport-driver-name" label="Driver name" required value={driverName} error={fieldErrors.driverName} onChange={(e) => { setDriverName(e.target.value); clearField("driverName"); }} />
          <TextField id="transport-driver-phone" label="Driver phone" value={driverPhone} type="tel" error={fieldErrors.driverPhone || phoneProblem || undefined} onChange={(e) => { setDriverPhone(e.target.value); clearField("driverPhone"); }} />
          <TextField id="transport-seat-capacity" label="Seat capacity" required type="number" min="1" max="500" value={capacity} error={fieldErrors.capacity} onChange={(e) => { setCapacity(e.target.value); clearField("capacity"); }} />
          <TextField id="transport-transport-fee-code-optional" label="Transport fee code (optional)" value={feeCode} error={fieldErrors.transportFeeCode} onChange={(e) => { setFeeCode(e.target.value.toUpperCase()); clearField("transportFeeCode"); }} placeholder="Active TRANSPORT fee head" />
        </div>
        <h3 className="campus-section__title">Route stops</h3>
        {stopDrafts.map((stop, index) => <fieldset key={stop.key} className="app-form-grid">
          <legend>Stop {index + 1}</legend>
          <TextField id={`transport-stop-stop-name-${index}`} label="Stop name" required value={stop.name} onChange={(e) => updateStop(index, "name", e.target.value)} />
          <TextField id={`transport-stop-pickup-time-${index}`} label="Pickup time" type="time" value={stop.pickupTime} onChange={(e) => updateStop(index, "pickupTime", e.target.value)} />
          <TextField id={`transport-stop-drop-time-${index}`} label="Drop time" type="time" value={stop.dropTime} onChange={(e) => updateStop(index, "dropTime", e.target.value)} />
          <TextField id={`transport-stop-stop-fee-inr-${index}`} label="Stop fee (INR)" required type="number" min="0" step="0.01" value={stop.feeAmount} onChange={(e) => updateStop(index, "feeAmount", e.target.value)} />
          <TextField id={`transport-stop-fee-structure-reference-${index}`} label="Fee structure reference" hint="Needed when this stop has a student fee above zero." value={stop.feeStructureReference} onChange={(e) => updateStop(index, "feeStructureReference", e.target.value)} />
          <TextField id={`transport-stop-order-${index}`} label="Stop number" required type="number" min="1" value={stop.order + 1} onChange={(e) => updateStop(index, "order", String(Math.max(0, Number(e.target.value) - 1)))} />
          {stopDrafts.length > 1 && <div className="campus-form-actions"><Button variant="tertiary" onClick={() => setStopDrafts((current) => current.filter((item) => item.key !== stop.key))}>Remove stop</Button></div>}
        </fieldset>)}
        <div className="campus-row-actions">
          <Button variant="secondary" onClick={() => setStopDrafts((current) => [...current, emptyStop(Math.max(-1, ...current.map((stop) => stop.order)) + 1)])}>Add another stop</Button>
        </div>
        <div className="campus-form-actions">
          <Button type="submit" busy={busy} disabled={Boolean(createBlocker)}>Create route</Button>
          {createBlocker && <p className="eds-field__hint">{createBlocker}</p>}
        </div>
      </Form>
    </Panel>}

    {activeTab === "allocate" && canManage && <Panel title="Allocate passenger" description="Give a student or staff member a seat on a route. A full route does not accept more passengers.">
      <Form className="app-form" noValidate onSubmit={(e) => submit(e, () => campusOperationsApi.allocate(tenant, {
        institutionId: institution, routeId: selectedRoute, stopId: selectedStop, pickupStopId: selectedStop, dropStopId: selectedDropStop, ...personBody(passengerId, "passengerUserId", "passengerStudentId"),
      }), "Passenger allocated to the route.", () => setPassengerId(""))}>
        <div className="app-form-grid">
          <SelectField id="transport-allocate-route" label="Route" required value={selectedRoute} error={fieldErrors.routeId} onChange={(e) => setSelectedRoute(e.target.value)}>
            <option value="">Select route</option>{routes.map((route) => <option key={route.id} value={route.id}>{route.route_name} ({route.allocated_seats}/{route.total_capacity})</option>)}
          </SelectField>
          <SelectField id="transport-allocate-pickup-stop" label="Pickup stop" required value={selectedStop} error={fieldErrors.pickupStopId} onChange={(e) => setSelectedStop(e.target.value)}>
            <option value="">Select pickup stop</option>{stops.map((stop) => <option key={stop.id} value={stop.id}>{stop.stop_order + 1}. {stop.stop_name} — INR {Number(stop.fee_amount).toFixed(2)}</option>)}
          </SelectField>
          <SelectField id="transport-allocate-drop-stop" label="Drop stop" required value={selectedDropStop} error={fieldErrors.dropStopId} onChange={(e) => setSelectedDropStop(e.target.value)}>
            <option value="">Select drop stop</option>{stops.map((stop) => <option key={stop.id} value={stop.id}>{stop.stop_order + 1}. {stop.stop_name}</option>)}
          </SelectField>
          <PersonPicker id="transport-allocate-passenger" label="Passenger" required tenant={tenant} institution={institution}
            people={passengers.filter((person) => person.userType === "STAFF")} peopleWord={() => "Staff"}
            value={passengerId} error={fieldErrors.passengerUserId || fieldErrors.passengerStudentId} onChange={setPassengerId} />
        </div>
        <div className="campus-form-actions">
          <Button type="submit" busy={busy} disabled={Boolean(allocateBlocker)}>Allocate seat</Button>
          {allocateBlocker && <p className="eds-field__hint">{allocateBlocker}</p>}
        </div>
      </Form>
    </Panel>}

    {activeTab === "routes" && manifest.length > 0 && <>
      <Panel action={<Button variant="tertiary" size="sm" onClick={() => setManifest([])}>Close manifest</Button>} title={`Driver manifest — ${manifestRoute}`} description={`Driver: ${manifest[0]?.driver_name ?? "Unassigned"} · Vehicle: ${manifest[0]?.vehicle_number ?? "Unassigned"}. Print a route-only sheet for the driver.`}>
        <div className="app-panel__body app-stack">
          <DataTable ariaLabel="Driver manifest" pagination={false} headers={["Stop", "Pickup", "Drop", "Passengers"]}>
            {manifestStops.map((stop) => {
              const atStop = manifest.filter((item) => item.stop_id === stop.stop_id && (item.passenger_user_id || item.passenger_student_profile_id));
              const pickup = atStop.filter((item) => item.pickup_stop_id === stop.stop_id);
              const drop = atStop.filter((item) => item.drop_stop_id === stop.stop_id);
              return <tr key={stop.stop_id}><td>{stop.stop_order + 1}. {stop.stop_name}</td>
                <td>{stop.pickup_time?.slice(0, 5) ?? "—"}{pickup.map((item) => <div key={passengerKey(item)}>{riderName(item)}</div>)}</td>
                <td>{stop.drop_time?.slice(0, 5) ?? "—"}{drop.map((item) => <div key={passengerKey(item)}>{riderName(item)}</div>)}</td>
                <td>{atStop.map((item) => riderName(item)).filter((name, index, all) => all.indexOf(name) === index).join(", ") || "—"}</td>
              </tr>;
            })}
          </DataTable>
          <div className="campus-row-actions"><Button variant="secondary" onClick={() => window.print()}>Print driver manifest</Button></div>
        </div>
      </Panel>
      <section id="driver-manifest-print" className="manifest-print-only" aria-label="Print-only driver manifest">
        <h1>Driver Route Manifest</h1>
        <p><strong>Route:</strong> {manifestRoute}</p>
        <p><strong>Driver:</strong> {manifest[0]?.driver_name ?? "Unassigned"} <strong>Vehicle:</strong> {manifest[0]?.vehicle_number ?? "Unassigned"}</p>
        <table><thead><tr><th>Stop order and name</th><th>Pickup students</th><th>Drop students</th>{canManage && <th>Parent phone (staff use)</th>}</tr></thead>
          <tbody>{manifestStops.map((stop) => {
            const atStop = manifest.filter((item) => item.stop_id === stop.stop_id && (item.passenger_user_id || item.passenger_student_profile_id));
            const pickup = atStop.filter((item) => item.pickup_stop_id === stop.stop_id);
            const drop = atStop.filter((item) => item.drop_stop_id === stop.stop_id);
            const contacts = atStop.filter((item) => item.parent_phone).map((item) => item.parent_phone).filter((phone, index, all) => all.indexOf(phone) === index);
            return <tr key={stop.stop_id}>
              <td>{stop.stop_order + 1}. {stop.stop_name}<div>Pickup: {stop.pickup_time?.slice(0, 5) ?? "—"} · Drop: {stop.drop_time?.slice(0, 5) ?? "—"}</div></td>
              <td>{pickup.map((item) => riderName(item)).join(", ") || "—"}</td>
              <td>{drop.map((item) => riderName(item)).join(", ") || "—"}</td>
              {canManage && <td>{contacts.join(", ") || "No verified guardian contact on file"}</td>}
            </tr>;
          })}</tbody></table>
      </section>
    </>}
    {activeTab === "allocations" && canManage && <Panel title="Passenger allocations" description="Who has a seat on which route.">
      {!loading && allocations.length === 0 ? (
        <EmptyState icon="file-text" title="No passengers assigned yet"
          description="No passengers are assigned to the available routes yet. Allocate a passenger after confirming the route and stop." />
      ) : (
        <DataTable ariaLabel="Passenger allocations" loading={loading && allocations.length === 0} loadingLabel="Loading allocations" showPageSize={false}
          headers={["Route", "Stop", "Passenger", "Stop fee", "Status", "Action"]}>
          {allocations.map((allocation) => <tr key={allocation.id}>
            <td>{allocation.route_name}</td><td>{allocation.stop_name}</td><td>{passengerName(allocation)}</td>
            <td>INR {Number(allocation.fee_amount).toFixed(2)}</td><td><StatusBadge value={allocation.status} /></td>
            <td>{allocation.status === "ACTIVE" && <Button variant="tertiary" size="sm" disabled={busy} onClick={() => void cancelAllocation(allocation, passengerName(allocation))}>Cancel</Button>}</td>
          </tr>)}
        </DataTable>
      )}
    </Panel>}
  </div>;
}
