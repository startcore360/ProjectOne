package com.edu360.api.approval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.edu360.api.approval.dto.ApprovalSummaryDto;
import com.edu360.api.approval.dto.ApprovalSummaryDto.FeeInstalment;
import com.edu360.api.approval.dto.ApprovalSummaryDto.FeeItem;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.TenantContext;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** BUG-05: whoever may read a fee request sees every charge in it; nobody else sees the request. */
class FeeStructureApprovalDetailTest {
    private final ApprovalTestWorld t = new ApprovalTestWorld();
    private final UUID feeId = UUID.randomUUID();
    private JdbcTemplate jdbc;
    private UUID school;
    private UUID accountant;
    private ApprovalRequest request;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource db = new DriverManagerDataSource(
                "jdbc:h2:mem:fees" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(db);
        for (String sql : new String[] {"CREATE SCHEMA app",
                "CREATE TABLE app.fee_structure(tenant_id uuid,fee_structure_id uuid,academic_session_id uuid,class_id uuid,semester_id uuid,program_year_id uuid)",
                "CREATE TABLE app.academic_session(tenant_id uuid,academic_session_id uuid,session_label text)",
                "CREATE TABLE app.school_class(tenant_id uuid,class_id uuid,class_name text)",
                "CREATE TABLE app.semester(tenant_id uuid,semester_id uuid,program_year_id uuid,label text)",
                "CREATE TABLE app.program_year(tenant_id uuid,program_year_id uuid,program_id uuid,label text)",
                "CREATE TABLE app.program(tenant_id uuid,program_id uuid,program_name text)",
                "CREATE TABLE app.fee_head(tenant_id uuid,fee_head_id uuid,fee_head_name text)",
                "CREATE TABLE app.fee_structure_line(tenant_id uuid,fee_structure_id uuid,fee_head_id uuid,amount numeric(12,2))",
                "CREATE TABLE app.fee_structure_installment(tenant_id uuid,fee_structure_id uuid,installment_no smallint,due_date date,amount numeric(12,2))"}) {
            jdbc.execute(sql);
        }
        t.inbox.setDataSource(db);
        school = t.institution("SCHOOL", "ACTIVE");
        accountant = t.staff("Accountant", "SCHOOL_ACCOUNTANT", ScopeType.INSTITUTION, school);
        request = t.request("FEE_STRUCTURE", "FEE_STRUCTURE", feeId, school, accountant, "SCHOOL_PRINCIPAL");
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        jdbc.execute("SHUTDOWN");
    }

    private UUID session() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app.academic_session VALUES(?,?,'2026-27')", t.tenantId, id);
        return id;
    }

    private void charges() {
        UUID tuition = UUID.randomUUID();
        UUID library = UUID.randomUUID();
        jdbc.update("INSERT INTO app.fee_head VALUES(?,?,'Tuition')", t.tenantId, tuition);
        jdbc.update("INSERT INTO app.fee_head VALUES(?,?,'Library')", t.tenantId, library);
        jdbc.update("INSERT INTO app.fee_structure_line VALUES(?,?,?,14000)", t.tenantId, feeId, tuition);
        jdbc.update("INSERT INTO app.fee_structure_line VALUES(?,?,?,1000)", t.tenantId, feeId, library);
        jdbc.update("INSERT INTO app.fee_structure_installment VALUES(?,?,2,DATE '2027-03-10',7500)", t.tenantId, feeId);
        jdbc.update("INSERT INTO app.fee_structure_installment VALUES(?,?,1,DATE '2027-01-10',7500)", t.tenantId, feeId);
    }

    private void schoolFees() {
        UUID grade = UUID.randomUUID();
        jdbc.update("INSERT INTO app.school_class VALUES(?,?,'Grade 1')", t.tenantId, grade);
        jdbc.update("INSERT INTO app.fee_structure VALUES(?,?,?,?,NULL,NULL)", t.tenantId, feeId, session(), grade);
    }

    private ApprovalSummaryDto.SubjectRef read(UUID user) {
        return t.inbox.getApprovalRequest(t.tenantId, request.getId().getApprovalRequestId(), t.as(user)).subject();
    }

    @Test
    void principalSeesTheClassYearItemsTotalAndInstalments() {
        schoolFees();
        charges();
        UUID principal = t.staff("Principal", "SCHOOL_PRINCIPAL", ScopeType.INSTITUTION, school);

        ApprovalSummaryDto.SubjectRef subject = read(principal);

        assertThat(subject.display()).startsWith("Fees · Grade 1 · 2026-27 · ").endsWith(" · 2 instalments");
        var fees = subject.feeStructure();
        assertThat(fees.appliesTo()).isEqualTo("Grade 1");
        assertThat(fees.college()).isFalse();
        assertThat(fees.academicYear()).isEqualTo("2026-27");
        assertThat(fees.totalAmount()).isEqualByComparingTo("15000");
        assertThat(fees.items()).extracting(FeeItem::name).containsExactly("Library", "Tuition");
        assertThat(fees.instalments()).extracting(FeeInstalment::number).containsExactly(1, 2);
        assertThat(fees.instalments().get(0).dueDate()).isEqualTo(LocalDate.of(2027, 1, 10));
        assertThat(fees.instalments().get(0).amount()).isEqualByComparingTo("7500");
    }

    @Test
    void collegeFeesNameTheProgramYearAndSemester() {
        UUID program = UUID.randomUUID();
        UUID year = UUID.randomUUID();
        UUID semester = UUID.randomUUID();
        jdbc.update("INSERT INTO app.program VALUES(?,?,'BCA')", t.tenantId, program);
        jdbc.update("INSERT INTO app.program_year VALUES(?,?,?,'First Year')", t.tenantId, year, program);
        jdbc.update("INSERT INTO app.semester VALUES(?,?,?,'Semester 1')", t.tenantId, semester, year);
        jdbc.update("INSERT INTO app.fee_structure VALUES(?,?,?,NULL,?,NULL)", t.tenantId, feeId, session(), semester);
        charges();

        var fees = read(accountant).feeStructure();

        assertThat(fees.college()).isTrue();
        assertThat(fees.appliesTo()).isEqualTo("BCA · First Year · Semester 1");
    }

    @Test
    void missingChargesAreReportedAsMissingNotAsZero() {
        schoolFees();
        assertThat(read(accountant).feeStructure()).isNull();
    }

    @Test
    void aReadFailureLeavesTheRequestReadableWithoutCharges() {
        jdbc.execute("DROP TABLE app.fee_structure_line");
        assertThat(read(accountant).feeStructure()).isNull();
    }

    /** Another school's Principal is stopped one layer lower, by the p_institution row rule on app.approval_request. */
    @Test
    void aClassTeacherCannotReadTheFees() {
        schoolFees();
        charges();
        UUID teacher = t.staff("Teacher", "CLASS_TEACHER", ScopeType.INSTITUTION, school);
        assertThatThrownBy(() -> read(teacher)).isInstanceOf(ResourceNotFoundException.class);
    }
}
