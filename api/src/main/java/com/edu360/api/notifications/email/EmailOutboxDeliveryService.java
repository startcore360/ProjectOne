package com.edu360.api.notifications.email;
import java.time.Instant;import java.util.Map;import java.util.UUID;import org.springframework.stereotype.Service;import org.springframework.transaction.annotation.Transactional;import com.fasterxml.jackson.core.type.TypeReference;import com.fasterxml.jackson.databind.ObjectMapper;import lombok.RequiredArgsConstructor;
@Service @RequiredArgsConstructor
public class EmailOutboxDeliveryService {
 private static final int MAX_ATTEMPTS=5;private final EmailOutboxRepository outbox;private final EmailSender sender;private final EmailTemplateCatalog templates;private final ObjectMapper mapper;
 @Transactional public boolean processOne(UUID tenantId,UUID systemActorId){
  EmailOutbox row=outbox.findNextDueForUpdateSkipLocked(tenantId).orElse(null);if(row==null)return false;Instant now=Instant.now();
  if(!sender.isConfigured()){row.setStatus("NOT_CONFIGURED");row.setLastError("Email delivery is not configured. The Admin must share sign-in details.");}
  else try{Map<String,Object> fields=mapper.readValue(row.getPayloadJson(),new TypeReference<Map<String,Object>>(){});sender.send(templates.render(row.getToAddress(),row.getTemplateName(),fields));row.setStatus("SENT");row.setSentAt(now);row.setLastError(null);}
  catch(Exception failure){int attempts=(row.getAttempts()==null?0:row.getAttempts())+1;row.setAttempts(attempts);row.setLastError("Email delivery failed ("+failure.getClass().getSimpleName()+"). No password was included.");if(attempts>=MAX_ATTEMPTS)row.setStatus("FAILED");else row.setNextAttemptAt(now.plusSeconds(Math.min(60L,1L<<Math.min(attempts,6))*60L));}
  row.setUpdatedAt(now);row.setUpdatedBy(systemActorId);outbox.save(row);return true;
 }
}
