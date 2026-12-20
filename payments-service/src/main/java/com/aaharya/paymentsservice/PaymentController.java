package com.aaharya.paymentsservice;

import com.aaharya.security.ApiError;
import com.aaharya.security.ServiceToken;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
class PaymentController {
    private final PaymentService service;
    private final PaymentStore store;
    private final String token;
    PaymentController(PaymentService service,PaymentStore store,@Value("${app.service-token}") String token) {
        this.service=service; this.store=store; this.token=token;
    }
    private void admin(Jwt jwt) {
        if (jwt==null || !Set.of("admin","superadmin").contains(Objects.toString(jwt.getClaimAsString("role"),"")))
            throw ApiError.forbidden("Access denied");
    }
    @GetMapping("/payment/config") Map<String,Object> config() { return service.config(); }
    @PostMapping("/payment/config") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> config(@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) {
        admin(jwt); store.config(body); return service.config();
    }
    @PostMapping("/payment/create-order") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> create(@Valid @RequestBody PaymentRequests.Create dto,@AuthenticationPrincipal Jwt jwt,
        @RequestHeader(value="Idempotency-Key",required=false) String key) { return service.create(dto,jwt,key); }
    @PostMapping("/payment/verify") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> verify(@RequestBody PaymentRequests.Verify dto) { return service.verify(dto); }
    @PostMapping("/payment/webhook") @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> webhook(@RequestBody byte[] body,@RequestHeader(value="x-webhook-timestamp",required=false) String timestamp,
        @RequestHeader(value="x-webhook-signature",required=false) String signature) { return service.webhook(body,timestamp,signature); }
    @GetMapping(value={"/payment/checkout","/pay"},produces=MediaType.TEXT_HTML_VALUE)
    ResponseEntity<String> checkout(@RequestParam(value="payment_session_id",defaultValue="") String session,
                                      @RequestParam(defaultValue="production") String mode) {
        boolean valid=session.matches("[A-Za-z0-9._-]{8,512}");
        String safe=valid ? session : "";
        String html="""
            <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width, initial-scale=1"/>
            <title>Complete payment | Vastramira</title>
            <script src="https://sdk.cashfree.com/js/v3/cashfree.js"></script>
            <style>body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;background:#fff7ed;color:#881337;text-align:center;padding:24px}.error{color:#b91c1c}</style>
            </head><body><p id="status"></p><script>
            (function(){var sessionId='%s',mode='%s',el=document.getElementById('status');
            if(!sessionId||typeof Cashfree!=='function'){el.className='error';el.textContent=!sessionId?'Payment session is missing. Please return to the app and try again.':'Could not load Cashfree. Check your connection and retry.';return;}
            el.textContent='Opening secure Cashfree checkout…';
            Cashfree({mode:mode}).checkout({paymentSessionId:sessionId,redirectTarget:'_self'}).catch(function(err){el.className='error';el.textContent=(err&&err.message)||'Could not open checkout.';});})();
            </script></body></html>
            """.formatted(safe,"sandbox".equals(mode) ? "sandbox" : "production");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.TEXT_HTML).body(html);
    }
    @GetMapping("/payment/history/all") List<Map<String,Object>> all(@AuthenticationPrincipal Jwt jwt) {
        admin(jwt); return store.history(null);
    }
    @GetMapping("/payment/history/customer/{mobile}") List<Map<String,Object>> customer(@PathVariable String mobile,@AuthenticationPrincipal Jwt jwt) {
        String phone=mobile.replaceAll("\\D",""); if (phone.length()>10) phone=phone.substring(phone.length()-10);
        String role=Objects.toString(jwt.getClaimAsString("role"),"");
        String caller=Objects.toString(jwt.getClaimAsString("phone"),"").replaceAll("\\D","");
        if (caller.length()>10) caller=caller.substring(caller.length()-10);
        if (!Set.of("admin","superadmin").contains(role) && (caller.isEmpty() || !caller.equals(phone)))
            throw ApiError.forbidden("You are only authorized to view your own transaction history.");
        return store.history(phone);
    }
    @GetMapping("/internal/payments/config") Map<String,Object> internalConfig(@RequestHeader(value="X-Service-Token",required=false) String supplied) {
        ServiceToken.require(token,supplied); return service.config();
    }
    @PostMapping("/internal/payments/refund") Map<String,Object> refund(@RequestHeader(value="X-Service-Token",required=false) String supplied,
        @RequestBody Map<String,Object> body) {
        ServiceToken.require(token,supplied); return service.refund(body);
    }
}
