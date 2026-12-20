# Proposed architecture

Java 21 and Maven multi-module project. Use Spring Boot and Spring Cloud with the official release train BOM. Proposed versions are Boot 4.1.2 and Cloud 2025.1.5; confirm artifact availability and dependency compatibility when scaffolding. See https://spring.io/projects/spring-cloud/ and https://spring.io/blog/2026/11/20/spring-cloud-2025-1-5-has-been-released/ .

~~~mermaid
flowchart TD
  C[Web and mobile clients] --> G[API Gateway]
  G --> L[Legacy NestJS during migration]
  G --> I[Identity]
  G --> K[Catalog]
  G --> S[Shopping]
  G --> O[Orders and billing]
  G --> P[Payments]
  G --> N[Notifications]
  G --> U[Support]
  G --> A[AI assistance]
  G --> M[Media and platform configuration]
  O --> K
  O --> S
  O --> P
  A --> AI[Existing Python AI]
  O <--> R[RabbitMQ]
  K <--> R
  P <--> R
  N <--> R
~~~

Gateway uses WebFlux, Eureka and load balancing. Business services use MVC, JPA and PostgreSQL. Config Server supplies nonsecret configuration; secrets come from deployment secret management. Redis supports gateway rate limiting and carefully scoped caches. OpenFeign clients handle bounded synchronous reads and commands with explicit timeouts and no automatic retries of unsafe writes. RabbitMQ handles asynchronous events.

Each business module follows domain/model, repository ports, events and exceptions; application/usecase, service, ports and DTOs; infrastructure/persistence, messaging, client, configuration and security; presentation/controller, request, response and exception. MapStruct maps persistence and API models. Controllers call use cases. No shared JPA entities.

Use Actuator, Micrometer, OpenTelemetry, Prometheus and Grafana. Deploy internal services on private networks. For Kubernetes, native DNS and ConfigMaps can replace Eureka and Config Server if that deployment choice is approved.
