package com.aaharya.catalogservice;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity @Table(name="inventory_reservations")
class Reservation {
    @Id @Column(name="operation_id") String operationId;
    String state;
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition="jsonb",nullable=false) List<Map<String,Object>> items;
    Instant expiresAt;
    Instant createdAt;
}
