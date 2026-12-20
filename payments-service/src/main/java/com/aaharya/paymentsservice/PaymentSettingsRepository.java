package com.aaharya.paymentsservice;

import org.springframework.data.jpa.repository.JpaRepository;

interface PaymentSettingsRepository extends JpaRepository<PaymentSettings,Integer> {}
