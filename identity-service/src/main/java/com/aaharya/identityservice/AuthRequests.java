package com.aaharya.identityservice;

import jakarta.validation.constraints.*;

final class AuthRequests {
    enum Role { customer, admin, superadmin, seller }
    record Login(@NotBlank @Email String email, @NotNull String password) {}
    record Signup(@NotNull @Email String email, @NotNull @Size(min=6) String password,
                  @NotNull String name, Role role, String phone, String address) {}
    record SellerSignup(@NotNull @Email String email, @NotNull @Size(min=6) String password,
                        @NotNull String ownerName, @NotNull String storeName, @NotNull String phone) {}
    record SendOtp(@NotNull @Pattern(regexp="[6-9]\\d{9}", message="Phone must be a valid 10-digit Indian mobile number") String phone) {}
    record VerifyOtp(@NotNull @Pattern(regexp="[6-9]\\d{9}") String phone,
                     @NotNull @Pattern(regexp="\\d{6}") String otp, @Size(min=2) String name, String firebaseToken) {}
    record GoogleLogin(@NotNull @Size(min=20,max=4096) String idToken, Boolean sellerConsole,
                       @Size(max=320) String email, @Size(max=160) String name,
                       @Size(max=2048) String picture, @Size(max=255) String googleId,
                       @Size(max=4096) String accessToken) {}
}
