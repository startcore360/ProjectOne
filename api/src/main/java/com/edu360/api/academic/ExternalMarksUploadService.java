package com.edu360.api.academic;

import com.edu360.api.academic.CollegeMarksSubmissionService.Chain;
import com.edu360.api.academic.CollegeMarksSubmissionService.Paper;
import com.edu360.api.academic.CollegeMarksSubmissionService.Section;
import com.edu360.api.approval.ApprovalInboxService;
import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.time.TenantClock;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * WHAT: outside marks from a CSV file for one college paper and one section (D5 createExternalMarksUpload, EX-01,
 * PQ-42; action MARKS_EXTERNAL_UPLOAD, Examination Clerk).
 *
 * HOW: a check answers every row problem and writes nothing. Saving is all-or-nothing: it stores the marks and sends
 * them for approval (MARKS_EXTERNAL: Head of Department, then Principal) in one transaction. The file must hold every
 * current student of the section, because an approved section cannot be sent a second time.
 *
 * A paper with an exam pattern has one column per part, named after the part, and the total is added up here. Any other
 * paper has one marks column.
 *
 * WHY the file is not stored: only its name is kept, on the submission; the marks themselves are the record.
 */
@Service
public class ExternalMarksUploadService {
    static final int MAX_BYTES = 1_048_576;
    static final int MAX_ROWS = 1000;
    private static final int MAX_ERRORS = 200;
    private static final Pattern MARKS = Pattern.compile("\\d{1,6}(\\.\\d{1,2})?");

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final CollegeMarksSubmissionService college;
    private final ExamPatternService patterns;
    private AuditLogService audit;
    private TenantClock clock;

