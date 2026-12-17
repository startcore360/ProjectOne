package com.edu360.api.tenant;

import com.edu360.api.exception.InvalidCredentialsException;

/**
 * The sign-in address belongs to a real school whose account is SUSPENDED. Still a refused
 * sign-in (so every existing InvalidCredentialsException catch keeps working), but answered
 * with its own code (GlobalExceptionHandler: 403 TENANT_SUSPENDED) so the login screen can say
 * plainly "This school is suspended" instead of "Unknown sign-in address".
 */
public class TenantSuspendedException extends InvalidCredentialsException {

    public static final String CODE = "TENANT_SUSPENDED";
    public static final String MESSAGE =
            "This school is suspended. Sign-in is turned off until it is restored. Contact your school office for help.";

    public TenantSuspendedException() {
        super(MESSAGE);
    }
}
