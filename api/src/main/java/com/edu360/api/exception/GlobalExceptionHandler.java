package com.edu360.api.exception;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.edu360.api.config.keycloak.KeycloakProvisioningException;
import com.edu360.api.audit.AuditFailureException;
import org.springframework.dao.DataAccessException;

import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The one place that turns a thrown error into an HTTP response. Instead of
 * every controller writing its own try/catch, a controller can just throw
 * (for example) a ResourceNotFoundException, and this class catches it and
 * turns it into a proper 404 with a consistent D5 {code, message, timestamp, path, status, error} body.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, Object>> handleApiException(ApiException ex, HttpServletRequest request) {
        ResponseEntity<Map<String, Object>> response = buildResponse(ex.getStatus(), ex.getErrorCode(), ex.getMessage(), request);
        if ("OTP_PROVIDER_NOT_CONFIGURED".equals(ex.getErrorCode())) {
            Map<String, Object> body = new HashMap<>(response.getBody());
            body.put("retryable", false);
            return ResponseEntity.status(ex.getStatus()).header("Cache-Control", "no-store").body(body);
        }
        return response;
    }

    @ExceptionHandler(AuditFailureException.class)
    public ResponseEntity<Map<String, Object>> handleAuditFailure(AuditFailureException ex, HttpServletRequest request) {
        log.error("Required audit write failed; transaction will roll back", ex);
        return buildResponse(HttpStatus.SERVICE_UNAVAILABLE, "AUDIT_UNAVAILABLE", "The required audit record could not be stored; no change was committed.", request);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.NOT_FOUND, "NOT_FOUND", ex.getMessage(), request);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNoResourceFound(NoResourceFoundException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found: " + ex.getResourcePath(), request);
    }

    /** Part 9 section 2.7: an unknown address is 404, never 500. */
    @ExceptionHandler(org.springframework.web.servlet.NoHandlerFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNoHandlerFound(org.springframework.web.servlet.NoHandlerFoundException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found: " + ex.getRequestURL(), request);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleResponseStatusException(ResponseStatusException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        String code = status.name();
        String message = ex.getReason() != null ? ex.getReason() : status.getReasonPhrase();
        return buildResponse(status, code, message, request);
    }

    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<Map<String, Object>> handleDuplicate(DuplicateResourceException ex, HttpServletRequest request) {
        ResponseEntity<Map<String, Object>> base = buildResponse(HttpStatus.CONFLICT, "DUPLICATE_RESOURCE", ex.getMessage(), request);
        if (ex.getFieldName() != null && !ex.getFieldName().isBlank()) {
            Map<String, Object> body = new HashMap<>(base.getBody());
            body.put("fieldErrors", Map.of(ex.getFieldName(), ex.getMessage()));
            return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
        }
        return base;
    }

    /** P-01: deciding your own request is 403, not 422. */
    @ExceptionHandler(SelfApprovalForbiddenException.class)
    public ResponseEntity<Map<String, Object>> handleSelfApproval(SelfApprovalForbiddenException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.FORBIDDEN, ex.getErrorCode(), ex.getMessage(), request);
    }

    @ExceptionHandler(BusinessRuleViolationException.class)
    public ResponseEntity<Map<String, Object>> handleBusinessRuleViolation(BusinessRuleViolationException ex, HttpServletRequest request) {
        HttpStatus status = businessRuleStatus(ex.getErrorCode());
        ResponseEntity<Map<String, Object>> base = buildResponse(status, ex.getErrorCode(), ex.getMessage(), request);
        if (ex.getFieldName() != null && !ex.getFieldName().isBlank()) {
            Map<String, Object> body = new HashMap<>(base.getBody());
            body.put("fieldErrors", Map.of(ex.getFieldName(), ex.getMessage()));
            return ResponseEntity.status(status).body(body);
        }
        return base;
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<Map<String, Object>> handleUnauthorized(UnauthorizedException ex, HttpServletRequest request) {
        String code = ex.getReasonCode() != null ? ex.getReasonCode() : "FORBIDDEN";
        ResponseEntity<Map<String, Object>> base = buildResponse(HttpStatus.FORBIDDEN, code, ex.getMessage(), request);
        if (ex.getActionCode() == null && ex.getHeldByRoleNames().isEmpty()) {
            return base;
        }
        Map<String, Object> body = new HashMap<>(base.getBody());
        if (ex.getActionCode() != null) {
            body.put("actionCode", ex.getActionCode());
        }
        if (ex.getActionDescription() != null) {
            body.put("actionDescription", ex.getActionDescription());
        }
        // Deliberately never a long list (CLAUDE.md UI/UX standard): at most the 2 highest-
        // priority roles, and only for a non-sensitive denial - see PermissionEvaluatorService.
        if (!ex.getHeldByRoleNames().isEmpty()) {
            body.put("heldBy", ex.getHeldByRoleNames());
        }
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    /** A-02: several active roles and none chosen - 409, the screen sends the user to the role switcher. */
    @ExceptionHandler(ActiveRoleRequiredException.class)
    public ResponseEntity<Map<String, Object>> handleActiveRoleRequired(ActiveRoleRequiredException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.CONFLICT, ActiveRoleRequiredException.CODE, ex.getMessage(), request);
    }

    @ExceptionHandler(KeycloakProvisioningException.class)
    public ResponseEntity<Map<String, Object>> handleKeycloakProvisioning(KeycloakProvisioningException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "Account provisioning is temporarily unavailable", request);
    }

    /** Sign-in to a SUSPENDED school: a clear reason instead of "Unknown sign-in address". */
    @ExceptionHandler(com.edu360.api.tenant.TenantSuspendedException.class)
    public ResponseEntity<Map<String, Object>> handleTenantSuspended(com.edu360.api.tenant.TenantSuspendedException ex,
                                                                     HttpServletRequest request) {
        return buildResponse(HttpStatus.FORBIDDEN, com.edu360.api.tenant.TenantSuspendedException.CODE, ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidCredentials(InvalidCredentialsException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", ex.getMessage(), request);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequest(IllegalArgumentException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.BAD_REQUEST, "BAD_REQUEST", ex.getMessage(), request);
    }

    /** B3: sign-in challenges (MFA_REQUIRED, MFA_ENROLMENT_REQUIRED, LOCKED, INVALID_CREDENTIALS). */
    @ExceptionHandler(AuthChallengeException.class)
    public ResponseEntity<Map<String, Object>> handleAuthChallenge(AuthChallengeException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.valueOf(ex.getStatus());
        ResponseEntity<Map<String, Object>> base = buildResponse(status, ex.getCode(), ex.getMessage(), request);
        Map<String, Object> body = new HashMap<>(base.getBody());
        body.putAll(ex.getDetails());
        return ResponseEntity.status(status).header("Cache-Control", "no-store").body(body);
    }

    /** B3 / I-07: the tenant's plan or override has this module switched off. */
    @ExceptionHandler(ModuleNotEnabledException.class)
    public ResponseEntity<Map<String, Object>> handleModuleNotEnabled(ModuleNotEnabledException ex, HttpServletRequest request) {
        ResponseEntity<Map<String, Object>> base = buildResponse(HttpStatus.FORBIDDEN, "MODULE_NOT_ENABLED", ex.getMessage(), request);
        Map<String, Object> body = new HashMap<>(base.getBody());
        body.put("moduleCode", ex.getModuleCode());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleUnreadableMessage(HttpMessageNotReadableException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Malformed JSON request body", request);
    }

    @ExceptionHandler(HttpMessageNotWritableException.class)
    public ResponseEntity<Map<String, Object>> handleNotWritableMessage(HttpMessageNotWritableException ex, HttpServletRequest request) {
        String correlationId = java.util.UUID.randomUUID().toString();
        log.error("Internal serialization error during response write [correlationId={}]", correlationId, ex);
        Map<String, Object> body = new HashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", HttpStatus.INTERNAL_SERVER_ERROR.value());
        body.put("code", "INTERNAL_ERROR");
        body.put("error", "An unexpected error occurred. Please contact support quoting correlation ID: " + correlationId);
        body.put("message", "An unexpected error occurred. Please contact support quoting correlation ID: " + correlationId);
        body.put("correlationId", correlationId);
        if (request != null) {
            body.put("path", request.getRequestURI());
        }
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body);
    }

    /** F8/F9: a client that asks for JSON from a pdf/svg endpoint gets a clear 406, not a 500. */
    @ExceptionHandler(org.springframework.web.HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<Map<String, Object>> handleNotAcceptable(org.springframework.web.HttpMediaTypeNotAcceptableException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.NOT_ACCEPTABLE, "NOT_ACCEPTABLE",
                "This address returns a different file type. Send Accept: */* or the file type it returns.", request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.BAD_REQUEST, "TYPE_MISMATCH", "Invalid parameter: " + ex.getName(), request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied", request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> fieldErrors = new HashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.put(error.getField(), error.getDefaultMessage());
        }

        Map<String, Object> body = new HashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", HttpStatus.BAD_REQUEST.value());
        body.put("code", "VALIDATION_FAILED");
        body.put("error", "Validation failed");
        body.put("message", "Validation failed");
        body.put("fieldErrors", fieldErrors);
        if (request != null) {
            body.put("path", request.getRequestURI());
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body);
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> handleDataIntegrityViolation(org.springframework.dao.DataIntegrityViolationException ex, HttpServletRequest request) {
        return mapDatabaseFailure(ex, request);
    }

    @ExceptionHandler(org.springframework.dao.EmptyResultDataAccessException.class)
    public ResponseEntity<Map<String, Object>> handleEmptyResult(org.springframework.dao.EmptyResultDataAccessException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Requested resource not found.", request);
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<Map<String, Object>> handleDataAccessFailure(DataAccessException ex, HttpServletRequest request) {
        return mapDatabaseFailure(ex, request);
    }

    private HttpStatus businessRuleStatus(String code) {
        if (code == null) return HttpStatus.UNPROCESSABLE_ENTITY;
        return switch (code) {
            case "TERM_LOCKED", "ATTENDANCE_ALREADY_SUBMITTED", "PUBLISHED_SLOT_IMMUTABLE", "TIMETABLE_SLOT_NOT_AVAILABLE", "ASSIGNMENT_CLOSED",
                 "VERSION_CONFLICT", "FILE_NOT_AVAILABLE", "OFFERING_IN_USE", "SUBJECT_TEACHER_LIMIT",
                 "SUBJECT_TEACHER_ALREADY_ASSIGNED", "SUBJECT_IN_USE", "DUPLICATE_SUBJECT_CODE",
                 "DUPLICATE_SUBJECT_NAME", "DUPLICATE_ROOM_NAME", "INVALID_STATUS_CHANGE" -> HttpStatus.CONFLICT;
            case "PAYLOAD_TOO_LARGE" -> HttpStatus.PAYLOAD_TOO_LARGE;
            case "ONLINE_SESSION_ACCESS_DENIED" -> HttpStatus.FORBIDDEN;
            case "IF_MATCH_REQUIRED", "IDEMPOTENCY_KEY_REQUIRED", "INVALID_CURSOR",
                 "INVALID_QUERY" -> HttpStatus.BAD_REQUEST;
            default -> HttpStatus.UNPROCESSABLE_ENTITY;
        };
    }

    private ResponseEntity<Map<String, Object>> mapDatabaseFailure(Throwable ex, HttpServletRequest request) {
        log.error("Database failure occurred during request {}: {}", request.getRequestURI(), ex.getMessage(), ex);
        String message = ex.getMessage();
        Throwable cause = ex.getCause();
        while (cause != null && cause.getMessage() != null) { message = cause.getMessage(); cause = cause.getCause(); }
        String msg = message == null ? "" : message.toLowerCase(java.util.Locale.ROOT);
        if (msg.contains("self_approval")) return buildResponse(HttpStatus.FORBIDDEN,"SELF_APPROVAL","You cannot approve this request.",request);
        if (msg.contains("approval_immutable")) return buildResponse(HttpStatus.CONFLICT,"APPROVAL_IMMUTABLE","A decided approval step cannot be changed.",request);
        if (msg.contains("ex_academic_session_nonoverlap")) return buildResponse(HttpStatus.CONFLICT,"ACADEMIC_SESSION_OVERLAP","These dates overlap another academic session in the same scope. Change the dates or close the other session first.",request);
        if (msg.contains("attendance_step_in_required")) return buildResponse(HttpStatus.FORBIDDEN,"STEP_IN_REQUIRED","Your step-in has ended. Step in again with a reason to continue.",request);
        if (msg.contains("attendance_school_half_scope_invalid") || msg.contains("attendance_marker_not_assigned"))
            return buildResponse(HttpStatus.FORBIDDEN,"ATTENDANCE_MARKER_NOT_ALLOWED","Only this class's teacher can mark this attendance. If you are the School Admin, press Step in and write a reason.",request);
        if (msg.contains("assignment_academic_scope_mismatch"))
            return buildResponse(HttpStatus.UNPROCESSABLE_ENTITY,"ASSIGNMENT_SCOPE_MISMATCH","This subject does not belong to the class of the chosen section. Choose a subject taught in that section.",request);
        if (msg.contains("exam_semester_required")) return buildResponse(HttpStatus.UNPROCESSABLE_ENTITY,"EXAM_SEMESTER_REQUIRED","Choose the semester for this college exam.",request);
        if (msg.contains("exam_semester_not_allowed")) return buildResponse(HttpStatus.UNPROCESSABLE_ENTITY,"EXAM_SEMESTER_NOT_ALLOWED","A school has no semesters. Leave the semester empty.",request);
        if (msg.contains("exam_course_scope_mismatch")) return buildResponse(HttpStatus.UNPROCESSABLE_ENTITY,"EXAM_COURSE_SCOPE_MISMATCH","This subject does not belong to this exam cycle's class or semester.",request);
        if (msg.contains("exam_date_outside_cycle")) return buildResponse(HttpStatus.UNPROCESSABLE_ENTITY,"EXAM_DATE_OUTSIDE_CYCLE","The exam date must fall inside the exam cycle dates.",request);
        // Database permission rules (SQL state 42501) are refusals, not outages: before this, a refused merit approval showed as HTTP 503.
        if (msg.contains("merit_approval_non_delegable")) return buildResponse(HttpStatus.FORBIDDEN,"MERIT_APPROVAL_NON_DELEGABLE","Only the Principal, or the School Admin of a standalone school, can approve a merit list. It cannot be handed to someone else.",request);
        if (msg.contains("merit_approval_immutable")) return buildResponse(HttpStatus.CONFLICT,"MERIT_APPROVAL_IMMUTABLE","This merit list is already approved and cannot be changed.",request);
        if (msg.contains("term_locked")) return buildResponse(HttpStatus.CONFLICT,"TERM_LOCKED","The term is locked for this date.",request);
        // Any fee entry in a locked month (a discount, a payment, a charge). Before this it showed as "database unavailable".
        if (msg.contains("period_locked")) return buildResponse(HttpStatus.UNPROCESSABLE_ENTITY,"PERIOD_LOCKED","This month's accounts are locked, so nothing was saved. Ask the Accounts office to unlock the month, or try again next month.",request);
        if (msg.contains("ex_timetable_teacher_no_overlap")) return buildResponse(HttpStatus.CONFLICT,"TEACHER_DOUBLE_BOOKED","The teacher already has a timetable slot during this period.",request);
        if (msg.contains("ex_timetable_room_no_overlap")) return buildResponse(HttpStatus.CONFLICT,"ROOM_OCCUPIED","The room is already booked during this period.",request);
        if (msg.contains("attendance_already_submitted")) return buildResponse(HttpStatus.CONFLICT,"ATTENDANCE_ALREADY_SUBMITTED","Submitted attendance cannot be changed.",request);
        if (msg.contains("correction_locked")) return buildResponse(HttpStatus.CONFLICT,"CORRECTION_LOCKED","Attendance corrections are locked for this period.",request);
        if (msg.contains("not_held_mismatch")) return buildResponse(HttpStatus.UNPROCESSABLE_ENTITY,"NOT_HELD_MISMATCH","Attendance status must match the session held status.",request);
        if (msg.contains("partition_year_mismatch") || msg.contains("no partition of relation") || msg.contains("partition of relation"))
            return buildResponse(HttpStatus.UNPROCESSABLE_ENTITY,"ATTENDANCE_PARTITION_MISSING","The academic-year attendance partition is not provisioned.",request);
        if (msg.contains("unique") || msg.contains("duplicate key") || msg.contains("ux_attendance_session_1"))
            return buildResponse(HttpStatus.CONFLICT,"DUPLICATE_RESOURCE","A record with this identifier already exists.",request);
        if (msg.contains("foreign key") || msg.contains("referential integrity"))
            return buildResponse(HttpStatus.NOT_FOUND,"REFERENCE_NOT_FOUND","Referenced entity was not found in the current scope.",request);
        if (ex instanceof DataAccessException && !(ex instanceof org.springframework.dao.DataIntegrityViolationException)) {
            log.error("DataAccessException occurred: {}", ex.getMessage(), ex);
            return buildResponse(HttpStatus.SERVICE_UNAVAILABLE,"DATABASE_UNAVAILABLE","We could not save this right now. Wait a moment and try again. If it keeps happening, contact EDU 360 support from the Support page.",request);
        }
        return buildResponse(HttpStatus.UNPROCESSABLE_ENTITY,"BUSINESS_RULE_VIOLATION","The requested operation violates a business rule constraint.",request);
    }

    @ExceptionHandler(jakarta.validation.ConstraintViolationException.class)
    public ResponseEntity<Map<String, Object>> handleConstraintViolation(jakarta.validation.ConstraintViolationException ex, HttpServletRequest request) {
        log.warn("Constraint violation: {}", ex.getMessage());
        return buildResponse(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Input validation constraint violated.", request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Map<String, Object>> handleMissingParam(MissingServletRequestParameterException ex, HttpServletRequest request) {
        log.warn("Missing request parameter: {}", ex.getParameterName());
        return buildResponse(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Required parameter '" + ex.getParameterName() + "' is missing.", request);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<Map<String, Object>> handleMissingHeader(MissingRequestHeaderException ex, HttpServletRequest request) {
        log.warn("Missing request header: {}", ex.getHeaderName());
        return buildResponse(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Required header '" + ex.getHeaderName() + "' is missing.", request);
    }

    @ExceptionHandler({MissingServletRequestPartException.class, MultipartException.class})
    public ResponseEntity<Map<String, Object>> handleMultipartException(Exception ex, HttpServletRequest request) {
        log.warn("Multipart request error: {}", ex.getMessage());
        return buildResponse(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "A valid multipart file must be provided.", request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", ex.getMessage(), request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", ex.getMessage(), request);
    }

    @ExceptionHandler(FeatureNotAvailableException.class)
    public ResponseEntity<Map<String, Object>> handleNotAvailable(FeatureNotAvailableException ex, HttpServletRequest request) {
        return buildResponse(HttpStatus.NOT_IMPLEMENTED, ex.getCode(), ex.getMessage(), request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGeneral(Exception ex, HttpServletRequest request) {
        String correlationId = java.util.UUID.randomUUID().toString();
        log.error("Unhandled exception reached GlobalExceptionHandler [correlationId={}]", correlationId, ex);
        Map<String, Object> body = new HashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", HttpStatus.INTERNAL_SERVER_ERROR.value());
        body.put("code", "INTERNAL_ERROR");
        body.put("error", "An unexpected error occurred. Please contact support quoting correlation ID: " + correlationId);
        body.put("message", "An unexpected error occurred. Please contact support quoting correlation ID: " + correlationId);
        body.put("correlationId", correlationId);
        // E0-B15: never echo the exception class or message to the client (CLAUDE.md: a 500 returns a
        // generic message). The full exception stays in the server log above, keyed by correlationId.
        if (request != null) {
            body.put("path", request.getRequestURI());
        }
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body);
    }

    private ResponseEntity<Map<String, Object>> buildResponse(HttpStatus status, String code, String message, HttpServletRequest request) {
        Map<String, Object> body = new HashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", status.value());
        body.put("code", code);
        body.put("error", message);
        body.put("message", message);
        if (request != null) {
            body.put("path", request.getRequestURI());
        }
        return ResponseEntity.status(status).contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(body);
    }
}
