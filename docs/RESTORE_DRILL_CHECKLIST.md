# C12 Restore Drill Checklist

**This checklist is written, not run.** Use an isolated restore environment. Never restore over a production database or the live file-storage root.

## Before the drill

- [ ] Database owner, storage owner, Security and incident commander approve the window.
- [ ] Confirm the backup timestamp and that the database and file archives have valid SHA-256 manifests.
- [ ] Confirm the database backup includes the required WAL/PITR chain and archive is continuous through the target point.
- [ ] Confirm the required encryption keys/secrets are available through the approved secrets manager.
- [ ] Provision a throwaway PostgreSQL instance and an empty file-storage directory with no production network route.
- [ ] Record the chosen recovery point and the expected data-loss window.

## Database restore

- [ ] Restore the custom-format dump into a new database whose name starts with `edu360_restore_drill_` using `scripts/backup/restore_postgres_drill.sh`; set `RESTORE_DRILL_APPROVED=YES` only after change approval.
- [ ] If a point-in-time target is being tested, restore the physical base backup and replay WAL to the target timestamp using the DBA-owned PostgreSQL recovery configuration. A logical `pg_dump` alone does not prove PITR.
- [ ] Verify application schema/table counts, migration version, tenant registry, critical constraints and indexes.
- [ ] Verify the restore does not expose another tenant's data under tenant-scoped access.
- [ ] Run read-only application smoke checks against the throwaway database.

## File storage restore

- [ ] Verify archive checksum before extraction.
- [ ] Extract into an empty throwaway directory, preserving the metadata supported by the selected filesystem. The current file backup script stores a tar archive and checksum; the restore extraction must be performed manually into the approved throwaway directory until the storage owner approves a dedicated restore automation.
- [ ] Compare object count, total bytes and a sample of content hashes against backup metadata.
- [ ] Confirm private files remain private and PENDING/INFECTED files are not made downloadable.
- [ ] Confirm the application can read a synthetic CLEAN test object only.

## Recovery measurements and sign-off

- [ ] Record backup timestamp, recovery target, restore start/end, database readiness time and file-storage readiness time.
- [ ] Record measured RPO and RTO; target RPO is 15 minutes and target RTO is 4 hours unless the approved tenant contract states otherwise.
- [ ] Record failed checks, remediation owner, due date and evidence location.
- [ ] Obtain Database Owner, Storage Owner, Security and Product Owner sign-off.
- [ ] Delete throwaway data only after evidence is retained and the drill owner approves cleanup.

## OPEN

- Production backup destination, encryption, immutability, cross-region copy, WAL archive configuration, retention, restore credentials, monitoring and on-call owner require hosting/database owner decisions.
