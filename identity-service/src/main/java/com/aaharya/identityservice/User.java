package com.aaharya.identityservice;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity @Table(name="users")
public class User {
    @Id @Column(length=24) String id;
    @Column(length=320) String email;
    String password;
    @Column(nullable=false) String name;
    @Column(nullable=false) String role;
    String phone;
    boolean isPhoneVerified;
    boolean isActive = true;
    boolean mustChangePassword;
    String googleId;
    String picture;
    boolean isGoogleUser;
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition="jsonb") List<String> googleEmails = new ArrayList<>();
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition="jsonb") List<String> permissions = new ArrayList<>();
    String address;
    String storeName;
    String storeDescription;
    String storeLogo;
    String gstin;
    Integer returnWindowDays;
    @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition="jsonb") List<String> fcmTokens = new ArrayList<>();
    @Column(nullable=false) Instant createdAt;
    @Column(nullable=false) Instant updatedAt;
    @PrePersist void insert() {
        if (id == null) id = Ids.create();
        if (createdAt == null) createdAt = Instant.now();
        updatedAt = Instant.now();
    }
    @PreUpdate void update() { updatedAt = Instant.now(); }
}
