package com.aihub.gateway.filter;

import com.aihub.shared.security.HubHeaders;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * Removes every inbound {@code X-Hub-*} header at the edge.
 *
 * <p><strong>This filter is the security boundary of the whole platform.</strong>
 * Downstream services trust {@code X-Hub-Tenant-Id} and {@code X-Hub-User-Id}
 * without re-verifying the JWT (see ADR 0002). That trust is only sound while an
 * external caller cannot set those headers themselves. Delete this filter and
 * anyone can read any tenant's data by sending one extra header.
 *
 * <p>It runs at {@link Ordered#HIGHEST_PRECEDENCE} — ahead of Spring Security
 * and ahead of every gateway filter — so nothing in the chain ever observes a
 * spoofed value. {@link IdentityPropagationFilter} adds the genuine headers
 * later, after authentication.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class InternalHeaderStripFilter implements WebFilter {

    private static final Logger log = LoggerFactory.getLogger(InternalHeaderStripFilter.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        List<String> spoofed = exchange.getRequest().getHeaders().headerNames().stream()
                .filter(name -> name.regionMatches(true, 0, HubHeaders.INTERNAL_PREFIX, 0,
                        HubHeaders.INTERNAL_PREFIX.length()))
                // The correlation id is the one X-Hub-* header a client may
                // legitimately supply, so a caller can tie its own logs to ours.
                // It conveys no authority.
                .filter(name -> !name.equalsIgnoreCase(HubHeaders.CORRELATION_ID))
                .toList();

        if (spoofed.isEmpty()) {
            return chain.filter(exchange);
        }

        // Worth a warning: a well-behaved client never sends these.
        log.warn("Stripped {} spoofed internal header(s) from {} {}: {}",
                spoofed.size(),
                exchange.getRequest().getMethod(),
                exchange.getRequest().getPath().value(),
                spoofed);

        ServerHttpRequest sanitized = exchange.getRequest().mutate()
                .headers(headers -> spoofed.forEach(headers::remove))
                .build();

        return chain.filter(exchange.mutate().request(sanitized).build());
    }
}
