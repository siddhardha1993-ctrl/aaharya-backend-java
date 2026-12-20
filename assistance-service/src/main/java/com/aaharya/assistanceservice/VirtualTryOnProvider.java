package com.aaharya.assistanceservice;

import com.aaharya.security.ApiError;
import java.net.URI;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

@Component
class VirtualTryOnProvider {
    record ImageResult(byte[] bytes, String mimeType) {}
    private static final Pattern DATA_URL = Pattern.compile("^data:image/(jpeg|png|webp);base64,([A-Za-z0-9+/]+={0,2})$");
    private final String baseUrl;
    private final int timeoutMillis;
    private final RestClient http;

    VirtualTryOnProvider(@Value("${app.virtual-try-on-service-url:}") String configuredUrl,
                         @Value("${app.virtual-try-on-timeout-ms:120000}") int timeoutMillis) {
        this.baseUrl = normalize(configuredUrl);
        this.timeoutMillis = Math.max(1000, Math.min(timeoutMillis, 300000));
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofMillis(this.timeoutMillis));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    boolean isConfigured() { return !baseUrl.isBlank(); }

    ImageResult generate(byte[] person, String personMime, byte[] garment, String garmentMime) {
        if (!isConfigured()) throw new ApiError(503, "Service Unavailable", "Virtual try-on is not configured. Set VIRTUAL_TRY_ON_SERVICE_URL on the backend.");
        var payload = Map.of(
            "person_image", "data:" + personMime + ";base64," + Base64.getEncoder().encodeToString(person),
            "product_image", "data:" + garmentMime + ";base64," + Base64.getEncoder().encodeToString(garment));
        RuntimeException last = null;
        for (int attempt=1; attempt<=2; attempt++) {
            try {
                Map<?,?> body = http.post().uri(baseUrl + "/api/virtual-try-on")
                    .header("Accept", "application/json").body(payload).retrieve().body(Map.class);
                if (body == null || !Boolean.TRUE.equals(body.get("success")) || !(body.get("result_image") instanceof String image))
                    throw new ApiError(503, "Service Unavailable", "Virtual try-on service returned no generated image.");
                Matcher match = DATA_URL.matcher(image);
                if (!match.matches()) throw new ApiError(503, "Service Unavailable", "Virtual try-on service returned an invalid generated image.");
                byte[] bytes;
                try { bytes = Base64.getDecoder().decode(match.group(2)); }
                catch (IllegalArgumentException e) { throw new ApiError(503, "Service Unavailable", "Virtual try-on service returned an invalid generated image."); }
                if (bytes.length == 0 || bytes.length > 20 * 1024 * 1024 || !validSignature(bytes, "image/" + match.group(1)))
                    throw new ApiError(503, "Service Unavailable", "Virtual try-on service returned an invalid generated image.");
                return new ImageResult(bytes, "image/" + match.group(1));
            } catch (HttpStatusCodeException e) {
                String message = e.getStatusCode().is5xxServerError()
                    ? "The try-on service is temporarily unavailable. Please try again in a minute."
                    : "Virtual try-on service failed (HTTP " + e.getStatusCode().value() + ").";
                last = new ApiError(503, "Service Unavailable", message);
                if (attempt == 1 && e.getStatusCode().value() >= 502) pause(2000);
                else throw last;
            } catch (ResourceAccessException e) {
                last = new ApiError(503, "Service Unavailable", e.getMessage() != null && e.getMessage().toLowerCase().contains("timed out")
                    ? "Virtual try-on timed out. Please try again." : "Virtual try-on service is unavailable. Check VIRTUAL_TRY_ON_SERVICE_URL.");
                if (attempt == 1) pause(2000); else throw last;
            }
        }
        throw Objects.requireNonNullElseGet(last, () -> new ApiError(503, "Service Unavailable", "Virtual try-on service is unavailable."));
    }

    static String normalize(String configured) {
        String raw = Objects.toString(configured, "").trim();
        if (raw.isBlank()) return "";
        try {
            URI uri = URI.create(raw.contains("://") ? raw : "https://" + raw);
            String host = Objects.toString(uri.getHost(), "").toLowerCase();
            boolean local = host.equals("localhost") || host.equals("127.0.0.1") || host.equals("host.docker.internal") || host.equals("0.0.0.0") || host.equals("10.0.2.2") || host.endsWith(".local") || host.startsWith("192.168.") || host.startsWith("10.");
            String scheme = "http".equalsIgnoreCase(uri.getScheme()) && !local ? "https" : uri.getScheme();
            String path = Objects.toString(uri.getPath(), "").replaceFirst("/+$", "");
            path = path.replaceFirst("(?i)/api/virtual-try-on$", "").replaceFirst("(?i)/api$", "");
            return new URI(scheme, uri.getUserInfo(), uri.getHost(), uri.getPort(), path, null, null).toString().replaceFirst("/+$", "");
        } catch (Exception e) { throw new IllegalArgumentException("Invalid VIRTUAL_TRY_ON_SERVICE_URL", e); }
    }

    static boolean validSignature(byte[] b, String mime) {
        if ("image/jpeg".equals(mime)) return b.length >= 3 && (b[0]&255)==255 && (b[1]&255)==216 && (b[2]&255)==255;
        if ("image/png".equals(mime)) return b.length >= 8 && (b[0]&255)==137 && b[1]=='P' && b[2]=='N' && b[3]=='G' && b[4]==13 && b[5]==10 && b[6]==26 && b[7]==10;
        return "image/webp".equals(mime) && b.length >= 12 && new String(b,0,4).equals("RIFF") && new String(b,8,4).equals("WEBP");
    }

    private static void pause(long millis) {
        try { Thread.sleep(millis); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new ApiError(503, "Service Unavailable", "Virtual try-on was interrupted."); }
    }
}
