# PostgreSQL migration

## Ownership

~~~mermaid
flowchart LR
 I[Identity] --> ID[(identity_db)]
 C[Catalog] --> CD[(catalog_db)]
 S[Shopping] --> SD[(shopping_db)]
 O[Orders] --> OD[(orders_db)]
 P[Payments] --> PD[(payments_db)]
 N[Notifications] --> ND[(notifications_db)]
 U[Support] --> UD[(support_db)]
 A[AI assistance] --> AD[(assistance_db)]
 M[Media/config] --> MD[(platform_db)]
~~~

Separate databases and least-privilege credentials may share one PostgreSQL server initially. Each service owns its Flyway migrations. References across services are IDs without cross-database foreign keys. Use local foreign keys where appropriate. Do not access another service database directly.

## Mapping

Retain MongoDB ObjectId values as 24-character string primary keys; do not replace public IDs with generated UUIDs. Preserve nested ordering with position columns in child tables. Use JSONB only for genuinely flexible fields and retain API serialization shapes. Map money to numeric with explicit scale and Java BigDecimal; derive precision from actual values. Store instants as timestamptz and preserve UTC serialization. Preserve missing versus null behavior where clients depend on it. Review unique indexes, optional values, enums and legacy duplicates before constraints are enabled.

Catalog owns product variants and stock; reserve with conditional SQL updates or row locks in a local transaction. Use version columns for optimistic locking. Orders preserve historical product, price, address and tax snapshots. Use unique idempotency keys scoped to actor and operation. Outbox and inbox tables belong to each participating database.

## Migration procedure

1. Take an authorized backup or snapshot; keep MongoDB untouched.
2. Create isolated PostgreSQL databases and Flyway schemas. The local Compose databases now have the service Flyway schemas.
3. Export from a consistent snapshot or capture changes from a supported change stream. The current importer preserves IDs, timestamps and historical records. Its database-scoped Mongo dump is not a replica-set point-in-time snapshot; pause writes during snapshot/import when exact cutover consistency is required.
4. Load parents then children; quarantine invalid records with reasons. Reconcile counts, totals, references, stock, order states and payment records. Sample API responses.
5. Establish a short write freeze or verified change capture for each cutover domain. Drain changes, reconcile again and switch the gateway route and sole writer together.
6. Roll back routes only while the legacy store is current. Once PostgreSQL accepts writes, reverse replication or a controlled export/replay and reconciliation is required before rollback. Stop cutover if this path is unproven.

Never truncate, delete or overwrite the existing database. A read-only snapshot and conflict-safe import have been run against the local Compose PostgreSQL instance. Five records with unresolved source references were retained in per-service `migration_quarantine` tables. This local copy is not a production cutover; route migration, write freeze/change capture and rollback rehearsal remain required.
