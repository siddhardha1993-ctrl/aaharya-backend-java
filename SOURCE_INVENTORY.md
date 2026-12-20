# Source inventory

Proposed owner labels are design decisions, not implemented services. Paths relative to `aaharya-backend`. Schema property lists are source declarations; embedded interfaces and decorators remain authoritative.

## Modules, services and gateways

| Source | Proposed owner |
|---|---|
| `src/address/address-phone-verification.service.ts` | identity |
| `src/address/address.module.ts` | identity |
| `src/address/address.service.ts` | identity |
| `src/address/dto/address-phone-otp.dto.ts` | identity |
| `src/address/dto/create-address.dto.ts` | identity |
| `src/address/dto/update-address.dto.ts` | identity |
| `src/analytics/analytics.module.ts` | orders + read models |
| `src/analytics/analytics.service.ts` | orders + read models |
| `src/app-config/app-config.module.ts` | platform-config |
| `src/app-config/app-config.service.ts` | platform-config |
| `src/app-config/dto/update-app-config.dto.ts` | platform-config |
| `src/app.module.ts` | gateway / platform |
| `src/auth/auth.module.ts` | identity |
| `src/auth/auth.service.ts` | identity |
| `src/auth/dto/auth-response.dto.ts` | identity |
| `src/auth/dto/google-login.dto.ts` | identity |
| `src/auth/dto/login.dto.ts` | identity |
| `src/auth/dto/otp.dto.ts` | identity |
| `src/auth/dto/seller-signup.dto.ts` | identity |
| `src/auth/dto/signup.dto.ts` | identity |
| `src/auth/dto/user-response.dto.ts` | identity |
| `src/billing/billing.module.ts` | orders |
| `src/billing/billing.service.ts` | orders |
| `src/billing/dto/return.dto.ts` | orders |
| `src/billing/pdf-generation.service.ts` | orders |
| `src/brands/brands.module.ts` | catalog |
| `src/brands/brands.service.ts` | catalog |
| `src/categories/categories.module.ts` | catalog |
| `src/categories/categories.service.ts` | catalog |
| `src/chatbot/chatbot.module.ts` | assistance |
| `src/chatbot/chatbot.service.ts` | assistance |
| `src/chatbot/dto/chatbot.dto.ts` | assistance |
| `src/consent/consent.module.ts` | identity |
| `src/consent/consent.service.ts` | identity |
| `src/consent/dto/record-consent.dto.ts` | identity |
| `src/contact/contact.module.ts` | support |
| `src/contact/contact.service.ts` | support |
| `src/contact/dto/contact.dto.ts` | support |
| `src/coupons/coupons.module.ts` | shopping |
| `src/coupons/coupons.service.ts` | shopping |
| `src/notifications/dto/register-fcm-token.dto.ts` | notifications |
| `src/notifications/firebase.service.ts` | notifications |
| `src/notifications/notifications.module.ts` | notifications |
| `src/notifications/notifications.service.ts` | notifications |
| `src/orders/dto/create-order.dto.ts` | orders |
| `src/orders/orders.gateway.ts` | orders |
| `src/orders/orders.module.ts` | orders |
| `src/orders/orders.service.ts` | orders |
| `src/payment/dto/create-payment-order.dto.ts` | payments |
| `src/payment/dto/update-payment-config.dto.ts` | payments |
| `src/payment/dto/verify-payment.dto.ts` | payments |
| `src/payment/payment.module.ts` | payments |
| `src/payment/payment.service.ts` | payments |
| `src/products/dto/product.dto.ts` | catalog |
| `src/products/products.module.ts` | catalog |
| `src/products/products.service.ts` | catalog |
| `src/reviews/dto/create-review.dto.ts` | catalog |
| `src/reviews/dto/update-review.dto.ts` | catalog |
| `src/reviews/reviews.module.ts` | catalog |
| `src/reviews/reviews.service.ts` | catalog |
| `src/seed/seed.module.ts` | operations only |
| `src/seed/seed.service.ts` | operations only |
| `src/sitemap/sitemap.module.ts` | catalog |
| `src/sitemap/sitemap.service.ts` | catalog |
| `src/support/support-ai.service.ts` | support |
| `src/support/support.dto.ts` | support |
| `src/support/support.module.ts` | support |
| `src/support/support.service.ts` | support |
| `src/tracking/tracking.gateway.ts` | gateway / platform |
| `src/tracking/tracking.module.ts` | gateway / platform |
| `src/upload/upload.module.ts` | media |
| `src/upload/upload.service.ts` | media |
| `src/vendor-management/dto/create-vendor.dto.ts` | identity |
| `src/vendor-management/dto/update-vendor.dto.ts` | identity |
| `src/vendor-management/vendor-management.module.ts` | identity |
| `src/vendor-management/vendor-management.service.ts` | identity |
| `src/virtual-try-on/virtual-try-on.module.ts` | assistance |
| `src/virtual-try-on/virtual-try-on.service.ts` | assistance |
| `src/wishlist/wishlist.module.ts` | shopping |
| `src/wishlist/wishlist.service.ts` | shopping |

