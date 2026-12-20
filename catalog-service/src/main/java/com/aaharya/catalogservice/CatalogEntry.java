package com.aaharya.catalogservice;

import jakarta.persistence.*;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity @Table(name="catalog_entries")
class CatalogEntry {
    @Id @Column(length=24) String id;
    @Column(nullable=false) String kind;
    String slug;
    @Column(nullable=false) String name;
    String categoryId;
    String subcategoryId;
    String brandId;
    String sellerId;
    BigDecimal price;
    int stock;
    BigDecimal rating = BigDecimal.ZERO;
    int reviewCount;
    BigDecimal discount = BigDecimal.ZERO;
    boolean active = true;
    boolean featured;
    boolean newArrival;
    String approval;
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition="jsonb",nullable=false)
    Map<String,Object> data = new LinkedHashMap<>();
    Instant createdAt;
    Instant updatedAt;
    @Version long version;
    @PrePersist void create() {
        if (id == null) id=Ids.create();
        if (createdAt == null) createdAt=Instant.now();
        updatedAt=Instant.now();
    }
    @PreUpdate void update() { updatedAt=Instant.now(); }
}
