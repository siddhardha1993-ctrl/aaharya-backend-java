# Service boundaries

| Owner | Responsibilities and API families | Data | Dependencies |
|---|---|---|---|
| Identity | Auth, users, addresses, consent, vendor management | Users, credentials, addresses, seller profiles, consent | MSG91, Google |
| Catalog | Products, variants, stock, categories, brands, reviews, sitemap | Catalog and inventory | Identity for seller authorization, media |
| Shopping | Wishlist and coupons | Wishlist entries, coupons, redemptions | Identity, catalog as needed |
| Orders | Checkout, order history, tracking, returns, billing, order analytics | Orders, lines, status history, invoices, returns, saga state | Catalog, shopping, payments |
| Payments | Cashfree orders, verification, refunds, webhooks | Payment attempts, transactions, webhook inbox | Cashfree |
| Notifications | Push and WhatsApp delivery | Notification records, delivery attempts, device tokens | Firebase, WhatsApp |
| Support | Contact and support submissions | Tickets and contact records | Email/Zoho, AI adapter |
| AI assistance | Chat and virtual try-on orchestration | Try-on request jobs and retention settings | Existing Python AI service, catalog, Cloudflare R2 |
| Realtime | Socket.IO order status and seller new-order broadcasts | None; stateless event fan-out | Orders outbox via RabbitMQ |
| Media/platform | Uploads and app configuration | Object metadata and configuration | S3-compatible R2 |

The mapping is proposed; verify boundary decisions against source dependencies before implementation. Analytics initially belongs to orders for order reports; catalog reports use catalog-owned data or event projections. Cart state is primarily client-side; no separate cart service is proposed without an existing backend contract. Shipping status remains in orders/tracking; no independent carrier integration was identified. Media and configuration may be adapters in owning services if a standalone service is unnecessary.

Discovery, config and gateway are infrastructure services. Public routes remain mapped in API_MAPPING.md. Source files map to proposed owners in SOURCE_INVENTORY.md. No business service may query another service database.