## Mongoose schema classes

| Class | Source | Declared properties | Proposed owner |
|---|---|---|---|
| `AddressPhoneOtpSession` | `src/address/address-phone-otp-session.schema.ts` | `userId`, `phone`, `otpHash`, `expiresAt`, `attempts`, `lastSentAt`, `verifiedAt` | identity |
| `Address` | `src/address/address.schema.ts` | `userId`, `name`, `address`, `phone`, `phoneVerified`, `phoneVerifiedAt`, `pincode`, `locality`, `city`, `state`, `latitude`, `longitude`, `isDefault`, `createdAt`, `updatedAt`, `_id` | identity |
| `AppConfig` | `src/app-config/app-config.schema.ts` | `key`, `androidMinVersionCode`, `androidLatestVersionCode`, `androidLatestVersionName`, `forceUpdate`, `updateTitle`, `updateMessage`, `playStoreUrl` | platform-config |
| `OtpSession` | `src/auth/otp-session.schema.ts` | `phone`, `otpHash`, `expiresAt`, `attempts`, `lastSentAt`, `whatsAppMessageId`, `whatsAppDeliveryStatus`, `whatsAppStatusTimestamp`, `whatsAppFailureCode`, `whatsAppFailureTitle`, `whatsAppFailureDetails` | identity |
| `User` | `src/auth/user.schema.ts` | `email`, `password`, `name`, `role`, `phone`, `isPhoneVerified`, `otpHash`, `otpExpiresAt`, `otpAttempts`, `address`, `createdAt`, `updatedAt`, `permissions`, `isActive`, `mustChangePassword`, `googleId`, `picture`, `isGoogleUser`, `googleEmails`, `storeName`, `storeDescription`, `storeLogo`, `gstin`, `returnWindowDays`, `fcmTokens`, `_id` | identity |
| `CreditNote` | `src/billing/entities/credit-note.schema.ts` | `creditNoteNumber`, `creditNoteDate`, `order`, `invoice`, `returnRequest`, `refund`, `customer`, `originalInvoiceNumber`, `originalInvoiceDate`, `businessName`, `businessAddress`, `gstin`, `customerName`, `customerPhone`, `billingAddress`, `items`, `discountAmount`, `taxableAmount`, `tax`, `shippingRefund`, `creditAmount`, `reason` | orders |
| `Invoice` | `src/billing/entities/invoice.schema.ts` | `invoiceNumber`, `invoiceDate`, `order`, `customer`, `seller`, `businessName`, `businessAddress`, `gstin`, `sellerAddress`, `customerName`, `customerPhone`, `customerEmail`, `customerGstin`, `billingAddress`, `shippingAddress`, `billingAddressObj`, `shippingAddressObj`, `items`, `subtotal`, `discountAmount`, `couponCode`, `tax`, `cgst`, `sgst`, `igst`, `deliveryFee`, `grandTotal`, `paymentMethod`, `paymentId`, `isPaid`, `snapshot` | orders |
| `OrderStatusHistory` | `src/billing/entities/order-status-history.schema.ts` | `order`, `fromStatus`, `toStatus`, `actorId`, `note` | orders |
| `Refund` | `src/billing/entities/refund.schema.ts` | `refundNumber`, `order`, `returnRequest`, `invoice`, `originalPaymentId`, `amount`, `currency`, `status`, `method`, `idempotencyKey`, `details` | orders |
| `ReturnRequest` | `src/billing/entities/return-request.schema.ts` | `returnNumber`, `order`, `invoice`, `customer`, `seller`, `items`, `reason`, `comments`, `status`, `estimatedRefund`, `shippingRefund`, `isFullOrderReturn`, `requestedAt`, `approvedAt`, `rejectedAt`, `receivedAt`, `refundedAt`, `reviewedBy`, `reviewNote` | orders |
| `SequenceCounter` | `src/billing/entities/sequence-counter.schema.ts` | `key`, `seq` | orders |
| `Brand` | `src/brands/brands.schema.ts` | `name`, `slug`, `description`, `logo`, `isActive` | catalog |
| `Category` | `src/categories/categories.schema.ts` | `name`, `slug`, `description`, `image`, `sortOrder`, `isActive` | catalog |
| `SubCategory` | `src/categories/categories.schema.ts` | `name`, `slug`, `category`, `image`, `sortOrder`, `isActive` | catalog |
| `ConsentRecord` | `src/consent/consent.schema.ts` | `userId`, `clientId`, `policyVersion`, `accepted`, `acceptedAt`, `platform`, `userAgent`, `ipAddress` | identity |
| `Coupon` | `src/coupons/coupons.schema.ts` | `code`, `description`, `discountType`, `discountValue`, `minOrderValue`, `maxDiscount`, `usageLimit`, `usedCount`, `validFrom`, `validUntil`, `isActive` | shopping |
| `AppNotification` | `src/notifications/notification.schema.ts` | `user`, `title`, `body`, `type`, `orderId`, `productId`, `data`, `read` | notifications |
| `Order` | `src/orders/orders.schema.ts` | `customer`, `seller`, `items`, `subtotal`, `discountAmount`, `couponCode`, `deliveryFee`, `tax`, `cgst`, `sgst`, `igst`, `totalAmount`, `deliveryAddress`, `billingAddressObj`, `shippingAddressObj`, `deliveryMethod`, `customerName`, `customerPhone`, `status`, `paymentMethod`, `isPaid`, `stockDeducted`, `paymentId`, `cashfreeOrderId`, `cashfreeRefundId`, `cashfreeRefundStatus`, `vyaparOrderId`, `clientTxnId`, `paymentDate`, `paymentDetails`, `returnReason`, `trackingNumber`, `courierName`, `invoiceId`, `shippedAt`, `deliveredAt`, `cancelledAt`, `refundedAt` | orders |
| `PaymentSettings` | `src/payment/entities/payment-settings.schema.ts` | `name`, `codEnabled`, `onlinePaymentEnabled`, `codMinAmount`, `codMaxAmount`, `businessName`, `businessAddress`, `gstin`, `homeState`, `returnWindowDays` | payments |
| `Transaction` | `src/payment/entities/transaction.schema.ts` | `orderId`, `paymentId`, `idempotencyKey`, `clientTxnId`, `order`, `amount`, `currency`, `customer`, `customerName`, `customerPhone`, `customerEmail`, `status`, `paymentMethod`, `rawResponse` | payments |
| `Product` | `src/products/products.schema.ts` | `name`, `slug`, `description`, `category`, `subCategory`, `brand`, `price`, `salePrice`, `discount`, `images`, `sizes`, `colors`, `material`, `returnPolicyNote`, `stock`, `sku`, `rating`, `reviewCount`, `isFeatured`, `isNewArrival`, `isActive`, `approvalStatus`, `rejectionReason`, `approvedBy`, `approvedAt`, `approvalRequestedAt`, `seller`, `colourVariants`, `variants` | catalog |
| `Review` | `src/reviews/reviews.schema.ts` | `product`, `user`, `order`, `rating`, `title`, `comment`, `images`, `isVerifiedPurchase`, `helpfulCount` | catalog |
| `SupportTicket` | `src/support/support.schema.ts` | `ticketId`, `customer`, `order`, `product`, `category`, `subject`, `description`, `priority`, `status`, `resolutionType`, `aiResolved`, `aiConfidence`, `aiIntent`, `aiReason`, `team`, `assignee`, `attachments`, `messages`, `activity`, `resolvedAt`, `closedAt` | support |
| `SupportAttachment` | `src/support/support.schema.ts` | `ticket`, `owner`, `filename`, `contentType`, `size`, `data` | support |
| `VirtualTryOnSettings` | `src/virtual-try-on/virtual-try-on-settings.schema.ts` | `key`, `dailyLimit`, `imageRetentionHours` | assistance |
| `VirtualTryOnRequest` | `src/virtual-try-on/virtual-try-on.schema.ts` | `user`, `product`, `status`, `resultImageUrl`, `errorMessage`, `createdAt`, `updatedAt` | assistance |
| `Wishlist` | `src/wishlist/wishlist.schema.ts` | `user`, `items` | shopping |
