package com.aaharya.platformservice;
import com.aaharya.security.ApiError;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.http.MediaType;
@RestController @RequestMapping("/api/contact")
class ContactController {
    record Contact(String name,String email,String phone,String subject,String message) {}
    record Setup(String code) {}
    private final String account,client,secret,refresh,to,from;
    private final RestClient http=RestClient.create();
    ContactController(@Value("$"+"{ZOHO_ACCOUNT_ID:}") String account,@Value("$"+"{ZOHO_CLIENT_ID:}") String client,
        @Value("$"+"{ZOHO_CLIENT_SECRET:}") String secret,@Value("$"+"{ZOHO_REFRESH_TOKEN:}") String refresh,
        @Value("$"+"{CONTACT_TO_EMAIL:support@vastramira.store}") String to,
        @Value("$"+"{CONTACT_FROM_EMAIL:support@vastramira.store}") String from) {
        this.account=account; this.client=client; this.secret=secret; this.refresh=refresh; this.to=to; this.from=from;
    }
    static String escape(String s) {
        return Objects.toString(s,"").replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;");
    }
    Map<?,?> exchange(String grant,String value) {
        if (client.isBlank() || secret.isBlank() || value==null || value.isBlank()) throw new ApiError(503,"Service Unavailable","Email service not configured");
        var form=new org.springframework.util.LinkedMultiValueMap<String,String>();
        form.add("grant_type",grant); form.add("client_id",client); form.add("client_secret",secret);
        form.add(grant.equals("refresh_token")?"refresh_token":"code",value);
        if (!grant.equals("refresh_token")) form.add("redirect_uri","https://zohomail.in");
        try {
            Map<?,?> result=http.post().uri("https://accounts.zoho.in/oauth/v2/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(Map.class);
            if (result==null || !result.containsKey("access_token")) throw new IllegalStateException();
            return result;
        } catch (RuntimeException e) { throw new ApiError(502,"Bad Gateway","Email authentication failed"); }
    }
    @PostMapping
    Map<String,Object> send(@RequestBody Contact c) {
        if (c.name()==null || c.name().isBlank() || c.name().length()>120 || c.email()==null ||
            !c.email().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$") || c.message()==null || c.message().isBlank() || c.message().length()>3000 ||
            c.phone()!=null && c.phone().length()>20 || c.subject()!=null && c.subject().length()>120)
            throw ApiError.bad("Invalid contact details");
        if (account.isBlank()) throw new ApiError(503,"Service Unavailable","Email service not configured");
        String token=exchange("refresh_token",refresh).get("access_token").toString();
        String content=buildContactEmail(c);
        try {
            http.post().uri("https://mail.zoho.in/api/accounts/"+URLEncoder.encode(account,StandardCharsets.UTF_8)+"/messages")
                .header("Authorization","Zoho-oauthtoken "+token)
                .body(Map.of("fromAddress",from,"toAddress",to,"subject",c.subject()==null||c.subject().isBlank()?
                    "[vastramira Inquiry] New Contact Form Submission":"[vastramira Inquiry] "+c.subject(),
                    "content",content,"mailFormat","html")).retrieve().toBodilessEntity();
        } catch (RuntimeException e) { throw new ApiError(502,"Bad Gateway","Failed to send email"); }
        return Map.of("success",true);
    }
    private String buildContactEmail(Contact c) {
        String phone = c.phone()==null || c.phone().isBlank() ? "" : """
            <div class="field"><div class="label">Phone Number</div><div class="value">%s</div></div>
            """.formatted(escape(c.phone()));
        String subject = c.subject()==null || c.subject().isBlank() ? "" : """
            <div class="field"><div class="label">Inquiry Topic</div><div class="value">%s</div></div>
            """.formatted(escape(c.subject()));
        return """
            <!DOCTYPE html><html><head><meta charset="UTF-8"><style>
            body{font-family:Georgia,serif;background:#0a0a0a;color:#e5e5e5;margin:0;padding:20px}
            .wrapper{max-width:600px;margin:0 auto}.header{background:linear-gradient(135deg,#1a1a1a,#2a1a00);border-bottom:2px solid #c9a227;padding:28px 32px;border-radius:8px 8px 0 0}
            .header h1{color:#c9a227;font-size:22px;margin:0 0 4px;letter-spacing:3px;text-transform:uppercase}.header p{color:#888;font-size:12px;margin:0;letter-spacing:1px}
            .body{background:#141414;padding:32px;border-radius:0 0 8px 8px}.field{margin-bottom:20px}.label{font-size:11px;color:#c9a227;text-transform:uppercase;letter-spacing:2px;margin-bottom:4px}
            .value{font-size:15px;color:#e5e5e5}.message-box{background:#1c1c1c;border-left:3px solid #c9a227;padding:16px 20px;border-radius:4px;margin-top:8px}
            .message-box p{margin:0;white-space:pre-wrap;color:#d0d0d0;line-height:1.7}.footer{text-align:center;color:#555;font-size:11px;margin-top:24px}
            </style></head><body><div class="wrapper"><div class="header"><h1>vastramira</h1><p>NEW CONCIERGE INQUIRY — CONTACT FORM</p></div>
            <div class="body"><div class="field"><div class="label">Full Name</div><div class="value">%s</div></div>
            <div class="field"><div class="label">Email Address</div><div class="value"><a href="mailto:%s" style="color:#c9a227">%s</a></div></div>
            %s%s<div class="field"><div class="label">Message</div><div class="message-box"><p>%s</p></div></div></div>
            <div class="footer">Submitted via vastramira.store/contact.html · vastramira Couture Inc.</div></div></body></html>
            """.formatted(escape(c.name()),escape(c.email()),escape(c.email()),phone,subject,escape(c.message()));
    }

    @PostMapping("/zoho-setup")
    Map<String,Object> setup(@RequestBody Setup c,@AuthenticationPrincipal Jwt jwt) {
        if (!"superadmin".equals(jwt.getClaimAsString("role"))) throw ApiError.forbidden("Access denied");
        var tokens=exchange("authorization_code",c.code());
        String token=tokens.get("access_token").toString();
        String id;
        try {
            Map<?,?> accounts=http.get().uri("https://mail.zoho.in/api/accounts").header("Authorization","Zoho-oauthtoken "+token).retrieve().body(Map.class);
            var list=(List<?>)accounts.get("data"); id=((Map<?,?>)list.getFirst()).get("accountId").toString();
        } catch (RuntimeException e) { throw new ApiError(502,"Bad Gateway","Could not retrieve email account"); }
        String refresh=Objects.toString(tokens.get("refresh_token"),"");
        return Map.of("access_token",token,"refresh_token",refresh,"account_id",id,
            "instructions","Copy these values into your .env file:\nZOHO_REFRESH_TOKEN="+refresh+"\nZOHO_ACCOUNT_ID="+id);
    }
}
