package com.edu360.api.document.design;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.files.FileObject;
import com.edu360.api.files.FileObjectId;
import com.edu360.api.files.FileObjectRepository;
import com.edu360.api.files.LocalFileStorage;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantRepository;

/** Reads the real details, photo, logo and design pictures printed on a card or certificate. */
@Component
public class DocumentDataReader {
    /** File purpose of a logo, signature, seal or background uploaded on the design screen. */
    public static final String PICTURE_PURPOSE = "BRANDING";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final Set<String> PICTURE_TYPES = Set.of("image/jpeg", "image/png");

    private final JdbcTemplate jdbc;
    private final FileObjectRepository files;
    private final LocalFileStorage storage;
    private final TenantRepository tenants;
    private final String scheme;
    private final String domain;
    private final String port;

    public DocumentDataReader(JdbcTemplate jdbc, FileObjectRepository files, LocalFileStorage storage,
            TenantRepository tenants,
            @Value("${app.support-session.tenant-scheme:https}") String scheme,
            @Value("${app.support-session.tenant-base-domain:edu360.local}") String domain,
            @Value("${app.support-session.tenant-port:}") String port) {
        this.jdbc = jdbc;
        this.files = files;
        this.storage = storage;
        this.tenants = tenants;
        this.scheme = scheme;
        this.domain = domain;
        this.port = port;
    }

    public static String date(LocalDate value) { return value == null ? "" : DATE.format(value); }

    public Map<String, String> student(UUID tenantId, UUID studentProfileId) {
        return jdbc.query("""
                SELECT sp.full_name AS "fullName",sp.student_code AS "profileCode",i.institution_name AS "institutionName",
                       concat_ws(', ',NULLIF(i.address_line,''),NULLIF(i.city,''),NULLIF(concat_ws(' ',i.state_name,i.postal_code),'')) AS "institutionAddress",
                       COALESCE(NULLIF(concat_ws(' - ',sc.class_name,CASE WHEN sc.class_id IS NOT NULL THEN sec.section_name END),''),
                                NULLIF(concat_ws(' - ',p.program_name,sem.label),'')) AS "classSection",
                       se.roll_number::text AS "rollNumber",acs.session_label AS "academicYear",p.program_name AS "program",
                       sp.admission_id AS "admissionNumber",d.department_name AS "department",
                       to_char(sp.date_of_birth,'DD Mon YYYY') AS "dateOfBirth",sp.blood_group AS "bloodGroup",
                       CASE sp.gender WHEN 'FEMALE' THEN 'Female' WHEN 'MALE' THEN 'Male' WHEN 'NON_BINARY' THEN 'Non-binary' END AS "gender",
                       sp.mobile AS "phone",sp.email AS "email",
                       concat_ws(', ',NULLIF(sp.address_line1,''),NULLIF(sp.address_line2,''),NULLIF(sp.city,''),
                                 NULLIF(concat_ws(' ',sp.state_region,sp.postal_code),'')) AS "address",
                       g.full_name AS "guardianName",g.mobile AS "guardianPhone",
                       concat_ws(', ',NULLIF(sp.emergency_contact_name,''),NULLIF(sp.emergency_contact_mobile,'')) AS "emergencyContact"
                  FROM app.student_profile sp
                  JOIN app.institution i ON i.tenant_id=sp.tenant_id AND i.institution_id=sp.institution_id
                  LEFT JOIN LATERAL (SELECT e.* FROM app.student_enrollment e
                                      WHERE e.tenant_id=sp.tenant_id AND e.student_profile_id=sp.student_profile_id
                                        AND e.institution_id=sp.institution_id AND e.outcome='IN_PROGRESS'
                                      ORDER BY e.started_on DESC NULLS LAST LIMIT 1) se ON true
                  LEFT JOIN app.academic_session acs ON acs.tenant_id=se.tenant_id AND acs.academic_session_id=se.academic_session_id
                  LEFT JOIN app.section sec ON sec.tenant_id=se.tenant_id AND sec.institution_id=se.institution_id AND sec.section_id=se.section_id
                  LEFT JOIN app.school_class sc ON sc.tenant_id=sec.tenant_id AND sc.institution_id=sec.institution_id AND sc.class_id=sec.class_id
                  LEFT JOIN app.semester sem ON sem.tenant_id=sec.tenant_id AND sem.institution_id=sec.institution_id AND sem.semester_id=sec.semester_id
                  LEFT JOIN app.program_year py ON py.tenant_id=sem.tenant_id AND py.institution_id=sem.institution_id AND py.program_year_id=sem.program_year_id
                  LEFT JOIN app.program p ON p.tenant_id=sp.tenant_id AND p.institution_id=sp.institution_id AND p.program_id=COALESCE(sp.program_id,py.program_id)
                  LEFT JOIN app.department d ON d.tenant_id=sp.tenant_id AND d.institution_id=sp.institution_id AND d.department_id=COALESCE(sp.department_id,p.department_id)
                  LEFT JOIN LATERAL (SELECT gp.full_name,gp.mobile FROM app.student_guardian_link l
                                       JOIN app.guardian_profile gp ON gp.tenant_id=l.tenant_id AND gp.guardian_profile_id=l.guardian_profile_id
                                      WHERE l.tenant_id=sp.tenant_id AND l.student_profile_id=sp.student_profile_id AND l.status='ACTIVE'
                                      ORDER BY l.is_primary DESC,l.created_at LIMIT 1) g ON true
                 WHERE sp.tenant_id=? AND sp.student_profile_id=?
                """, DocumentDataReader::row, tenantId, studentProfileId);
    }

