package com.aaharya.identityservice;

import com.aaharya.security.ApiError;
import com.aaharya.security.ServiceToken;
import java.util.Map;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/internal/identity")
class InternalIdentityController {
    private final UserRepository users;
    private final org.springframework.jdbc.core.JdbcTemplate db;
    private final String token;
    InternalIdentityController(UserRepository users, org.springframework.jdbc.core.JdbcTemplate db,@Value("${app.service-token}") String token) {
        this.users=users; this.db=db; this.token=token;
    }
    @GetMapping("/analytics/users")
    java.util.List<Map<String,Object>> analyticsUsers(@RequestHeader(value="X-Service-Token",required=false) String supplied,
        @RequestParam Instant from,@RequestParam Instant to) {
        ServiceToken.require(token,supplied);
        return db.queryForList("select created_at as \"createdAt\" from users where created_at>=? and created_at<=?",from,to);
    }
    @GetMapping("/users/{id}/authorization")
    Map<String,Object> authorization(@RequestHeader(value="X-Service-Token",required=false) String supplied, @PathVariable String id) {
        ServiceToken.require(token,supplied);
        User u=users.findById(id).orElseThrow(() -> ApiError.unauthorized("User not found"));
        return Map.of("id",u.id,"role",u.role,"active",u.isActive,"permissions",u.permissions,"name",u.name);
    }
    @GetMapping("/users/{id}/exists")
    Map<String,Object> exists(@RequestHeader(value="X-Service-Token",required=false) String supplied, @PathVariable String id) {
        ServiceToken.require(token,supplied);
        return Map.of("exists",users.existsById(id));
    }
    @GetMapping("/users/{id}/seller")
    Map<String,Object> seller(@RequestHeader(value="X-Service-Token",required=false) String supplied, @PathVariable String id) {
        ServiceToken.require(token,supplied);
        User u=users.findById(id).orElseThrow(() -> ApiError.unauthorized("User not found"));
        return AuthService.fields("_id",u.id,"name",u.name,"role",u.role,"address",u.address,"gstin",u.gstin,
            "returnWindowDays",u.returnWindowDays,"storeName",u.storeName,"storeDescription",u.storeDescription,"storeLogo",u.storeLogo);
    }
    @GetMapping("/support-team")
    java.util.List<Map<String,Object>> team(@RequestHeader(value="X-Service-Token",required=false) String supplied) {
        ServiceToken.require(token,supplied);
        return users.findAll().stream().filter(u -> u.isActive && java.util.Set.of("admin","superadmin").contains(u.role))
            .map(u -> AuthService.fields("id",u.id,"name",u.name,"email",u.email)).toList();
    }
}
