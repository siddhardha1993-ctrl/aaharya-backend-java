package com.aaharya.apigateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;

@Configuration
public class Routes {
    @Bean
    RouteLocator gatewayRouteLocator(RouteLocatorBuilder builder,
                        @Value("${app.identity-enabled:false}") boolean identityEnabled,
                        @Value("${app.notifications-enabled:false}") boolean notificationsEnabled,
                        @Value("${app.catalog-enabled:false}") boolean catalogEnabled,
                        @Value("${app.shopping-enabled:false}") boolean shoppingEnabled,
                        @Value("${app.orders-enabled:false}") boolean ordersEnabled,
                        @Value("${app.payments-enabled:false}") boolean paymentsEnabled,
                        @Value("${app.support-enabled:false}") boolean supportEnabled,
                        @Value("${app.platform-enabled:false}") boolean platformEnabled,
                        @Value("${app.assistance-enabled:false}") boolean assistanceEnabled) {
        var routes = builder.routes();
        if (notificationsEnabled) {
            routes.route("notifications", r -> r.path("/notifications/**", "/users/me/fcm-token", "/users/me/fcm-token/remove")
                .uri("lb://notifications-service"));
        }
        if (identityEnabled) {
            routes.route("identity", r -> r.path("/auth/**", "/users/**", "/addresses/**", "/api/consent/**", "/superadmin/vendors/**", "/webhook/whatsapp", "/webhook/whatsapp/**")
                .uri("lb://identity-service"));
        }
        if (catalogEnabled) routes.route("catalog", r -> r.path("/products/**", "/categories/**", "/brands/**", "/reviews/**", "/sitemap.xml").uri("lb://catalog-service"));
        if (shoppingEnabled) routes.route("shopping", r -> r.path("/cart/**", "/wishlist/**", "/coupons/**").uri("lb://shopping-service"));
        if (ordersEnabled) routes.route("orders", r -> r.path("/orders/**", "/returns/**", "/invoices/**", "/credit-notes/**", "/analytics/**", "/superadmin/analytics/**").uri("lb://orders-service"));
        if (paymentsEnabled) routes.route("payments", r -> r.path("/payment/**", "/pay").uri("lb://payments-service"));
        if (supportEnabled) routes.route("support", r -> r.path("/support/**").uri("lb://support-service"));
        if (assistanceEnabled) routes.route("assistance", r -> r.path("/chatbot/**", "/virtual-try-on/**").uri("lb://assistance-service"));
        if (platformEnabled) routes.route("platform", r -> r.path("/", "/health", "/upload/**", "/api/contact/**", "/app-config/**").uri("lb://platform-service"));
        if (ordersEnabled) {
            routes.route("orders-socket-ws", r -> r.path("/socket.io/**").and().header("Upgrade", "(?i)websocket")
                .uri("lb:ws://realtime-service"));
            routes.route("orders-socket-polling", r -> r.path("/socket.io/**").uri("lb://realtime-service"));
        }
        // Unmatched routes intentionally remain unhandled and return 404. The gateway never proxies to NestJS.
        return routes.build();
    }
}
