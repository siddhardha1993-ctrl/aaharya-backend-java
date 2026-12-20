package com.aaharya.supportservice;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
@RestController @RequestMapping("/support")
class SupportController {
    private final SupportService service;
    SupportController(SupportService service) { this.service=service; }
    @PostMapping("/tickets") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> create(@RequestBody SupportService.Create c,@AuthenticationPrincipal Jwt jwt) { return service.create(c,jwt); }
    @GetMapping("/tickets")
    List<Map<String,Object>> mine(@AuthenticationPrincipal Jwt jwt) { return service.mine(jwt); }
    @GetMapping("/tickets/{id}")
    Map<String,Object> get(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.get(id,jwt,false); }
    @PostMapping("/tickets/{id}/resolution")
    Map<String,Object> resolution(@PathVariable String id,@RequestBody SupportService.Resolution input,@AuthenticationPrincipal Jwt jwt) { return service.resolution(id,input,jwt); }
    @PostMapping("/tickets/{id}/messages")
    Map<String,Object> message(@PathVariable String id,@RequestBody SupportService.Reply input,@AuthenticationPrincipal Jwt jwt) { return service.message(id,input,jwt,false); }
    @PostMapping("/tickets/{id}/attachments")
    Map<String,Object> upload(@PathVariable String id,@RequestParam("files") MultipartFile[] files,@AuthenticationPrincipal Jwt jwt) { return service.upload(id,jwt,files); }
    @GetMapping("/tickets/{id}/attachments/{attachment}")
    ResponseEntity<byte[]> attachment(@PathVariable String id,@PathVariable String attachment,@AuthenticationPrincipal Jwt jwt) {
        var r=service.attachment(id,attachment,jwt);
        byte[] data=(byte[])r.get("data");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(r.get("content_type").toString()))
            .contentLength(data.length)
            .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(r.get("filename").toString()).build().toString())
            .header("X-Content-Type-Options","nosniff").cacheControl(CacheControl.noStore()).body(data);
    }
    @GetMapping("/admin/dashboard")
    Map<String,Object> dashboard(@AuthenticationPrincipal Jwt jwt) { return service.dashboard(jwt); }
    @GetMapping("/admin/team")
    List<Map<String,Object>> team(@AuthenticationPrincipal Jwt jwt) { SupportService.requireAdmin(jwt); return serviceTeam(); }
    private List<Map<String,Object>> serviceTeam() { return service.team(); }
    @GetMapping("/admin/tickets")
    Map<String,Object> list(@RequestParam Map<String,String> q,@AuthenticationPrincipal Jwt jwt) { return service.adminList(jwt,q); }
    @GetMapping("/admin/tickets/{id}")
    Map<String,Object> getAdmin(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return service.get(id,jwt,true); }
    @PatchMapping("/admin/tickets/{id}")
    Map<String,Object> update(@PathVariable String id,@RequestBody SupportService.Update input,@AuthenticationPrincipal Jwt jwt) { return service.update(id,input,jwt); }
    @PostMapping("/admin/tickets/{id}/messages")
    Map<String,Object> reply(@PathVariable String id,@RequestBody SupportService.Reply input,@AuthenticationPrincipal Jwt jwt) { return service.message(id,input,jwt,true); }
}
