# Kubernetes baseline

This Kustomize base defines the 13 Java application Deployments and internal Services, health probes, resource bounds, and the feature flags that keep all replacement API routes disabled. It does not create or alter a cluster, database, queue, cache, secrets, ingress, or DNS records.

## Before applying

1. Build each image from the project root with its existing Dockerfile and tag it as `aaharya/<service>:0.1.0`, or change each image to the registry path your cluster can pull. Load/push the images before deploying.
2. Provision PostgreSQL with the nine databases and existing service roles, RabbitMQ, and Redis. Make those services resolvable in this namespace as `postgres`, `rabbitmq`, and `redis`, or edit `runtime-config.json` and the service database URLs in each deployment JSON to use your actual internal service names.
3. Gateway feature routes are enabled in `runtime-config.json` and use only Java services. Paths with no Java route return 404.
4. Create the `aaharya-secrets` Secret in namespace `aaharya` with the existing environment variable names from `.env` or your secret manager. Required keys include `JWT_SECRET`, `SERVICE_TOKEN`, and `DB_PASSWORD`. The orders, payments, and realtime Deployments map `DB_PASSWORD` to the existing `RABBITMQ_PASSWORD` setting, matching Compose. Add optional integration keys only when configured, preserving the names in `.env.example`. Do not commit secret values. For a local `.env` file, the command is:

   ```sh
   kubectl -n aaharya create secret generic aaharya-secrets --from-env-file=.env
   ```

   The gateway reads `APP_*_ENABLED` route flags from `aaharya-runtime`. No NestJS URL is configured in the Java gateway.
5. Configure an Ingress or external load balancer for `api-gateway:8080` and `realtime-service:8092`, including TLS and Socket.IO/WebSocket forwarding as needed.

Apply only after the cluster dependencies and image references are ready:

```sh
kubectl apply -k deploy/kubernetes
kubectl -n aaharya get deployments,services
```

The Compose deployment remains the local development setup. This baseline is not a production cutover and does not enable gateway replacement routes.
