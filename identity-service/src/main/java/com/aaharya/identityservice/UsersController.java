package com.aaharya.identityservice;

import com.aaharya.security.ApiError;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
class UsersController {
    private final UserRepository users;
    UsersController(UserRepository users) { this.users=users; }
    @GetMapping("/users")
    List<Map<String,Object>> users(@RequestParam(required=false) String role,@AuthenticationPrincipal Jwt jwt) {
        if (!Set.of("admin","superadmin").contains(Objects.toString(jwt.getClaimAsString("role"),""))) throw ApiError.forbidden("Access denied");
        return users.findAll().stream().filter(u -> role==null || role.equals(u.role)).map(u -> {
            var m=AuthService.fields("_id",u.id,"email",u.email,"name",u.name,"phone",u.phone,"role",u.role,
                "isPhoneVerified",u.isPhoneVerified,"address",u.address,"createdAt",u.createdAt,"updatedAt",u.updatedAt,
                "permissions",u.permissions,"isActive",u.isActive,"mustChangePassword",u.mustChangePassword,
                "googleId",u.googleId,"picture",u.picture,"isGoogleUser",u.isGoogleUser,"googleEmails",u.googleEmails,
                "storeName",u.storeName,"storeDescription",u.storeDescription,"storeLogo",u.storeLogo,
                "gstin",u.gstin,"returnWindowDays",u.returnWindowDays);
            return m;
        }).toList();
    }
}
