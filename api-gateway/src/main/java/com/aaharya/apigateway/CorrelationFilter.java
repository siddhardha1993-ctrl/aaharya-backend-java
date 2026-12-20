package com.aaharya.apigateway;
import java.util.UUID;
import org.springframework.cloud.gateway.filter.*;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
@Component
class CorrelationFilter implements GlobalFilter,Ordered {
    public int getOrder() { return Ordered.HIGHEST_PRECEDENCE; }
    public Mono<Void> filter(ServerWebExchange exchange,GatewayFilterChain chain) {
        String incoming=exchange.getRequest().getHeaders().getFirst("X-Correlation-Id");
        String id=incoming!=null && incoming.matches("[a-zA-Z0-9_-]{1,80}") ? incoming : UUID.randomUUID().toString();
        exchange.getResponse().getHeaders().set("X-Correlation-Id",id);
        var request=exchange.getRequest().mutate().headers(h -> h.set("X-Correlation-Id",id)).build();
        return chain.filter(exchange.mutate().request(request).build());
    }
}
