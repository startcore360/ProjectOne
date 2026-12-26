package com.edu360.api.document.design;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.exception.BusinessRuleViolationException;
import com.edu360.api.files.SafeUpload;
import com.edu360.api.security.RateLimitService;
import com.edu360.api.rbac.PermissionEvaluatorService;
import com.edu360.api.rbac.RbacPrincipal;
import com.edu360.api.rbac.RbacTarget;

/** What the design screen needs: ready-made designs, the list of details, and a true preview with sample values. */
@Service
public class DocumentDesignService {
    public record ReadyMade(String key, String name, String description, String designJson, String previewSvg) { }
    /** logo: READY, NONE (no logo added) or CANNOT_PRINT (an SVG file; cards need a PNG or JPG). */
    public record Library(List<ReadyMade> designs, List<DesignFields.Field> fields, String logo) { }
    public record CheckedFile(String kind) { }
    /** designJson: the placed design. For card settings it is what "Customise freely" opens. */
    public record Preview(String designJson, List<DocumentPrinter.SidePreview> sides) { }

    private final PermissionEvaluatorService permissions;
    private final DocumentPrinter printer;
    private final DocumentDataReader reader;
    private final SafeUpload safeUpload;
    private final RateLimitService rateLimits;
    private static final int MAX_HTML = 3 * 1024 * 1024, MAX_PICTURE = 10 * 1024 * 1024;

    public DocumentDesignService(PermissionEvaluatorService permissions, DocumentPrinter printer, DocumentDataReader reader,
            SafeUpload safeUpload, RateLimitService rateLimits) {
        this.safeUpload = safeUpload;
        this.rateLimits = rateLimits;
        this.permissions = permissions;
        this.printer = printer;
        this.reader = reader;
    }

    @Transactional(readOnly = true)
    public Library library(TenantPrincipal principal, UUID institutionId, String kind, String holderType, String certificateType) {
        authorize(principal, institutionId, kind);
        DesignData sample = sample(principal.tenantId(), institutionId, kind, holderType, certificateType, "NORMAL", null);
        List<ReadyMadeDesigns.ReadyMade> designs = certificate(kind) ? ReadyMadeDesigns.certificates(certificateType)
                : ReadyMadeDesigns.cards(holderType);
        return new Library(designs.stream().map(item -> new ReadyMade(item.key(), item.name(), item.description(),
                item.design().toString(), printer.toSvg(new DocumentPrinter.Job(item.design(), sample), item.name()))).toList(),
                DesignFields.list(kind, holderType), sample.logo() != null ? "READY"
                        : reader.logoCannotPrint(principal.tenantId()) ? "CANNOT_PRINT" : "NONE");
    }

    /**
     * Approved 26 Dec 2026: every file is checked before the screen reads it. The file is scanned and forgotten;
     * nothing is saved, so a sample person on a picture never reaches our storage.
     */
    public CheckedFile checkFile(TenantPrincipal principal, UUID institutionId, String kind, byte[] content, String address) {
        authorize(principal, institutionId, kind);
        rateLimits.checkFileUpload(principal.tenantId(), principal.userAccountId(), address);
        if (html(content)) {
            if (content.length > MAX_HTML) throw new BusinessRuleViolationException("PAYLOAD_TOO_LARGE", "This HTML file is too big. Use one of up to 3 MB.");
            safeUpload.requireClean(content);
            return new CheckedFile("HTML");
        }
        safeUpload.picture(content, MAX_PICTURE, 64);
        return new CheckedFile("PICTURE");
    }

    /** Text that starts like a web page, decided by what is inside and not by the file name. */
    private static boolean html(byte[] content) {
        for (byte value : content) if (value == 0) return false;
        String start = new String(content, 0, Math.min(content.length, 4000), java.nio.charset.StandardCharsets.UTF_8)
                .replace("\uFEFF", "").replaceAll("(?s)<!--.*?-->", "").stripLeading().toLowerCase(java.util.Locale.ROOT);
        return start.matches("(?s)<(!doctype html|html|head|body|style|div|section|article|main|table|h[1-6]|p|meta|link|title)\\b.*");
    }

    @Transactional(readOnly = true)
    public Preview preview(TenantPrincipal principal, UUID institutionId, String kind, String holderType,
            String certificateType, String layout, String designJson, String sample, UUID personId) {
        DocumentPrinter.Job job = job(principal, institutionId, kind, holderType, certificateType, layout, designJson, sample, personId);
        return new Preview(job.design().toString(), printer.preview(job));
    }

    /** The PDF of the design being made, with sample values: proof before saving. */
    @Transactional(readOnly = true)
    public byte[] samplePdf(TenantPrincipal principal, UUID institutionId, String kind, String holderType,
            String certificateType, String layout, String designJson, String sample, UUID personId) {
        return printer.toPdf(List.of(job(principal, institutionId, kind, holderType, certificateType, layout, designJson, sample, personId)));
    }

    private DocumentPrinter.Job job(TenantPrincipal principal, UUID institutionId, String kind, String holderType,
            String certificateType, String layout, String designJson, String sample, UUID personId) {
        authorize(principal, institutionId, kind);
        ObjectNode design = DesignRules.read(designJson);
        // While someone is still designing, a certificate may lack its number or QR code; saving checks that.
        if (!certificate(kind) || !DesignRules.isFree(design)) design = DesignRules.check(designJson, kind);
        else DesignRules.checkDraft(design, kind);
        design = printer.open(design.toString(), layout);
        DesignData data = sample(principal.tenantId(), institutionId, kind, holderType, certificateType, sample, design);
        return new DocumentPrinter.Job(design, personId == null ? data : person(principal, institutionId, kind, holderType, personId, data, design));
    }

