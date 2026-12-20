# Migration analysis

## Current system

The NestJS application uses Mongoose and MongoDB, with modules composed in app.module.ts. Controllers expose REST routes; services access models directly and several domains depend on each other. The application also exposes Socket.IO gateways. See SOURCE_INVENTORY.md for source files and declared schema fields and API_MAPPING.md for controller routes.

Modules include auth, categories, brands, products, reviews, wishlist, coupons, orders, tracking, address, upload, notifications, virtual try-on, vendor management, analytics, contact, payment, sitemap, billing, chatbot, app config, consent, support and seed. Preserve the seed tooling as an explicit administrative operation, never a production startup task.

Global validation rejects unknown fields, throttling is configured at 100 requests per minute, and a global exception filter shapes errors. CORS, Helmet and raw request bodies are configured. The payment HTML endpoints are registered in main.ts outside ordinary controllers.

## Business behavior to retain

Checkout validates product availability, disallows multiple sellers in one order, uses sale price when present, validates coupons and rounds monetary totals. Current delivery fee and tax calculation are zero in the checkout path. COD and online payment have different order and stock transitions. Preserve these rules until an approved change.

Authentication includes JWT, bcrypt password hashes, Google sign-in and OTP through MSG91. Other integrations include Cashfree, Firebase messaging, WhatsApp, email, object storage and an existing Python AI service. Scheduled cleanup exists for virtual try-on. Existing frontend and mobile clients depend on route paths, response shapes and Socket.IO events.

## Risks

MongoDB documents contain nested arrays and references; relational conversion can change missing versus null fields, IDs, sorting and populated responses. Payment callbacks, inventory races and duplicated messages require explicit handling. Existing service dependencies form cycles. Socket.IO requires protocol compatibility. Security hardening and token changes can break clients. Production data and credentials must not be copied into source control.

## Rollout

1. Inventory routes, schemas, integrations and behavior; capture representative contracts.
2. Approve service boundaries and PostgreSQL ownership.
3. Build Java parent, gateway, discovery/config and local infrastructure.
4. Migrate identity and addresses, preserving tokens and password verification.
5. Migrate catalog, seller-facing catalog operations and inventory.
6. Migrate wishlist, coupons, orders, billing and payments.
7. Add reliable messaging, saga recovery and idempotency before enabling order writes.
8. Migrate notifications, support and AI adapters.
9. Complete monitoring, security and deployment.
10. Reconcile data and cut over routes incrementally with rollback gates.

No production write ownership changes before reconciliation and approval.
