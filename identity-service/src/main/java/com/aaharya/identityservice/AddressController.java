package com.aaharya.identityservice;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/addresses")
class AddressController {
    private final AddressService addresses;
    AddressController(AddressService addresses) { this.addresses=addresses; }
    record Send(String phone) {}
    record Verify(String phone,String otp) {}
    private void own(String user,Jwt jwt) {
        if (!jwt.getSubject().equals(user)) throw com.aaharya.security.ApiError.forbidden("You can only access your own addresses");
    }
    @PostMapping("/phone-otp/send") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> send(@RequestBody Send dto,@AuthenticationPrincipal Jwt jwt) { return addresses.send(jwt.getSubject(),dto.phone()); }
    @PostMapping("/phone-otp/verify") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> verify(@RequestBody Verify dto,@AuthenticationPrincipal Jwt jwt) { return addresses.verify(jwt.getSubject(),dto.phone(),dto.otp()); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> create(@RequestBody Map<String,Object> dto,@AuthenticationPrincipal Jwt jwt) { return addresses.save(null,jwt.getSubject(),dto); }
    @GetMapping("/me")
    List<Map<String,Object>> mine(@AuthenticationPrincipal Jwt jwt) { return addresses.list(jwt.getSubject(),false); }
    @GetMapping("/user/{user}/default")
    Map<String,Object> defaultAddress(@PathVariable String user,@AuthenticationPrincipal Jwt jwt) {
        own(user,jwt); return addresses.list(user,true).stream().findFirst().orElse(null);
    }
    @GetMapping("/user/{user}")
    List<Map<String,Object>> list(@PathVariable String user,@AuthenticationPrincipal Jwt jwt) { own(user,jwt); return addresses.list(user,false); }
    @GetMapping("/{id}")
    Map<String,Object> one(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return addresses.one(id,jwt.getSubject()); }
    @PutMapping("/{id}")
    Map<String,Object> update(@PathVariable String id,@RequestBody Map<String,Object> dto,@AuthenticationPrincipal Jwt jwt) { return addresses.save(id,jwt.getSubject(),dto); }
    @PutMapping("/{id}/default")
    Map<String,Object> setDefault(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return addresses.setDefault(id,jwt.getSubject()); }
    @DeleteMapping("/{id}")
    Map<String,Object> delete(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return addresses.delete(id,jwt.getSubject()); }
}
