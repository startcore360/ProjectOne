package com.edu360.api.admissions.service;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.identity.StudentCreationService;
import com.edu360.api.identity.StudentProfileResponse;
import com.edu360.api.identity.StudentProfileOnlyRequest;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacScope;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.tenant.TenantContext;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
public class AdmissionService implements AdmissionPaymentEventHandler {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json = new ObjectMapper();
    private final PermissionEvaluatorService permissions;
    private final StudentCreationService students;
    private final MeritCalculationService meritCalculationService;

    public AdmissionService(JdbcTemplate jdbc, PermissionEvaluatorService permissions,
            StudentCreationService students, MeritCalculationService meritCalculationService) {
        this.jdbc=jdbc; this.permissions=permissions; this.students=students;
        this.meritCalculationService=meritCalculationService;
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> cycles(TenantPrincipal actor, UUID institutionId) {
        authorizeAny(actor,institutionId,"ADMISSION_FORM_CREATE","APPLICATION_SUBMIT","APPLICATION_VERIFY","MERIT_LIST_GENERATE","SEAT_ALLOCATE");
        if (institutionId == null) {
            return jdbc.queryForList(CYCLE_LIST + " where c.tenant_id=? order by c.start_date desc", actor.tenantId());
        }
        return jdbc.queryForList(CYCLE_LIST + " where c.tenant_id=? and c.institution_id=? order by c.start_date desc",
                actor.tenantId(), institutionId);
    }

    /** Cycle rows carry the class (school) or program (college) name, so screens need no structure rights to show it.
     *  Dates go out as plain YYYY-MM-DD text: a raw SQL date became a time-zone timestamp and the list showed "Invalid Date". */
    private static final String CYCLE_LIST = """
            select c.*, to_char(c.start_date,'YYYY-MM-DD') as start_date, to_char(c.end_date,'YYYY-MM-DD') as end_date,
                   sc.class_name, p.program_name from app.admission_cycle c
            left join app.school_class sc on sc.tenant_id=c.tenant_id and sc.class_id=c.class_id
            left join app.program p on p.tenant_id=c.tenant_id and p.program_id=c.program_id""";

    @Transactional
    public Map<String,Object> createCycle(TenantPrincipal actor, Map<String,Object> in) {
        UUID institution=uuid(in,"institutionId"), session=uuid(in,"academicYearId");
        authorize(actor,"ADMISSION_FORM_CREATE",institution);
        String name=required(in,"cycleName");
        LocalDate start=LocalDate.parse(required(in,"startDate")), end=LocalDate.parse(required(in,"endDate"));
        if(end.isBefore(start)) throw new BusinessRuleViolationException("VALIDATION_FAILED","endDate must not precede startDate.");
        int seats=integer(in,"totalSeats");
        if(seats<1) throw new BusinessRuleViolationException("VALIDATION_FAILED","totalSeats must be positive.");
        BigDecimal fee=decimal(in.getOrDefault("applicationFee",0));
        if(fee.signum()<0) throw new BusinessRuleViolationException("VALIDATION_FAILED","Application fee cannot be negative.");
        Integer sessionMatches=jdbc.queryForObject("select count(*) from app.academic_session where tenant_id=? and academic_session_id=? and (institution_id is null or institution_id=?)",
                Integer.class,actor.tenantId(),session,institution);
        // A school admits by class, a college by program (also enforced by migration 128).
        boolean school="SCHOOL".equals(one("select institution_type from app.institution where tenant_id=? and institution_id=?",
                actor.tenantId(),institution).get("institution_type"));
        Object unwanted=in.get(school?"programId":"classId");
        if(unwanted!=null&&!String.valueOf(unwanted).isBlank())
            throw new BusinessRuleViolationException("VALIDATION_FAILED",school
                    ?"A school admission cycle is for a class, not a program."
                    :"A college admission cycle is for a program, not a class.");
        UUID program=school?null:uuid(in,"programId"), schoolClass=school?uuid(in,"classId"):null;
        Integer targetMatches=school
                ?jdbc.queryForObject("select count(*) from app.school_class where tenant_id=? and class_id=? and institution_id=? and status='ACTIVE'",
                        Integer.class,actor.tenantId(),schoolClass,institution)
                :jdbc.queryForObject("select count(*) from app.program where tenant_id=? and program_id=? and institution_id=?",
                        Integer.class,actor.tenantId(),program,institution);
        if(sessionMatches==null||sessionMatches!=1||targetMatches==null||targetMatches!=1)
            throw new BusinessRuleViolationException("ADMISSION_CYCLE_REFERENCE_MISMATCH",
                    "Academic session and "+(school?"class":"program")+" must belong to the selected institution.");
        UUID id=UUID.randomUUID();
        Object quotaValue=in.getOrDefault("quotaCapacity",Map.of("GENERAL",seats,"MERIT",0,"SPORTS",0,"MANAGEMENT",0));
        Map<String,Object> quotaMap=readJsonObject(quotaValue);
        int quotaSum=0;
        for(String q:List.of("GENERAL","MERIT","SPORTS","MANAGEMENT")) {
            int cap=((Number)quotaMap.getOrDefault(q,0)).intValue();
            if(cap<0) throw new BusinessRuleViolationException("VALIDATION_FAILED","Quota capacity cannot be negative.");
            quotaSum+=cap;
        }
        if(quotaSum>seats) throw new BusinessRuleViolationException("VALIDATION_FAILED","Quota capacities cannot exceed total seats.");
        String quota=serialize(quotaValue);
        jdbc.update("""
          insert into app.admission_cycle(tenant_id,id,institution_id,academic_year_id,program_id,class_id,cycle_name,start_date,end_date,
          application_fee,total_seats,quota_capacity,status,created_by,updated_by)
          values(?,?,?,?,?,?,?,?,?,?,?,?::jsonb,'DRAFT',?,?)
          """,actor.tenantId(),id,institution,session,program,schoolClass,name,start,end,fee,seats,quota,actor.userAccountId(),actor.userAccountId());
        for(String type:List.of("PHOTO","IDENTITY","QUALIFICATION")) {
            String label=switch(type){case "PHOTO"->"Applicant photo";case "IDENTITY"->"Identity proof";default->"Previous qualification proof";};
            jdbc.update("insert into app.admission_document_checklist(tenant_id,checklist_item_id,institution_id,cycle_id,document_type,display_name,is_required,is_active,display_order,created_by,updated_by) values(?,?,?,?,?,?,true,true,?,?,?)",
                    actor.tenantId(),UUID.randomUUID(),institution,id,type,label,type.equals("PHOTO")?1:type.equals("IDENTITY")?2:3,actor.userAccountId(),actor.userAccountId());
        }
        return one("select * from app.admission_cycle where tenant_id=? and id=?",actor.tenantId(),id);
    }

    @Transactional
    public Map<String,Object> updateCycle(TenantPrincipal actor, UUID id, Map<String,Object> in) {
        Map<String,Object> old=one("select * from app.admission_cycle where tenant_id=? and id=?",actor.tenantId(),id);
        UUID institution=(UUID)old.get("institution_id"); authorize(actor,"ADMISSION_FORM_CREATE",institution);
        String name=String.valueOf(in.getOrDefault("cycleName",old.get("cycle_name")));
        LocalDate start=LocalDate.parse(String.valueOf(in.getOrDefault("startDate",old.get("start_date"))));
        LocalDate end=LocalDate.parse(String.valueOf(in.getOrDefault("endDate",old.get("end_date"))));
        BigDecimal fee=decimal(in.getOrDefault("applicationFee",old.get("application_fee")));
        int seats=((Number)in.getOrDefault("totalSeats",old.get("total_seats"))).intValue();
        String status=String.valueOf(in.getOrDefault("status",old.get("status")));
        Object quotaValue=in.getOrDefault("quotaCapacity",old.get("quota_capacity"));
        Map<String,Object> quotas=readJsonObject(quotaValue);
        int quotaTotal=0;
        for(String q:List.of("GENERAL","MERIT","SPORTS","MANAGEMENT")) {
            Object raw=quotas.getOrDefault(q,0);
            int cap=raw instanceof Number n?n.intValue():Integer.parseInt(String.valueOf(raw));
            if(cap<0) throw new BusinessRuleViolationException("VALIDATION_FAILED","Quota capacity cannot be negative.");
            quotaTotal+=cap;
        }
        if(name.isBlank()||name.length()>120||end.isBefore(start)||fee.signum()<0||seats<1||quotaTotal>seats
                ||!Set.of("DRAFT","OPEN","CLOSED","ARCHIVED").contains(status))
            throw new BusinessRuleViolationException("VALIDATION_FAILED","Cycle name, dates, fee, seats, quota capacities or status are invalid.");
        jdbc.update("""
          update app.admission_cycle set cycle_name=?,start_date=?,end_date=?,application_fee=?,total_seats=?,
            quota_capacity=?::jsonb,status=?,updated_by=? where tenant_id=? and id=?
          """,name,start,end,fee,seats,serialize(quotaValue),status,actor.userAccountId(),actor.tenantId(),id);
        return one("select * from app.admission_cycle where tenant_id=? and id=?",actor.tenantId(),id);
    }

    @Transactional
    public Map<String,Object> submitApplication(TenantPrincipal actor, UUID cycleId, Map<String,Object> in) {
        Map<String,Object> cycle=one("select * from app.admission_cycle where tenant_id=? and id=?",actor.tenantId(),cycleId);
        if(!"OPEN".equals(cycle.get("status"))) throw new BusinessRuleViolationException("ADMISSION_CYCLE_CLOSED","This admission cycle is not open.");
        LocalDate today = LocalDate.now();
        LocalDate startDate = date(cycle.get("start_date"));
        LocalDate endDate = date(cycle.get("end_date"));
        if ((startDate != null && today.isBefore(startDate)) || (endDate != null && today.isAfter(endDate)))
            throw new BusinessRuleViolationException("APPLICATION_WINDOW_CLOSED","Applications are outside the published date window.");
        authorize(actor,"APPLICATION_SUBMIT",(UUID)cycle.get("institution_id"));
        String number="ADM-"+LocalDate.now().getYear()+"-"+UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT);
        UUID enquiryId=in.get("enquiryId")==null?null:UUID.fromString(String.valueOf(in.get("enquiryId")));
        if(enquiryId!=null){
            Integer matches=jdbc.queryForObject("select count(*) from app.admission_enquiry where tenant_id=? and enquiry_id=? and institution_id=? and (cycle_id is null or cycle_id=?) and created_by=? and status in('NEW','CONTACTED')",
                    Integer.class,actor.tenantId(),enquiryId,cycle.get("institution_id"),cycleId,actor.userAccountId());
            if(matches==null||matches!=1) throw new BusinessRuleViolationException("ADMISSION_ENQUIRY_NOT_AVAILABLE","The enquiry cannot be linked to this application. Refresh the enquiry list or contact the admissions office.");
        }
        UUID id=UUID.randomUUID();
        jdbc.update("""
          insert into app.admission_application(tenant_id,id,institution_id,cycle_id,enquiry_id,application_number,applicant_name,email,phone,
          date_of_birth,qualifying_marks_percent,category,created_by,updated_by)
          values(?,?,?,?,?,?,?,?,?,?,?,?,?,?)
          """,actor.tenantId(),id,cycle.get("institution_id"),cycleId,enquiryId,number,required(in,"applicantName"),
                required(in,"email"),applicantPhone(in),date(in.get("dateOfBirth")),decimal(in.get("qualifyingMarksPercent")),
                String.valueOf(in.getOrDefault("category","GENERAL")).toUpperCase(Locale.ROOT),actor.userAccountId(),actor.userAccountId());
        if(enquiryId!=null) jdbc.update("update app.admission_enquiry set status='APPLICATION_STARTED',updated_by=? where tenant_id=? and enquiry_id=?",
                actor.userAccountId(),actor.tenantId(),enquiryId);
        return one("select * from app.admission_application where tenant_id=? and id=?",actor.tenantId(),id);
    }

