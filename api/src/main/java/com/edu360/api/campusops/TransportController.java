package com.edu360.api.campusops;

import com.edu360.api.config.TenantPrincipal;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping({"/v1/tenants/{tenantId}/transport", "/api/tenants/{tenantId}/transport"})
public class TransportController {
    private final CampusOperationsService service;
    @GetMapping("/routes") public List<Map<String,Object>> routes(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.transportRoutes(tenantId,principal(auth,tenantId),institutionId);
    }
    @GetMapping("/routes/{routeId}/stops") public List<Map<String,Object>> stops(@PathVariable UUID tenantId,@PathVariable UUID routeId,@RequestParam UUID institutionId,Authentication auth) {
        return service.transportStops(tenantId,principal(auth,tenantId),institutionId,routeId);
    }
    @GetMapping("/routes/{routeId}/manifest") public List<Map<String,Object>> manifest(@PathVariable UUID tenantId,@PathVariable UUID routeId,@RequestParam UUID institutionId,Authentication auth) {
        return service.transportManifest(tenantId,principal(auth,tenantId),institutionId,routeId);
    }
    @PostMapping("/routes") public Map<String,Object> createRoute(@PathVariable UUID tenantId,@RequestBody RouteRequest r,Authentication auth) {
        return service.createRoute(tenantId,principal(auth,tenantId),r);
    }
    @PostMapping("/routes/{routeId}/cancel") public Map<String,Object> cancelRoute(@PathVariable UUID tenantId,@PathVariable UUID routeId,@RequestParam UUID institutionId,Authentication auth) {
        return service.cancelTransportRoute(tenantId,principal(auth,tenantId),institutionId,routeId);
    }
    @GetMapping("/allocations") public List<Map<String,Object>> allocations(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.transportAllocations(tenantId,principal(auth,tenantId),institutionId);
    }
    @PostMapping("/allocations/{allocationId}/cancel") public Map<String,Object> cancel(@PathVariable UUID tenantId,@PathVariable UUID allocationId,@RequestParam UUID institutionId,Authentication auth) {
        return service.cancelTransportAllocation(tenantId,principal(auth,tenantId),institutionId,allocationId);
    }
    @PostMapping("/allocations") public Map<String,Object> allocate(@PathVariable UUID tenantId,@RequestBody AllocationRequest r,Authentication auth) {
        return service.allocateTransport(tenantId,principal(auth,tenantId),r);
    }
    private TenantPrincipal principal(Authentication a,UUID t) {
        if(a==null || !(a.getPrincipal() instanceof TenantPrincipal p)) throw new AccessDeniedException("Tenant authentication required");
        if(!t.equals(p.tenantId())) throw new AccessDeniedException("Cross-tenant access forbidden");
        return p;
    }
    public record StopRequest(String name,LocalTime pickupTime,LocalTime dropTime,BigDecimal feeAmount,int order,String feeStructureReference) {
        public StopRequest(String name,LocalTime pickupTime,LocalTime dropTime,BigDecimal feeAmount,int order) { this(name,pickupTime,dropTime,feeAmount,order,null); }
    }
    public record RouteRequest(UUID institutionId,String routeName,String vehicleNumber,String driverName,String driverPhone,int capacity,String transportFeeCode,List<StopRequest> stops) {}
    /** passengerUserId: a staff member (or a student's sign-in account). passengerStudentId: a student by their student record (148). Give one. */
    public record AllocationRequest(UUID institutionId,UUID routeId,UUID stopId,UUID passengerUserId,UUID pickupStopId,UUID dropStopId,UUID passengerStudentId) {
        public AllocationRequest(UUID institutionId,UUID routeId,UUID stopId,UUID passengerUserId,UUID pickupStopId,UUID dropStopId) {
            this(institutionId,routeId,stopId,passengerUserId,pickupStopId,dropStopId,null);
        }
        public AllocationRequest(UUID institutionId,UUID routeId,UUID stopId,UUID passengerUserId) {
            this(institutionId,routeId,stopId,passengerUserId,stopId,null,null);
        }
    }
}
