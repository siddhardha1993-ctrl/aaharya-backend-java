# Aaharya Java services

This is the approved Java 21 / Spring Boot migration workspace for `aaharya-backend`. It is a separate project. The NestJS backend remains intact and remains the live API until a staged cutover is explicitly performed.

## PostgreSQL connection

Docker Compose is the PostgreSQL instance used by this project. Containers connect to `postgres:5432`; services started directly on your Mac connect to `localhost:55432`. Compose creates the service databases and roles from `DB_PASSWORD` when its database volume is initialized. The host-installed PostgreSQL on port `5432` is not used.

The Compose PostgreSQL port is a database connection, not a browser page. Connect with pgAdmin or DBeaver using host `localhost`, port `55432`, database `postgres`, user `postgres`, and `POSTGRES_PASSWORD` from `.env`. Use `catalog_db`, `orders_db`, or another service database to inspect its tables.

## Build and test

```sh
mvn -B -ntp package -DskipTests
mvn -B -ntp -Pintegration verify
```

The integration profile requires Docker for PostgreSQL Testcontainers. The local infrastructure can be started with `docker compose up -d --wait postgres rabbitmq redis`.

## Run the local infrastructure

```sh
docker compose up -d --wait postgres rabbitmq redis
```

To build and start application containers, set the application secrets and enable the `apps` profile. Gateway routes use the Java services by default. Requests that have no Java route return 404; the gateway does not proxy to the NestJS backend.

The Compose runtime images use the existing module Dockerfiles `Dockerfile.runtime`, so package the Java applications once before building/starting the profile:

```sh
mvn -B -ntp clean package -DskipTests
docker compose --profile apps up -d --build
```

Check whether the containers are ready and inspect the gateway/discovery health endpoints:

```sh
docker compose --profile apps ps
curl -i http://localhost:8080/actuator/health
curl -i http://localhost:8761/actuator/health
```

If a service is not healthy, inspect only that service's recent startup output with `docker compose logs --tail=100 <service-name>`. Keep all `APP_*_ENABLED` route flags false until the corresponding service passes staging API and data checks.

The original multi-stage `Dockerfile` in each service directory remains available for independent image builds.

## Environment and integrations

Keep passwords, JWT signing keys, internal service tokens, Cashfree credentials, Google/Firebase credentials, MSG91, Zoho and R2 credentials in the local environment or a managed secret store. Never commit `.env`. Optional external providers remain inactive when their credentials are empty. Follow [DEPLOYMENT_GUIDE.md](DEPLOYMENT_GUIDE.md) for the current service layout and limitations.

The Python AI service remains a separate existing component. The Java assistance service uses the unchanged `CHATBOT_AI_SERVICE_URL`, `CHATBOT_SERVICE_TOKEN`, `CHATBOT_AI_TIMEOUT_MS`, `VIRTUAL_TRY_ON_SERVICE_URL`, and `VIRTUAL_TRY_ON_TIMEOUT_MS` settings. When the AI service runs on the host and Java runs in Docker, set its URL to `http://host.docker.internal:8000`; for host-run Java use `http://localhost:8000`. Virtual try-on result images use the existing Cloudflare R2 variables. Compose supplies the assistance database connection; the assistance gateway route remains disabled until staging verification.

## Migration documents

- [Analysis](MIGRATION_ANALYSIS.md)
- [Architecture](ARCHITECTURE.md)
- [Service boundaries](SERVICE_BOUNDARIES.md)
- [API mapping](API_MAPPING.md)
- [Source and schema inventory](SOURCE_INVENTORY.md)
- [Database migration](DATABASE_MIGRATION.md)
- [Mongo snapshot and backfill status](MONGO_SNAPSHOT_AND_BACKFILL.md)
- [Events](EVENT_CATALOG.md)
- [Sagas](SAGA_WORKFLOWS.md)
- [Security](SECURITY_ARCHITECTURE.md)
- [Deployment](DEPLOYMENT_GUIDE.md)
- [Kubernetes baseline](deploy/kubernetes/README.md)
- [Testing](TESTING_STRATEGY.md)
- [Progress](MIGRATION_PROGRESS.md)
