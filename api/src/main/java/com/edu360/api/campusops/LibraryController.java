package com.edu360.api.campusops;

import com.edu360.api.config.TenantPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping({"/v1/tenants/{tenantId}/library", "/api/tenants/{tenantId}/library"})
public class LibraryController {
    private final CampusOperationsService service;
    @GetMapping("/catalog") public List<Map<String,Object>> catalog(@PathVariable UUID tenantId,@RequestParam UUID institutionId,@RequestParam(required=false) String q,Authentication auth) {
        return service.libraryCatalog(tenantId,principal(auth,tenantId),institutionId,q);
    }
    @PostMapping("/catalog") public Map<String,Object> addBook(@PathVariable UUID tenantId,@RequestBody BookRequest r,Authentication auth) {
        return service.addBook(tenantId,principal(auth,tenantId),r);
    }
    @GetMapping("/catalog/{bookId}/copies") public List<Map<String,Object>> copies(@PathVariable UUID tenantId,@PathVariable UUID bookId,@RequestParam UUID institutionId,Authentication auth) {
        return service.libraryCopies(tenantId,principal(auth,tenantId),institutionId,bookId);
    }
    @PostMapping("/catalog/{bookId}/copies") public Map<String,Object> addCopy(@PathVariable UUID tenantId,@PathVariable UUID bookId,@RequestBody CopyRequest r,Authentication auth) {
        return service.addBookCopy(tenantId,principal(auth,tenantId),r.institutionId(),bookId,r.accessionNumber());
    }
    @PostMapping("/copies/{copyId}/withdraw") public Map<String,Object> withdrawCopy(@PathVariable UUID tenantId,@PathVariable UUID copyId,@RequestParam UUID institutionId,Authentication auth) {
        return service.withdrawBookCopy(tenantId,principal(auth,tenantId),institutionId,copyId);
    }
    @GetMapping("/circulations") public List<Map<String,Object>> circulations(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.libraryCirculations(tenantId,principal(auth,tenantId),institutionId);
    }
    @GetMapping("/overdue") public List<Map<String,Object>> overdue(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.libraryOverdue(tenantId,principal(auth,tenantId),institutionId);
    }
    @PostMapping("/circulations") public Map<String,Object> issue(@PathVariable UUID tenantId,@RequestBody IssueRequest r,Authentication auth) {
        return service.issueBook(tenantId,principal(auth,tenantId),r);
    }
    @PostMapping("/circulations/{id}/return") public Map<String,Object> returnBook(@PathVariable UUID tenantId,@PathVariable UUID id,@RequestParam UUID institutionId,Authentication auth) {
        return service.returnBook(tenantId,principal(auth,tenantId),institutionId,id);
    }
    @PostMapping("/circulations/{id}/renew") public Map<String,Object> renew(@PathVariable UUID tenantId,@PathVariable UUID id,@RequestParam UUID institutionId,@RequestBody RenewRequest r,Authentication auth) {
        return service.renewBook(tenantId,principal(auth,tenantId),institutionId,id,r.dueDate());
    }
    @GetMapping("/reservations") public List<Map<String,Object>> reservations(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.libraryReservations(tenantId,principal(auth,tenantId),institutionId);
    }
    @GetMapping("/fines") public List<Map<String,Object>> fines(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.libraryFines(tenantId,principal(auth,tenantId),institutionId);
    }
    @PostMapping("/reservations") public Map<String,Object> reserve(@PathVariable UUID tenantId,@RequestBody ReservationRequest r,Authentication auth) {
        return service.reserveBook(tenantId,principal(auth,tenantId),r);
    }
    @GetMapping("/fine-policy") public Map<String,Object> finePolicy(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.finePolicy(tenantId,principal(auth,tenantId),institutionId);
    }
    @PutMapping("/fine-policy") public Map<String,Object> updateFinePolicy(@PathVariable UUID tenantId,@RequestBody FinePolicyRequest r,Authentication auth) {
        return service.updateFinePolicy(tenantId,principal(auth,tenantId),r);
    }
    @GetMapping("/fine-policy/member") public List<Map<String,Object>> memberFinePolicies(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.memberFinePolicies(tenantId,principal(auth,tenantId),institutionId);
    }
    @PutMapping("/fine-policy/member") public Map<String,Object> updateMemberFinePolicy(@PathVariable UUID tenantId,@RequestBody MemberFinePolicyRequest r,Authentication auth) {
        return service.updateMemberFinePolicy(tenantId,principal(auth,tenantId),r);
    }
    @PostMapping("/fines/{fineId}/pay") public Map<String,Object> payFine(@PathVariable UUID tenantId,@PathVariable UUID fineId,@RequestParam UUID institutionId,Authentication auth) {
        return service.payFine(tenantId,principal(auth,tenantId),institutionId,fineId);
    }
    @GetMapping("/fine-waivers") public List<Map<String,Object>> fineWaivers(@PathVariable UUID tenantId,@RequestParam UUID institutionId,Authentication auth) {
        return service.libraryFineWaivers(tenantId,principal(auth,tenantId),institutionId);
    }
    @PostMapping("/fines/{fineId}/waiver") public Map<String,Object> requestWaiver(@PathVariable UUID tenantId,@PathVariable UUID fineId,@RequestBody WaiverRequest r,Authentication auth) {
        return service.requestLibraryFineWaiver(tenantId,principal(auth,tenantId),r.institutionId(),fineId,r.reason());
    }
    private TenantPrincipal principal(Authentication a,UUID t) {
        if(a==null || !(a.getPrincipal() instanceof TenantPrincipal p)) throw new AccessDeniedException("Tenant authentication required");
        if(!t.equals(p.tenantId())) throw new AccessDeniedException("Cross-tenant access forbidden");
        return p;
    }
    public record BookRequest(UUID institutionId,String isbn,String title,String author,String category,int copies) {}
    public record CopyRequest(UUID institutionId,String accessionNumber) {}
    /** borrowerUserId: a staff member (or a student's sign-in account). borrowerStudentId: a student by their student record (148). Give one. */
    public record IssueRequest(UUID institutionId,UUID bookId,UUID copyId,UUID borrowerUserId,String borrowerRole,LocalDate dueDate,UUID borrowerStudentId) {
        public IssueRequest(UUID institutionId,UUID bookId,UUID copyId,UUID borrowerUserId,String borrowerRole,LocalDate dueDate) {
            this(institutionId,bookId,copyId,borrowerUserId,borrowerRole,dueDate,null);
        }
    }
    public record ReservationRequest(UUID institutionId,UUID bookId,UUID borrowerUserId,UUID borrowerStudentId) {
        public ReservationRequest(UUID institutionId,UUID bookId,UUID borrowerUserId) { this(institutionId,bookId,borrowerUserId,null); }
    }
    public record FinePolicyRequest(UUID institutionId,int gracePeriodDays,String calculationMode,BigDecimal dailyAmount,String dayBasis,BigDecimal fineCap,List<Integer> workingDays) {}
    public record MemberFinePolicyRequest(UUID institutionId,String memberType,int gracePeriodDays,BigDecimal dailyAmount,BigDecimal maximumAmount,int maxRenewals) {}
    public record RenewRequest(LocalDate dueDate) {}
    public record WaiverRequest(UUID institutionId,String reason) {}
}
