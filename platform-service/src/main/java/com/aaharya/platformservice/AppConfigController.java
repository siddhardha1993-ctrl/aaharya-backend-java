package com.aaharya.platformservice;

import com.aaharya.security.ApiError;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/app-config")
class AppConfigController {
    private final AppConfigService service;
    AppConfigController(AppConfigService service) { this.service = service; }

    @GetMapping("/android-version")
    Map<String,Object> getAndroidVersion() {
        return service.getAndroidVersion();
    }

    @PatchMapping("/android-version")
    Map<String,Object> updateAndroidVersion(@Valid @RequestBody UpdateAppConfig request,
                                           @AuthenticationPrincipal Jwt jwt) {
        String role = jwt == null ? null : jwt.getClaimAsString("role");
        if (!"admin".equals(role) && !"superadmin".equals(role))
            throw ApiError.forbidden("Access denied");
        return service.updateAndroidVersion(request);
    }
}
