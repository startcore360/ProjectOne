package com.edu360.api.auth;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.edu360.api.audit.AuditEventType;
import com.edu360.api.audit.AuditLogService;
import com.edu360.api.auth.dto.AuthTokenResponse;
import com.edu360.api.auth.dto.AuthUserResponse;
import com.edu360.api.auth.dto.ChangePasswordRequest;
import com.edu360.api.auth.dto.LoginRequest;
import com.edu360.api.auth.dto.MfaEnrolRequest;
import com.edu360.api.auth.dto.RefreshRequest;
import com.edu360.api.config.PlatformPrincipal;
import com.edu360.api.config.TenantPrincipal;
import com.edu360.api.security.RateLimitService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.RequestHeader;
import com.edu360.api.auth.dto.IdentityEventRequest;

/**
 * Account sign-in operations, all kept in this app's own API so the frontend's sign-in form
 * never leaves this app's UI. Keycloak still checks the password and issues the tokens -
 * this controller just relays the attempt via AuthService and returns the result.
 *
 * WHICH realm a request targets (a tenant, or the platform) is never a field in the request
 * body - see LoginTenantResolver: it is resolved from the Host header for login/refresh (no
 * identity exists yet), or from the already-verified principal for change-password/me/logout.
 *
 * There is no /register endpoint any more: the old PLATFORM_ADMIN-creates-TEACHER/STUDENT
 * authorization model does not correspond to anything in the V4.0 tenant/platform separation.
 * Real account creation (USER_CREATE) needs the role model (Foundation Item 7) to authorize
 * correctly - local dev seeding is DevAdminSeeder's job instead.
 */
@RestController
@RequestMapping({"/api/auth", "/v1/auth"})
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Login/refresh/logout; Keycloak verifies credentials behind the scenes")
public class AuthController {
    private final AuthService authService;
    private final AuditLogService auditLogService;
    private final IdentityEventTokenValidator identityEventTokenValidator;
    private final RateLimitService rateLimits;

