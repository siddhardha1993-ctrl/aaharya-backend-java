package com.aaharya.ordersservice;

import jakarta.persistence.*;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity(name="PurchaseOrder") @Table(name="orders")
class Order {
    @Id String id;
    String customerId;
    String sellerId;
    String status;
    String sagaState;
    String requestKey;
    String requestHash;
    BigDecimal totalAmount;
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition="jsonb") Map<String,Object> data=new LinkedHashMap<>();
    Instant createdAt;
    Instant updatedAt;
    @Version long version;
    @PrePersist void create() {
        if (id==null) id=Ids.create();
        if (createdAt==null) createdAt=Instant.now();
        updatedAt=Instant.now();
    }
    @PreUpdate void update() { updatedAt=Instant.now(); }
}
