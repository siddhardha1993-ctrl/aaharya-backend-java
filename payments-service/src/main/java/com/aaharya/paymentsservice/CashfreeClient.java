package com.aaharya.paymentsservice;

import com.aaharya.security.ApiError;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
class CashfreeClient {
    private final RestClient http;
    private final String secret,appId,notifyUrl,returnUrl;
    final String mode;
    CashfreeClient(@Value("${app.cashfree.app-id}") String appId,@Value("${app.cashfree.secret}") String secret,
        @Value("${app.cashfree.env}") String env,@Value("${app.cashfree.notify-url}") String notifyUrl,
        @Value("${app.cashfree.return-url}") String returnUrl) {
        this.appId=appId; this.secret=secret; this.notifyUrl=notifyUrl; this.returnUrl=returnUrl;
        String lower=secret.toLowerCase(Locale.ROOT);
        boolean prod=lower.contains("_prod_") || (!lower.contains("_test_") && !appId.toUpperCase(Locale.ROOT).startsWith("TEST") && Set.of("prod","production").contains(env.toLowerCase(Locale.ROOT)));
        mode=prod ? "production" : "sandbox";
        var factory=new JdkClientHttpRequestFactory(java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(20));
        http=RestClient.builder().requestFactory(factory).baseUrl(prod ? "https://api.cashfree.com/pg" : "https://sandbox.cashfree.com/pg")
            .defaultHeader("x-api-version","2025-01-01").defaultHeader("x-client-id",appId)
            .defaultHeader("x-client-secret",secret).build();
    }
    boolean configured() { return !appId.isBlank() && !secret.isBlank(); }
    boolean callbackConfigured() { return !notifyUrl.isBlank(); }
    void require() { if (!configured()) throw ApiError.bad("Cashfree payment gateway is not configured on the server."); }
    String url(String session) {
        return (mode.equals("production") ? "https://api.cashfree.com" : "https://sandbox.cashfree.com")
            +"/pg/view/sessions/checkout?payment_session_id="+java.net.URLEncoder.encode(session,StandardCharsets.UTF_8);
    }
    Map<String,Object> create(String id,java.math.BigDecimal amount,String customer,String name,String phone,String email,String info,String order) {
        require();
        var meta=new LinkedHashMap<String,Object>(); meta.put("payment_methods","upi");
        if (!returnUrl.isBlank()) meta.put("return_url",returnUrl.contains("{order_id}") ? returnUrl : returnUrl+(returnUrl.contains("?") ? "&" : "?")+"order_id={order_id}");
        if (!notifyUrl.isBlank()) meta.put("notify_url",notifyUrl);
        var body=new LinkedHashMap<String,Object>(); body.put("order_id",id); body.put("order_amount",amount);
        body.put("order_currency","INR"); body.put("order_note",info.substring(0,Math.min(100,info.length())));
        body.put("customer_details",Map.of("customer_id",customer,"customer_name",name.substring(0,Math.min(100,name.length())),
            "customer_phone",phone,"customer_email",email)); body.put("order_meta",meta);
        if (order!=null) body.put("order_tags",Map.of("aaharya_order_id",order));
        try { return http.post().uri("/orders").header("x-idempotency-key",id).body(body).retrieve().body(Map.class); }
        catch (RestClientResponseException e) { throw new ApiError(502,"Bad Gateway","Cashfree failed to create payment order."); }
        catch (RuntimeException e) { throw new ApiError(503,"Service Unavailable","Cashfree request failed. Check payment status before retrying."); }
    }
    Map<String,Object> order(String id) {
        require();
        try { return http.get().uri("/orders/{id}",id).retrieve().body(Map.class); }
        catch (RuntimeException e) { throw new ApiError(502,"Bad Gateway","Payment verification failed."); }
    }
    Map<String,Object> refund(String gateway,String id,java.math.BigDecimal amount,String note) {
        require();
        try {
            return http.post().uri("/orders/{id}/refunds",gateway).body(Map.of("refund_id",id,"refund_amount",amount,
                "refund_note",note.substring(0,Math.min(100,note.length())),"refund_speed","STANDARD")).retrieve().body(Map.class);
        } catch (RuntimeException e) {
            try { return http.get().uri("/orders/{order}/refunds/{refund}",gateway,id).retrieve().body(Map.class); }
            catch (RuntimeException ignored) { throw new ApiError(502,"Bad Gateway","Cashfree refund failed."); }
        }
    }
    List<Map<String,Object>> refunds(String gateway) {
        require();
        try {
            Map<?,?> response=http.get().uri("/orders/{id}/refunds",gateway).retrieve().body(Map.class);
            Object rows=response==null?null:response.get("data"); if(rows==null&&response instanceof List<?>) rows=response;
            if(!(rows instanceof List<?> list)) return List.of();
            var result=new ArrayList<Map<String,Object>>(); for(Object row:list) if(row instanceof Map<?,?> m) {
                var value=new LinkedHashMap<String,Object>(); m.forEach((k,v)->value.put(Objects.toString(k),v)); result.add(value);
            }
            return result;
        } catch(RuntimeException e) { return List.of(); }
    }
    boolean signature(byte[] body,String timestamp,String signature) {
        if (!configured() || body==null || timestamp==null || signature==null) return false;
        try {
            Mac mac=Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            mac.update(timestamp.getBytes(StandardCharsets.UTF_8));
            byte[] expected=Base64.getEncoder().encode(mac.doFinal(body));
            return MessageDigest.isEqual(expected,signature.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { return false; }
    }
}
