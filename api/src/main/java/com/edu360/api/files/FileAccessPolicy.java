package com.edu360.api.files;

import java.util.UUID;

import com.edu360.api.config.TenantPrincipal;

/**
 * Record ownership is deliberately a separate authorization boundary. A later domain module
 * registers a policy once its file-to-record relationship exists; the default denies access.
 */
public interface FileAccessPolicy {
    boolean canAccess(FileObject file, TenantPrincipal principal);

    /** UD-54: true when the file is the medical paper of a student leave; every view of it is recorded. */
    default boolean isStudentLeavePaper(FileObject file) { return false; }

    boolean canAttach(FileObject file, TenantPrincipal principal, String recordType, UUID recordId);
}
