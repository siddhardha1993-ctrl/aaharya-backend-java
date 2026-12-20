package com.aaharya.catalogservice;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface ReservationRepository extends JpaRepository<Reservation,String> {
    List<Reservation> findByStateAndExpiresAtBefore(String state, Instant time);
}
