package com.aaharya.identityservice;

import com.aaharya.security.ApiError;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/auth")
class AuthController {
    private final AuthService auth;
    AuthController(AuthService auth) { this.auth=auth; }
    @PostMapping("/login") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> login(@Valid @RequestBody AuthRequests.Login dto) { return auth.login(dto); }
    @PostMapping("/signup") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> signup(@Valid @RequestBody AuthRequests.Signup dto) { return auth.signup(dto,"customer"); }
    @PostMapping("/admin/signup") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> admin(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AuthRequests.Signup dto) {
        requireSuperadmin(jwt); return auth.signup(dto,"admin");
    }
    @PostMapping("/seller/signup") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> seller(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AuthRequests.SellerSignup dto) {
        requireSuperadmin(jwt); return auth.seller(dto);
    }
    private void requireSuperadmin(Jwt jwt) {
        if (!"superadmin".equals(jwt.getClaimAsString("role"))) throw ApiError.forbidden("Access denied");
    }
    @GetMapping("/profile")
    Map<String,Object> profile(@AuthenticationPrincipal Jwt jwt) { return auth.profile(jwt.getSubject()); }
    @PostMapping("/otp/send") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> send(@Valid @RequestBody AuthRequests.SendOtp dto) { return auth.sendOtp(dto); }
    @PostMapping("/otp/verify") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> verify(@Valid @RequestBody AuthRequests.VerifyOtp dto) { return auth.verifyOtp(dto); }
    @PostMapping("/google-login") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> google(@Valid @RequestBody AuthRequests.GoogleLogin dto) { return auth.google(dto); }
}
