package com.edu360.api.academic;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(schema = "app", name = "promotion_run_item")
@Getter
@Setter
@NoArgsConstructor
public class PromotionRunItem {
    @EmbeddedId private PromotionRunItemId id;
    @Column(name = "institution_id", nullable = false) private UUID institutionId;
    @Column(name = "promotion_run_id", nullable = false) private UUID promotionRunId;
    @Column(name = "enrollment_id", nullable = false) private UUID enrollmentId;
    @Column(name = "decision", nullable = false) private String decision;
    @Column(name = "left_out_reason") private String leftOutReason;
    @Column(name = "target_section_id") private UUID targetSectionId;
    @Column(name = "result_percentage") private BigDecimal resultPercentage;
    @Column(name = "decision_reason") private String decisionReason;
    @Column(name = "overridden", nullable = false) private boolean overridden;
    @Column(name = "previous_student_status") private String previousStudentStatus;
    @Column(name = "previous_student_status_reason") private String previousStudentStatusReason;
    @Column(name = "execution_status", nullable = false) private String executionStatus = "PENDING";
    @Column(name = "execution_message") private String executionMessage;
    @Column(name = "executed_at") private Instant executedAt;
    @Column(name = "previous_section_id") private UUID previousSectionId;
    @Column(name = "previous_outcome") private String previousOutcome;
    @Column(name = "previous_ended_on") private LocalDate previousEndedOn;
    @Column(name = "new_enrollment_id") private UUID newEnrollmentId;
    @Column(name = "undone_at") private Instant undoneAt;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "created_by", nullable = false) private UUID createdBy;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    @Column(name = "updated_by", nullable = false) private UUID updatedBy;
    @Column(name = "row_version", nullable = false) private int rowVersion = 1;
}
