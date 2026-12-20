package com.aaharya.ordersservice;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

final class BillingRequests {
    private BillingRequests() {}
    record ReturnItem(@NotBlank String orderItemId, @Min(1) int quantity) {}
    record CreateReturn(@NotEmpty List<@Valid ReturnItem> items, @NotBlank @Size(min=3) String reason, String comments) {}
    record Review(String note) {}
    record Receive(@Pattern(regexp="good|damaged") String condition, String note) {}
}