    public Map<String, String> staff(UUID tenantId, UUID institutionId, UUID staffProfileId) {
        return jdbc.query("""
                SELECT st.full_name AS "fullName",st.staff_code AS "profileCode",i.institution_name AS "institutionName",
                       concat_ws(', ',NULLIF(i.address_line,''),NULLIF(i.city,''),NULLIF(concat_ws(' ',i.state_name,i.postal_code),'')) AS "institutionAddress",
                       a.designation AS "designation",d.department_name AS "department",
                       to_char(st.joined_on,'DD Mon YYYY') AS "joinedOn",to_char(st.date_of_birth,'DD Mon YYYY') AS "dateOfBirth",
                       st.blood_group AS "bloodGroup",
                       CASE st.gender WHEN 'FEMALE' THEN 'Female' WHEN 'MALE' THEN 'Male' WHEN 'NON_BINARY' THEN 'Non-binary' END AS "gender",
                       st.personal_mobile AS "phone",st.personal_email AS "email",
                       concat_ws(', ',NULLIF(st.address_line1,''),NULLIF(st.address_line2,''),NULLIF(st.city,''),
                                 NULLIF(concat_ws(' ',st.state_region,st.postal_code),'')) AS "address",
                       concat_ws(', ',NULLIF(st.emergency_contact_name,''),NULLIF(st.emergency_contact_mobile,'')) AS "emergencyContact"
                  FROM app.staff_profile st
                  JOIN app.institution i ON i.tenant_id=st.tenant_id AND i.institution_id=?
                  LEFT JOIN LATERAL (SELECT x.* FROM app.staff_assignment x
                                      WHERE x.tenant_id=st.tenant_id AND x.staff_profile_id=st.staff_profile_id
                                        AND x.institution_id=i.institution_id AND x.status='ACTIVE'
                                      ORDER BY x.effective_from DESC LIMIT 1) a ON true
                  LEFT JOIN app.department d ON d.tenant_id=a.tenant_id AND d.institution_id=a.institution_id AND d.department_id=a.department_id
                 WHERE st.tenant_id=? AND st.staff_profile_id=?
                """, DocumentDataReader::row, institutionId, tenantId, staffProfileId);
    }

    /** True when this person is in this institution. */
    public boolean belongs(UUID tenantId, UUID institutionId, boolean staff, UUID profileId) {
        return Boolean.TRUE.equals(jdbc.query(staff
                ? "SELECT 1 FROM app.staff_assignment WHERE tenant_id=? AND institution_id=? AND staff_profile_id=? AND status='ACTIVE' LIMIT 1"
                : "SELECT 1 FROM app.student_profile WHERE tenant_id=? AND institution_id=? AND student_profile_id=?",
                (org.springframework.jdbc.core.ResultSetExtractor<Boolean>) ResultSet::next, tenantId, institutionId, profileId));
    }

