package com.aaharya.ordersservice;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;

interface OrderRepository extends JpaRepository<Order,String> {
    Optional<Order> findByCustomerIdAndRequestKey(String customer,String key);
    List<Order> findByCustomerIdOrderByCreatedAtDesc(String customer);
    List<Order> findBySellerIdOrderByCreatedAtDesc(String seller);
    List<Order> findBySagaStateIn(List<String> states);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from PurchaseOrder o where o.id=:id") Optional<Order> locked(String id);
}
