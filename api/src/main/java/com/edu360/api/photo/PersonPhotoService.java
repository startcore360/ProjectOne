package com.edu360.api.photo;

import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.audit.AuditEntry;
import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.document.design.DesignImage;
import com.edu360.api.document.design.DocumentDataReader;
import com.edu360.api.exception.ResourceNotFoundException;
import com.edu360.api.exception.UnauthorizedException;
import com.edu360.api.files.FileObject;
import com.edu360.api.files.FileObjectId;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.files.SafeUpload;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;
import com.edu360.api.security.RateLimitService;
import com.edu360.api.student.TeacherSectionAccess;

/**
 * WHAT: the profile photo of a student or staff member, added by the office (approved 26 Dec 2026).
 * HOW: fills the photo_file_id of the profile, which ID cards and certificates already read first. The file always
 * carries an institution; a person's OWN photo (ProfileService) never does, so the photo an office worker uploads for
 * a student can never become the worker's own photo.
 * WHO: changing needs the action that edits the record (STUDENT_RECORD_EDIT, STAFF_RECORD_MANAGE); seeing needs the
 * action that opens the record, or ID_CARD_ISSUE. A person of another institution is "not found".
 */
@Service
@RequiredArgsConstructor
public class PersonPhotoService {
    private static final String PURPOSE = "PROFILE_PHOTO";
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final int MAX_SIDE = 1200;

    public enum Person {
        STUDENT("student_profile", "STUDENT_SEARCH", "STUDENT_RECORD_EDIT", "Student not found."),
        STAFF("staff_profile", "STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE", "Staff member not found.");

        private final String table, view, edit, notFound;

        Person(String table, String view, String edit, String notFound) {
            this.table = table;
            this.view = view;
            this.edit = edit;
            this.notFound = notFound;
        }
    }

    public record Saved(int width, int height) { }
    private record Row(UUID institutionId, UUID photoFileId, UUID accountId) { }

    private final JdbcTemplate jdbc;
    private final PermissionEvaluatorService permissions;
    private final TeacherSectionAccess teachers;
    private final FileObjectRepository files;
    private final LocalFileStorage storage;
    private final SafeUpload safeUpload;
    private final DocumentDataReader reader;
    private final RateLimitService rateLimits;
    private final AuditLogService audit;

    /** The photo that prints on a card of this person; null when there is none. */
    @Transactional(readOnly = true)
    public DesignImage read(TenantPrincipal principal, Person person, UUID profileId) {
        Row row = allowed(principal, person, profileId, false);
        return reader.photo(principal.tenantId(), row.institutionId(), person.name(), profileId, row.accountId(), 400);
    }

    @Transactional
    public Saved save(TenantPrincipal principal, Person person, UUID profileId, byte[] content, String address) {
        Row row = allowed(principal, person, profileId, true);
        rateLimits.checkFileUpload(principal.tenantId(), principal.userAccountId(), address);
        SafeUpload.Picture picture = safeUpload.picture(content, MAX_BYTES, MAX_SIDE);
        UUID fileId = UUID.randomUUID();
        String key = storage.store(principal.tenantId(), fileId, new ByteArrayInputStream(picture.bytes()));
        files.saveAndFlush(FileObject.builder().id(new FileObjectId(principal.tenantId(), fileId)).institutionId(row.institutionId())
                .purpose(PURPOSE).storageKey(key).originalFilename(picture.contentType().equals("image/png") ? "photo.png" : "photo.jpg")
                .contentType(picture.contentType()).sizeBytes(picture.bytes().length).sha256(sha256(picture.bytes()))
                .scanStatus("CLEAN").status("ACTIVE").uploadedBy(principal.userAccountId())
                .createdBy(principal.userAccountId()).updatedBy(principal.userAccountId()).build());
        use(principal, person, profileId, row, fileId);
        return new Saved(picture.width(), picture.height());
    }

    @Transactional
    public void remove(TenantPrincipal principal, Person person, UUID profileId) {
        Row row = allowed(principal, person, profileId, true);
        use(principal, person, profileId, row, null);
        // The profile falls back to the photo the person uploaded themselves, so that one is ended as well (BC-4).
        if (row.accountId() == null) return;
        files.findByIdTenantIdAndUploadedByAndInstitutionIdIsNullAndPurpose(principal.tenantId(), row.accountId(), PURPOSE).stream()
                .filter(own -> "ACTIVE".equals(own.getStatus())).forEach(own -> {
                    own.setStatus("DELETED");
                    own.setUpdatedBy(principal.userAccountId());
                    files.save(own);
                });
    }

    private void use(TenantPrincipal principal, Person person, UUID profileId, Row before, UUID fileId) {
        jdbc.update("UPDATE app.%1$s SET photo_file_id=?,updated_by=? WHERE tenant_id=? AND %1$s_id=?".formatted(person.table),
                fileId, principal.userAccountId(), principal.tenantId(), profileId);
        if (before.photoFileId() != null) {
            files.findById(new FileObjectId(principal.tenantId(), before.photoFileId())).ifPresent(old -> {
                old.setStatus("DELETED");
                old.setUpdatedBy(principal.userAccountId());
                files.save(old);
            });
        }
        audit.record(new AuditEntry(AuditEventType.EDIT, person.edit, person.name() + "_PROFILE", profileId, before.institutionId(),
                null, Map.of("photo", fileId == null ? "removed" : "saved"), 1, "P", "SUCCESS"));
    }

    private Row allowed(TenantPrincipal principal, Person person, UUID profileId, boolean change) {
        // A staff member can work in more than one institution; any of them is enough.
        List<Row> rows = jdbc.query(person == Person.STUDENT ? """
                SELECT institution_id,photo_file_id,user_account_id FROM app.student_profile
                 WHERE tenant_id=? AND student_profile_id=?
                """ : """
                SELECT a.institution_id,s.photo_file_id,s.user_account_id FROM app.staff_profile s
                  JOIN app.staff_assignment a ON a.tenant_id=s.tenant_id AND a.staff_profile_id=s.staff_profile_id
                   AND a.status='ACTIVE' AND a.institution_id IS NOT NULL
                 WHERE s.tenant_id=? AND s.staff_profile_id=? ORDER BY a.effective_from DESC
                """, (rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)),
                principal.tenantId(), profileId);
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        Row seen = null;
        for (Row row : rows) {
            if (change && can(caller, person.edit, row)) return checkedTeacher(principal, person, profileId, row, true);
            if (seen == null && (can(caller, person.view, row) || can(caller, "ID_CARD_ISSUE", row))) seen = row;
        }
        if (seen == null) throw new ResourceNotFoundException(person.notFound);
        if (change) throw new UnauthorizedException("You can see this photo but not change it. Ask someone who may edit the profile.");
        return checkedTeacher(principal, person, profileId, seen, false);
    }

    private boolean can(RbacPrincipal caller, String action, Row row) {
        return permissions.can(caller, action, permissions.targetScope(caller, row.institutionId(), null), RbacTarget.NONE).allowed();
    }

    /** R-12: a teacher sees only students they teach; only the class teacher may change one. */
    private Row checkedTeacher(TenantPrincipal principal, Person person, UUID profileId, Row row, boolean change) {
        if (person == Person.STUDENT && teachers.isRestricted()
                && teachers.requireStudent(principal.tenantId(), principal.userAccountId(), profileId) != TeacherSectionAccess.Level.FULL && change) {
            throw new UnauthorizedException("Only the class teacher of this student's section can change this photo.");
        }
        return row;
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
