package com.aaharya.shoppingservice;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity @Table(name="coupons")
class Coupon {
    @Id String id;
    String code;
    String description;
    String discountType;
    BigDecimal discountValue;
    BigDecimal minOrderValue=BigDecimal.ZERO;
    BigDecimal maxDiscount;
    int usageLimit=1;
    int usedCount;
    Instant validFrom;
    Instant validUntil;
    boolean active=true;
    Instant createdAt;
    Instant updatedAt;
    @Version long version;
    @PrePersist void create() {
        if (id==null) id=Ids.create();
        createdAt=Instant.now(); updatedAt=createdAt;
    }
    @PreUpdate void update() { updatedAt=Instant.now(); }
}