    @Transactional
    public Map<String,Object> attachDocument(TenantPrincipal actor, UUID applicationId, UUID fileId, String documentType) {
        Map<String,Object> app=ownedApplication(actor,applicationId);
        authorize(actor,"APPLICATION_SUBMIT",(UUID)app.get("institution_id"));
        if(!Set.of("PHOTO","IDENTITY","QUALIFICATION","SUPPORTING_DOCUMENT","APPLICATION_FEE_RECEIPT","ADMISSION_FEE_RECEIPT").contains(documentType))
            throw new BusinessRuleViolationException("VALIDATION_FAILED","Unsupported admission document type.");
        Integer clean=jdbc.queryForObject("select count(*) from app.file_object where tenant_id=? and file_id=? and institution_id=? and purpose='ADMISSION_DOCUMENT' and status='ACTIVE' and scan_status='CLEAN'",
                Integer.class,actor.tenantId(),fileId,app.get("institution_id"));
        if(clean==null||clean!=1) throw new BusinessRuleViolationException("ADMISSION_DOCUMENT_NOT_CLEAN","Admission documents must pass ClamAV scanning before attachment.");
        List<Map<String,Object>> docs;
        try { docs=json.readValue(String.valueOf(app.get("documents_json")),new TypeReference<>(){}); }
        catch(Exception ex){ docs=new ArrayList<>(); }
        docs.add(Map.of("fileId",fileId.toString(),"documentType",documentType,"uploadedAt",java.time.Instant.now().toString()));
        String receiptColumn="APPLICATION_FEE_RECEIPT".equals(documentType)?"application_fee_receipt_file_id":
                "ADMISSION_FEE_RECEIPT".equals(documentType)?"admission_fee_receipt_file_id":null;
        if(receiptColumn==null) jdbc.update("update app.admission_application set documents_json=?::jsonb,updated_by=? where tenant_id=? and id=?",
                serialize(docs),actor.userAccountId(),actor.tenantId(),applicationId);
        else jdbc.update("update app.admission_application set documents_json=?::jsonb,"+receiptColumn+"=?,updated_by=? where tenant_id=? and id=?",
                serialize(docs),fileId,actor.userAccountId(),actor.tenantId(),applicationId);
        return application(actor,applicationId);
    }