    /**
     * The design with a real person's details, before it is saved. Card number and codes stay samples, so this can never
     * be used as a valid card. The caller must also be allowed to make this kind of document for this institution.
     */
    private DesignData person(TenantPrincipal principal, UUID institutionId, String kind, String holderType, UUID personId,
            DesignData sample, ObjectNode design) {
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        var scope = permissions.targetScope(caller, institutionId, null);
        String action = !certificate(kind) ? "ID_CARD_ISSUE"
                : permissions.can(caller, "CERTIFICATE_PREPARE", scope, RbacTarget.NONE).allowed() ? "CERTIFICATE_PREPARE" : "CERTIFICATE_REQUEST";
        permissions.authorize(caller, action, scope, RbacTarget.NONE);
        boolean staff = !certificate(kind) && "STAFF".equals(holderType);
        if (!reader.belongs(principal.tenantId(), institutionId, staff, personId)) {
            throw new com.edu360.api.exception.ResourceNotFoundException(staff ? "Staff member not found." : "Student not found.");
        }
        Map<String, String> fields = new HashMap<>(staff ? reader.staff(principal.tenantId(), institutionId, personId)
                : reader.student(principal.tenantId(), personId));
        for (String key : List.of("cardNumber", "issueDate", "expiryDate", "certificateNumber", "certificateType", "verificationUrl", "academicGroupLabel")) {
            if (sample.fields().containsKey(key)) fields.put(key, sample.field(key));
        }
        if (certificate(kind)) {
            String group = fields.getOrDefault("classSection", "Not recorded").replace(" - ", " / ");
            fields.put("programName", group);
            fields.put("academicGroup", group);
        }
        return new DesignData(fields, sample.qrText(), sample.barcodeText(),
                reader.photo(principal.tenantId(), institutionId, staff ? "STAFF" : "STUDENT", personId,
                        reader.account(principal.tenantId(), staff, personId), DocumentDataReader.photoDots(design)),
                sample.logo(), sample.images(), true);
    }

    private DesignData sample(UUID tenantId, UUID institutionId, String kind, String holderType,
            String certificateType, String sample, ObjectNode design) {
        Map<String, String> fields = new HashMap<>(DesignFields.samples(kind, holderType));
        fields.putAll(reader.institution(tenantId, institutionId));
        if (certificate(kind)) {
            fields.put("certificateType", typeName(certificateType));
            fields.put("verificationUrl", reader.webAddress(tenantId, "/verify/certificate?code=" + fields.get("certificateNumber")));
        }
        if ("LONG_NAME".equals(sample)) fields.put("fullName", "Venkata Satyanarayana Lakshmi Narasimha Subrahmanyam Chandrasekharan");
        String code = certificate(kind) ? fields.get("verificationUrl")
                : reader.webAddress(tenantId, com.edu360.api.document.service.IdCardService.VERIFY_PAGE + "S".repeat(43));
        DesignImage photo = "NO_PHOTO".equals(sample) ? null : samplePhoto();
        return new DesignData(fields, code, fields.getOrDefault("cardNumber", fields.get("certificateNumber")), photo,
                reader.logo(tenantId), design == null ? Map.of() : reader.pictures(tenantId, institutionId, design), true);
    }

    public static String typeName(String type) {
        return switch (type == null ? "" : type) {
            case "TRANSFER_CERTIFICATE" -> "Transfer certificate";
            case "CONDUCT" -> "Conduct certificate";
            case "DEGREE" -> "Degree certificate";
            default -> "Bonafide certificate";
        };
    }

    /** A drawn head and shoulders, so no real person's face is used as a sample. */
    private static DesignImage samplePhoto() { return Holder.PHOTO; }

    private static final class Holder {
        static final DesignImage PHOTO = drawPhoto();

        private static DesignImage drawPhoto() {
            java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(300, 340, java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D graphics = image.createGraphics();
            graphics.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(new java.awt.Color(0xCBD9EC));
            graphics.fillRect(0, 0, 300, 340);
            graphics.setColor(new java.awt.Color(0x6F86A6));
            graphics.fillOval(95, 70, 110, 125);
            graphics.fillOval(35, 215, 230, 240);
            graphics.dispose();
            try (java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream()) {
                javax.imageio.ImageIO.write(image, "png", output);
                return new DesignImage(output.toByteArray(), "image/png", 300, 340);
            } catch (java.io.IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
        }
    }

    private static boolean certificate(String kind) { return "CERTIFICATE".equals(kind); }

    private void authorize(TenantPrincipal principal, UUID institutionId, String kind) {
        if (!List.of("ID_CARD", "CERTIFICATE").contains(kind)) {
            throw new BusinessRuleViolationException(DesignRules.INVALID, "Choose an ID card or a certificate design.");
        }
        RbacPrincipal caller = new RbacPrincipal(principal.tenantId(), principal.userAccountId());
        permissions.authorize(caller, certificate(kind) ? "CERTIFICATE_TEMPLATE_MANAGE" : "ID_CARD_TEMPLATE_MANAGE",
                permissions.targetScope(caller, institutionId, null), RbacTarget.NONE);
    }
}
