package com.edu360.api.notifications.email;
import java.util.Map;import java.util.Set;import java.util.UUID;import org.slf4j.Logger;import org.slf4j.LoggerFactory;import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;import org.springframework.scheduling.annotation.Scheduled;import org.springframework.stereotype.Component;
import com.edu360.api.rbac.ScopeType;import com.edu360.api.tenant.Tenant;import com.edu360.api.tenant.TenantContext;import com.edu360.api.tenant.TenantRepository;import com.edu360.api.tenant.TenantState;import lombok.RequiredArgsConstructor;
@Component @RequiredArgsConstructor
public class EmailOutboxWorker {
 private static final Logger log=LoggerFactory.getLogger(EmailOutboxWorker.class);private final TenantRepository tenants;private final NamedParameterJdbcTemplate jdbc;private final EmailOutboxDeliveryService delivery;
 @Scheduled(fixedDelay=30000) public void deliverDueMail(){
  for(Tenant tenant:tenants.findAllByOrderByTenantNameAsc()){if(tenant.getState()!=TenantState.ACTIVE&&tenant.getState()!=TenantState.TRIAL)continue;
   try{TenantContext.set(tenant.getTenantId(),tenant.getIsolationMode(),tenant.getDbConnectionRef(),"ALL",Set.of(),"SYSTEM",ScopeType.TENANT);
    UUID actor=jdbc.query("SELECT user_account_id FROM app.user_account WHERE tenant_id=:tenantId AND user_type='SYSTEM' AND status='ACTIVE' ORDER BY created_at LIMIT 1",Map.of("tenantId",tenant.getTenantId()),rs->rs.next()?rs.getObject(1,UUID.class):null);
    if(actor==null){log.warn("Skipping email outbox for tenant {}: no SYSTEM actor is provisioned.",tenant.getTenantId());continue;}
    int n=0;while(n<20&&delivery.processOne(tenant.getTenantId(),actor))n++;
   }catch(Exception failure){log.warn("Email outbox processing failed for tenant {}",tenant.getTenantId());}finally{TenantContext.clear();}
  }
 }
}
