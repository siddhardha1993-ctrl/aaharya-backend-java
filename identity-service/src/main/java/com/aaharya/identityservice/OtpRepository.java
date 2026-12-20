package com.aaharya.identityservice;

import org.springframework.data.jpa.repository.JpaRepository;

interface OtpRepository extends JpaRepository<OtpSession,String> {}
