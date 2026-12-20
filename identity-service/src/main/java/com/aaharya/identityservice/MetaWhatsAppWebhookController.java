package com.aaharya.identityservice;

import com.aaharya.security.ApiError;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/webhook/whatsapp")
class MetaWhatsAppWebhookController {
    private static final Map<String,Integer> ORDER=Map.of("sent",1,"delivered",2,"read",3,"failed",4);
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final String verifyToken, appSecret;
    MetaWhatsAppWebhookController(JdbcTemplate db,ObjectMapper json,
            @Value("${app.meta-webhook.verify-token:}") String verifyToken,
            @Value("${app.meta-webhook.app-secret:}") String appSecret) {
        this.db=db; this.json=json; this.verifyToken=verifyToken; this.appSecret=appSecret;
    }
    @GetMapping(produces=MediaType.TEXT_PLAIN_VALUE)
    ResponseEntity<String> verify(@RequestParam(name="hub.mode",required=false) String mode,
            @RequestParam(name="hub.verify_token",required=false) String supplied,
            @RequestParam(name="hub.challenge",required=false) String challenge) {
        if(verifyToken.isBlank()||!"subscribe".equals(mode)||!MessageDigest.isEqual(verifyToken.getBytes(StandardCharsets.UTF_8),Objects.toString(supplied,"").getBytes(StandardCharsets.UTF_8))||challenge==null)
            throw new ApiError(403,"Forbidden","Invalid webhook verification request.");
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(challenge);
    }
    @PostMapping(consumes=MediaType.APPLICATION_JSON_VALUE)
    Map<String,Object> receive(HttpServletRequest request,@RequestHeader(name="X-Hub-Signature-256",required=false) String signature) throws IOException {
        byte[] raw=request.getInputStream().readAllBytes();
        if(appSecret.isBlank()) throw new ApiError(503,"Service Unavailable","Meta webhook signature verification is not configured.");
        if(!validSignature(raw,signature)) throw new ApiError(401,"Unauthorized","Invalid Meta webhook signature.");
        Map<String,Object> body;
        try { body=json.readValue(raw,new TypeReference<>(){}); }
        catch(Exception e) { throw ApiError.bad("Invalid WhatsApp webhook payload."); }
        Object rawEntries=body.get("entry"); if(rawEntries!=null&&!(rawEntries instanceof List<?>)) throw ApiError.bad("Invalid WhatsApp webhook payload.");
        if(rawEntries instanceof List<?> entries) for(Object entry:entries) {
            if(!(entry instanceof Map<?,?> e)) throw ApiError.bad("Invalid WhatsApp webhook payload.");
            Object rawChanges=e.get("changes"); if(rawChanges!=null&&!(rawChanges instanceof List<?>)) throw ApiError.bad("Invalid WhatsApp webhook payload.");
            if(rawChanges instanceof List<?> changes) for(Object change:changes) {
                if(!(change instanceof Map<?,?> c)) throw ApiError.bad("Invalid WhatsApp webhook payload.");
                Object value=c.get("value"); if(value==null) continue; if(!(value instanceof Map<?,?> v)) throw ApiError.bad("Invalid WhatsApp webhook payload.");
                Object rawStatuses=v.get("statuses"); if(rawStatuses!=null&&!(rawStatuses instanceof List<?>)) throw ApiError.bad("Invalid WhatsApp webhook payload.");
                if(rawStatuses instanceof List<?> statuses) for(Object rawStatus:statuses) {
                    if(!(rawStatus instanceof Map<?,?> status)||!(status.get("id") instanceof String messageId)||!(status.get("recipient_id") instanceof String)||!(status.get("status") instanceof String state)||!(status.get("timestamp") instanceof String timestamp))
                        throw ApiError.bad("Invalid WhatsApp webhook payload.");
                    if(ORDER.containsKey(state)) updateStatus(messageId,state,timestamp,status.get("errors"));
                }
            }
        }
        return Map.of("received",true);
    }
    private void updateStatus(String messageId,String status,String timestamp,Object errors) {
        Instant at;
        try { at=Instant.ofEpochMilli(new BigDecimal(timestamp).multiply(BigDecimal.valueOf(1000)).longValueExact()); }
        catch(Exception e) { return; }
        Map<?,?> failure=errors instanceof List<?> list&&!list.isEmpty()&&list.getFirst() instanceof Map<?,?> m?m:Map.of();
        String details=null; Object errorData=failure.get("error_data");
        if(errorData instanceof Map<?,?> m&&m.get("details")!=null) details=Objects.toString(m.get("details"));
        if(details==null&&failure.get("message")!=null)details=Objects.toString(failure.get("message"));
        db.update("""
            update otp_sessions set whatsapp_delivery_status=?,whatsapp_status_timestamp=?,
              whatsapp_failure_code=case when ?='failed' then ? else whatsapp_failure_code end,
              whatsapp_failure_title=case when ?='failed' then ? else whatsapp_failure_title end,
              whatsapp_failure_details=case when ?='failed' then ? else whatsapp_failure_details end
            where whatsapp_message_id=? and (
              whatsapp_delivery_status is null or
              case whatsapp_delivery_status when 'sent' then 1 when 'delivered' then 2 when 'read' then 3 when 'failed' then 4 else 0 end < ? or
              (whatsapp_delivery_status=? and (whatsapp_status_timestamp is null or whatsapp_status_timestamp<?))
            )
            """,status,at,status,Objects.toString(failure.get("code"),null),status,Objects.toString(failure.get("title"),null),status,details,
            messageId,ORDER.get(status),status,at);
    }
    private boolean validSignature(byte[] raw,String signature) {
        if(raw.length==0||signature==null||!signature.startsWith("sha256=")) return false;
        try {
            Mac mac=Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            byte[] supplied=HexFormat.of().parseHex(signature.substring(7)); return MessageDigest.isEqual(mac.doFinal(raw),supplied);
        } catch(Exception e) { return false; }
    }
}
