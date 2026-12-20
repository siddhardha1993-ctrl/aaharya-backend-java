package com.aaharya.paymentsservice;

import jakarta.persistence.*;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity @Table(name="payment_transactions")
class PaymentTransaction {
    @Id String id;
    String gatewayId;
    String orderId;
    String customerId;
    String requestKey;
    BigDecimal amount;
    String currency;
    String status;
    String paymentId;
    String customerName;
    String customerPhone;
    String customerEmail;
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition="jsonb") Map<String,Object> rawResponse;
    Instant createdAt;
    Instant updatedAt;
    @Version long version;
    @PrePersist void create() { if (id==null) id=Ids.create(); createdAt=Instant.now(); updatedAt=createdAt; }
    @PreUpdate void update() { updatedAt=Instant.now(); }
}
