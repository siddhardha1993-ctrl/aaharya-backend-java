package com.aaharya.notificationsservice;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController
class NotificationController {
    private final NotificationService service;
    NotificationController(NotificationService service) { this.service=service; }
    record Token(String token) {}
    @PutMapping("/users/me/fcm-token")
    Map<String,Object> register(@AuthenticationPrincipal Jwt jwt,@RequestBody Token t) { return service.token(jwt.getSubject(),t.token(),false); }
    @PutMapping("/users/me/fcm-token/remove")
    Map<String,Object> remove(@AuthenticationPrincipal Jwt jwt,@RequestBody Token t) { return service.token(jwt.getSubject(),t.token(),true); }
    @GetMapping("/notifications/me")
    List<Map<String,Object>> list(@AuthenticationPrincipal Jwt jwt) { return service.list(jwt.getSubject()); }
    @GetMapping("/notifications/me/unread-count")
    Map<String,Object> count(@AuthenticationPrincipal Jwt jwt) { return service.count(jwt.getSubject()); }
    @PutMapping("/notifications/read-all")
    Map<String,Object> all(@AuthenticationPrincipal Jwt jwt) { return service.read(jwt.getSubject(),null); }
    @PutMapping("/notifications/{id}/read")
    Map<String,Object> read(@AuthenticationPrincipal Jwt jwt,@PathVariable String id) { return service.read(jwt.getSubject(),id); }
}