    /** The sign-in account of a person; null when there is none. */
    public UUID account(UUID tenantId, boolean staff, UUID profileId) {
        return jdbc.query(staff ? "SELECT user_account_id FROM app.staff_profile WHERE tenant_id=? AND staff_profile_id=?"
                : "SELECT user_account_id FROM app.student_profile WHERE tenant_id=? AND student_profile_id=?",
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null, tenantId, profileId);
    }

    /** Institution name and address only, for the sample on the design screen. */
    public Map<String, String> institution(UUID tenantId, UUID institutionId) {
        return jdbc.query("""
                SELECT i.institution_name AS "institutionName",
                       concat_ws(', ',NULLIF(i.address_line,''),NULLIF(i.city,''),NULLIF(concat_ws(' ',i.state_name,i.postal_code),'')) AS "institutionAddress"
                  FROM app.institution i WHERE i.tenant_id=? AND i.institution_id=?
                """, DocumentDataReader::row, tenantId, institutionId);
    }

    private static Map<String, String> row(ResultSet rs) throws SQLException {
        Map<String, String> values = new HashMap<>();
        if (!rs.next()) return values;
        for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
            String value = rs.getString(i);
            if (value != null && !value.isBlank()) values.put(rs.getMetaData().getColumnLabel(i), value);
        }
        return values;
    }

    /** Longest side a photo needs to print sharply (300 dots per inch) in this placed design; 0 when it shows no photo. */
    public static int photoDots(JsonNode design) {
        return Stream.of(design.path("front"), design.path("back")).flatMap(side -> side.path("elements").valueStream())
                .filter(item -> item.path("type").asText().equals("PHOTO") && item.path("visible").asBoolean(true))
                .mapToInt(item -> printDots(item, 1.4)).max().orElse(0);
    }

    /** extra: room for a picture that is cut to fill its place. */
    private static int printDots(JsonNode place, double extra) {
        double longest = Math.max(place.path("w").asDouble(), place.path("h").asDouble());
        return (int) Math.min(DesignImage.MAX_SIDE, Math.max(200, Math.ceil(longest / 25.4 * 300 * extra)));
    }

    /** Which of these people have a photo that can be printed. Same rule as {@link #photo}. */
    public Set<UUID> withPhoto(UUID tenantId, String holderType, java.util.Collection<UUID> profileIds) {
        if (profileIds.isEmpty()) return Set.of();
        String table = "STAFF".equals(holderType) ? "staff_profile" : "student_profile", key = table + "_id";
        return Set.copyOf(jdbc.query(("""
                SELECT p.%2$s FROM app.%1$s p
                 WHERE p.tenant_id=? AND p.%2$s=ANY(?) AND EXISTS (SELECT 1 FROM app.file_object f
                       WHERE f.tenant_id=p.tenant_id AND f.purpose='PROFILE_PHOTO' AND f.status='ACTIVE' AND f.scan_status='CLEAN'
                         AND f.content_type IN ('image/jpeg','image/png')
                         AND (f.file_id=p.photo_file_id OR (f.uploaded_by=p.user_account_id AND f.institution_id IS NULL)))
                """).formatted(table, key), (rs, n) -> rs.getObject(1, UUID.class), tenantId, profileIds.toArray(UUID[]::new)));
    }

    /**
     * The profile photo; the photo of the sign-in account is used when the profile has none.
     * maxSide: made smaller to this, so a big batch of cards stays small.
     */
    public DesignImage photo(UUID tenantId, UUID institutionId, String holderType, UUID profileId, UUID userId, int maxSide) {
        UUID fileId = jdbc.query("""
                SELECT photo_file_id FROM app.student_profile
                 WHERE ?='STUDENT' AND tenant_id=? AND institution_id=? AND student_profile_id=?
                UNION ALL
                SELECT photo_file_id FROM app.staff_profile
                 WHERE ?='STAFF' AND tenant_id=? AND staff_profile_id=?
                LIMIT 1
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null,
                holderType, tenantId, institutionId, profileId, holderType, tenantId, profileId);
        FileObject photo = fileId == null ? null : files.findById(new FileObjectId(tenantId, fileId)).orElse(null);
        // No sign-in account (sql/154): there is no "uploaded by" to fall back on, so only the profile photo is used.
        if (!usable(photo, null, "PROFILE_PHOTO") && userId != null) {
            photo = files.findFirstByIdTenantIdAndUploadedByAndInstitutionIdIsNullAndPurposeAndStatusAndScanStatus(
                    tenantId, userId, "PROFILE_PHOTO", "ACTIVE", "CLEAN").orElse(null);
        }
        return usable(photo, null, "PROFILE_PHOTO") ? read(photo.getStorageKey(), maxSide) : null;
    }

    public DesignImage logo(UUID tenantId) {
        Tenant tenant = tenants.findById(tenantId).orElse(null);
        return tenant == null || tenant.getBrandingLogoStorageKey() == null ? null : read(tenant.getBrandingLogoStorageKey(), 1400);
    }

    /** The school has a logo, but it cannot be printed on a card (an SVG file). */
    public boolean logoCannotPrint(UUID tenantId) {
        Tenant tenant = tenants.findById(tenantId).orElse(null);
        return tenant != null && tenant.getBrandingLogoStorageKey() != null && logo(tenantId) == null;
    }

    /** Uploaded pictures of a design by file id. A picture that cannot be used is left out. */
    public Map<String, DesignImage> pictures(UUID tenantId, UUID institutionId, JsonNode design) {
        Map<String, DesignImage> pictures = new HashMap<>();
        Map<String, Integer> sizes = pictureSizes(design);
        for (String id : pictureIds(design)) {
            FileObject file = files.findById(new FileObjectId(tenantId, UUID.fromString(id))).orElse(null);
            DesignImage picture = usable(file, institutionId, PICTURE_PURPOSE) ? read(file.getStorageKey(), sizes.getOrDefault(id, 1400)) : null;
            if (picture != null) pictures.put(id, picture);
        }
        return pictures;
    }

    /** Before saving: every picture must be this institution's own, safe and readable. */
    public void requirePictures(UUID tenantId, UUID institutionId, JsonNode design) {
        if (pictures(tenantId, institutionId, design).size() != pictureIds(design).size()) {
            throw new BusinessRuleViolationException("DOCUMENT_PICTURE_NOT_AVAILABLE",
                    "A picture in this design cannot be used yet. It may still be in the safety check, or it is not a PNG or JPG. Wait a minute, or upload it again.");
        }
    }

    /** Dots each picture needs at its largest place; a background needs the whole page. */
    private static Map<String, Integer> pictureSizes(JsonNode design) {
        Map<String, Integer> sizes = new HashMap<>();
        JsonNode page = design.path("page");
        ObjectNode whole = JsonNodeFactory.instance.objectNode();
        whole.set("w", page.path("width"));
        whole.set("h", page.path("height"));
        for (JsonNode side : java.util.List.of(design.path("front"), design.path("back"))) {
            if (side.hasNonNull("fileId")) sizes.merge(side.get("fileId").asText(), printDots(whole, 1.1), Math::max);
            for (JsonNode item : side.path("elements")) {
                if (item.hasNonNull("fileId")) sizes.merge(item.get("fileId").asText(), printDots(item, 1.2), Math::max);
            }
        }
        return sizes;
    }

    private static Set<String> pictureIds(JsonNode design) {
        return Stream.of(design.path("front"), design.path("back"))
                .flatMap(side -> Stream.concat(Stream.of(side), side.findParents("fileId").stream()))
                .map(owner -> owner.path("fileId").asText("")).filter(id -> !id.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static boolean usable(FileObject file, UUID institutionId, String purpose) {
        return file != null && "ACTIVE".equals(file.getStatus()) && "CLEAN".equals(file.getScanStatus())
                && purpose.equals(file.getPurpose()) && PICTURE_TYPES.contains(file.getContentType())
                && (institutionId == null || file.getInstitutionId() == null || file.getInstitutionId().equals(institutionId));
    }

    private DesignImage read(String storageKey, int maxSide) {
        try {
            return DesignImage.read(storage.read(storageKey), maxSide);
        } catch (RuntimeException missing) {
            // A lost file must not stop a whole batch of cards; the card shows its placeholder.
            return null;
        }
    }

    /** Full web address on the school's own site, so a phone can open what the QR code holds. */
    public String webAddress(UUID tenantId, String path) {
        Tenant tenant = tenants.findById(tenantId).orElse(null);
        if (tenant == null) return path;
        String host = tenant.getCustomDomain() != null && !tenant.getCustomDomain().isBlank()
                ? tenant.getCustomDomain() : tenant.getSubdomain() + "." + domain;
        return scheme + "://" + host + port + path;
    }
}