    @Transactional(readOnly=true)
    public Map<String,Object> applicationForApplicant(TenantPrincipal actor,UUID applicationId) { return ownedApplication(actor,applicationId); }
 
    @Transactional(readOnly=true)
    public List<Map<String,Object>> myApplications(TenantPrincipal actor) {
        return jdbc.queryForList("""
          select a.id,a.institution_id,a.application_number,a.applicant_name,a.status,a.verification_status,a.fee_status,
                 a.admission_fee_status,a.defect_notes,a.student_profile_id,c.cycle_name,c.status as cycle_status
          from app.admission_application a
          join app.admission_cycle c on c.tenant_id=a.tenant_id and c.id=a.cycle_id
          where a.tenant_id=? and a.created_by=?
          order by a.submitted_at desc,a.id
          """,actor.tenantId(),actor.userAccountId());
    }

    @Transactional
    public Map<String,Object> resubmitCorrections(TenantPrincipal actor,UUID applicationId) {
        Map<String,Object> app=ownedApplication(actor,applicationId);
        if(!"DEFECTIVE".equals(app.get("verification_status"))) throw new BusinessRuleViolationException("CORRECTION_NOT_REQUESTED","No correction request is outstanding.");
        Integer correctedDocs=jdbc.queryForObject("""
          select count(*) from jsonb_array_elements(?::jsonb) d
          where nullif(d->>'uploadedAt','') is not null
            and (d->>'uploadedAt')::timestamptz > ?
          """,Integer.class,String.valueOf(app.get("documents_json")),app.get("correction_requested_at"));
        if(correctedDocs==null||correctedDocs<1)
            throw new BusinessRuleViolationException("CORRECTION_DOCUMENT_REQUIRED","Upload at least one corrected, virus-clean document before resubmitting.");
        jdbc.update("update app.admission_application set verification_status='PENDING',status='SUBMITTED',defect_notes=null,updated_by=? where tenant_id=? and id=?",
                actor.userAccountId(),actor.tenantId(),applicationId);
        return ownedApplication(actor,applicationId);
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> scrutinyQueue(TenantPrincipal actor, UUID institutionId) {
        authorize(actor,"APPLICATION_VERIFY",institutionId);
        return jdbc.queryForList("select * from app.admission_application where tenant_id=? and institution_id=? and status<>'WITHDRAWN' order by submitted_at",
                actor.tenantId(),institutionId);
    }

    @Transactional
    public Map<String,Object> scrutinize(TenantPrincipal actor, UUID applicationId, String decision, String defectNotes) {
        Map<String,Object> app=application(actor,applicationId);
        authorize(actor,"APPLICATION_VERIFY",(UUID)app.get("institution_id"));
        if(!Set.of("VERIFIED","DEFECTIVE","REJECTED").contains(decision)) throw new BusinessRuleViolationException("VALIDATION_FAILED","Unsupported scrutiny decision.");
        if("VERIFIED".equals(decision)) {
            Integer missingRequired=jdbc.queryForObject("""
              select count(*) from app.admission_document_checklist required
               join app.admission_application a on a.tenant_id=required.tenant_id and a.cycle_id=required.cycle_id
               where a.tenant_id=? and a.id=? and required.is_active and required.is_required
                 and not exists(select 1 from jsonb_array_elements(a.documents_json) doc
                                 where doc->>'documentType'=required.document_type)
              """,Integer.class,actor.tenantId(),applicationId);
            if(missingRequired!=null&&missingRequired>0)
                throw new BusinessRuleViolationException("ADMISSION_DOCUMENT_CHECKLIST_INCOMPLETE","Required application documents are missing. Upload every item in the application checklist, then resubmit for verification.");
            Integer notClean=jdbc.queryForObject("select count(*) from jsonb_array_elements(?::jsonb) d join app.file_object f on f.tenant_id=? and f.file_id=(d->>'fileId')::uuid where f.purpose='ADMISSION_DOCUMENT' and (f.status<>'ACTIVE' or f.scan_status<>'CLEAN')",
                    Integer.class,String.valueOf(app.get("documents_json")),actor.tenantId());
            if(notClean!=null&&notClean>0) throw new BusinessRuleViolationException("ADMISSION_DOCUMENT_NOT_CLEAN","Every attached document must pass virus scanning before verification.");
        }
        String nextStatus="REJECTED".equals(decision)?"WITHDRAWN":"DEFECTIVE".equals(decision)?"SUBMITTED":"SCRUTINIZED";
        jdbc.update("update app.admission_application set verification_status=?,status=?,defect_notes=?,correction_requested_at=case when ?='DEFECTIVE' then now() else correction_requested_at end,updated_by=? where tenant_id=? and id=?",
                decision,nextStatus,defectNotes,decision,actor.userAccountId(),actor.tenantId(),applicationId);
        return application(actor,applicationId);
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> meritLists(TenantPrincipal actor, UUID cycleId) {
        Map<String,Object> cycle=one("select * from app.admission_cycle where tenant_id=? and id=?",actor.tenantId(),cycleId);
        authorize(actor,"MERIT_LIST_GENERATE",(UUID)cycle.get("institution_id"));
        return jdbc.queryForList("select * from app.merit_list where tenant_id=? and cycle_id=? order by round_number desc",actor.tenantId(),cycleId);
    }
 
    @Transactional(readOnly=true)
    public List<Map<String,Object>> meritListItems(TenantPrincipal actor, UUID listId) {
        Map<String,Object> list=one("select ml.*,c.institution_id from app.merit_list ml join app.admission_cycle c on c.tenant_id=ml.tenant_id and c.id=ml.cycle_id where ml.tenant_id=? and ml.id=?",actor.tenantId(),listId);
        authorizeAny(actor,(UUID)list.get("institution_id"),"MERIT_LIST_GENERATE","MERIT_LIST_APPROVE","SEAT_ALLOCATE");
        return jdbc.queryForList("""
          select i.id,i.application_id,i.merit_rank,i.computed_score,i.allocated_quota,i.seat_status,
                 a.application_number,a.applicant_name,a.status as application_status
          from app.merit_list_item i
          join app.admission_application a on a.tenant_id=i.tenant_id and a.id=i.application_id
          where i.tenant_id=? and i.merit_list_id=? order by i.merit_rank
          """,actor.tenantId(),listId);
    }

    @Transactional
    public Map<String,Object> generateMeritList(TenantPrincipal actor, UUID cycleId, int round) {
        Map<String,Object> cycle=one("select * from app.admission_cycle where tenant_id=? and id=?",actor.tenantId(),cycleId);
        authorize(actor,"MERIT_LIST_GENERATE",(UUID)cycle.get("institution_id"));
        if(round<1) throw new BusinessRuleViolationException("VALIDATION_FAILED","Merit round must be positive.");
        Integer duplicate=jdbc.queryForObject("select count(*) from app.merit_list where tenant_id=? and cycle_id=? and round_number=?",
                Integer.class,actor.tenantId(),cycleId,round);
        if(duplicate!=null&&duplicate>0) throw new BusinessRuleViolationException("MERIT_ROUND_EXISTS","A merit list already exists for this round.");
        UUID list=UUID.randomUUID();
        jdbc.update("insert into app.merit_list(tenant_id,id,cycle_id,round_number,created_by) values(?,?,?,?,?)",
                actor.tenantId(),list,cycleId,round,actor.userAccountId());
        List<Map<String,Object>> apps=jdbc.queryForList("""
          select a.id,a.qualifying_marks_percent,a.category from app.admission_application a
          where a.tenant_id=? and a.cycle_id=? and a.status in('SCRUTINIZED','SHORTLISTED')
            and a.verification_status='VERIFIED' and a.fee_status in('CONFIRMED','WAIVED')
          order by a.submitted_at asc,a.id
          """,actor.tenantId(),cycleId);
        apps=meritCalculationService.rank(apps);
        int rank=0;
        for(Map<String,Object> a:apps){
            rank++;
            UUID item=UUID.randomUUID();
            String quota=String.valueOf(a.get("category"));
            BigDecimal score=meritCalculationService.score((BigDecimal)a.get("qualifying_marks_percent"));
            jdbc.update("insert into app.merit_list_item(tenant_id,id,merit_list_id,application_id,merit_rank,computed_score,allocated_quota) values(?,?,?,?,?,?,?)",
                    actor.tenantId(),item,list,a.get("id"),rank,score,quota);
            jdbc.update("update app.admission_application set status='SHORTLISTED',updated_by=? where tenant_id=? and id=?",
                    actor.userAccountId(),actor.tenantId(),a.get("id"));
        }
        return one("select * from app.merit_list where tenant_id=? and id=?",actor.tenantId(),list);
    }

    @Transactional
    public Map<String,Object> approveMeritList(TenantPrincipal actor, UUID listId) {
        Map<String,Object> list=one("select ml.*,c.institution_id from app.merit_list ml join app.admission_cycle c on c.tenant_id=ml.tenant_id and c.id=ml.cycle_id where ml.tenant_id=? and ml.id=?",actor.tenantId(),listId);
        String role=TenantContext.currentActiveRoleCode();
        // TPA-14: the owner of a standalone school or college (tenant-wide School or College Admin) may also approve.
        boolean standaloneOwner=("SCHOOL_ADMIN".equals(role)||"COLLEGE_ADMIN".equals(role))
            && permissions.activeAssignment(new RbacPrincipal(actor.tenantId(),actor.userAccountId()))
                .map(a->a.getScopeType()==com.edu360.api.rbac.ScopeType.TENANT).orElse(false);
        if(!standaloneOwner&&!Set.of("PRINCIPAL_COLLEGE","SCHOOL_PRINCIPAL","VICE_CHANCELLOR","PRODUCT_OWNER").contains(role))
            throw new org.springframework.security.access.AccessDeniedException("MERIT_APPROVAL_NON_DELEGABLE");
        Integer delegated=jdbc.queryForObject("select count(*) from app.delegation where tenant_id=? and delegate_user_id=? and status='ACTIVE' and starts_at<=now() and ends_at>now() and (process_code is null or process_code in('ALL','MERIT_LIST_APPROVE'))",
                Integer.class,actor.tenantId(),actor.userAccountId());
        if(delegated!=null&&delegated>0) throw new org.springframework.security.access.AccessDeniedException("MERIT_APPROVAL_NON_DELEGABLE");
        authorize(actor,"MERIT_LIST_APPROVE",(UUID)list.get("institution_id"));
        int changed=jdbc.update("update app.merit_list set status='APPROVED',approved_by_user_id=?,approved_at=now() where tenant_id=? and id=? and status='PROVISIONAL'",
                actor.userAccountId(),actor.tenantId(),listId);
        if(changed!=1) throw new BusinessRuleViolationException("MERIT_LIST_NOT_PROVISIONAL","Only a provisional merit list can be approved.");
        return one("select * from app.merit_list where tenant_id=? and id=?",actor.tenantId(),listId);
    }

    @Transactional
    public Map<String,Object> allocateSeats(TenantPrincipal actor, UUID listId) {
        Map<String,Object> list=one("select ml.*,c.institution_id,c.total_seats,c.quota_capacity,c.id as cycle_id from app.merit_list ml join app.admission_cycle c on c.tenant_id=ml.tenant_id and c.id=ml.cycle_id where ml.tenant_id=? and ml.id=?",actor.tenantId(),listId);
        authorize(actor,"SEAT_ALLOCATE",(UUID)list.get("institution_id"));
        if(!Set.of("APPROVED","PUBLISHED").contains(list.get("status"))) throw new BusinessRuleViolationException("MERIT_LIST_NOT_APPROVED","Merit list must be approved before allocation.");
        one("select id from app.admission_cycle where tenant_id=? and id=? for update",actor.tenantId(),list.get("cycle_id"));
        List<Map<String,Object>> items=jdbc.queryForList("select i.* from app.merit_list_item i where i.tenant_id=? and i.merit_list_id=? and i.seat_status='OFFERED' and not exists (select 1 from app.seat_allotment s where s.tenant_id=i.tenant_id and s.cycle_id=? and s.application_id=i.application_id) order by i.merit_rank",actor.tenantId(),listId,list.get("cycle_id"));
        int max=((Number)list.get("total_seats")).intValue(),count=0;
        Map<String,Object> capacities=readJsonObject(list.get("quota_capacity"));
        Map<String,Integer> used=new HashMap<>();
        for(Map<String,Object> reserved:jdbc.queryForList("select quota_code,count(*) as reserved from app.seat_allotment where tenant_id=? and cycle_id=? and status not in('DECLINED','EXPIRED') group by quota_code",actor.tenantId(),list.get("cycle_id"))) {
            used.put(String.valueOf(reserved.get("quota_code")),((Number)reserved.get("reserved")).intValue());
        }
        int totalUsed=used.values().stream().mapToInt(Integer::intValue).sum();
        for(Map<String,Object> item:items){
            if(totalUsed>=max) break;
            String quota=String.valueOf(item.get("allocated_quota"));
            int capacity=((Number)capacities.getOrDefault(quota,0)).intValue();
            if(used.getOrDefault(quota,0)>=capacity) continue;
            UUID allotment=UUID.randomUUID();
            jdbc.update("insert into app.seat_allotment(tenant_id,id,cycle_id,merit_list_id,merit_list_item_id,application_id,quota_code,created_by,updated_by) values(?,?,?,?,?,?,?,?,?)",
                    actor.tenantId(),allotment,list.get("cycle_id"),listId,item.get("id"),item.get("application_id"),quota,actor.userAccountId(),actor.userAccountId());
            used.merge(quota,1,Integer::sum); totalUsed++; count++;
        }
        return Map.of("meritListId",listId,"offeredSeats",count);
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> seatAllotmentsForCycle(TenantPrincipal actor, UUID cycleId) {
        Map<String,Object> cycle=one("select * from app.admission_cycle where tenant_id=? and id=?",actor.tenantId(),cycleId);
        authorize(actor,"SEAT_ALLOCATE",(UUID)cycle.get("institution_id"));
        return jdbc.queryForList("""
          select s.*,a.application_number,a.applicant_name,a.admission_fee_status,a.student_profile_id
          from app.seat_allotment s
          join app.admission_application a on a.tenant_id=s.tenant_id and a.id=s.application_id
          where s.tenant_id=? and s.cycle_id=? order by s.offered_at desc,s.id
          """,actor.tenantId(),cycleId);
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> seatAllotmentsForApplicant(TenantPrincipal actor, UUID applicationId) {
        ownedApplication(actor,applicationId);
        return jdbc.queryForList("""
          select s.*,a.application_number,a.admission_fee_status,a.student_profile_id
          from app.seat_allotment s
          join app.admission_application a on a.tenant_id=s.tenant_id and a.id=s.application_id
          where s.tenant_id=? and s.application_id=? order by s.offered_at desc,s.id
          """,actor.tenantId(),applicationId);
    }

    @Transactional
    public Map<String,Object> decideSeat(TenantPrincipal actor, UUID allotmentId, String decision) {
        Map<String,Object> seat=one("select s.*,c.institution_id from app.seat_allotment s join app.admission_cycle c on c.tenant_id=s.tenant_id and c.id=s.cycle_id where s.tenant_id=? and s.id=?",actor.tenantId(),allotmentId);
        Map<String,Object> app=application(actor,(UUID)seat.get("application_id"));
        RbacPrincipal caller=new RbacPrincipal(actor.tenantId(),actor.userAccountId());
        RbacScope scope=RbacScope.institution((UUID)seat.get("institution_id"));
        boolean canManage=permissions.can(caller,"SEAT_ALLOCATE",scope,RbacTarget.NONE).allowed();
        if(!canManage) {
            if(!actor.userAccountId().equals(app.get("created_by"))) throw new ResourceNotFoundException("Seat offer not found.");
            authorize(actor,"APPLICATION_SUBMIT",(UUID)seat.get("institution_id"));
        }
        if(!Set.of("ACCEPTED","DECLINED").contains(decision)) throw new BusinessRuleViolationException("VALIDATION_FAILED","Seat decision must be ACCEPTED or DECLINED.");
        if(!"OFFERED".equals(seat.get("status"))) throw new BusinessRuleViolationException("SEAT_ALREADY_DECIDED","Only an offered seat can be accepted or declined.");
        int changed=jdbc.update("update app.seat_allotment set status=?,accepted_at=case when ?='ACCEPTED' then now() else null end,updated_by=? where tenant_id=? and id=? and status='OFFERED'",
                decision,decision,actor.userAccountId(),actor.tenantId(),allotmentId);
        if(changed!=1) throw new BusinessRuleViolationException("SEAT_ALREADY_DECIDED","The seat offer was already decided by another request.");
        jdbc.update("update app.merit_list_item set seat_status=? where tenant_id=? and id=?",
                decision,actor.tenantId(),seat.get("merit_list_item_id"));
        // The database trigger moves an accepted application to ADMITTED in this transaction.
        return one("select * from app.seat_allotment where tenant_id=? and id=?",actor.tenantId(),allotmentId);
    }

    @Transactional
    public Map<String,Object> confirmApplicationFee(TenantPrincipal actor,UUID applicationId,String reference) {
        if(reference==null||reference.isBlank()) throw new BusinessRuleViolationException("PAYMENT_REFERENCE_REQUIRED","A verified payment reference is required.");
        Map<String,Object> app=application(actor,applicationId);
        authorize(actor,"APPLICATION_VERIFY",(UUID)app.get("institution_id"));
        requireCleanReceipt(actor,(UUID)app.get("application_fee_receipt_file_id"),(UUID)app.get("institution_id"));
        if("CONFIRMED".equals(app.get("fee_status"))) {
            if(reference.equals(app.get("application_fee_reference"))) return app;
            throw new BusinessRuleViolationException("APPLICATION_FEE_ALREADY_CONFIRMED","A different payment reference has already confirmed this fee.");
        }
        if(!"PENDING".equals(app.get("fee_status"))) throw new BusinessRuleViolationException("APPLICATION_FEE_NOT_PAYABLE","Only a pending application fee can be confirmed.");
        jdbc.update("update app.admission_application set fee_status='CONFIRMED',application_fee_reference=?,updated_by=? where tenant_id=? and id=? and fee_status='PENDING'",
                reference,actor.userAccountId(),actor.tenantId(),applicationId);
        return application(actor,applicationId);
    }

    /**
     * Callback contract for the payment domain. The caller must verify the gateway signature,
     * establish the tenant database context, and pass the immutable provider event ID. This
     * deliberately contains no gateway-specific HMAC or SDK code so T8 can own that integration.
     */
    @Override
    @Transactional
    public void handleVerifiedApplicationFeeEvent(UUID tenantId, UUID applicationId, String eventId,
            String paymentReference, BigDecimal paidAmount) {
        if (eventId == null || eventId.isBlank() || paymentReference == null || paymentReference.isBlank()
                || paidAmount == null || paidAmount.signum() <= 0) {
            throw new BusinessRuleViolationException("INVALID_PAYMENT_EVENT", "A verified event ID, reference and positive amount are required.");
        }
        Map<String,Object> app=one("select * from app.admission_application where tenant_id=? and id=? for update",tenantId,applicationId);
        Map<String,Object> cycle=one("select * from app.admission_cycle where tenant_id=? and id=?",tenantId,app.get("cycle_id"));
        BigDecimal expected=(BigDecimal)cycle.get("application_fee");
        if (expected.compareTo(paidAmount)!=0) {
            throw new BusinessRuleViolationException("ADMISSION_FEE_AMOUNT_MISMATCH","The gateway amount does not match the published application fee.");
        }
        String status=String.valueOf(app.get("fee_status"));
        String previousEvent=(String)app.get("application_fee_event_id");
        String previousReference=(String)app.get("application_fee_reference");
        if ("CONFIRMED".equals(status)) {
            if (eventId.equals(previousEvent) && paymentReference.equals(previousReference)) return;
            throw new BusinessRuleViolationException("APPLICATION_FEE_ALREADY_CONFIRMED","A different payment event has already confirmed this application fee.");
        }
        if (!"PENDING".equals(status)) {
            throw new BusinessRuleViolationException("APPLICATION_FEE_NOT_PAYABLE","Only a pending application fee can be confirmed by a payment event.");
        }
        int changed=jdbc.update("""
          update app.admission_application set fee_status='CONFIRMED',application_fee_reference=?,application_fee_event_id=?
          where tenant_id=? and id=? and fee_status='PENDING'
          """,paymentReference,eventId,tenantId,applicationId);
        if (changed==0) {
            Map<String,Object> latest=one("select * from app.admission_application where tenant_id=? and id=?",tenantId,applicationId);
            if ("CONFIRMED".equals(latest.get("fee_status")) && eventId.equals(latest.get("application_fee_event_id"))
                    && paymentReference.equals(latest.get("application_fee_reference"))) return;
            throw new BusinessRuleViolationException("APPLICATION_FEE_ALREADY_CONFIRMED","A different payment event has already confirmed this application fee.");
        }
    }

    @Transactional
    public Map<String,Object> confirmAdmissionFee(TenantPrincipal actor, UUID applicationId,String reference) {
        if(reference==null||reference.isBlank()) throw new BusinessRuleViolationException("PAYMENT_REFERENCE_REQUIRED","A verified admission-fee reference is required.");
        Map<String,Object> app=application(actor,applicationId);
        authorize(actor,"APPLICATION_VERIFY",(UUID)app.get("institution_id"));
        requireCleanReceipt(actor,(UUID)app.get("admission_fee_receipt_file_id"),(UUID)app.get("institution_id"));
        Integer accepted=jdbc.queryForObject("select count(*) from app.seat_allotment where tenant_id=? and application_id=? and status='ACCEPTED'",
                Integer.class,actor.tenantId(),applicationId);
        if(accepted==null||accepted!=1) throw new BusinessRuleViolationException("SEAT_NOT_ACCEPTED","Admission fee can only be confirmed after seat acceptance.");
        if("CONFIRMED".equals(app.get("admission_fee_status"))) {
            if(reference.equals(app.get("admission_fee_reference"))) return app;
            throw new BusinessRuleViolationException("ADMISSION_FEE_ALREADY_CONFIRMED","A different payment reference has already confirmed this fee.");
        }
        if(!"PENDING".equals(app.get("admission_fee_status"))) throw new BusinessRuleViolationException("ADMISSION_FEE_NOT_PAYABLE","Only a pending admission fee can be confirmed.");
        jdbc.update("update app.admission_application set admission_fee_status='CONFIRMED',admission_fee_reference=?,updated_by=? where tenant_id=? and id=? and admission_fee_status='PENDING'",
                reference,actor.userAccountId(),actor.tenantId(),applicationId);
        jdbc.update("update app.seat_allotment set admission_fee_confirmed_at=now(),updated_by=? where tenant_id=? and application_id=? and status='ACCEPTED'",
                actor.userAccountId(),actor.tenantId(),applicationId);
        return application(actor,applicationId);
    }

    @Transactional
    public StudentProfileResponse convertToStudent(TenantPrincipal actor, UUID applicationId) {
        // Serialize concurrent conversion attempts for the same application.
        Map<String,Object> app=one("select * from app.admission_application where tenant_id=? and id=? for update",
                actor.tenantId(),applicationId);
        authorize(actor,"SEAT_ALLOCATE",(UUID)app.get("institution_id"));
        Integer ready=jdbc.queryForObject("select count(*) from app.seat_allotment where tenant_id=? and application_id=? and status='ACCEPTED' and admission_fee_confirmed_at is not null",
                Integer.class,actor.tenantId(),applicationId);
        if(ready==null||ready!=1||!"ADMITTED".equals(app.get("status"))||!"CONFIRMED".equals(app.get("admission_fee_status")))
            throw new BusinessRuleViolationException("ADMISSION_CONVERSION_NOT_READY","Applicant must be admitted, have an accepted seat, and have confirmed admission fee.");
        if(app.get("student_profile_id")!=null) throw new BusinessRuleViolationException("ALREADY_CONVERTED","Application already has a student profile.");
        StudentProfileResponse profile=students.createProfileOnly(actor,new StudentProfileOnlyRequest((UUID)app.get("institution_id"),
                String.valueOf(app.get("applicant_name")),date(app.get("date_of_birth")),LocalDate.now()));
        int linked=jdbc.update("update app.admission_application set student_profile_id=?,updated_by=? where tenant_id=? and id=? and student_profile_id is null",
                profile.id(),actor.userAccountId(),actor.tenantId(),applicationId);
        if(linked!=1) throw new BusinessRuleViolationException("ALREADY_CONVERTED","Application already has a student profile.");
        return profile;
    }


    @Transactional
    public Map<String,Object> createEnquiry(TenantPrincipal actor,Map<String,Object> in) {
        UUID institution=uuid(in,"institutionId");
        authorizeAny(actor,institution,"APPLICATION_SUBMIT","ADMISSION_FORM_CREATE");
        UUID cycle=in.get("cycleId")==null?null:UUID.fromString(String.valueOf(in.get("cycleId")));
        if(cycle!=null){
            Integer valid=jdbc.queryForObject("select count(*) from app.admission_cycle where tenant_id=? and id=? and institution_id=?",
                    Integer.class,actor.tenantId(),cycle,institution);
            if(valid==null||valid!=1) throw new BusinessRuleViolationException("ADMISSION_CYCLE_SCOPE_MISMATCH","Choose an admission cycle belonging to this institution.");
        }
        UUID id=UUID.randomUUID();
        jdbc.update("insert into app.admission_enquiry(tenant_id,enquiry_id,institution_id,cycle_id,contact_name,email,phone,interested_program,enquiry_notes,created_by,updated_by) values(?,?,?,?,?,?,?,?,?,?,?)",
                actor.tenantId(),id,institution,cycle,required(in,"contactName"),in.get("email"),required(in,"phone"),
                in.get("interestedProgram"),in.get("notes"),actor.userAccountId(),actor.userAccountId());
        return one("select * from app.admission_enquiry where tenant_id=? and enquiry_id=?",actor.tenantId(),id);
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> enquiries(TenantPrincipal actor,UUID institutionId) {
        authorize(actor,"ADMISSION_FORM_CREATE",institutionId);
        return jdbc.queryForList("select enquiry_id,contact_name,email,phone,interested_program,status,created_at from app.admission_enquiry where tenant_id=? and institution_id=? order by created_at desc",
                actor.tenantId(),institutionId);
    }

    @Transactional
    public Map<String,Object> updateEnquiryStatus(TenantPrincipal actor,UUID enquiryId,String status) {
        Map<String,Object> enquiry=one("select * from app.admission_enquiry where tenant_id=? and enquiry_id=?",actor.tenantId(),enquiryId);
        authorize(actor,"ADMISSION_FORM_CREATE",(UUID)enquiry.get("institution_id"));
        if(!Set.of("NEW","CONTACTED","APPLICATION_STARTED","CLOSED").contains(status))
            throw new BusinessRuleViolationException("ADMISSION_ENQUIRY_STATUS_INVALID","Choose a valid enquiry status.");
        jdbc.update("update app.admission_enquiry set status=?,updated_by=? where tenant_id=? and enquiry_id=?",
                status,actor.userAccountId(),actor.tenantId(),enquiryId);
        return one("select * from app.admission_enquiry where tenant_id=? and enquiry_id=?",actor.tenantId(),enquiryId);
    }

    @Transactional(readOnly=true)
    public List<String> documentChecklist(TenantPrincipal actor,UUID cycleId) {
        Map<String,Object> cycle=one("select * from app.admission_cycle where tenant_id=? and id=?",actor.tenantId(),cycleId);
        authorizeAny(actor,(UUID)cycle.get("institution_id"),"ADMISSION_FORM_CREATE","APPLICATION_SUBMIT","APPLICATION_VERIFY");
        return jdbc.queryForList("select document_type from app.admission_document_checklist where tenant_id=? and cycle_id=? and is_active order by display_order,document_type",String.class,actor.tenantId(),cycleId);
    }

    @Transactional
    public List<String> updateDocumentChecklist(TenantPrincipal actor,UUID cycleId,List<String> documentTypes) {
        Map<String,Object> cycle=one("select * from app.admission_cycle where tenant_id=? and id=?",actor.tenantId(),cycleId);
        authorize(actor,"ADMISSION_FORM_CREATE",(UUID)cycle.get("institution_id"));
        Set<String> allowed=Set.of("PHOTO","IDENTITY","QUALIFICATION","SUPPORTING_DOCUMENT");
        List<String> normalized=documentTypes==null?List.of():documentTypes.stream().map(x->x==null?"":x.trim().toUpperCase(Locale.ROOT)).toList();
        if(normalized.stream().anyMatch(x->!allowed.contains(x))||new HashSet<>(normalized).size()!=normalized.size())
            throw new BusinessRuleViolationException("ADMISSION_CHECKLIST_INVALID","Use unique supported document types: photo, identity, qualification or supporting document.");
        jdbc.update("delete from app.admission_document_checklist where tenant_id=? and cycle_id=?",actor.tenantId(),cycleId);
        for(int index=0;index<normalized.size();index++) {
            String type=normalized.get(index);
            String label=switch(type){case "PHOTO"->"Applicant photo";case "IDENTITY"->"Identity proof";case "QUALIFICATION"->"Previous qualification proof";default->"Supporting document";};
            jdbc.update("insert into app.admission_document_checklist(tenant_id,checklist_item_id,institution_id,cycle_id,document_type,display_name,is_required,is_active,display_order,created_by,updated_by) values(?,?,?,?,?,?,true,true,?,?,?)",
                    actor.tenantId(),UUID.randomUUID(),cycle.get("institution_id"),cycleId,type,label,index+1,actor.userAccountId(),actor.userAccountId());
        }
        return normalized;
    }

    public UUID institutionForApplicant(TenantPrincipal actor,UUID applicationId) { return (UUID)ownedApplication(actor,applicationId).get("institution_id"); }
    private Map<String,Object> ownedApplication(TenantPrincipal actor,UUID id) {
        Map<String,Object> app=application(actor,id);
        if(!actor.userAccountId().equals(app.get("created_by"))) throw new ResourceNotFoundException("Admission record not found.");
        return app;
    }
    private Map<String,Object> application(TenantPrincipal actor, UUID id) {
        return one("select * from app.admission_application where tenant_id=? and id=?",actor.tenantId(),id);
    }
    private void requireCleanReceipt(TenantPrincipal actor,UUID fileId,UUID institutionId) {
        if(fileId==null) throw new BusinessRuleViolationException("FEE_RECEIPT_REQUIRED","Upload a fee receipt before confirming payment.");
        Integer clean=jdbc.queryForObject("select count(*) from app.file_object where tenant_id=? and file_id=? and institution_id=? and purpose='ADMISSION_DOCUMENT' and status='ACTIVE' and scan_status='CLEAN'",
                Integer.class,actor.tenantId(),fileId,institutionId);
        if(clean==null||clean!=1) throw new BusinessRuleViolationException("FEE_RECEIPT_NOT_CLEAN","Fee receipt must be scanned and clean.");
    }
    private Map<String,Object> readJsonObject(Object raw) {
        if(raw instanceof Map<?,?> map) { Map<String,Object> result=new HashMap<>(); map.forEach((k,v)->result.put(String.valueOf(k),v)); return result; }
        try { return json.readValue(String.valueOf(raw),new TypeReference<Map<String,Object>>(){}); }
        catch(Exception ex) { throw new BusinessRuleViolationException("VALIDATION_FAILED","Quota capacity must be a JSON object."); }
    }
    private Map<String,Object> one(String sql,Object... args) {
        List<Map<String,Object>> rows=jdbc.queryForList(sql,args);
        if(rows.isEmpty()) throw new ResourceNotFoundException("Admission record not found.");
        return rows.get(0);
    }
    private void authorize(TenantPrincipal actor,String action,UUID institution) {
        permissions.authorize(new RbacPrincipal(actor.tenantId(),actor.userAccountId()),action,
                institution==null?RbacScope.tenant():RbacScope.institution(institution),RbacTarget.NONE);
    }
    private void authorizeAny(TenantPrincipal actor,UUID institution,String... actions) {
        RbacPrincipal principal=new RbacPrincipal(actor.tenantId(),actor.userAccountId());
        RbacScope scope=institution==null?RbacScope.tenant():RbacScope.institution(institution);
        for(String action:actions) if(permissions.can(principal,action,scope,RbacTarget.NONE).allowed()) return;
        throw new org.springframework.security.access.AccessDeniedException("The active role cannot view admission cycles.");
    }
    /**
     * The applicant's phone, in the same form the applicant portal's phone field sends: the country
     * code and number, for example +919876543210 (spaces and dashes are ignored). Checked here too, so a
     * number the form would refuse is never stored. Staff-entered enquiries keep their free-text contact.
     */
    public static String applicantPhone(Map<String,Object> m) {
        String phone=required(m,"phone").replaceAll("[\\s()-]","");
        if(!phone.matches("^\\+[1-9][0-9]{7,14}$"))
            throw new BusinessRuleViolationException("VALIDATION_FAILED","Enter the mobile number with its country code, for example +919876543210.","phone");
        return phone;
    }
    private static String required(Map<String,Object> m,String k) {
        Object v=m.get(k); if(v==null||String.valueOf(v).isBlank()) throw new BusinessRuleViolationException("VALIDATION_FAILED",k+" is required.");
        return String.valueOf(v).trim();
    }
    private static UUID uuid(Map<String,Object> m,String k){return UUID.fromString(required(m,k));}
    private static int integer(Map<String,Object> m,String k){return Integer.parseInt(required(m,k));}
    private static BigDecimal decimal(Object v){try{return new BigDecimal(String.valueOf(v));}catch(Exception e){throw new BusinessRuleViolationException("VALIDATION_FAILED","A valid numeric value is required.");}}
    private static LocalDate date(Object v){
        if (v == null || String.valueOf(v).isBlank()) return null;
        if (v instanceof java.sql.Date d) return d.toLocalDate();
        if (v instanceof LocalDate ld) return ld;
        return LocalDate.parse(String.valueOf(v));
    }
    private static String serialize(Object v){try{return new ObjectMapper().writeValueAsString(v);}catch(Exception e){throw new IllegalArgumentException("Invalid JSON value.",e);}}
}
