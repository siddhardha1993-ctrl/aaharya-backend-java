# Mongo snapshot and backfill

The snapshot command only reads MongoDB. The backfill importer also reads MongoDB only and writes to the local PostgreSQL Compose service databases.

## Create a protected source snapshot

1. Confirm that the existing backend `.env` contains the correct `MONGODB_URI` locally. Do not paste it into chat or a command line.
2. In a terminal, load the existing backend environment and run the snapshot command:

```sh
cd /Users/sidd/Desktop/InventorySales/java-microservices
set -a
source ../aaharya-backend/.env
set +a
./infra/migration/export-mongodb-snapshot.sh
```

The tool creates a timestamped directory under `migration/snapshots`, restricts its permissions, and writes a SHA-256 checksum. Snapshot contents are ignored by Git. It writes the URI temporarily to a mode-600 config file (to avoid exposing credentials in the `mongodump` command arguments) and removes that file when it exits. Protect the archive as sensitive customer and business data. A URI scoped to one database cannot use `mongodump --oplog`; this database-level dump does not provide a replica-set-wide point-in-time guarantee. Pause writes during the snapshot and import if you need an exact cutover copy.

You can choose another secure local destination by passing it as the first argument:

```sh
./infra/migration/export-mongodb-snapshot.sh /secure/local/path/aaharya-snapshots
```

## Backfill and reconciliation

The importer reads the current `MONGODB_URI` directly; it does not restore or read the archive. The archive is a protected recovery copy. Because a database-scoped dump cannot use `--oplog`, it does not guarantee a replica-set-wide point in time. Pause source writes while snapshotting and importing if exact consistency is required.

With Docker Compose running, preview the mapping and then perform the import:

```sh
cd /Users/sidd/Desktop/InventorySales/java-microservices
node infra/migration/backfill-mongodb-to-compose.js --dry-run
node infra/migration/backfill-mongodb-to-compose.js --verify-only
node infra/migration/backfill-mongodb-to-compose.js
```

The importer loads the existing backend `.env` and this project's `.env` without printing credentials. It preserves Mongo ObjectIds as 24-character IDs, orders parent records before children, uses conflict-safe inserts, and checks destination table counts. Its dry-run reports quarantine counts grouped by service, collection, and reason without printing document contents or IDs. `--verify-only` compares source-derived expected counts with PostgreSQL table counts and runs the PostgreSQL queries inside read-only transactions; it writes no data. It never truncates or deletes target records. Rerunning it is safe for already imported IDs; it does not propagate deletions or edits to an existing target row.

The local import completed for 27 collections and 155 source documents. On 2026-12-17, the importer’s `--verify-only` mode matched source-derived expected row counts across all mapped tables in all nine service databases; the Mongo source and PostgreSQL were not changed. Two wishlists whose users are absent from the source `users` collection and three refunds whose order/return references are absent were retained in `shopping_db.migration_quarantine` and `orders_db.migration_quarantine` respectively. A read-only source and Compose reconciliation confirmed both wishlist user references remain missing and all three refunds lack both their order and return request. PostgreSQL contains two shopping and three orders quarantine rows. Correct the source references and rerun the importer to load them into their normal tables; do not synthesize account or financial parent records.

The target is split across service databases. The mapping in [DATABASE_MIGRATION.md](DATABASE_MIGRATION.md) and schemas under each service's `src/main/resources/db/migration` define the destination. No gateway route was switched and the NestJS backend remains the active API.

## PostgreSQL service database provisioning

Docker Compose initializes the service databases and roles using `infra/postgres/init.sh` and `DB_PASSWORD`. Host-installed PostgreSQL provisioning helpers are not used by the Compose workflow.
