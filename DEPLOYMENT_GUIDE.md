# Deployment plan

The workspace provides a Java 21 Maven reactor, multi-stage Dockerfiles, Docker Compose runtime images, a Kustomize Kubernetes baseline, and Jenkins verification stages. Compose includes PostgreSQL, RabbitMQ, Redis, discovery, configuration, gateway, and business services. Package the reactor once before Compose builds its runtime images. Use health checks and readiness gates; provision databases and restricted users before Flyway runs.

Use environment templates without real credentials. Keep databases, queues, discovery and config private. Kubernetes uses Secrets or an external secret provider, ConfigMaps, resource limits, readiness/liveness probes and autoscaling where measured demand warrants it. Native service DNS and configuration can replace Eureka and Config Server when appropriate.

Jenkins should build with Java 21, run tests, scan dependencies and images, publish immutable images and deploy to staging before an approved production rollout. Observe API errors, latency, queue depth, dead letters, pool usage, JVM resources and payment failures. Configure alerts and dashboards without sensitive labels.

Route unmigrated paths to NestJS. The `realtime-service` speaks the existing Socket.IO protocol for WebSocket and polling clients; when `APP_ORDERS_ENABLED=true`, the gateway routes Socket.IO traffic to it and order outbox events feed its broadcasts through RabbitMQ. Validate staging connectivity and seller room behavior before enabling that flag in production. Deploying infrastructure does not authorize production cutover.
# Current implementation status

Dockerfiles and Compose definitions exist for the implemented services. Gateway routes use the Java services by default. Unmatched or unavailable paths return a gateway error; there is no NestJS fallback. The `apps` profile wires the core containers to the isolated Compose PostgreSQL service, RabbitMQ, Redis and Zipkin.

Docker Compose PostgreSQL is the project's database. Containers connect to `postgres:5432`; service processes started on the host connect through the published `localhost:55432` port. Do not configure the services to use the host-installed PostgreSQL on port `5432`.

The Kubernetes baseline is in [deploy/kubernetes](deploy/kubernetes); it includes 13 Java application Deployments and internal Services with probes, requests/limits, and Java routes enabled. Configure image registry references, externally managed PostgreSQL/RabbitMQ/Redis/Zipkin, secrets, ingress and TLS before applying it. Unmatched paths return 404 without proxying to NestJS. Jenkins currently runs Maven verification and the integration profile, then archives reports and JARs; image publishing and deployment stages are not configured. A Prometheus scrape-target template exists, but no Prometheus/Grafana deployment is configured. Production secret management, service mesh/TLS and cutover automation remain outstanding. Actuator health and metrics endpoints alone are not operational monitoring. API parity, backfill and rollback checks remain necessary before production deployment.