    public ExternalMarksUploadService(JdbcTemplate jdbc, PermissionEvaluatorService permissions, CollegeMarksSubmissionService college,
            ExamPatternService patterns) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.college = college;
        this.patterns = patterns;
    }

    @Autowired(required = false)
    public void setAuditLogService(AuditLogService audit) { this.audit = audit; }

    @Autowired(required = false)
    public void setTenantClock(TenantClock clock) { this.clock = clock; }

    /** checkOnly: true answers the problems in the file and saves nothing. */
    public record UploadRequest(@jakarta.validation.constraints.NotNull UUID examScheduleId,
            @jakarta.validation.constraints.NotNull UUID sectionId, String fileName, String csvContent, boolean checkOnly) {}

    /** row is the line in the file; null when the problem is about the whole file. */
    public record RowError(Integer row, String message) {}

    private record Student(UUID id, String code, String name, boolean hasMark) {}
    /** marks is null for an absent student. parts holds the marks of each part, empty when absent or without a pattern. */
    private record Mark(Student student, BigDecimal marks, Map<UUID, BigDecimal> parts) {}
    /** A column of marks: a part of the paper, or the whole paper when partId is null. */
    private record MarksColumn(UUID partId, String name, BigDecimal max) {}
    private record Target(Paper paper, Section section) {}

    /** The section's students with an empty marks column, ready to fill in. */
    @Transactional(readOnly = true)
    public Map<String, Object> template(UUID tenantId, TenantPrincipal actor, UUID scheduleId, UUID sectionId) {
        Target target = target(tenantId, actor, scheduleId, sectionId);
        List<MarksColumn> columns = columns(tenantId, target.paper());
        StringBuilder csv = new StringBuilder("student_code,student_name");
        columns.forEach(c -> csv.append(',').append(c.partId() == null ? c.name() : cell(c.name())));
        csv.append("\r\n");
        for (Student s : students(tenantId, target)) {
            csv.append(cell(s.code())).append(',').append(cell(s.name())).append(",".repeat(columns.size())).append("\r\n");
        }
        return Map.of("filename", "outside_marks_template.csv", "csv", csv.toString());
    }

    @Transactional
    public Map<String, Object> upload(UUID tenantId, TenantPrincipal actor, UploadRequest request) {
        Target target = target(tenantId, actor, request.examScheduleId(), request.sectionId());
        if (!request.checkOnly()) {
            college.lock(tenantId, request.examScheduleId());
            target = target(tenantId, actor, request.examScheduleId(), request.sectionId()); // state after the lock
        }
        Paper paper = target.paper();
        String role = CollegeMarksSubmissionService.activeRole();
        String fileName = fileName(request.fileName());
        LocalDate today = clock != null ? clock.today(tenantId) : LocalDate.now(TenantClock.DEFAULT_ZONE);
        if (paper.examDate() != null && paper.examDate().isAfter(today)) {
            throw new BusinessRuleViolationException("MARKS_BEFORE_EXAM_DATE",
                    "This exam is on " + ExaminationService.words(paper.examDate()) + ". Marks can be uploaded from that day.");
        }
        Section section = target.section();
        if (CollegeMarksSubmissionService.closed(college.latest(tenantId, paper.scheduleId(), section.id())) || section.approved() > 0) {
            throw new BusinessRuleViolationException("MARKS_ALREADY_SUBMITTED",
                    "Marks for this paper and section are already sent for approval or approved, so they cannot be uploaded again.");
        }
        if (section.withExaminer() > 0) {
            throw new BusinessRuleViolationException("MARKS_WITH_EXAMINER",
                    "Some marks of this section are still with the external examiner. Upload when the examiner has finished.");
        }
        Chain chain = college.chain(tenantId, paper, actor.userAccountId());

        List<Student> students = students(tenantId, target);
        List<RowError> errors = new ArrayList<>();
        List<MarksColumn> columns = columns(tenantId, paper);
        List<Mark> marks = read(request.csvContent(), students, columns, paper.maxMarks(), errors);
        long replacing = students.stream().filter(Student::hasMark).count();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("checkOnly", request.checkOnly());
        result.put("rows", marks.size());
        result.put("students", students.size());
        result.put("replacing", replacing);
        result.put("expectedHeaders", headers(columns));
        result.put("errorCount", errors.size());
        result.put("errors", errors.stream().limit(MAX_ERRORS).toList());
        if (request.checkOnly()) return result;
        if (!errors.isEmpty()) {
            throw new BusinessRuleViolationException("EXTERNAL_MARKS_HAVE_ERRORS",
                    "Nothing was saved. The file has " + errors.size() + (errors.size() == 1 ? " problem" : " problems")
                            + ". Check the file to see the rows, correct them and upload it again.");
        }
        for (Mark mark : marks) save(tenantId, paper, mark, actor.userAccountId());
        college.create(tenantId, paper, section, actor.userAccountId(), role, chain, ApprovalInboxService.EXTERNAL_MARKS_PROCESS, fileName);
        if (audit != null) {
            audit.record(new AuditEntry(AuditEventType.EDIT, "MARKS_EXTERNAL_UPLOAD", "EXAM_SCHEDULE", paper.scheduleId(),
                    paper.institutionId(), null, Map.of("section_id", section.id().toString(), "status", "SUBMITTED"),
                    marks.size(), "P", "SUCCESS"));
        }
        result.put("message", marks.size() + (marks.size() == 1 ? " mark was" : " marks were") + " saved and sent "
                + (chain.skipReason() == null ? "to the Head of Department, then the Principal." : "to the Principal."));
        return result;
    }

    private List<MarksColumn> columns(UUID tenantId, Paper paper) {
        List<ExamPatternService.Part> parts = patterns.parts(tenantId, paper.patternId());
        return parts.isEmpty() ? List.of(new MarksColumn(null, "marks", paper.maxMarks()))
                : parts.stream().map(p -> new MarksColumn(p.componentId(), p.name(), p.maxMarks())).toList();
    }

    private static List<String> headers(List<MarksColumn> columns) {
        return java.util.stream.Stream.concat(java.util.stream.Stream.of("student_code"), columns.stream().map(MarksColumn::name)).toList();
    }

    private Target target(UUID tenantId, TenantPrincipal actor, UUID scheduleId, UUID sectionId) {
        Paper paper = college.paper(tenantId, scheduleId);
        RbacPrincipal caller = new RbacPrincipal(tenantId, actor.userAccountId());
        permissions.authorize(caller, "MARKS_EXTERNAL_UPLOAD",
                permissions.targetScope(caller, paper.institutionId(), paper.departmentId()), RbacTarget.NONE);
        CollegeMarksSubmissionService.requireCollege(paper);
        Section section = college.sections(tenantId, paper).stream().filter(s -> s.id().equals(sectionId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("This section has no current students for this paper."));
        return new Target(paper, section);
    }

    private List<Student> students(UUID tenantId, Target target) {
        return jdbc.query("""
                SELECT sp.student_profile_id, sp.student_code, sp.full_name, em.exam_mark_id IS NOT NULL
                  FROM app.student_enrollment e
                  JOIN app.student_profile sp ON sp.tenant_id = e.tenant_id AND sp.institution_id = e.institution_id
                   AND sp.student_profile_id = e.student_profile_id AND sp.status = 'ACTIVE'
                  LEFT JOIN app.exam_mark em ON em.tenant_id = e.tenant_id AND em.exam_schedule_id = ?
                   AND em.student_profile_id = e.student_profile_id
                 WHERE e.tenant_id = ? AND e.institution_id = ? AND e.section_id = ? AND e.academic_session_id = ?
                   AND e.outcome = 'IN_PROGRESS' AND e.ended_on IS NULL
                 ORDER BY sp.full_name, sp.student_code
                """, (rs, n) -> new Student(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4)),
                target.paper().scheduleId(), tenantId, target.paper().institutionId(), target.section().id(), target.paper().sessionId());
    }

    private void save(UUID tenantId, Paper paper, Mark mark, UUID clerk) {
        List<UUID> saved = jdbc.queryForList("""
                INSERT INTO app.exam_mark
                (tenant_id, exam_mark_id, exam_schedule_id, student_profile_id, marks_obtained, is_absent,
                 course_teacher_user_id, status, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'ENTERED', ?, ?)
                ON CONFLICT (tenant_id, exam_schedule_id, student_profile_id)
                DO UPDATE SET marks_obtained = EXCLUDED.marks_obtained, is_absent = EXCLUDED.is_absent, status = 'ENTERED',
                              course_teacher_decision = 'PENDING', external_examiner_user_id = NULL,
                              external_examiner_decision = 'PENDING', moderated_marks = NULL,
                              updated_at = now(), updated_by = EXCLUDED.updated_by, row_version = app.exam_mark.row_version + 1
                        WHERE app.exam_mark.status IN ('ENTERED','REJECTED')
                RETURNING exam_mark_id
                """, UUID.class, tenantId, UUID.randomUUID(), paper.scheduleId(), mark.student().id(), mark.marks(), mark.marks() == null,
                clerk, clerk, clerk);
        if (saved.size() != 1) {
            throw new BusinessRuleViolationException("MARKS_ALREADY_SUBMITTED",
                    "A mark in this section changed while you were uploading. Check the file again.");
        }
        // Part marks are kept the same way as when a teacher enters them (ExaminationService.enterMarks).
        if (paper.patternId() == null) return;
        if (mark.marks() == null) {
            jdbc.update("DELETE FROM app.exam_mark_component WHERE tenant_id = ? AND exam_mark_id = ?", tenantId, saved.get(0));
        }
        mark.parts().forEach((partId, value) -> jdbc.update("""
                INSERT INTO app.exam_mark_component
                (tenant_id, exam_mark_component_id, institution_id, exam_mark_id, component_id, marks_obtained, created_by, updated_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, exam_mark_id, component_id)
                DO UPDATE SET marks_obtained = EXCLUDED.marks_obtained, updated_by = EXCLUDED.updated_by
                """, tenantId, UUID.randomUUID(), paper.institutionId(), saved.get(0), partId, value, clerk, clerk));
    }

    // ------------------------------------------------------------------------------------------- the file

    static String fileName(String value) {
        String name = value == null ? "" : value.replaceAll("^.*[/\\\\]", "").replaceAll("\\p{Cntrl}", "").trim();
        if (name.isEmpty() || !name.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw new BusinessRuleViolationException("EXTERNAL_MARKS_FILE_TYPE", "Choose a CSV file.");
        }
        if (name.length() > 255) {
            throw new BusinessRuleViolationException("EXTERNAL_MARKS_FILE_NAME", "The file name is too long. Use at most 255 characters.");
        }
        return name;
    }

    private static List<Mark> read(String csv, List<Student> students, List<MarksColumn> columns, BigDecimal paperMax,
            List<RowError> errors) {
        if (csv == null || csv.isBlank()) throw new BusinessRuleViolationException("EXTERNAL_MARKS_FILE_EMPTY", "The file is empty.");
        if (csv.length() > MAX_BYTES || csv.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new BusinessRuleViolationException("PAYLOAD_TOO_LARGE", "The file is too large. Use a CSV file of at most 1 MB.");
        }
        if (csv.indexOf('\0') >= 0) {
            throw new BusinessRuleViolationException("EXTERNAL_MARKS_FILE_TYPE", "This is not a plain CSV file. Save it as CSV and try again.");
        }
        List<Line> lines = parse(csv.startsWith("\uFEFF") ? csv.substring(1) : csv);
        List<String> header = lines.isEmpty() ? List.of() : lines.get(0).cells().stream().map(ExternalMarksUploadService::key).toList();
        List<String> wanted = headers(columns).stream().map(ExternalMarksUploadService::key).toList();
        if (wanted.stream().anyMatch(name -> java.util.Collections.frequency(header, name) != 1)) {
            errors.add(new RowError(1, "The first line must have these columns, once each: " + String.join(", ", headers(columns))
                    + ". Download the template and use it."));
            return List.of();
        }
        int codeAt = header.indexOf(wanted.get(0));
        int[] marksAt = wanted.stream().skip(1).mapToInt(header::indexOf).toArray();
        if (lines.size() < 2) throw new BusinessRuleViolationException("EXTERNAL_MARKS_FILE_EMPTY", "The file has no student rows.");
        if (lines.size() - 1 > MAX_ROWS) {
            throw new BusinessRuleViolationException("PAYLOAD_TOO_LARGE", "The file has too many rows. Use at most " + MAX_ROWS + ".");
        }
        Map<String, Student> byCode = new HashMap<>();
        for (Student s : students) if (s.code() != null) byCode.put(key(s.code()), s);
        Map<UUID, Integer> seen = new HashMap<>();
        List<Mark> marks = new ArrayList<>();
        for (Line line : lines.subList(1, lines.size())) {
            String code = at(line, codeAt);
            Student student = byCode.get(key(code));
            if (code.isEmpty()) {
                errors.add(new RowError(line.number(), "Student code is missing."));
                continue;
            }
            if (student == null) {
                errors.add(new RowError(line.number(), "Student code " + shorten(code) + " is not in this section."));
                continue;
            }
            Integer first = seen.putIfAbsent(student.id(), line.number());
            if (first != null) {
                errors.add(new RowError(line.number(), "Student code " + shorten(code) + " is already on row " + first + "."));
                continue;
            }
            List<String> values = java.util.Arrays.stream(marksAt).mapToObj(at -> at(line, at)).toList();
            if (values.stream().anyMatch("AB"::equalsIgnoreCase)) {
                // An absent student has no marks at all: AB in one part and a mark in another is a mistake.
                if (values.stream().allMatch(v -> v.isEmpty() || v.equalsIgnoreCase("AB"))) marks.add(new Mark(student, null, Map.of()));
                else errors.add(new RowError(line.number(), shorten(code) + " is absent (AB) in one part and has marks in another. "
                        + "Use AB in every part, or enter marks in every part."));
                continue;
            }
            int before = errors.size();
            BigDecimal total = BigDecimal.ZERO;
            Map<UUID, BigDecimal> parts = new LinkedHashMap<>();
            for (int i = 0; i < values.size(); i++) {
                MarksColumn column = columns.get(i);
                String value = values.get(i);
                String what = (column.partId() == null ? "Marks" : column.name() + " marks");
                if (value.isEmpty()) {
                    errors.add(new RowError(line.number(), what + " are missing for " + shorten(code) + ". Enter marks, or AB for absent."));
                } else if (!MARKS.matcher(value).matches() || new BigDecimal(value).compareTo(column.max()) > 0) {
                    errors.add(new RowError(line.number(), what + " for " + shorten(code) + " must be a number from 0 to "
                            + column.max().stripTrailingZeros().toPlainString() + " with at most two decimals, or AB for absent."));
                } else {
                    total = total.add(new BigDecimal(value));
                    if (column.partId() != null) parts.put(column.partId(), new BigDecimal(value));
                }
            }
            if (errors.size() > before) continue;
            if (total.compareTo(paperMax) > 0) {
                errors.add(new RowError(line.number(), "The total for " + shorten(code) + " is more than the paper's maximum of "
                        + paperMax.stripTrailingZeros().toPlainString() + "."));
            } else {
                marks.add(new Mark(student, total, parts));
            }
        }
        for (Student s : students) {
            if (!seen.containsKey(s.id())) {
                errors.add(new RowError(null, s.name() + (s.code() == null ? " has no student code, so marks cannot be uploaded for this student."
                        : " (" + s.code() + ") is not in the file.")));
            }
        }
        return marks;
    }

    /** One line that is not blank; number is where it starts in the file, counted from 1. */
    private record Line(int number, List<String> cells) {}

    private static List<Line> parse(String csv) {
        List<Line> lines = new ArrayList<>();
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        int number = 1, start = 1;
        for (int i = 0; i <= csv.length(); i++) {
            char ch = i < csv.length() ? csv.charAt(i) : '\n';
            if (i == csv.length() && quoted) {
                throw new BusinessRuleViolationException("EXTERNAL_MARKS_FILE_TYPE", "A quoted value in the file is not closed. Correct the file and try again.");
            }
            if (ch == '\r' && !quoted) {
                if (i + 1 < csv.length() && csv.charAt(i + 1) == '\n') continue;
                ch = '\n';
            }
            if (quoted && ch == '"' && i + 1 < csv.length() && csv.charAt(i + 1) == '"') {
                cell.append('"');
                i++;
            } else if (ch == '"') {
                quoted = !quoted;
            } else if (!quoted && (ch == ',' || ch == '\n')) {
                cells.add(cell.toString().trim());
                cell.setLength(0);
                if (ch == '\n') {
                    if (cells.stream().anyMatch(c -> !c.isEmpty())) lines.add(new Line(start, List.copyOf(cells)));
                    cells.clear();
                    start = ++number;
                }
            } else {
                if (ch == '\n') number++;
                cell.append(ch);
            }
        }
        return lines;
    }

    private static String at(Line line, int index) { return index < line.cells().size() ? line.cells().get(index) : ""; }

    /** Codes and column names match without regard to case; the quote the template puts before a formula sign is ignored. */
    private static String key(String code) {
        String value = code.trim();
        if (value.length() > 1 && value.charAt(0) == '\'' && "=+-@".indexOf(value.charAt(1)) >= 0) value = value.substring(1);
        return value.toLowerCase(Locale.ROOT);
    }

    private static String shorten(String value) { return value.length() > 40 ? value.substring(0, 40) + "..." : value; }

    /** A CSV cell a spreadsheet never runs as a formula. */
    static String cell(String value) {
        String text = value == null ? "" : value;
        String start = text.stripLeading();
        if (!start.isEmpty() && "=+-@".indexOf(start.charAt(0)) >= 0 || !text.isEmpty() && "\t\r\n".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
