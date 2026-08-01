package com.aihub.gateway.filter;

import com.aihub.shared.security.HubHeaders;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Translates the validated JWT into the internal {@code X-Hub-*} headers that
 * downstream services read.
 *
 * <p>Runs after authentication, and only ever writes values taken from a token
 * this gateway has already verified. Any client-supplied version of these
 * headers was removed by {@link InternalHeaderStripFilter} before this point.
 */
@Component
public class IdentityPropagationFilter implements GlobalFilter, Ordered {

    /**
     * Late enough that Spring Security has populated the context, early enough
     * that the routing filters still see the headers we add.
     */
    private static final int ORDER = Ordered.LOWEST_PRECEDENCE - 100;

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(context -> context.getAuthentication())
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .map(token -> withIdentityHeaders(exchange, token.getToken()))
                // Anonymous / public routes simply pass through with no
                // identity headers, which is what downstream expects.
                .defaultIfEmpty(exchange)
                .flatMap(chain::filter);
    }

    private ServerWebExchange withIdentityHeaders(ServerWebExchange exchange, Jwt jwt) {
        String tenantId = jwt.getClaimAsString(HubHeaders.Claims.TENANT_ID);
        String userId = jwt.getSubject();
        String roles = String.join(",", rolesOf(jwt));

        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> {
                    if (tenantId != null) {
                        headers.set(HubHeaders.TENANT_ID, tenantId);
                    }
                    if (userId != null) {
                        headers.set(HubHeaders.USER_ID, userId);
                    }
                    headers.set(HubHeaders.ROLES, roles);
                    // Generate a correlation id when the client did not supply one.
                    if (!headers.containsHeader(HubHeaders.CORRELATION_ID)) {
                        headers.set(HubHeaders.CORRELATION_ID, UUID.randomUUID().toString());
                    }
                })
                .build();

        return exchange.mutate().request(request).build();
    }

    private static List<String> rolesOf(Jwt jwt) {
        Collection<String> roles = jwt.getClaimAsStringList(HubHeaders.Claims.ROLES);
        return roles == null ? List.of() : List.copyOf(roles);
    }
}
