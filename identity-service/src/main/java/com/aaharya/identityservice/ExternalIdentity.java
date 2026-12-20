package com.aaharya.identityservice;

import com.aaharya.security.ApiError;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
class ExternalIdentity {
    private final RestClient http;
    private final String googleClient, firebaseProject, authKey, number, template;
    private volatile Map<?,?> certificates = Map.of();
    private volatile Instant certificatesUntil = Instant.EPOCH;
    ExternalIdentity(
            @Value("${app.google-client-id}") String googleClient,
            @Value("${app.firebase-project-id}") String firebaseProject,
            @Value("${app.msg91.auth-key}") String authKey,
            @Value("${app.msg91.number}") String number,
            @Value("${app.msg91.template}") String template) {
        this.http = RestClient.builder().requestFactory(new org.springframework.http.client.JdkClientHttpRequestFactory(
            java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(5)).build())).build();
        this.googleClient=googleClient; this.firebaseProject=firebaseProject;
        this.authKey=authKey; this.number=number; this.template=template;
    }
    Map<?,?> google(String token) {
        try {
            if (googleClient.isBlank()) throw new IllegalStateException();
            Map<?,?> info = http.get().uri("https://oauth2.googleapis.com/tokeninfo?id_token={token}", token)
                .retrieve().body(Map.class);
            if (info == null || !googleClient.equals(info.get("aud"))
                || !List.of("accounts.google.com", "https://accounts.google.com").contains(info.get("iss"))
                || !"true".equals(String.valueOf(info.get("email_verified")))
                || Long.parseLong(String.valueOf(info.get("exp"))) <= Instant.now().getEpochSecond()
                || info.get("email") == null || info.get("sub") == null) throw new IllegalArgumentException();
            return info;
        } catch (Exception e) { throw ApiError.unauthorized("Invalid Google ID token"); }
    }
    synchronized void firebase(String token, String phone) {
        try {
            if (firebaseProject.isBlank()) throw new IllegalStateException();
            SignedJWT jwt = SignedJWT.parse(token);
            if (!"RS256".equals(jwt.getHeader().getAlgorithm().getName())) throw new IllegalArgumentException();
            if (Instant.now().isAfter(certificatesUntil) || !certificates.containsKey(jwt.getHeader().getKeyID())) {
                certificates = http.get().uri("https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com")
                    .retrieve().body(Map.class);
                certificatesUntil = Instant.now().plusSeconds(3600);
            }
            String pem = (String) certificates.get(jwt.getHeader().getKeyID());
            var cert = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(
                new ByteArrayInputStream(pem.getBytes(StandardCharsets.US_ASCII)));
            var claims = jwt.getJWTClaimsSet();
            if (!jwt.verify(new RSASSAVerifier((RSAPublicKey) cert.getPublicKey()))
                || !("https://securetoken.google.com/" + firebaseProject).equals(claims.getIssuer())
                || !claims.getAudience().contains(firebaseProject) || claims.getSubject() == null
                || claims.getExpirationTime() == null || !claims.getExpirationTime().toInstant().isAfter(Instant.now())
                || !("+91" + phone).equals(claims.getStringClaim("phone_number"))) throw new IllegalArgumentException();
        } catch (Exception e) { throw ApiError.unauthorized("Invalid Firebase token"); }
    }
    String sendOtp(String phone, String otp) {
        if (authKey.isBlank() || number.isBlank() || template.isBlank())
            throw new ApiError(503, "Service Unavailable", "MSG91 WhatsApp requires configuration.");
        var components = Map.of("body_1", Map.of("type","text","value",otp),
            "button_1", Map.of("subtype","url","type","text","value",otp));
        var payload = Map.of("messaging_product","whatsapp","type","template","template",
            Map.of("name",template,"language",Map.of("code","en","policy","deterministic"),
                "to_and_components",List.of(Map.of("to",List.of("91"+phone),"components",components))));
        try {
            Map<?,?> result = http.post().uri("https://control.msg91.com/api/v5/whatsapp/whatsapp-outbound-message/bulk/")
                .header("authkey",authKey).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("integrated_number",number,"content_type","template","payload",payload))
                .retrieve().body(Map.class);
            if (result == null || "error".equals(result.get("type")) || "error".equals(result.get("status"))
                || "failed".equals(result.get("status"))) throw new IllegalStateException();
            Object id = result.get("message_id");
            if (id == null && result.get("data") instanceof Map<?,?> data) id = data.get("message_id");
            return id == null ? null : id.toString();
        } catch (Exception e) { throw new ApiError(502, "Bad Gateway", "Unable to send verification code. Please try again."); }
    }
}
