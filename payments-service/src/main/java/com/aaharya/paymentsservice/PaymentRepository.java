package com.aaharya.paymentsservice;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

interface PaymentRepository extends JpaRepository<PaymentTransaction,String> {
    Optional<PaymentTransaction> findByGatewayId(String id);
    Optional<PaymentTransaction> findByRequestKey(String key);
    Optional<PaymentTransaction> findFirstByOrderIdOrderByCreatedAtDesc(String id);
    List<PaymentTransaction> findByCustomerPhoneOrderByCreatedAtDesc(String phone);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentTransaction p where p.gatewayId=:id") Optional<PaymentTransaction> locked(String id);
}
