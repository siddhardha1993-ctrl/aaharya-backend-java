# Order saga

Orders owns persisted workflow state and deadlines. The initial design must be checked against current COD and online behavior before activation.

~~~mermaid
sequenceDiagram
 participant C as Client
 participant O as Orders
 participant K as Catalog
 participant P as Payments
 participant N as Notifications
 C->>O: Place order with idempotency key
 O->>O: Persist pending order and outbox
 O->>K: Reserve stock
 K-->>O: Reservation result
 alt Online
 O->>P: Create payment session
 P-->>C: Payment session through order response
 P-->>O: Verified payment result
 else COD
 O->>O: Confirm according to COD rules
 end
 O->>O: Confirm order
 O-->>N: Order confirmed
~~~

Use durable commands and results, with reservation expiration and explicit commit/release operations. Check coupon redemption and restore it on compensation where appropriate. For failed or expired payment, release stock and cancel the order. If payment succeeds after cancellation, reconcile and refund according to the provider contract. Persist compensation attempts and escalate failures for manual intervention.

Verify Cashfree signatures against the raw body and timestamp, deduplicate callbacks and validate amount, currency and order identity. Never treat a client redirect as proof of payment. No confirmation notification before the confirmed state. Recover incomplete sagas after restart; do not retry payment creation blindly.
