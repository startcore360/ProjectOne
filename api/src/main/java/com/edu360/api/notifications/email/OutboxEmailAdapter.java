package com.edu360.api.notifications.email;
import java.time.Instant;import java.util.LinkedHashMap;import java.util.Map;import java.util.UUID;import org.springframework.stereotype.Component;import org.springframework.transaction.annotation.Propagation;import org.springframework.transaction.annotation.Transactional;import com.fasterxml.jackson.core.JsonProcessingException;import com.fasterxml.jackson.databind.ObjectMapper;import lombok.RequiredArgsConstructor;
@Component @RequiredArgsConstructor
public class OutboxEmailAdapter implements NotificationEmailPort {
 private final EmailOutboxRepository outbox;private final EmailSender sender;private final ObjectMapper mapper;
 @Override public boolean isConfigured(){return sender.isConfigured();}
 @Override @Transactional(propagation=Propagation.REQUIRES_NEW)
 public void enqueueWelcome(UUID tenantId,UUID actorId,String recipient,String displayName,String institutionName,String signInName){
  if(recipient==null||recipient.isBlank())return;Map<String,Object> payload=new LinkedHashMap<>();payload.put("displayName",displayName);payload.put("institutionName",institutionName);payload.put("signInName",signInName);payload.put("message","Your Admin will share your sign-in details.");
  final String json;try{json=mapper.writeValueAsString(payload);}catch(JsonProcessingException ex){throw new IllegalStateException("Welcome email could not be queued.",ex);}
  Instant now=Instant.now();outbox.save(EmailOutbox.builder().id(new EmailOutboxId(tenantId,UUID.randomUUID())).toAddress(recipient).templateName("WELCOME_NEW_USER").payloadJson(json).status("PENDING").attempts(0).nextAttemptAt(now).createdAt(now).createdBy(actorId).updatedAt(now).updatedBy(actorId).rowVersion(1).build());
 }
}
