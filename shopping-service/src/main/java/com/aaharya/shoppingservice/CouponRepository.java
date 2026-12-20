package com.aaharya.shoppingservice;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

interface CouponRepository extends JpaRepository<Coupon,String> {
    Optional<Coupon> findByCode(String code);
    @Lock(LockModeType.PESSIMISTIC_WRITE) Optional<Coupon> findLockedByCode(String code);
}
