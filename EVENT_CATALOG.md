# Proposed event catalog

RabbitMQ topic exchange, durable queues and persistent messages. Each event has eventId, type, version, aggregateId, correlationId, causationId, occurredAt and payload. Use routing keys matching type. Publish via transactional outbox with publisher confirms and returns. Consumers acknowledge only after committing business changes and an inbox deduplication record.

| Event | Producer | Consumers |
|---|---|---|
| user.registered | Identity | Notifications when required |
| product.created | Catalog | Read projections when required |
| inventory.reserved | Catalog | Orders |
| inventory.reservation.failed | Catalog | Orders |
| inventory.released | Catalog | Orders |
| order.created | Orders | Workflow and projections |
| order.confirmed | Orders | Notifications, projections |
| order.cancelled | Orders | Notifications, projections |
| payment.completed | Payments | Orders |
| payment.failed | Payments | Orders |
| payment.refunded | Payments | Orders, billing |
| notification.requested | Business owner | Notifications |

These are proposed events, not existing public API contracts. Add product approval only if a matching business transition exists. Do not invent shipment events without a real shipping domain.

~~~mermaid
flowchart LR
 T[Local transaction] --> O[Outbox]
 O --> X[Topic exchange]
 X --> Q[Durable consumer queue]
 Q --> I[Inbox and business transaction]
 Q --> D[Retry queues then dead letter queue]
~~~

Use bounded delayed retries, configurable prefetch and concurrency, dead letter inspection and controlled replay. Delivery is at least once. Deduplicate by event ID and business operation ID; handle out of order messages using aggregate versions and state transitions. Do not include secrets or unnecessary personal data.
