package com.edu360.api.imports;
import java.time.Duration;import java.time.Instant;import java.time.LocalDate;import java.time.ZoneId;import java.util.List;import java.util.UUID;
import org.slf4j.Logger;import org.slf4j.LoggerFactory;import org.springframework.http.HttpStatus;import org.springframework.stereotype.Service;import org.springframework.transaction.annotation.Transactional;import org.springframework.transaction.support.TransactionSynchronization;import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.edu360.api.exception.ApiException;import com.edu360.api.exception.ResourceNotFoundException;import com.edu360.api.exception.UnauthorizedException;import com.edu360.api.institution.InstitutionRepository;import com.edu360.api.rbac.PermissionEvaluatorService;import com.edu360.api.rbac.RbacPrincipal;import com.edu360.api.rbac.RbacScope;import com.edu360.api.rbac.RbacTarget;import com.edu360.api.tenant.Tenant;import com.edu360.api.tenant.TenantRepository;import lombok.RequiredArgsConstructor;
@Service @RequiredArgsConstructor
public class SignInSheetService {
 private static final Logger log=LoggerFactory.getLogger(SignInSheetService.class);private static final Duration TTL=Duration.ofMinutes(10);
 private final ImportJobRepository jobs;private final ImportSignInSheetRepository sheets;private final PermissionEvaluatorService permissions;private final InstitutionRepository institutions;private final TenantRepository tenants;private final SignInSheetPdfService pdfs;private final InMemorySignInSheetStore store;
 public void prepare(RbacPrincipal actor,UUID tenantId,ImportJob job,List<SignInSheetEntry> entries){
  Instant now=Instant.now(),expires=now.plus(TTL);UUID requester=actor.userAccountId();
  ImportSignInSheet row=ImportSignInSheet.builder().id(new ImportJobId(tenantId,job.getId().getImportJobId())).requestingUserId(requester).status(entries==null||entries.isEmpty()?"EXPIRED":"AVAILABLE").expiresAt(expires).createdAt(now).createdBy(requester).updatedAt(now).updatedBy(requester).rowVersion(1).build();
  sheets.save(row);if(entries==null||entries.isEmpty())return;
  String institution="EDU 360",timezone="Asia/Kolkata";
  try{institution=job.getInstitutionId()==null?tenants.findById(tenantId).map(Tenant::getTenantName).orElse("EDU 360"):institutions.findByIdTenantIdAndIdInstitutionId(tenantId,job.getInstitutionId()).map(i->i.getInstitutionName()).orElseGet(()->tenants.findById(tenantId).map(Tenant::getTenantName).orElse("EDU 360"));timezone=tenants.findById(tenantId).map(Tenant::getTimeZone).orElse("Asia/Kolkata");}
  catch(RuntimeException ex){log.warn("Institution header details unavailable for sign-in sheet job {}",job.getId().getImportJobId());}
  LocalDate date;try{date=LocalDate.now(ZoneId.of(timezone));}catch(RuntimeException ex){date=LocalDate.now(ZoneId.of("Asia/Kolkata"));}
  final byte[] pdf;try{pdf=pdfs.generate(institution,date,entries);}catch(RuntimeException ex){row.setStatus("EXPIRED");sheets.save(row);log.warn("Sign-in sheet generation failed for import {} in tenant {}",job.getId().getImportJobId(),tenantId);return;}
  InMemorySignInSheetStore.Key key=new InMemorySignInSheetStore.Key(tenantId,job.getId().getImportJobId(),requester);
  Runnable retain=()->{try{store.put(key,pdf,expires);}catch(RuntimeException ex){log.warn("Sign-in sheet cache could not be retained for import {} in tenant {}",job.getId().getImportJobId(),tenantId);}};
  if(TransactionSynchronizationManager.isSynchronizationActive())TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){@Override public void afterCommit(){retain.run();}});else retain.run();
 }
 @Transactional public byte[] download(RbacPrincipal principal,UUID tenantId,UUID jobId){
  if(principal==null||!tenantId.equals(principal.tenantId()))throw new ResourceNotFoundException("Import job not found.");
  ImportJob job=jobs.findByIdTenantIdAndIdImportJobId(tenantId,jobId).orElseThrow(()->new ResourceNotFoundException("Import job not found."));
  if(!"COMPLETED".equals(job.getStatus()))throw new ApiException(HttpStatus.CONFLICT,"IMPORT_NOT_FINISHED","The import is not finished, so the sign-in sheet is not ready. Wait for the import to complete, then try again. If it remains stuck, contact EDU 360 support.");
  ImportSignInSheet row=sheets.findByIdTenantIdAndIdImportJobId(tenantId,jobId).orElseThrow(this::expired);
  if(!row.getRequestingUserId().equals(principal.userAccountId()))throw new UnauthorizedException("This is not your import. Only the person who ran the import can download its sign-in sheet. Ask that person to share the sheet securely, or contact your Admin if you believe this is wrong.");
  RbacScope scope=job.getInstitutionId()==null?RbacScope.tenant():RbacScope.institution(job.getInstitutionId());permissions.authorize(principal,"USER_BULK_UPLOAD",scope,RbacTarget.NONE);
  if("DOWNLOADED".equals(row.getStatus()))throw alreadyDownloaded();
  if("EXPIRED".equals(row.getStatus())||!row.getExpiresAt().isAfter(Instant.now())){sheets.expireAvailable(tenantId,jobId,principal.userAccountId());throw expired();}
  int claimed=sheets.claimForDownload(tenantId,jobId,principal.userAccountId());
  if(claimed!=1){ImportSignInSheet latest=sheets.findByIdTenantIdAndIdImportJobId(tenantId,jobId).orElseThrow(this::expired);if("DOWNLOADED".equals(latest.getStatus()))throw alreadyDownloaded();throw expired();}
  var pdf=store.consume(new InMemorySignInSheetStore.Key(tenantId,jobId,principal.userAccountId()),Instant.now());
  if(pdf.isEmpty()){sheets.expireAfterCacheMiss(tenantId,jobId,principal.userAccountId());throw expired();}
  return pdf.get();
 }
 private ApiException alreadyDownloaded(){return new ApiException(HttpStatus.CONFLICT,"SIGN_IN_SHEET_ALREADY_DOWNLOADED","This sheet was already downloaded. Reset passwords from Users if you lost it. Sign-in sheets can be downloaded only once; reset each person's password and hand it to them securely, or contact your Admin for help.");}
 private ApiException expired(){return new ApiException(HttpStatus.GONE,"SIGN_IN_SHEET_EXPIRED","The sign-in sheet is no longer available. Use Reset password for each person from Users. The temporary PDF expired or was lost when the server restarted; it cannot be rebuilt from stored data. Contact EDU 360 support if you need help.");}
}
