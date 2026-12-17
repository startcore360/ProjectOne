package com.edu360.api.notifications.email;
import java.util.Optional;import java.util.UUID;import org.springframework.data.jpa.repository.JpaRepository;import org.springframework.data.jpa.repository.Query;import org.springframework.data.repository.query.Param;import org.springframework.stereotype.Repository;
@Repository
public interface EmailOutboxRepository extends JpaRepository<EmailOutbox,EmailOutboxId> {
 @Query(value="""
 SELECT * FROM app.email_outbox WHERE tenant_id=:tenantId AND status='PENDING' AND next_attempt_at<=now()
 ORDER BY created_at LIMIT 1 FOR UPDATE SKIP LOCKED
 """,nativeQuery=true)
 Optional<EmailOutbox> findNextDueForUpdateSkipLocked(@Param("tenantId")UUID tenantId);
}
