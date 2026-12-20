package com.aaharya.identityservice;

import jakarta.persistence.*;
import java.time.Instant;

@Entity @Table(name="otp_sessions")
class OtpSession {
    @Id String phone;
    String otpHash;
    Instant expiresAt;
    Instant lastSentAt;
    int attempts;
    String whatsappMessageId;
    String whatsappDeliveryStatus;
    Instant whatsappStatusTimestamp;
    String whatsappFailureCode;
    String whatsappFailureTitle;
    String whatsappFailureDetails;
}
