# Validation strategy

After implementation, compile and test each module before proceeding. Use JUnit 5, Mockito and Testcontainers for PostgreSQL and RabbitMQ. Cover use cases, validation, authorization, ownership, repository constraints, Feign timeouts and error mapping.

Capture sanitized legacy responses and compare status, headers, JSON fields, null behavior, error formats, pagination and authentication against Java endpoints. Include payment HTML and Socket.IO compatibility. Exercise existing web and mobile clients in staging.

Test simultaneous stock reservations, repeated idempotency keys, duplicate and out-of-order events, duplicate payment webhooks, expired reservations, refunds, service outages and saga recovery. Verify dead letter handling and replay. Reconcile data counts, money totals, historical records and references before cutover.

Do not declare migration complete until critical workflows pass and rollback has been demonstrated.
