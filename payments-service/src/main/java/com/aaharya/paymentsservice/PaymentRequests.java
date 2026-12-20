package com.aaharya.paymentsservice;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

final class PaymentRequests {
    record Create(String orderId,@NotNull @Positive BigDecimal amount,String customerName,String customerPhone,String customerEmail,String productInfo) {}
    record Verify(String cashfree_order_id,String order_id,String vyapar_order_id,String client_txn_id,String orderId) {}
}
