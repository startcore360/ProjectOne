import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Button, PageHeader, Panel, SelectField, Tabs, TextField } from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import { campusOperationsApi, type RouteStop, type TransportAllocation, type TransportRoute } from "../api/campusOperationsApi";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { userManagementService, type UserSummary } from "../../user-management/api/userManagementService";

type StopDraft = { name: string; pickupTime: string; dropTime: string; feeAmount: string; feeStructureReference: string; order: number };
const emptyStop = (order: number): StopDraft => ({ name: "", pickupTime: "", dropTime: "", feeAmount: "0", feeStructureReference: "", order });

export default function TransportRoutePage() {
  const tenant = useAppSelector((s) => s.auth.user?.tenantId ?? "");
  const institution = useActiveInstitutionId();
  const actions = useAppSelector((s) => s.tenantPermissions.current?.allowedActions ?? []);
  const canManage = actions.includes("TRANSPORT_MANAGE");
  const canView = canManage || actions.includes("DRIVER_ROUTE_VIEW");

  const [tab, setTab] = useState("routes");
  const [routes, setRoutes] = useState<TransportRoute[]>([]);
  const [allocations, setAllocations] = useState<TransportAllocation[]>([]);
  const [passengers, setPassengers] = useState<UserSummary[]>([]);
  const [manifest, setManifest] = useState<Array<{ stop_id: string; stop_order: number; stop_name: string; pickup_time: string | null; drop_time: string | null; passenger_user_id: string | null; student_name: string | null; parent_phone: string | null; pickup_stop_id: string | null; drop_stop_id: string | null; driver_name: string; vehicle_number: string }>>([]);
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
  const [stopDrafts, setStopDrafts] = useState<StopDraft[]>([emptyStop(0)]);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const load = useCallback(async () => {
    if (!tenant || !institution || !canView) {
      setLoading(false); setRoutes([]); setAllocations([]); setStops([]); setManifest([]);
      setManifestRoute(""); setSelectedRoute(""); setSelectedStop(""); setSelectedDropStop("");
      return;
    }
    setLoading(true); setError(""); setRoutes([]); setAllocations([]); setStops([]);
    try {
      setRoutes(await campusOperationsApi.routes(tenant, institution));
      if (canManage) setAllocations(await campusOperationsApi.allocations(tenant, institution));
    } catch {
      setError("Transport routes could not be loaded. Check institution access or connection, then contact your Admin if the problem continues.");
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
      setError("Route stops could not be loaded. Check the selected route and your institution access, then contact your Admin.");
    }
  }, [tenant, institution, canManage]);

  useEffect(() => { void load(); }, [load]);
  useEffect(() => {
    if (!tenant || !institution || !canManage) return;
    userManagementService.listUsers(tenant, { scopeType: "INSTITUTION", institutionId: institution })
      .then((result) => setPassengers(result.data?.users ?? []))
      .catch(() => setPassengers([]));
  }, [tenant, institution]);
  useEffect(() => { void loadStops(selectedRoute); }, [selectedRoute, loadStops]);

  async function submit(event: FormEvent, task: () => Promise<unknown>, success: string) {
    event.preventDefault();
    setBusy(true); setError(""); setNotice("");
    try { const result = await task(); const resultMessage = result && typeof result === "object" && "message" in result ? String((result as { message?: unknown }).message ?? success) : success + " Check the updated route or allocation register; contact your Admin if the change does not appear."; setNotice(resultMessage); await load(); }
    catch { setError("The transport operation failed. Check the selected route, stops, passenger and vehicle seat limit, then contact your Admin if it continues."); }
    finally { setBusy(false); }
  }

  const manifestStops = Array.from(new Map(manifest.map((item) => [item.stop_id, item])).values())
    .sort((a, b) => a.stop_order - b.stop_order);

  function updateStop(index: number, field: keyof StopDraft, value: string) {
    setStopDrafts((current) => current.map((stop, i) => i === index
      ? { ...stop, [field]: field === "order" ? Number(value) : value } : stop));
  }

  const tabItems = [
    { id: "routes", label: "Routes and seats" },
    ...(canManage ? [{ id: "create", label: "Create route" }, { id: "allocate", label: "Allocate passenger" }, { id: "allocations", label: "Passenger allocations" }] : []),
  ];
  const activeTab = tabItems.some((item) => item.id === tab) ? tab : "routes";
  return <main className="app-page">
    <PageHeader title="Transport" description="Set up transport routes and stops, assign passengers to routes, and keep track of available seats. Student pickup fees can reference an existing fee structure." />
    {!canView && <p role="alert" className="rounded border border-[var(--color-status-warning-border)] bg-[var(--color-status-warning-bg)] p-3 text-sm text-[var(--color-status-warning-fg)]">You do not have permission to view transport routes for this institution. Ask your Admin to grant transport access.</p>}{loading && <p role="status">Loading transport routes and allocations…</p>}{busy && <p role="status" className="text-sm text-[var(--color-text-muted)]">A transport operation is being saved…</p>}
    {error && <p role="alert" className="rounded border border-[var(--color-status-danger-border)] bg-[var(--color-status-danger-bg)] p-3 text-sm text-[var(--color-status-danger-fg)]">{error}</p>}
    {notice && <p role="status" className="rounded border border-[var(--color-status-success-border)] bg-[var(--color-status-success-bg)] p-3 text-sm text-[var(--color-status-success-fg)]">{notice}</p>}

    <Tabs ariaLabel="Transport sections" activeId={activeTab} onChange={setTab} items={tabItems} />
    {activeTab === "routes" && <Panel title="Routes and seats" description="Each route, its vehicle and how many seats are taken.">
      <div className="app-table-wrap"><table className="app-table"><thead><tr><th>Route</th><th>Vehicle</th><th>Driver</th><th>Allocated / Capacity</th><th>Transport fee code</th>{canManage && <th>Actions</th>}</tr></thead>
        <tbody>{routes.map((route) => <tr key={route.id}>
          <td>{route.route_name}</td><td>{route.vehicle_number}</td><td>{route.driver_name}</td>
          <td>{route.allocated_seats} / {route.total_capacity}</td><td>{route.transport_fee_code ?? "—"}</td>
          {canManage && <td>
            <Button variant="secondary" size="sm" disabled={busy} onClick={async () => {
              setBusy(true); setError(""); setManifest([]);
              try { setManifest(await campusOperationsApi.routeManifest(tenant,institution,route.id)); setManifestRoute(route.route_name); }
              catch { setError("The driver manifest could not be loaded. Check that the route is active and you have transport access, then contact your Admin if it continues."); }
              finally { setBusy(false); }
            }}>Driver manifest</Button>
            {route.active ? <Button variant="tertiary" size="sm" disabled={busy} onClick={async () => { setBusy(true); setError(""); setNotice(""); try { await campusOperationsApi.cancelRoute(tenant,institution,route.id); setNotice("The route was cancelled and its active passenger allocations were released. Ask your Admin if this was unexpected."); await load(); } catch { setError("The route could not be cancelled. Check your transport permissions and whether active passenger allocations remain, then contact your Admin."); } finally { setBusy(false); } }}>Cancel route</Button> : "Cancelled"}
          </td>}
        </tr>)}</tbody>
      </table></div>
      {!loading && routes.length === 0 && <p className="app-form">No transport routes are configured for this institution. Add a route and its stops if you manage transport, or contact your Admin to confirm the transport setup.</p>}
    </Panel>}

    {activeTab === "create" && canManage && <Panel title="Create route" description="Add the vehicle, the driver and the stops in the order the bus visits them.">
      <form className="app-form" onSubmit={(e) => submit(e, () => campusOperationsApi.createRoute(tenant, {
        institutionId: institution, routeName, vehicleNumber, driverName, driverPhone,
        capacity: Number(capacity), transportFeeCode: feeCode,
        stops: stopDrafts.map((stop) => ({
          name: stop.name, pickupTime: stop.pickupTime, dropTime: stop.dropTime,
          feeAmount: Number(stop.feeAmount), order: stop.order, feeStructureReference: stop.feeStructureReference || undefined,
        })),
      }), "Transport route created.")}>
        <div className="app-form-grid">
        <TextField id="transport-route-name" label="Route name" required value={routeName} onChange={(e) => setRouteName(e.target.value)} />
        <TextField id="transport-vehicle-registration" label="Vehicle registration" required value={vehicleNumber} onChange={(e) => setVehicleNumber(e.target.value.toUpperCase())} />
        <TextField id="transport-driver-name" label="Driver name" required value={driverName} onChange={(e) => setDriverName(e.target.value)} />
        <TextField id="transport-driver-phone" label="Driver phone" value={driverPhone} onChange={(e) => setDriverPhone(e.target.value)} />
        <TextField id="transport-seat-capacity" label="Seat capacity" required type="number" min="1" max="500" value={capacity} onChange={(e) => setCapacity(e.target.value)} />
        <TextField id="transport-transport-fee-code-optional" label="Transport fee code (optional)" value={feeCode} onChange={(e) => setFeeCode(e.target.value.toUpperCase())} placeholder="Active TRANSPORT fee head" />
        </div>
        <h3 className="app-form-divider">Route stops</h3>
        {stopDrafts.map((stop, index) => <fieldset key={index} className="app-form-grid">
          <legend>Stop {index + 1}</legend>
          <TextField id={`transport-stop-stop-name-${index}`} label="Stop name" required value={stop.name} onChange={(e) => updateStop(index, "name", e.target.value)} />
          <TextField id={`transport-stop-pickup-time-${index}`} label="Pickup time" type="time" value={stop.pickupTime} onChange={(e) => updateStop(index, "pickupTime", e.target.value)} />
          <TextField id={`transport-stop-drop-time-${index}`} label="Drop time" type="time" value={stop.dropTime} onChange={(e) => updateStop(index, "dropTime", e.target.value)} />
          <TextField id={`transport-stop-stop-fee-inr-${index}`} label="Stop fee (INR)" required type="number" min="0" step="0.01" value={stop.feeAmount} onChange={(e) => updateStop(index, "feeAmount", e.target.value)} />
          <TextField id={`transport-stop-fee-structure-reference-required-when-a-stop-has-a-positive-student-fee-${index}`} label="Fee structure reference (required when a stop has a positive student fee)" value={stop.feeStructureReference} onChange={(e) => updateStop(index, "feeStructureReference", e.target.value)} />
          <TextField id={`transport-stop-order-${index}`} label="Order" required type="number" min="0" value={stop.order} onChange={(e) => updateStop(index, "order", e.target.value)} />
          {stopDrafts.length > 1 && <Button variant="tertiary" onClick={() => setStopDrafts((current) => current.filter((_, i) => i !== index))}>Remove stop</Button>}
        </fieldset>)}
        <Button variant="secondary" onClick={() => setStopDrafts((current) => [...current, emptyStop(current.length)])}>Add another stop</Button>
        <Button type="submit" disabled={busy || !routeName.trim() || !vehicleNumber.trim() || !driverName.trim() || stopDrafts.some((s) => !s.name.trim() || (Number(s.feeAmount) > 0 && !s.feeStructureReference.trim()))}>Create route</Button>
      </form>
    </Panel>}

    {activeTab === "allocate" && canManage && <Panel title="Allocate passenger" description="Give a student or staff member a seat on a route.">
      <form className="app-form" onSubmit={(e) => submit(e, () => campusOperationsApi.allocate(tenant, {
        institutionId: institution, routeId: selectedRoute, stopId: selectedStop, pickupStopId: selectedStop, dropStopId: selectedDropStop, passengerUserId: passengerId,
      }), "Passenger allocated to the route.")}>
        <div className="app-form-grid">
        <SelectField id="transport-allocate-route" label="Route" required value={selectedRoute} onChange={(e) => setSelectedRoute(e.target.value)}>
          <option value="">Select route</option>{routes.map((route) => <option key={route.id} value={route.id}>{route.route_name} ({route.allocated_seats}/{route.total_capacity})</option>)}
        </SelectField>
        <SelectField id="transport-allocate-pickup-stop" label="Pickup stop" required value={selectedStop} onChange={(e) => setSelectedStop(e.target.value)}>
          <option value="">Select pickup stop</option>{stops.map((stop) => <option key={stop.id} value={stop.id}>{stop.stop_order + 1}. {stop.stop_name} — INR {Number(stop.fee_amount).toFixed(2)}</option>)}
        </SelectField>
        <SelectField id="transport-allocate-drop-stop" label="Drop stop" required value={selectedDropStop} onChange={(e) => setSelectedDropStop(e.target.value)}>
          <option value="">Select drop stop</option>{stops.map((stop) => <option key={stop.id} value={stop.id}>{stop.stop_order + 1}. {stop.stop_name}</option>)}
        </SelectField>
        <SelectField id="transport-allocate-passenger" label="Passenger" required value={passengerId} onChange={(e) => setPassengerId(e.target.value)}>
          <option value="">Select a student or staff member</option>{passengers.map((person) => <option key={person.userAccountId} value={person.userAccountId}>{person.displayName} ({person.userType === "STUDENT" ? "Student" : person.userType === "GUARDIAN" ? "Guardian" : "Staff"})</option>)}
        </SelectField>
        </div>
        <Button type="submit" disabled={busy || !selectedRoute || !selectedStop || !selectedDropStop || !passengerId.trim()}>Allocate seat</Button>
      </form>
      <p className="app-form">A full route does not accept more passengers.</p>
    </Panel>}

    {manifest.length > 0 && <>
      <section className="app-panel">
        <h2>Driver manifest — {manifestRoute}</h2>
        <p>Driver: {manifest[0]?.driver_name ?? "Unassigned"} · Vehicle: {manifest[0]?.vehicle_number ?? "Unassigned"}. Print a route-only sheet for the driver.</p>
        <div className="app-table-wrap"><table className="app-table"><thead><tr><th>Stop</th><th>Pickup</th><th>Drop</th><th>Students</th></tr></thead>
          <tbody>{manifestStops.map((stop) => {
            const atStop = manifest.filter((item) => item.stop_id === stop.stop_id && item.passenger_user_id);
            const pickup = atStop.filter((item) => item.pickup_stop_id === stop.stop_id);
            const drop = atStop.filter((item) => item.drop_stop_id === stop.stop_id);
            return <tr key={stop.stop_id}><td>{stop.stop_order + 1}. {stop.stop_name}</td>
              <td>{stop.pickup_time ?? "—"}{pickup.map((item) => <div key={item.passenger_user_id}>{item.student_name ?? "Assigned student"}</div>)}</td>
              <td>{stop.drop_time ?? "—"}{drop.map((item) => <div key={item.passenger_user_id}>{item.student_name ?? "Assigned student"}</div>)}</td>
              <td>{atStop.map((item) => item.student_name ?? "Assigned student").filter((name,index,all) => all.indexOf(name)===index).join(", ") || "—"}</td>
            </tr>;
          })}</tbody></table></div>
        <Button variant="secondary" onClick={() => window.print()}>Print driver manifest</Button>
      </section>
      <section id="driver-manifest-print" className="manifest-print-only" aria-label="Print-only driver manifest">
        <h1>Driver Route Manifest</h1>
        <p><strong>Route:</strong> {manifestRoute}</p>
        <p><strong>Driver:</strong> {manifest[0]?.driver_name ?? "Unassigned"} <strong>Vehicle:</strong> {manifest[0]?.vehicle_number ?? "Unassigned"}</p>
        <table><thead><tr><th>Stop order and name</th><th>Pickup students</th><th>Drop students</th>{canManage && <th>Parent phone (staff use)</th>}</tr></thead>
          <tbody>{manifestStops.map((stop) => {
            const atStop = manifest.filter((item) => item.stop_id === stop.stop_id && item.passenger_user_id);
            const pickup = atStop.filter((item) => item.pickup_stop_id === stop.stop_id);
            const drop = atStop.filter((item) => item.drop_stop_id === stop.stop_id);
            const contacts = atStop.filter((item) => item.parent_phone).map((item) => item.parent_phone).filter((phone,index,all) => all.indexOf(phone)===index);
            return <tr key={stop.stop_id}>
              <td>{stop.stop_order + 1}. {stop.stop_name}<div>Pickup: {stop.pickup_time ?? "—"} · Drop: {stop.drop_time ?? "—"}</div></td>
              <td>{pickup.map((item) => item.student_name ?? "Assigned student").join(", ") || "—"}</td>
              <td>{drop.map((item) => item.student_name ?? "Assigned student").join(", ") || "—"}</td>
              {canManage && <td>{contacts.join(", ") || "No verified guardian contact on file"}</td>}
            </tr>;
          })}</tbody></table>
      </section>
      <style>{`
        .manifest-print-only { display: none; }
        @media print {
          body * { visibility: hidden !important; }
          #driver-manifest-print, #driver-manifest-print * { visibility: visible !important; }
          #driver-manifest-print { display: block !important; position: absolute; left: 0; top: 0; width: 100%; padding: 12mm; color: #111; background: #fff; font: 11pt Arial, sans-serif; }
          #driver-manifest-print table { width: 100%; border-collapse: collapse; }
          #driver-manifest-print th, #driver-manifest-print td { border: 1px solid #333; padding: 6px; text-align: left; vertical-align: top; }
        }
      `}</style>
    </>}
    {activeTab === "allocations" && canManage && <Panel title="Passenger allocations" description="Who has a seat on which route.">
      <div className="app-table-wrap"><table className="app-table"><thead><tr><th>Route</th><th>Stop</th><th>Passenger</th><th>Stop fee</th><th>Status</th><th>Action</th></tr></thead>
        <tbody>{allocations.map((allocation) => <tr key={allocation.id}>
          <td>{allocation.route_name}</td><td>{allocation.stop_name}</td><td>{passengers.find((person) => person.userAccountId === allocation.passenger_user_id)?.displayName ?? "Assigned passenger"}</td>
          <td>INR {Number(allocation.fee_amount).toFixed(2)}</td><td>{allocation.status.replaceAll("_", " ").toLowerCase()}</td>
          <td>{allocation.status === "ACTIVE" && <Button variant="tertiary" size="sm" disabled={busy} onClick={() => {
            setBusy(true); setError(""); setNotice("");
            void campusOperationsApi.cancelAllocation(tenant, institution, allocation.id).then(async () => { setNotice("The passenger allocation was cancelled. Refresh the route manifest and allocation list; contact your Admin if the passenger remains assigned."); await load(); })
              .catch(() => setError("The passenger allocation was not cancelled. Check its current status and your transport permission, then contact your Admin if it continues.")).finally(() => setBusy(false));
          }}>Cancel</Button>}</td>
        </tr>)}</tbody>
      </table></div>
      {!loading && allocations.length === 0 && <p className="app-form">No passengers are assigned to the available routes yet. Allocate a passenger after confirming the route and stop, or contact your Transport Admin.</p>}
    </Panel>}
  </main>;
}
