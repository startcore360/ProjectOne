package com.edu360.api.files;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.edu360.api.platformops.TenantSystemActorProvisioner;
import com.edu360.api.rbac.ScopeType;
import com.edu360.api.tenant.Tenant;
import com.edu360.api.tenant.TenantContext;
import com.edu360.api.tenant.TenantRepository;
import com.edu360.api.tenant.TenantState;

/**
 * Rechecks pending file objects after the malware scanner becomes available.
 * A file remains unavailable until the scanner returns CLEAN; infected files are quarantined.
 */
@Component
public class PendingFileScanJob {
    private static final Logger log = LoggerFactory.getLogger(PendingFileScanJob.class);
    private static final int BATCH_SIZE = 50;

    private final TenantRepository tenants;
    private final JdbcTemplate jdbc;
    private final FileStorage storage;
    private final FileScanner scanner;
    private final TenantSystemActorProvisioner systemActors;

    public PendingFileScanJob(TenantRepository tenants, JdbcTemplate jdbc, FileStorage storage,
            FileScanner scanner, TenantSystemActorProvisioner systemActors) {
        this.tenants = tenants;
        this.jdbc = jdbc;
        this.storage = storage;
        this.scanner = scanner;
        this.systemActors = systemActors;
    }

    @Scheduled(fixedDelayString = "${files.scanner.pending-rescan-delay-ms:30000}")
    public void rescanPendingFiles() {
        int scanned = 0, cleaned = 0, quarantined = 0, pending = 0, failed = 0;
        for (Tenant tenant : tenants.findAllByOrderByTenantNameAsc()) {
            if (tenant.getState() != TenantState.ACTIVE && tenant.getState() != TenantState.TRIAL) continue;
            try {
                TenantContext.set(tenant.getTenantId(), tenant.getIsolationMode(), tenant.getDbConnectionRef(),
                        "ALL", Set.of(), "SYSTEM", ScopeType.TENANT);
                UUID systemActor = systemActors.ensureActive(tenant.getTenantId());
                List<PendingFile> files = jdbc.query("""
                        SELECT file_id, storage_key
                          FROM app.file_object
                         WHERE tenant_id=? AND scan_status='PENDING' AND status='ACTIVE'
                         ORDER BY created_at
                         LIMIT ?
                        """, (rs, row) -> new PendingFile(rs.getObject("file_id", UUID.class),
                                rs.getString("storage_key")), tenant.getTenantId(), BATCH_SIZE);
                for (PendingFile file : files) {
                    try {
                        FileScanner.ScanResult result = scanner.scan(storage.read(file.storageKey()));
                        scanned++;
                        if (result == FileScanner.ScanResult.PENDING) {
                            pending++;
                            continue;
                        }
                        String status = result == FileScanner.ScanResult.INFECTED ? "QUARANTINED" : "ACTIVE";
                        int changed = jdbc.update("""
                                UPDATE app.file_object
                                   SET scan_status=?, status=?, updated_by=?
                                 WHERE tenant_id=? AND file_id=? AND scan_status='PENDING'
                                """, result.name(), status, systemActor, tenant.getTenantId(), file.fileId());
                        if (changed == 1 && result == FileScanner.ScanResult.CLEAN) cleaned++;
                        if (changed == 1 && result == FileScanner.ScanResult.INFECTED) quarantined++;
                    } catch (RuntimeException ex) {
                        failed++;
                        log.warn("Pending file scan retry failed; file remains hidden until a CLEAN result.");
                    }
                }
            } catch (RuntimeException ex) {
                failed++;
                log.warn("Pending file scan batch could not be processed for an eligible tenant; contact Platform Operations.");
            } finally {
                TenantContext.clear();
            }
        }
        if (scanned > 0 || failed > 0) {
            log.info("Pending file scan pass: scanned={}, clean={}, quarantined={}, still_pending={}, failed={}",
                    scanned, cleaned, quarantined, pending, failed);
        }
    }

    private record PendingFile(UUID fileId, String storageKey) { }
}
