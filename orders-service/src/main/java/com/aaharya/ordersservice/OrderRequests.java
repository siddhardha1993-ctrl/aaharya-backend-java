package com.aaharya.ordersservice;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

final class OrderRequests {
    record Item(@NotBlank String product,@Min(1) int quantity,String size,String color) {}
    record Address(String name,String phone,String line1,String city,String state,String pincode,String country) {}
    record Create(@NotEmpty List<@Valid Item> items,@NotBlank String deliveryAddress,String deliveryMethod,
        @NotBlank String customerPhone,@NotBlank String customerName,String couponCode,String paymentMethod,
        String customerState,String returnReason,@Valid Address billingAddress,@Valid Address shippingAddress) {}
    record Status(@NotBlank String status,String trackingNumber,String courierName) {}
    record Return(@NotBlank String returnReason) {}
}
