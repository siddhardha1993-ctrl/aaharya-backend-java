package com.aaharya.assistanceservice;

import java.io.IOException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/virtual-try-on")
class VirtualTryOnController {
    private final VirtualTryOnService service;
    VirtualTryOnController(VirtualTryOnService service) { this.service=service; }

    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> create(@RequestPart("file") MultipartFile file,
        @RequestParam("productId") String productId,
        @RequestParam(value="variantId",required=false) String variantId,
        @AuthenticationPrincipal Jwt jwt) throws IOException {
        return service.create(jwt,productId,file,variantId);
    }

    @GetMapping
    java.util.List<Map<String,Object>> completed(@AuthenticationPrincipal Jwt jwt,
        @RequestParam(value="productId",required=false) String productId) {
        return service.completed(jwt,productId);
    }

    @GetMapping("/latest/{productId}")
    Map<String,Object> latest(@PathVariable String productId,@AuthenticationPrincipal Jwt jwt) {
        return service.latest(productId,jwt);
    }

    @PostMapping("/{id}/cancel")
    Map<String,Object> cancel(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) {
        return service.cancel(id,jwt);
    }

    @DeleteMapping("/{id}")
    Map<String,Object> delete(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) {
        service.delete(id,jwt); return Map.of("deleted",true);
    }

    @GetMapping("/settings")
    Map<String,Object> settings(@AuthenticationPrincipal Jwt jwt) {
        requireAdmin(jwt,false); return service.settings();
    }

    @PostMapping("/settings")
    Map<String,Object> setDailyLimit(@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) {
        requireAdmin(jwt,false); return service.setDailyLimit(body.get("dailyLimit"));
    }

    @PostMapping("/settings/image-retention")
    Map<String,Object> setRetention(@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) {
        requireAdmin(jwt,true); return service.setRetention(body.get("imageRetentionHours"));
    }

    @GetMapping("/settings/retention")
    Map<String,Object> retention() { return service.retention(); }

    @GetMapping("/{id}")
    Map<String,Object> find(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.findOne(id,jwt); }

    private static void requireAdmin(Jwt jwt,boolean superadminOnly) {
        String role=jwt==null?"":jwt.getClaimAsString("role");
        if (superadminOnly? !"superadmin".equals(role) : !java.util.Set.of("admin","superadmin").contains(role))
            throw com.aaharya.security.ApiError.forbidden("Access denied");
    }
}
