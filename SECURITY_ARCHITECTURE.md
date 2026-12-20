# Security

Validate JWT signatures and claims at the gateway and independently in each service. Preserve existing token claims and bcrypt hash compatibility. Enforce role, permission and resource ownership in the service, including seller access to orders. Store secrets outside source control. Use parameterized JPA queries and input validation.

Existing tokens use a seven day lifetime; refresh tokens are not confirmed in the current API. Introduce refresh only as an additive, approved contract. Preserve existing login and Google/OTP flows, including expiration and attempt limits. Use separate service credentials with restricted audiences and permissions for internal calls.

Validate payment webhook signatures on raw request bytes and check replay windows and duplicates. Protect upload types and sizes. Mask tokens, OTPs, payment data and personal information in logs. Restrict management endpoints and internal service access. Audit privileged changes.

Review production mock authentication settings, rotate any exposed credentials and disable mock access before production. Existing socket authorization and some payment endpoints require careful compatibility review before tightening. Never expose secrets from existing configuration in migration documents.