    @PostMapping({"/login", "/sign-in"})
    @Operation(summary = "Sign in - which tenant or the platform is resolved from the request's hostname")
    public ResponseEntity<AuthTokenResponse> login(@Valid @RequestBody LoginRequest request,
                                                     HttpServletRequest httpRequest) {
        rateLimits.checkLogin(request.getEmail(), httpRequest.getServerName(), com.edu360.api.security.ApiRateLimitFilter.clientIp(httpRequest));
        if (request.getRecoveryCode() != null && !request.getRecoveryCode().isBlank()) {
            // MFA-01: never returns tokens - it answers MFA_ENROLMENT_REQUIRED or an error.
            return ResponseEntity.ok(authService.loginWithRecoveryCode(httpRequest, request.getEmail(),
                    request.getPassword(), request.getRecoveryCode(), httpRequest.getRemoteAddr()));
        }
        AuthTokenResponse response = authService.login(httpRequest, request.getEmail(), request.getPassword(), request.getTotp(),
                httpRequest.getRemoteAddr());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/mfa/enrol")
    @Operation(summary = "Finish setting up the authenticator app from the sign-in screen (after MFA_ENROLMENT_REQUIRED)")
    public ResponseEntity<Map<String, Object>> confirmMfaEnrolment(@Valid @RequestBody MfaEnrolRequest request,
                                                                   HttpServletRequest httpRequest) {
        java.util.List<String> recoveryCodes = authService.confirmMfaEnrolment(httpRequest, request.getEmail(),
                request.getPassword(), request.getEnrolmentId(), request.getCode(), request.getDeviceName(),
                httpRequest.getRemoteAddr());
        // The backup codes are in this one answer only (MFA-01); nothing else ever returns them.
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(Map.of("status", "ENROLLED",
                        "message", "Authenticator added. Save your backup codes, then enter the next code from your app to sign in.",
                        "recoveryCodes", recoveryCodes == null ? java.util.List.of() : recoveryCodes));
    }

    @PostMapping("/mfa/recovery-codes")
    @Operation(summary = "Get a new set of backup codes (MFA-01); the current password is required again")
    public ResponseEntity<Map<String, Object>> issueRecoveryCodes(
            @Valid @RequestBody com.edu360.api.auth.dto.RecoveryCodesRequest request,
            Authentication authentication, HttpServletRequest httpRequest) {
        if (authentication == null || !(authentication.getCredentials() instanceof Jwt jwt)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        java.util.List<String> codes = authService.issueRecoveryCodes(authentication.getPrincipal(), jwt.getSubject(),
                request.getCurrentPassword(), httpRequest.getRemoteAddr());
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(Map.of("recoveryCodes", codes));
    }

    @PostMapping({"/internal/identity-events", "/v1/internal/identity-events"})
    @Operation(summary = "Internal Keycloak identity event webhook with Keycloak service token guard")
    public ResponseEntity<Void> handleIdentityEvent(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody(required = false) IdentityEventRequest event) {
        if (!identityEventTokenValidator.isValidServiceToken(authHeader)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (event != null && event.eventType() != null) {
            String eventType = event.eventType().toUpperCase();
            if (eventType.contains("LOGIN_ERROR") || eventType.contains("FAILURE")) {
                auditLogService.record(AuditEventType.LOGIN_FAILURE, null, event.userId(), event.ipAddress(), event.details());
            } else if (eventType.contains("LOGIN")) {
                authService.clearLockout(event.userId());
                auditLogService.record(AuditEventType.LOGIN_SUCCESS, null, event.userId(), event.ipAddress(), event.details());
            } else if (eventType.contains("PASSWORD")) {
                auditLogService.record(AuditEventType.PASSWORD_CHANGED, null, event.userId(), event.ipAddress(), event.details());
            }
        }
        return ResponseEntity.ok().build();
    }

    @GetMapping("/sign-in-status")
    @Operation(summary = "Before sign-in: is this address open, a suspended school, or unknown (from the Host header)")
    public ResponseEntity<Map<String, String>> signInStatus(HttpServletRequest httpRequest) {
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .body(Map.of("status", authService.signInStatus(httpRequest)));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Exchange a refresh token for a new access token")
    public ResponseEntity<AuthTokenResponse> refresh(@Valid @RequestBody RefreshRequest request,
                                                       HttpServletRequest httpRequest) {
        return ResponseEntity.ok(authService.refresh(httpRequest, request.getRefreshToken()));
    }

    @PostMapping("/change-password")
    @Operation(summary = "Change your own password (also used to satisfy a forced first-time change)")
    public ResponseEntity<AuthUserResponse> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                                             Authentication authentication,
                                                             HttpServletRequest httpRequest) {
        if (authentication == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String keycloakSubject = ((Jwt) authentication.getCredentials()).getSubject();
        String ip = httpRequest.getRemoteAddr();

        AuthUserResponse response = switch (authentication.getPrincipal()) {
            case TenantPrincipal tenant -> authService.changeTenantPassword(
                    tenant, keycloakSubject, request.getCurrentPassword(), request.getNewPassword(), ip);
            case PlatformPrincipal platform -> authService.changePlatformPassword(
                    platform, keycloakSubject, request.getCurrentPassword(), request.getNewPassword(), ip);
            case null, default -> null;
        };
        if (response == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    @Operation(summary = "Get the authenticated identity")
    public ResponseEntity<AuthUserResponse> me(Authentication authentication) {
        if (authentication == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        AuthUserResponse response = switch (authentication.getPrincipal()) {
            case TenantPrincipal tenant -> authService.currentTenantUser(tenant);
            case PlatformPrincipal platform -> authService.currentPlatformUser(platform);
            case null, default -> null;
        };
        if (response == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(response);
    }

    @PostMapping("/logout")
    @Operation(summary = "Sign out: end this browser's Keycloak session and record it for audit")
    public ResponseEntity<Void> logout(Authentication authentication, HttpServletRequest httpRequest) {
        if (authentication != null) {
            // Previously audit-only, which left the Keycloak session alive - it would then keep
            // showing as an active device in "My sessions" (SES-01) until it timed out.
            if (authentication.getCredentials() instanceof Jwt jwt) {
                authService.endSession(authentication.getPrincipal(), jwt);
            }
            String actor = switch (authentication.getPrincipal()) {
                case TenantPrincipal tenant -> tenant.displayName();
                case PlatformPrincipal platform -> platform.email();
                case null, default -> null;
            };
            if (actor != null) {
                auditLogService.record(AuditEventType.LOGOUT, null, actor, httpRequest.getRemoteAddr(), null);
            }
        }
        return ResponseEntity.noContent().build();
    }
}
