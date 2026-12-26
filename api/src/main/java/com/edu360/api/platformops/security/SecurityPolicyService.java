package com.edu360.api.platformops.security;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * WHAT: the one place that answers "what is the platform security policy right now?" for every
 * consumer - the policy screen (SECURITY_POLICY_SET), the password checks in AuthService, the
 * Keycloak realm sync (I-06) and the idle-timeout setting sent to the browser.
 *
 * Source: the ACTIVE platform.setting_value row with key "security.policy" (written by
 * PlatformSecurityPolicyController). When none has been saved yet, the D1 values apply
 * (D1 Part II §8.1 / §11.0 "Security", NF-07, NF-08, R2-12): passwords at least 8 characters,
 * lockout for 15 minutes after 5 wrong passwords, forced change every 90 days, two-step login
 * for the listed roles. The 30-minute idle timeout and 90-day backup retention are the values
 * this app already used before the policy could be saved.
 *
 * Two-step login (TPA-26): mfaRequiredForPrivileged is the Platform Owner's one switch for the
 * whole application. Off = nobody, in any tenant or on the platform, is asked for a code. It
 * stays ON when no policy is saved, the value is missing, or the row cannot be read.
 */
@Service
public class SecurityPolicyService {

    private static final Logger log = LoggerFactory.getLogger(SecurityPolicyService.class);

    public static final String SETTING_KEY_SECURITY_POLICY = "security.policy";

    public static final int PRIVILEGED_IDLE_TIMEOUT_MINUTES = 15;
    public static final int STANDARD_IDLE_TIMEOUT_MINUTES = 60;

    /** Resolves the idle timeout from the caller's active security role class. */
    public static int idleTimeoutMinutesForRoleCodes(java.util.Collection<String> roleCodes) {
        return com.edu360.api.auth.MfaRequirementService.requiresMfa(roleCodes)
                ? PRIVILEGED_IDLE_TIMEOUT_MINUTES
                : STANDARD_IDLE_TIMEOUT_MINUTES;
    }

    /** EDU 360 V4.1 defaults: 90-day password rotation and the 30-minute lockout floor. */
    public static final SecurityPolicy D1_DEFAULT = new SecurityPolicy(12, true, true, 5, 30, 30, true, 90, 90);

    /** The policy as stored. passwordRotationDays: forced change after that many days (R2-12). */
    public record SecurityPolicy(
            int minPasswordLength,
            boolean requireSpecialChar,
            boolean requireDigit,
            int maxFailedLogins,
            int lockoutMinutes,
            int idleSessionTimeoutMinutes,
            boolean mfaRequiredForPrivileged,
            int defaultBackupRetentionDays,
            Integer passwordRotationDays) {

        /** Rotation days; the tenant-wide policy cannot exceed the 90-day master limit. */
        public int rotationDays() {
            return passwordRotationDays == null || passwordRotationDays <= 0
                    ? D1_DEFAULT.passwordRotationDays() : passwordRotationDays;
        }
    }

    private final PlatformSettingValueRepository settingValueRepository;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public SecurityPolicyService(@Autowired(required = false) PlatformSettingValueRepository settingValueRepository) {
        this.settingValueRepository = settingValueRepository;
    }

    // The platform's security floors (D1). A saved policy may be stricter, never weaker. The SAME numbers are used to
    // validate a save and to read it back; before, the save accepted weaker values and the read silently raised them,
    // so a change reported as saved reverted on refresh.
    public static final int MIN_PASSWORD_LENGTH = 12;
    public static final int MIN_FAILED_LOGINS = 5;
    /** Same top limit the screen shows; the server enforces it too so the two can never disagree. */
    public static final int MAX_FAILED_LOGINS = 10;
    public static final int MIN_LOCKOUT_MINUTES = 30;
    public static final int MAX_ROTATION_DAYS = 90;

    /** The current policy; D1 defaults when none has been saved (or the row cannot be read). */
    public SecurityPolicy current() {
        if (settingValueRepository == null) {
            return D1_DEFAULT;
        }
        try {
            Optional<PlatformSettingValue> row = settingValueRepository
                    .findBySettingKeyAndStatus(SETTING_KEY_SECURITY_POLICY, "ACTIVE");
            if (row.isPresent()) {
                SecurityPolicy saved = objectMapper.readValue(row.get().getValue(), SecurityPolicy.class);
                // Read apart from the record: a missing boolean would become false and switch two-step off.
                boolean twoStep = objectMapper.readTree(row.get().getValue())
                        .path("mfaRequiredForPrivileged").asBoolean(true);
                return new SecurityPolicy(Math.max(MIN_PASSWORD_LENGTH, saved.minPasswordLength()), true, true,
                        Math.max(MIN_FAILED_LOGINS, saved.maxFailedLogins()), Math.max(MIN_LOCKOUT_MINUTES, saved.lockoutMinutes()),
                        saved.idleSessionTimeoutMinutes(), twoStep, saved.defaultBackupRetentionDays(),
                        Math.min(MAX_ROTATION_DAYS, saved.rotationDays()));
            }
        } catch (Exception ex) {
            log.warn("Could not read the saved security policy, using the D1 defaults: {}", ex.getMessage());
        }
        return D1_DEFAULT;
    }

    /** The application-wide two-step login switch, as saved on the platform Security screen. */
    public boolean twoStepLoginEnabled() {
        return current().mfaRequiredForPrivileged();
    }

    public String toJson(SecurityPolicy policy) {
        try {
            return objectMapper.writeValueAsString(policy);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not serialise the security policy", ex);
        }
    }
}
