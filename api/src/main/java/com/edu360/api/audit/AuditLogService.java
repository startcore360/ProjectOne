package com.edu360.api.audit;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import com.edu360.api.config.CorrelationContext;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.config.SupportPrincipal;
import com.edu360.api.tenant.TenantContext;
/** Required audit writer. Tenant events commit or roll back with the business transaction. */
@Service
public class AuditLogService {
 private static final Logger log=LoggerFactory.getLogger(AuditLogService.class);
 private static final Set<String> SENSITIVITY=Set.of("N","P","F","H","K");
 private static final Set<String> OUTCOMES=Set.of("SUCCESS","DENIED","FAILED");
 private static final java.util.regex.Pattern HEX_DIGEST_PATTERN=java.util.regex.Pattern.compile("(?i)^[0-9a-f]{32,128}$");
 private static final java.util.regex.Pattern UUID_PATTERN=java.util.regex.Pattern.compile("(?i)^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");
 private static final java.util.regex.Pattern SUPPORT_TICKET_PATTERN=java.util.regex.Pattern.compile("(?i)^SUP-\\d{4}-[A-Z0-9]{4,10}$");
 private static final java.util.regex.Pattern CODE_SEQUENCE_PATTERN=java.util.regex.Pattern.compile("(?i)^[A-Z][A-Z0-9_]*(-[A-Z][A-Z0-9_]*)*-((\\d{4}-\\d{3,5})|(\\d{2}-\\d{3,7}))$");
 private static final java.util.regex.Pattern ISO_DATE_PATTERN=java.util.regex.Pattern.compile("^\\d{4}-\\d{2}-\\d{2}([T ][0-9:.]{4,15}(Z|[+-]\\d{2}:?\\d{2})?)?$");
 /** Institution ID codes such as 2026-000123 or ABC/2026/0042 (key must end in "code"). A bare run of 10+ digits or a leading + is never a code. */
 private static final java.util.regex.Pattern BUSINESS_CODE_PATTERN=java.util.regex.Pattern.compile("^(?!\\+)(?:\\d{4}-\\d{3,8}|(?=.*[A-Za-z])[A-Za-z0-9][A-Za-z0-9/_-]{2,39})$");
 private final AuditLogRepository legacy; private final TenantAuditStore tenant;
 private final ObjectMapper mapper=new ObjectMapper().configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS,true);
 @Autowired public AuditLogService(AuditLogRepository legacy,TenantAuditStore tenant){this.legacy=legacy;this.tenant=tenant;}
 public AuditLogService(AuditLogRepository legacy){this(legacy,null);}
 public void record(AuditEventType type,Long userId,String email,String ip,String details){
  String role=TenantContext.currentActiveRoleCode();
  String scope=TenantContext.currentActiveScopeType()==null?null:TenantContext.currentActiveScopeType().name();
  Set<UUID> ids=TenantContext.currentInstitutionIds();
  record(type,userId,email,ip,details,role,scope,ids.isEmpty()?null:ids.iterator().next());
 }
 public void record(AuditEventType type,Long userId,String email,String ip,String details,String role,String scope,UUID institution){
  try{
   String correlation=CorrelationContext.get(); TenantPrincipal actor=tenantActor(role);
   if(actor!=null){tenant.append(legacyEvent(actor,type,details,role,scope,institution,correlation));return;}
   legacy.save(AuditLog.builder().eventType(type).userId(userId).email(email).ipAddress(ip).details(details)
    .actorRoleCode(role).scopeType(scope).institutionId(institution).correlationId(correlation).build());
  }catch(Exception ex){log.error("Audit write failed for {}",type,ex);throw new AuditFailureException("Required audit event could not be recorded; the request was not completed.",ex);}
 }
 public void recordSupportView(SupportPrincipal support,String requestPath){
  try{
   if(support==null||support.platformUserId()==null||support.tenantId()==null||support.grantId()==null||support.sessionId()==null)
    throw new IllegalArgumentException("Support audit requires a verified support principal.");
   if(tenant==null||!support.tenantId().equals(TenantContext.currentTenantId()))
    throw new IllegalStateException("Support audit requires the matching tenant audit store and context.");
   UUID event=UUID.randomUUID();Instant now=Instant.now();String correlation=bound(CorrelationContext.get());
   Map<String,Object> values=new LinkedHashMap<>();
   values.put("ticket_id",support.ticketId().toString());
   values.put("support_session_id",support.sessionId().toString());
   values.put("request_path",requestPath);
   String newJson=json(values);
   String hash=sha(String.join("|",support.tenantId().toString(),event.toString(),now.toString(),
    support.platformUserId().toString(),support.grantId().toString(),"VIEW_SENSITIVE","SUPPORT_ACCESS_USE",
    "SUPPORT_SESSION",support.sessionId().toString(),String.valueOf(newJson),correlation));
   tenant.append(new TenantAuditEvent(support.tenantId(),event,support.institutionId(),now,
    "SUPPORT_UNDER_GRANT",support.platformUserId(),null,support.grantId(),"VIEW_SENSITIVE",
    "SUPPORT_ACCESS_USE","SUPPORT_SESSION",support.sessionId(),null,"P","SUCCESS",null,newJson,
    correlation,hash));
  }catch(Exception ex){
   log.error("Support session audit write failed",ex);
   throw new AuditFailureException("Required support audit event could not be recorded; the request was not completed.",ex);
  }
 }
 public void record(AuditEntry entry){
  try{
   if(entry==null||entry.eventType()==null||blank(entry.actionCode())||blank(entry.entityType())||entry.entityId()==null)
    throw new IllegalArgumentException("Structured audit requires event type, action code, entity type and entity id.");
   if(entry.sensitivityClass()!=null&&!SENSITIVITY.contains(entry.sensitivityClass()))throw new IllegalArgumentException("Invalid sensitivity class.");
   if(entry.outcome()!=null&&!OUTCOMES.contains(entry.outcome()))throw new IllegalArgumentException("Invalid audit outcome.");
   if(entry.recordCount()!=null&&entry.recordCount()<0)throw new IllegalArgumentException("Record count cannot be negative.");
   String role=TenantContext.currentActiveRoleCode();
   UUID institution=entry.institutionId();
   if(institution==null){Set<UUID> ids=TenantContext.currentInstitutionIds();institution=ids.isEmpty()?null:ids.iterator().next();}
   if(tenant==null){
    Map<String,Object> fallback=new LinkedHashMap<>();
    fallback.put("action_code",entry.actionCode());fallback.put("entity_type",entry.entityType());
    fallback.put("entity_id",entry.entityId().toString());fallback.put("old_values",entry.oldValues());
    fallback.put("new_values",entry.newValues());fallback.put("record_count",entry.recordCount());
    fallback.put("sensitivity_class",entry.sensitivityClass());fallback.put("outcome",entry.outcome());
    legacy.save(AuditLog.builder().eventType(entry.eventType()).actorRoleCode(role)
      .scopeType(TenantContext.currentActiveScopeType()==null?null:TenantContext.currentActiveScopeType().name())
      .institutionId(institution).correlationId(bound(CorrelationContext.get()))
      .details(json(fallback)).build());
    return;
   }
   TenantPrincipal actor=tenantActor(role);
   if(actor==null)throw new IllegalStateException("Structured audit requires an authenticated tenant actor with active role.");
   UUID event=UUID.randomUUID(); Instant now=Instant.now(); String correlation=bound(CorrelationContext.get());
   String oldJson=json(entry.oldValues()),newJson=json(entry.newValues());
   String operation=operationOf(entry.eventType()),outcome=entry.outcome()==null?"SUCCESS":entry.outcome();
   String hash=sha(String.join("|",actor.tenantId().toString(),event.toString(),now.toString(),actor.userAccountId().toString(),
    role,operation,entry.actionCode(),entry.entityType(),entry.entityId().toString(),String.valueOf(entry.recordCount()),
    String.valueOf(entry.sensitivityClass()),outcome,String.valueOf(oldJson),String.valueOf(newJson),correlation));
   tenant.append(new TenantAuditEvent(actor.tenantId(),event,institution,now,actor.userAccountId(),role,operation,
    entry.actionCode(),entry.entityType(),entry.entityId(),entry.recordCount(),entry.sensitivityClass(),outcome,
    oldJson,newJson,correlation,hash));
  }catch(Exception ex){log.error("Structured audit write failed",ex);throw new AuditFailureException("Required audit event could not be recorded; the request was not completed.",ex);}
 }
 public void recordAll(List<AuditEntry> entries){
  if(entries==null||entries.isEmpty())return;
  try{
   for(AuditEntry entry:entries){
    if(entry==null||entry.eventType()==null||blank(entry.actionCode())||blank(entry.entityType())||entry.entityId()==null)
     throw new IllegalArgumentException("Structured audit requires event type, action code, entity type and entity id.");
    if(entry.sensitivityClass()!=null&&!SENSITIVITY.contains(entry.sensitivityClass()))throw new IllegalArgumentException("Invalid sensitivity class.");
    if(entry.outcome()!=null&&!OUTCOMES.contains(entry.outcome()))throw new IllegalArgumentException("Invalid audit outcome.");
    if(entry.recordCount()!=null&&entry.recordCount()<0)throw new IllegalArgumentException("Record count cannot be negative.");
   }
   String role=TenantContext.currentActiveRoleCode();
   if(tenant==null){
    for(AuditEntry entry:entries){
     UUID institution=entry.institutionId();
     if(institution==null){Set<UUID> ids=TenantContext.currentInstitutionIds();institution=ids.isEmpty()?null:ids.iterator().next();}
     Map<String,Object> fallback=new LinkedHashMap<>();
     fallback.put("action_code",entry.actionCode());fallback.put("entity_type",entry.entityType());
     fallback.put("entity_id",entry.entityId().toString());fallback.put("old_values",entry.oldValues());
     fallback.put("new_values",entry.newValues());fallback.put("record_count",entry.recordCount());
     fallback.put("sensitivity_class",entry.sensitivityClass());fallback.put("outcome",entry.outcome());
     legacy.save(AuditLog.builder().eventType(entry.eventType()).actorRoleCode(role)
       .scopeType(TenantContext.currentActiveScopeType()==null?null:TenantContext.currentActiveScopeType().name())
       .institutionId(institution).correlationId(bound(CorrelationContext.get()))
       .details(json(fallback)).build());
    }
    return;
   }
   TenantPrincipal actor=tenantActor(role);
   if(actor==null)throw new IllegalStateException("Structured audit requires an authenticated tenant actor with active role.");
   String correlation=bound(CorrelationContext.get());
   List<TenantAuditEvent> events=new ArrayList<>(entries.size());
   for(AuditEntry entry:entries){
    UUID institution=entry.institutionId();
    if(institution==null){Set<UUID> ids=TenantContext.currentInstitutionIds();institution=ids.isEmpty()?null:ids.iterator().next();}
    UUID event=UUID.randomUUID(); Instant now=Instant.now();
    String oldJson=json(entry.oldValues()),newJson=json(entry.newValues());
    String operation=operationOf(entry.eventType()),outcome=entry.outcome()==null?"SUCCESS":entry.outcome();
    String hash=sha(String.join("|",actor.tenantId().toString(),event.toString(),now.toString(),actor.userAccountId().toString(),
     role,operation,entry.actionCode(),entry.entityType(),entry.entityId().toString(),String.valueOf(entry.recordCount()),
     String.valueOf(entry.sensitivityClass()),outcome,String.valueOf(oldJson),String.valueOf(newJson),correlation));
    events.add(new TenantAuditEvent(actor.tenantId(),event,institution,now,actor.userAccountId(),role,operation,
     entry.actionCode(),entry.entityType(),entry.entityId(),entry.recordCount(),entry.sensitivityClass(),outcome,
     oldJson,newJson,correlation,hash));
   }
   tenant.appendAll(events);
  }catch(Exception ex){log.error("Structured batch audit write failed",ex);throw new AuditFailureException("Required audit event could not be recorded; the request was not completed.",ex);}
 }
 private TenantPrincipal tenantActor(String role){
  UUID tenantId=TenantContext.currentTenantId();
  if(tenant==null||tenantId==null||blank(role))return null;
  Authentication auth=SecurityContextHolder.getContext().getAuthentication();
  return auth!=null&&auth.getPrincipal() instanceof TenantPrincipal p&&tenantId.equals(p.tenantId())&&p.userAccountId()!=null?p:null;
 }
 private TenantAuditEvent legacyEvent(TenantPrincipal actor,AuditEventType type,String details,String role,String scope,UUID institution,String correlation){
  UUID id=UUID.randomUUID();Instant now=Instant.now();String operation=operationOf(type),outcome=outcomeOf(type),corr=bound(correlation);
  Map<String,Object> values=new LinkedHashMap<>();values.put("event_type",type.name());values.put("scope_type",scope);String safeDetails=safeLegacyDetails(details);if(safeDetails!=null)values.put("details",safeDetails);
  String newJson=json(values);String hash=sha(String.join("|",actor.tenantId().toString(),id.toString(),now.toString(),actor.userAccountId().toString(),role,operation,type.name(),outcome,corr,String.valueOf(newJson)));
  return new TenantAuditEvent(actor.tenantId(),id,institution,now,actor.userAccountId(),role,operation,null,type.name(),null,null,null,outcome,null,newJson,corr,hash);
 }
 static String operationOf(AuditEventType t){return switch(t){
  case LOGIN_SUCCESS,LOGIN_FAILURE,ACCOUNT_LOCKED,LOGOUT->"LOGIN";case DENIED_ATTEMPT->"DENIED";case EXPORT->"EXPORT";case STAFF_DOCUMENT_ATTACHED->"CREATE";
  case SENSITIVE_VIEW->"VIEW_SENSITIVE";case DELETE->"DELETE";case APPROVAL,ATTENDANCE_CORRECTION_SELF_APPROVED->"APPROVE";
  case TERM_LOCKED,TERM_UNLOCKED,TENANT_SETTINGS_UPDATED,PRINCIPAL_LEAVE_APPROVER_SET,VC_LEAVE_APPROVER_SET,INSTITUTION_ID_FORMAT_UPDATED->"CONFIG_CHANGE";
  case ATTENDANCE_MARKED,ATTENDANCE_CORRECTION_APPLIED->"UPDATE";
  default->t.name().endsWith("_REJECTED")?"REJECT":t.name().endsWith("_APPROVED")||t.name().endsWith("_PUBLISHED")?"APPROVE":
   t.name().endsWith("_CREATED")||t.name().endsWith("_CREATED_DRAFT")||t.name().endsWith("_LINKED")||
   t.name().endsWith("_ASSIGNED")||t.name().endsWith("_UPLOADED")||t.name().endsWith("_REQUESTED")||t.name().equals("CREATE")?"CREATE":"UPDATE";
 };}
 static String outcomeOf(AuditEventType t){return t==AuditEventType.LOGIN_FAILURE||t==AuditEventType.ACCOUNT_LOCKED?"FAILED":t==AuditEventType.DENIED_ATTEMPT?"DENIED":"SUCCESS";}
 private String json(Object v){if(v==null)return null;validateSafeValues(v);try{return mapper.writeValueAsString(v);}catch(JsonProcessingException e){throw new IllegalArgumentException("Invalid audit JSON.",e);}}
 static void validateSafeValues(Object value){validateSafeValues(value,null);}
 static void validateSafeValues(Object value,String parentKey){
  if(value instanceof Map<?,?> map){for(Map.Entry<?,?> e:map.entrySet()){
   String key=String.valueOf(e.getKey()).toLowerCase(java.util.Locale.ROOT).replace("_","").replace("-","");
   if(key.equals("name")||key.endsWith("name")||key.contains("email")||key.contains("phone")||key.contains("mobile")
    ||key.contains("contact")||key.contains("address")||key.contains("joinlink")||key.contains("meetingurl")
    ||key.contains("file")&&key.contains("content")||key.contains("bytes")||key.contains("binary")||key.contains("link")||key.contains("url")||key.contains("password")||key.contains("token")||key.contains("secret"))
    throw new IllegalArgumentException("Sensitive personal or secret fields are not permitted in audit values.");
   validateSafeValues(e.getValue(),key);
  }}else if(value instanceof Iterable<?> values){for(Object item:values)validateSafeValues(item,parentKey);}
  else if(value instanceof String text){
   // Explicit, known business-code formats (UUIDs, support tickets, institution student/staff codes) are not contact details.
   if(UUID_PATTERN.matcher(text).matches())return;
   if(SUPPORT_TICKET_PATTERN.matcher(text).matches())return;
   if(CODE_SEQUENCE_PATTERN.matcher(text).matches())return;
   if(ISO_DATE_PATTERN.matcher(text).matches())return;
   // A file checksum is hex; a run of digits inside it is not a phone number.
   if(HEX_DIGEST_PATTERN.matcher(text).matches())return;
   if(parentKey!=null&&parentKey.endsWith("code")&&BUSINESS_CODE_PATTERN.matcher(text).matches())return;
   String lower=text.toLowerCase(java.util.Locale.ROOT);
   if(lower.contains("http://")||lower.contains("https://")||lower.matches(".*[\\w.+-]+@[\\w.-]+\\.[a-z]{2,}.*")||lower.matches(".*[0-9][0-9 ()+.-]{7,}[0-9].*"))
    throw new IllegalArgumentException("Links and contact details are not permitted in audit values.");
  }
 }
 private static String safeLegacyDetails(String details){
  if(details==null||details.isBlank())return null;
  String lower=details.toLowerCase(java.util.Locale.ROOT);
  if(lower.contains("student")||lower.contains("guardian")||lower.contains("parent")||lower.contains("child")
   ||lower.contains("http://")||lower.contains("https://")||lower.contains("join link")||lower.contains("meeting link")||lower.contains("file content")||lower.contains("file bytes")||lower.contains("@")
   ||lower.matches(".*[0-9][0-9 ()+.-]{7,}[0-9].*"))return null;
  return details;
 }
 private static boolean blank(String s){return s==null||s.isBlank();}
 private static String bound(String s){if(blank(s))return UUID.randomUUID().toString();return s.length()>100?s.substring(0,100):s;}
 private static String sha(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
