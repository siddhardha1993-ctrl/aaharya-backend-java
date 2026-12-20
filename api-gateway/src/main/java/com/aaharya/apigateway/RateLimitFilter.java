package com.aaharya.apigateway;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.cloud.gateway.filter.*;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
@Component
class RateLimitFilter implements GlobalFilter,Ordered {
    private final ReactiveStringRedisTemplate redis;
    private final DefaultRedisScript<Long> script=new DefaultRedisScript<>("""
        local n=redis.call('INCR',KEYS[1])
        if n==1 then redis.call('EXPIRE',KEYS[1],60) end
        return n
        """,Long.class);
    RateLimitFilter(ReactiveStringRedisTemplate redis) { this.redis=redis; }
    public int getOrder() { return Ordered.HIGHEST_PRECEDENCE+10; }
    public Mono<Void> filter(ServerWebExchange exchange,GatewayFilterChain chain) {
        String path=exchange.getRequest().getPath().value();
        boolean post="POST".equals(exchange.getRequest().getMethod().name());
        int limit=300;
        String group="general";
        if(post) {
            switch(path) {
                case "/auth/login", "/auth/otp/verify", "/auth/signup" -> { limit=5; group="auth:"+path; }
                case "/auth/otp/send" -> { limit=3; group="auth:"+path; }
                case "/auth/google-login" -> { limit=10; group="auth:"+path; }
                case "/addresses/phone-otp/send" -> { limit=3; group="address-otp:send"; }
                case "/addresses/phone-otp/verify" -> { limit=5; group="address-otp:verify"; }
                case "/api/consent" -> { limit=20; group="consent"; }
                case "/api/contact" -> { limit=5; group="contact"; }
                case "/support/tickets" -> { limit=5; group="support:create"; }
                default -> {
                    if(path.matches("/support/tickets/[^/]+/attachments")) { limit=10; group="support:attachments"; }
                    else if(path.startsWith("/auth/")) { limit=30; group="auth:default"; }
                }
            }
        }
        var remote=exchange.getRequest().getRemoteAddress();
        String address=remote==null?"unknown":remote.getAddress().getHostAddress();
        String hash;
        try { hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(address.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { return Mono.error(e); }
        final int requestLimit=limit;
        final String requestGroup=group;
        return redis.execute(script,List.of("gateway:rate:"+requestGroup+":"+hash),List.of()).next()
            .map(n -> n<=requestLimit ? 1 : 0)
            .onErrorReturn(requestGroup.startsWith("auth:") || requestGroup.startsWith("support:") ? -1 : 1)
            .defaultIfEmpty(-1)
            .flatMap(result -> {
                if (result==1) return chain.filter(exchange);
                exchange.getResponse().setStatusCode(result==0?HttpStatus.TOO_MANY_REQUESTS:HttpStatus.SERVICE_UNAVAILABLE);
                if (result==0) exchange.getResponse().getHeaders().set("Retry-After","60");
                return exchange.getResponse().setComplete();
            });
    }
}
